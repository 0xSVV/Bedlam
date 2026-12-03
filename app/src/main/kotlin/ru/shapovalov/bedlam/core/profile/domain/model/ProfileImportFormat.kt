package ru.shapovalov.bedlam.core.profile.domain.model

import ru.shapovalov.hysteria.parseHysteriaJson
import ru.shapovalov.hysteria.parseHysteriaUri
import ru.shapovalov.hysteria.splitHysteriaLinks

enum class ProfileImportFormat { Link, Json }

sealed interface ProfileImportPreview {
    data object None : ProfileImportPreview
    data class Single(val serverAddress: String, val name: String?) : ProfileImportPreview
    data class Batch(val count: Int) : ProfileImportPreview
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

fun previewProfileImport(text: String, format: ProfileImportFormat): ProfileImportPreview {
    val trimmed = text.trim()
    if (trimmed.isEmpty()) return ProfileImportPreview.None
    return when (format) {
        ProfileImportFormat.Link -> {
            val entries = splitHysteriaLinks(trimmed)
            if (entries.size > 1) {
                ProfileImportPreview.Batch(entries.size)
            } else {
                val single = entries.singleOrNull() ?: return ProfileImportPreview.None
                runCatching { parseHysteriaUri(single) }.getOrNull()?.let { parsed ->
                    ProfileImportPreview.Single(
                        serverAddress = parsed.config.server.address,
                        name = parsed.name.trim().takeIf { it.isNotEmpty() },
                    )
                } ?: ProfileImportPreview.None
            }
        }

        ProfileImportFormat.Json -> runCatching { parseHysteriaJson(trimmed) }.getOrNull()?.let { parsed ->
            ProfileImportPreview.Single(
                serverAddress = parsed.config.server.address,
                name = parsed.name.trim().takeIf { it.isNotEmpty() },
            )
        } ?: ProfileImportPreview.None
    }
}

fun extractProfileImportName(text: String, format: ProfileImportFormat): String? =
    (previewProfileImport(text, format) as? ProfileImportPreview.Single)?.name

private val HYSTERIA_LINK_SCHEMES = listOf("hysteria2://", "hy2://")
