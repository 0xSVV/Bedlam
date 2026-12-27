package ru.shapovalov.hysteria.api

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

data class TunConfig(
    val mtu: Int = DEFAULT_MTU,
    /** IPv6 payload policy; BypassOnly deliberately leaves IPv6 outside the TUN. */
    val ipv6Mode: Ipv6Mode = Ipv6Mode.Enabled,
    /**
     * Where queries reaching the on-TUN resolver ([IPV4_DNS_ADDRESS] /
     * [IPV6_DNS_ADDRESS]) are forwarded. The TUN factory must advertise
     * those addresses via `VpnService.Builder.addDnsServer`; the native layer
     * answers UDP and TCP port 53 on them and refuses every other port.
     */
    val dns: DnsUpstream = DnsUpstream.Default,
    val directDns: DirectDnsConfig = DirectDnsConfig(),
    val dnsCacheEnabled: Boolean = true,
) {
    val ipv6Enabled: Boolean get() = ipv6Mode == Ipv6Mode.Enabled
    init {
        require((mtu in MIN_MTU..MAX_MTU)) { "MTU out of range: $mtu" }
    }

    companion object {
        const val DEFAULT_MTU: Int = 1500
        const val MIN_MTU: Int = 576
        const val MAX_MTU: Int = 9000

        const val IPV4_ADDRESS: String = "172.19.0.1"
        const val IPV4_PREFIX_LENGTH: Int = 30
        const val IPV6_ADDRESS: String = "fdfe:dcba:9876::1"
        const val IPV6_PREFIX_LENGTH: Int = 126

        const val IPV4_DNS_ADDRESS: String = "172.19.0.2"
        const val IPV6_DNS_ADDRESS: String = "fdfe:dcba:9876::2"

        const val IPV4_CIDR: String = "$IPV4_ADDRESS/$IPV4_PREFIX_LENGTH"
        const val IPV6_CIDR: String = "$IPV6_ADDRESS/$IPV6_PREFIX_LENGTH"

        val Default: TunConfig = TunConfig()
    }
}

/**
 * DNS sent outside the tunnel through sockets protected and bound to the
 * selected underlying network. Bootstrap IPs are dial targets only; the server
 * hostname remains the certificate identity and HTTPS authority.
 */
data class DirectDnsConfig(
    val servers: List<String> = emptyList(),
    val domains: List<DirectDnsDomain> = emptyList(),
    val transport: DnsTransport = DnsTransport.Udp,
    val bootstrap: Map<String, List<String>> = emptyMap(),
) {
    init {
        require(transport in listOf(DnsTransport.Udp, DnsTransport.Tcp, DnsTransport.Tls, DnsTransport.Https)) {
            "Unsupported Direct DNS transport: $transport"
        }
        require(
            bootstrap.values.all { addresses ->
                addresses.isNotEmpty() && addresses.all(::isDnsIpLiteral)
            },
        ) {
            "Direct DNS bootstrap requires numeric IP addresses"
        }
    }
}

@Serializable
data class DirectDnsDomain(val id: String, val name: String)

@Serializable
private data class WireDirectDnsConfig(
    val servers: List<String>,
    val domains: List<DirectDnsDomain>,
    val transport: String,
    val bootstrap: Map<String, List<String>>,
)

internal fun DirectDnsConfig.toWireJson(): String = Json.encodeToString(
    WireDirectDnsConfig(servers, domains, transport.wire, bootstrap),
)

enum class Ipv6Mode(val wire: String) {
    Enabled("enabled"),
    Disabled("disabled"),
    BypassOnly("bypass_only"),
}

internal enum class IpFamily(val maxPrefix: Int) { V4(32), V6(128) }

internal fun requireCidr(value: String, field: String, expect: IpFamily) {
    val slash = value.indexOf('/')
    require((slash > 0) && (slash == value.lastIndexOf('/'))) {
        "$field is not CIDR: $value"
    }
    val host = value.substring(0, slash)
    val bits = value.substring(slash + 1).toIntOrNull()
        ?: throw IllegalArgumentException("$field has non-numeric prefix length: $value")
    require(bits in (0..expect.maxPrefix)) { "$field prefix length out of range: $value" }
    val family = numericIpFamily(host)
        ?: throw IllegalArgumentException("$field is not a numeric address: $value")
    require(family == expect) { "$field address family mismatch: $value" }
}

internal fun numericIpFamily(host: String): IpFamily? = when (parseNumericIpOrNull(host)?.size) {
    4 -> IpFamily.V4
    16 -> IpFamily.V6
    else -> null
}

/** IPv4-mapped IPv6 addresses dial IPv4 but would acquire an IPv6 resolver route. */
fun isDnsIpLiteral(host: String): Boolean {
    val bytes = parseNumericIpOrNull(host) ?: return false
    val isMapped = bytes.size == 16 &&
        bytes[10] == 0xff.toByte() && bytes[11] == 0xff.toByte() &&
        (0 until 10).all { bytes[it].toInt() == 0 }
    return !isMapped
}

/**
 * Parses the numeric IPv4 and IPv6 forms supported by Bedlam, without a DNS lookup.
 * Like netip.ParseAddr, reject padded decimal octets and zero-width compression.
 */
fun parseNumericIpOrNull(host: String): ByteArray? {
    if (':' !in host) {
        if (host.length !in 7..15) return null
        val parts = host.split('.')
        if (parts.size != 4) return null
        val bytes = ByteArray(4)
        for ((i, part) in parts.withIndex()) {
            if (part.length !in 1..3 || part.any { it !in '0'..'9' }) return null
            if (part.length > 1 && part.startsWith('0')) return null
            val octet = part.toInt()
            if (octet > 255) return null
            bytes[i] = octet.toByte()
        }
        return bytes
    }

    if (host.length !in 2..39) return null
    val compression = host.indexOf("::")
    val left = if (compression == 0) emptyList() else host.substringBefore("::").split(':')
    val right = if (compression < 0 || host.endsWith("::")) {
        emptyList()
    } else {
        host.substringAfter("::").split(':')
    }
    val missing = 8 - left.size - right.size
    if (compression < 0 && missing != 0) return null
    if (compression >= 0 && (missing < 1 || compression != host.lastIndexOf("::"))) return null
    val bytes = ByteArray(16)
    for ((i, part) in (left + right).withIndex()) {
        if (part.length !in 1..4 || part.any { it !in '0'..'9' && it !in 'a'..'f' && it !in 'A'..'F' }) {
            return null
        }
        val value = part.toInt(16)
        val index = if (i < left.size) i else i + missing
        bytes[index * 2] = (value ushr 8).toByte()
        bytes[index * 2 + 1] = value.toByte()
    }
    return bytes
}
