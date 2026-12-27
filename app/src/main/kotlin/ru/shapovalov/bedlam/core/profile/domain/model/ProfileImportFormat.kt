package ru.shapovalov.bedlam.core.profile.domain.model

import ru.shapovalov.hysteria.api.serverDisplayAddress
import ru.shapovalov.hysteria.config.HysteriaConfig
import ru.shapovalov.hysteria.parseHysteriaJson
import ru.shapovalov.hysteria.parseHysteriaUri
import ru.shapovalov.hysteria.splitHysteriaLinks

enum class ProfileImportFormat { Link, Json }

sealed interface BatchImportEntry {
    val position: Int
    val raw: String

    data class Valid(
        override val position: Int,
        override val raw: String,
        val name: String,
        val destination: String,
    ) : BatchImportEntry

    data class Duplicate(
        override val position: Int,
        override val raw: String,
        val name: String,
        val destination: String,
        val existingName: String,
    ) : BatchImportEntry

    data class Malformed(
        override val position: Int,
        override val raw: String,
        val reason: String,
    ) : BatchImportEntry
}

sealed interface ProfileImportPreview {
    data object None : ProfileImportPreview
    data class Single(val serverAddress: String, val name: String?) : ProfileImportPreview
    data class Batch(
        val count: Int,
        val entries: List<BatchImportEntry> = emptyList(),
    ) : ProfileImportPreview {
        val validEntries: List<BatchImportEntry.Valid>
            get() = entries.filterIsInstance<BatchImportEntry.Valid>()
        val duplicateEntries: List<BatchImportEntry.Duplicate>
            get() = entries.filterIsInstance<BatchImportEntry.Duplicate>()
        val malformedEntries: List<BatchImportEntry.Malformed>
            get() = entries.filterIsInstance<BatchImportEntry.Malformed>()
    }
}

fun detectProfileImportFormat(text: String): ProfileImportFormat =
    if (text.trimStart().startsWith("{")) ProfileImportFormat.Json else ProfileImportFormat.Link

fun filterImportPrefill(text: String): String {
    val trimmed = text.trim()
    if (trimmed.isEmpty()) return ""
    if (trimmed.startsWith("{")) return trimmed
    val hasHysteriaLink = splitHysteriaLinks(trimmed).any { entry ->
        HYSTERIA_LINK_SCHEMES.any { entry.startsWith(it) }
    }
    return if (hasHysteriaLink) trimmed else ""
}

/** Without a validator a batch is pending review. Never mark unvalidated entries ready. */
fun previewProfileImport(
    text: String,
    format: ProfileImportFormat,
    existingProfiles: List<Profile> = emptyList(),
    validateConfig: ((HysteriaConfig) -> Result<Unit>)? = null,
): ProfileImportPreview {
    val trimmed = text.trim()
    if (trimmed.isEmpty()) return ProfileImportPreview.None
    return when (format) {
        ProfileImportFormat.Link -> {
            val entries = splitHysteriaLinks(trimmed)
            if (entries.size > 1) {
                ProfileImportPreview.Batch(
                    count = entries.size,
                    entries = validateConfig?.let { reviewBatchLinks(entries, existingProfiles, it) }.orEmpty(),
                )
            } else {
                val single = entries.singleOrNull() ?: return ProfileImportPreview.None
                runCatching { parseHysteriaUri(single) }.getOrNull()?.let { parsed ->
                    ProfileImportPreview.Single(
                        serverAddress = serverDisplayAddress(parsed.config.server.address),
                        name = profileDisplayName(parsed.name.trim()).takeIf { it.isNotEmpty() },
                    )
                } ?: ProfileImportPreview.None
            }
        }

        ProfileImportFormat.Json -> runCatching { parseHysteriaJson(trimmed) }.getOrNull()?.let { parsed ->
            ProfileImportPreview.Single(
                serverAddress = serverDisplayAddress(parsed.config.server.address),
                name = profileDisplayName(parsed.name.trim()).takeIf { it.isNotEmpty() },
            )
        } ?: ProfileImportPreview.None
    }
}

private fun reviewBatchLinks(
    entries: List<String>,
    existingProfiles: List<Profile>,
    validateConfig: (HysteriaConfig) -> Result<Unit>,
): List<BatchImportEntry> {
    val seenConfigs = LinkedHashMap<HysteriaConfig, String>(existingProfiles.size + entries.size)
    existingProfiles.forEach { profile ->
        seenConfigs.putIfAbsent(profile.config, profileDisplayName(profile.name))
    }
    return entries.mapIndexed { index, raw ->
        val position = index + 1
        val parsed = runCatching { parseHysteriaUri(raw) }
        parsed.fold(
            onSuccess = { profile ->
                val error = validateConfig(profile.config).exceptionOrNull()
                if (error != null) {
                    return@mapIndexed BatchImportEntry.Malformed(position, raw, sanitizeBatchImportReason(error.message))
                }
                val destination = serverDisplayAddress(profile.config.server.address)
                val displayName = profileDisplayName(profile.name.trim()).ifEmpty { destination }
                val existingName = seenConfigs[profile.config]
                if (existingName != null) {
                    BatchImportEntry.Duplicate(
                        position = position,
                        raw = raw,
                        name = displayName,
                        destination = destination,
                        existingName = existingName,
                    )
                } else {
                    seenConfigs[profile.config] = displayName
                    BatchImportEntry.Valid(
                        position = position,
                        raw = raw,
                        name = displayName,
                        destination = destination,
                    )
                }
            },
            onFailure = { error ->
                BatchImportEntry.Malformed(
                    position = position,
                    raw = raw,
                    reason = sanitizeBatchImportReason(error.message),
                )
            },
        )
    }
}

internal fun sanitizeBatchImportReason(message: String?): String {
    val cleaned = message?.trim().orEmpty()
    if (cleaned.isEmpty()) return ""
    return cleaned.replace(CREDENTIAL_IN_URI_REGEX, "$1***@")
}

fun extractProfileImportName(text: String, format: ProfileImportFormat): String? =
    (previewProfileImport(text, format) as? ProfileImportPreview.Single)?.name

private val HYSTERIA_LINK_SCHEMES = listOf("hysteria2://", "hy2://")
private val CREDENTIAL_IN_URI_REGEX = Regex("""((?:hysteria2|hy2)://)[^@\s/]+@""", RegexOption.IGNORE_CASE)
