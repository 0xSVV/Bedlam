package ru.shapovalov.bedlam.core.routing.domain.model

import ru.shapovalov.bedlam.core.routing.engine.LanRanges
import ru.shapovalov.hysteria.api.DnsTransport
import ru.shapovalov.hysteria.api.isDnsIpLiteral
import java.net.URI

data class ParsedDnsServer(
    val normalized: String,
    val host: String,
    val isIpLiteral: Boolean,
) {
    val isLanResolver: Boolean
        get() = isIpLiteral && LanRanges.contains(Cidr.parse("$host/" + if (':' in host) 128 else 32))
}

sealed interface DnsServerEndpointParse {
    data class Valid(val endpoint: ParsedDnsServer) : DnsServerEndpointParse
    data class Invalid(val error: DnsServerError) : DnsServerEndpointParse
}

sealed interface DnsServerParse {
    data class Valid(val normalized: String) : DnsServerParse
    data class Invalid(val error: DnsServerError) : DnsServerParse
}

enum class DnsServerError {
    Empty,
    InvalidAddress,
    InvalidPort,
    PortNotAllowed,
    HostNotAllowed,
    InvalidUrl,
    NotHttps,
}

object DnsServer {

    fun parseEndpoint(raw: String, transport: DnsTransport): DnsServerEndpointParse {
        val value = raw.trim()
        if (value.isEmpty()) return DnsServerEndpointParse.Invalid(DnsServerError.Empty)
        return when (transport) {
            DnsTransport.Udp, DnsTransport.Tcp -> parseHostPort(value, defaultPort = 53, allowHost = false)
            DnsTransport.Tls -> parseHostPort(value, defaultPort = 853, allowHost = true)
            DnsTransport.Doq ->
                parseHostPort(value.removePrefix("quic://"), defaultPort = 853, allowHost = true)
            DnsTransport.Https, DnsTransport.Http3 -> parseDohUrl(value)
        }
    }

    fun parse(raw: String, transport: DnsTransport): DnsServerParse = when (val parsed = parseEndpoint(raw, transport)) {
        is DnsServerEndpointParse.Valid -> DnsServerParse.Valid(parsed.endpoint.normalized)
        is DnsServerEndpointParse.Invalid -> DnsServerParse.Invalid(parsed.error)
    }

    fun normalizeOrNull(raw: String, transport: DnsTransport): String? =
        (parseEndpoint(raw, transport) as? DnsServerEndpointParse.Valid)?.endpoint?.normalized

    /**
     * The IP literal a normalized endpoint points at, or null when it names a
     * host. Used to keep resolver addresses inside the tunnel.
     */
    fun literalHostOf(normalized: String): String? {
        val authority = when {
            normalized.startsWith("https://") ->
                normalized.removePrefix("https://").substringBefore('/')

            else -> normalized
        }
        val host = when {
            authority.startsWith("[") -> authority.substring(1, authority.indexOf(']').takeIf { it > 0 } ?: return null)
            else -> authority.substringBeforeLast(':', authority)
        }
        return when (classifyHost(host, bracketed = authority.startsWith("["))) {
            HostKind.V4, HostKind.V6 -> host
            else -> null
        }
    }

    private fun parseHostPort(value: String, defaultPort: Int, allowHost: Boolean): DnsServerEndpointParse {
        val (host, portText) = splitHostPort(value)
            ?: return DnsServerEndpointParse.Invalid(DnsServerError.InvalidAddress)
        val port = when (portText) {
            null -> defaultPort
            else -> portText.toIntOrNull()?.takeIf { it in 1..65535 }
                ?: return DnsServerEndpointParse.Invalid(DnsServerError.InvalidPort)
        }
        val kind = classifyHost(host, bracketed = value.startsWith("["))
            ?: return DnsServerEndpointParse.Invalid(DnsServerError.InvalidAddress)
        if (kind == HostKind.Name && !allowHost) {
            return DnsServerEndpointParse.Invalid(DnsServerError.HostNotAllowed)
        }
        return DnsServerEndpointParse.Valid(
            ParsedDnsServer(
                normalized = "${kind.render(host)}:$port",
                host = host,
                isIpLiteral = kind != HostKind.Name,
            ),
        )
    }

    private fun parseDohUrl(value: String): DnsServerEndpointParse {
        if ("://" !in value) {
            val (host, portText) = splitHostPort(value)
                ?: return DnsServerEndpointParse.Invalid(DnsServerError.InvalidAddress)
            // A port on the bare form is ambiguous — `1.1.1.1:53` left over
            // from a plain-DNS transport would silently become
            // https://1.1.1.1:53/dns-query. Ports go in a full URL.
            if (portText != null) return DnsServerEndpointParse.Invalid(DnsServerError.PortNotAllowed)
            val kind = classifyHost(host, bracketed = value.startsWith("["))
                ?: return DnsServerEndpointParse.Invalid(DnsServerError.InvalidAddress)
            return DnsServerEndpointParse.Valid(
                ParsedDnsServer(
                    normalized = "https://${kind.render(host)}/dns-query",
                    host = host,
                    isIpLiteral = kind != HostKind.Name,
                ),
            )
        }
        val uri = runCatching { URI(value) }.getOrNull()
            ?: return DnsServerEndpointParse.Invalid(DnsServerError.InvalidUrl)
        if (!uri.scheme.equals("https", ignoreCase = true)) {
            return DnsServerEndpointParse.Invalid(DnsServerError.NotHttps)
        }
        val host = uri.host ?: return DnsServerEndpointParse.Invalid(DnsServerError.InvalidUrl)
        if (uri.rawUserInfo != null) return DnsServerEndpointParse.Invalid(DnsServerError.InvalidUrl)
        if (uri.port != -1 && uri.port !in 1..65535) {
            return DnsServerEndpointParse.Invalid(DnsServerError.InvalidPort)
        }
        val unbracketed = host.removePrefix("[").removeSuffix("]")
        val kind = classifyHost(unbracketed, bracketed = host.startsWith("["))
            ?: return DnsServerEndpointParse.Invalid(DnsServerError.InvalidUrl)
        val portPart = if (uri.port == -1) "" else ":${uri.port}"
        val rawPath = uri.rawPath.orEmpty()
        val path = if (rawPath.isEmpty() || rawPath == "/") "/dns-query" else rawPath
        val query = uri.rawQuery?.let { "?$it" }.orEmpty()
        return DnsServerEndpointParse.Valid(
            ParsedDnsServer(
                normalized = "https://$host$portPart$path$query",
                host = unbracketed,
                isIpLiteral = kind != HostKind.Name,
            ),
        )
    }

    private fun splitHostPort(value: String): Pair<String, String?>? {
        if (value.startsWith("[")) {
            val end = value.indexOf(']')
            if (end < 0) return null
            val host = value.substring(1, end)
            val rest = value.substring(end + 1)
            return when {
                rest.isEmpty() -> host to null
                rest.startsWith(":") -> host to rest.substring(1)
                else -> null
            }
        }
        return when (value.count { it == ':' }) {
            0 -> value to null
            1 -> value.substringBefore(':') to value.substringAfter(':')
            else -> value to null
        }
    }

    private enum class HostKind {
        V4, V6, Name;

        fun render(host: String): String = if (this == V6) "[$host]" else host
    }

    private fun classifyHost(host: String, bracketed: Boolean): HostKind? = when {
        host.isEmpty() -> null
        ':' in host -> HostKind.V6.takeIf { isDnsIpLiteral(host) }
        bracketed -> null
        host.all { it.isDigit() || it == '.' } ->
            HostKind.V4.takeIf { isDnsIpLiteral(host) }

        isHostName(host) -> HostKind.Name
        else -> null
    }

    private fun isHostName(host: String): Boolean {
        if (host.length > 253) return false
        val labels = host.removeSuffix(".").split('.')
        if (!labels.all { label ->
                label.isNotEmpty() && label.length <= 63 &&
                    !label.startsWith('-') && !label.endsWith('-') &&
                    label.all { it.code < 128 && (it.isLetterOrDigit() || it == '-') }
            }
        ) {
            return false
        }
        // RFC 2396 / DNS top-level labels start with an ASCII letter. Rejecting
        // digit-leading trailing labels keeps bare hostnames aligned with URI
        // host parsing so partial inputs like "dns.1" fail cleanly instead of
        // producing a null URI host.
        val topLabelFirst = labels.last().first()
        return topLabelFirst in 'a'..'z' || topLabelFirst in 'A'..'Z'
    }
}
