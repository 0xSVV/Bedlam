package ru.shapovalov.bedlam.core.routing.domain.model

import ru.shapovalov.hysteria.api.DnsTransport

object DnsPresets {

    private val CLOUDFLARE = Provider(
        addresses = listOf(
            "1.1.1.1",
            "1.0.0.1",
            "2606:4700:4700::1111",
            "2606:4700:4700::1001",
        ),
        tlsHost = "one.one.one.one",
        httpsUrl = "https://one.one.one.one/dns-query",
    )

    private val CLOUDFLARE_FAMILY = Provider(
        addresses = listOf(
            "1.1.1.3",
            "1.0.0.3",
            "2606:4700:4700::1113",
            "2606:4700:4700::1003",
        ),
        tlsHost = "family.cloudflare-dns.com",
        httpsUrl = "https://family.cloudflare-dns.com/dns-query",
    )

    private val CLOUDFLARE_SECURITY = Provider(
        addresses = listOf(
            "1.1.1.2",
            "1.0.0.2",
            "2606:4700:4700::1112",
            "2606:4700:4700::1002",
        ),
        tlsHost = "security.cloudflare-dns.com",
        httpsUrl = "https://security.cloudflare-dns.com/dns-query",
    )

    private val GOOGLE = Provider(
        addresses = listOf(
            "8.8.8.8",
            "8.8.4.4",
            "2001:4860:4860::8888",
            "2001:4860:4860::8844",
        ),
        tlsHost = "dns.google",
        httpsUrl = "https://dns.google/dns-query",
    )

    // Cisco OpenDNS / SSE anycast endpoints (same Anycast IPs and SAN cert).
    private val OPENDNS = Provider(
        addresses = listOf("208.67.222.222", "208.67.220.220", "2620:119:35::35", "2620:119:53::53"),
        tlsHost = "dns.sse.cisco.com",
        httpsUrl = "https://doh.sse.cisco.com/dns-query",
    )

    // AdGuard's default service filters ads, trackers and phishing domains.
    private val ADGUARD = Provider(
        addresses = listOf("94.140.14.14", "94.140.15.15", "2a10:50c0::ad1:ff", "2a10:50c0::ad2:ff"),
        tlsHost = "dns.adguard-dns.com",
        httpsUrl = "https://dns.adguard-dns.com/dns-query",
    )

    // Quad9 recommended resolver with malware blocking and DNSSEC validation.
    private val QUAD9 = Provider(
        addresses = listOf("9.9.9.9", "149.112.112.112", "2620:fe::9", "2620:fe::fe"),
        tlsHost = "dns.quad9.net",
        httpsUrl = "https://dns.quad9.net/dns-query",
    )

    fun openDns(transport: DnsTransport): List<String> {
        require(transport in supportedTransports(DnsMode.OpenDns))
        return OPENDNS.endpoints(transport)
    }

    fun adGuard(transport: DnsTransport): List<String> {
        require(transport in supportedTransports(DnsMode.AdGuard))
        return ADGUARD.endpoints(transport)
    }

    fun quad9(transport: DnsTransport): List<String> {
        require(transport in supportedTransports(DnsMode.Quad9))
        return QUAD9.endpoints(transport)
    }

    fun openDnsAddresses(): List<String> = OPENDNS.addresses

    fun openDnsHttpsAddresses(): List<String> = listOf("146.112.41.2", "2620:119:fc::2")

    fun adGuardAddresses(): List<String> = ADGUARD.addresses

    fun quad9Addresses(): List<String> = QUAD9.addresses

    fun cloudflare(transport: DnsTransport): List<String> {
        require(transport in supportedTransports(DnsMode.Cloudflare))
        return CLOUDFLARE.endpoints(transport)
    }

    fun cloudflareFamily(transport: DnsTransport): List<String> {
        require(transport in supportedTransports(DnsMode.CloudflareFamily))
        return CLOUDFLARE_FAMILY.endpoints(transport)
    }

    fun cloudflareSecurity(transport: DnsTransport): List<String> {
        require(transport in supportedTransports(DnsMode.CloudflareSecurity))
        return CLOUDFLARE_SECURITY.endpoints(transport)
    }

    fun google(transport: DnsTransport): List<String> {
        require(transport in supportedTransports(DnsMode.Google))
        return GOOGLE.endpoints(transport)
    }

    fun cloudflareAddresses(): List<String> = CLOUDFLARE.addresses

    fun cloudflareFamilyAddresses(): List<String> = CLOUDFLARE_FAMILY.addresses

    fun cloudflareSecurityAddresses(): List<String> = CLOUDFLARE_SECURITY.addresses

    fun googleAddresses(): List<String> = GOOGLE.addresses

    fun supportedTransports(mode: DnsMode): List<DnsTransport> = when (mode) {
        DnsMode.System -> listOf(DnsTransport.Udp, DnsTransport.Tcp)
        // Built-in presets expose UDP, TCP, DoT, and DoH; DoQ and DoH3 stay Custom-mode choices.
        DnsMode.AdGuard,
        DnsMode.Cloudflare,
        DnsMode.CloudflareFamily,
        DnsMode.CloudflareSecurity,
        DnsMode.Google,
        DnsMode.OpenDns,
        DnsMode.Quad9 -> listOf(
            DnsTransport.Udp,
            DnsTransport.Tcp,
            DnsTransport.Tls,
            DnsTransport.Https,
        )
        DnsMode.Custom -> DnsTransport.entries
    }

    fun effectiveTransport(mode: DnsMode, transport: DnsTransport): DnsTransport = when {
        transport in supportedTransports(mode) -> transport
        mode == DnsMode.System -> DnsTransport.Tcp
        transport == DnsTransport.Http3 -> DnsTransport.Https
        mode == DnsMode.OpenDns -> DnsTransport.Https
        else -> DnsTransport.Tls
    }

    private class Provider(
        val addresses: List<String>,
        private val tlsHost: String,
        private val httpsUrl: String,
    ) {

        fun endpoints(transport: DnsTransport): List<String> = when (transport) {
            DnsTransport.Udp, DnsTransport.Tcp -> addresses.map { "${endpointHost(it)}:53" }
            DnsTransport.Doq -> addresses.map { "${endpointHost(it)}:853" }
            DnsTransport.Tls -> listOf("$tlsHost:853")
            DnsTransport.Https -> listOf(httpsUrl)
            DnsTransport.Http3 -> addresses.map { "https://${endpointHost(it)}/dns-query" }
        }

        private fun endpointHost(address: String): String =
            if (':' in address) "[$address]" else address
    }
}
