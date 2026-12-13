package ru.shapovalov.hysteria.api

import java.net.URI

private val endpointUrls = Regex("""(?i)\b(?:realm(?:\+http)?|hysteria2|hy2|https?)://[^\s<>"']+""")
private val plainServer = Regex("""(?:\[[0-9a-fA-F:.%\w-]+]|[\p{L}\p{N}._-]+):[\w,-]+""")

/** Returns a display label without URL user information, path, query or fragment. */
fun serverDisplayAddress(address: String): String {
    val server = address.trim()
    if (plainServer.matches(server)) return server
    return urlEndpointLabel(server)
}

/** Removes secrets even for a log whose profile or resolver has since been deleted. */
fun sanitizeEndpointLabels(text: String): String =
    if ("://" in text) endpointUrls.replace(text) { urlEndpointLabel(it.value) } else text

private fun urlEndpointLabel(raw: String): String =
    runCatching { URI(raw) }.getOrNull()?.let { uri ->
        val host = uri.host ?: return@let null
        val port = if (uri.port >= 0) ":${uri.port}" else ""
        "${uri.scheme}://$host$port"
    } ?: "[endpoint]"
