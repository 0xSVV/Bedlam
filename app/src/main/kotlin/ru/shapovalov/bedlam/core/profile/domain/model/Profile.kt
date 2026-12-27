package ru.shapovalov.bedlam.core.profile.domain.model

import ru.shapovalov.hysteria.api.sanitizeEndpointLabels
import ru.shapovalov.hysteria.api.serverDisplayAddress
import ru.shapovalov.hysteria.config.HysteriaConfig
import java.util.UUID

data class Profile(
    val id: String,
    val name: String,
    val config: HysteriaConfig,
    val createdAt: Long,
    val updatedAt: Long,
) {
    companion object {
        fun new(name: String, config: HysteriaConfig, now: Long): Profile = Profile(
            id = UUID.randomUUID().toString(),
            name = name,
            config = config,
            createdAt = now,
            updatedAt = now,
        )
    }
}

/** Legacy auto-names may contain an entire Realm URL. Imported labels can also embed URLs in prose. */
internal fun profileDisplayName(name: String): String {
    val trimmed = name.trim()
    return if (
        trimmed.startsWith("realm://", ignoreCase = true) ||
        trimmed.startsWith("realm+http://", ignoreCase = true)
    ) {
        serverDisplayAddress(trimmed)
    } else {
        sanitizeEndpointLabels(name)
    }
}
