package ru.shapovalov.bedlam.core.routing.engine

import ru.shapovalov.bedlam.core.routing.domain.model.DirectRouteSource
import ru.shapovalov.bedlam.core.routing.domain.model.DnsMode
import ru.shapovalov.bedlam.core.routing.domain.model.DnsPresets
import ru.shapovalov.bedlam.core.routing.domain.model.DnsServer
import ru.shapovalov.bedlam.core.routing.domain.model.DnsServerEndpointParse
import ru.shapovalov.bedlam.core.routing.domain.model.RoutingConfig
import ru.shapovalov.hysteria.api.DirectDnsConfig
import ru.shapovalov.hysteria.api.DirectDnsDomain
import ru.shapovalov.hysteria.api.DnsTransport

internal object DirectDnsPlanner {
    fun plan(config: RoutingConfig, systemServers: List<String>): DirectDnsConfig {
        val mode = config.directDnsMode
        val transport = config.directDnsTransport
        require(transport in listOf(DnsTransport.Udp, DnsTransport.Tcp, DnsTransport.Tls, DnsTransport.Https)) {
            "Unsupported Direct DNS transport"
        }
        require((mode != DnsMode.System) || (transport in listOf(DnsTransport.Udp, DnsTransport.Tcp))) {
            "System Direct DNS supports UDP or TCP"
        }
        require(transport in DnsPresets.supportedTransports(mode)) { "Unsupported transport for Direct DNS provider" }
        val rawServers = when (mode) {
            DnsMode.System -> systemServers
            DnsMode.AdGuard -> DnsPresets.adGuard(transport)
            DnsMode.Cloudflare -> DnsPresets.cloudflare(transport)
            DnsMode.CloudflareFamily -> DnsPresets.cloudflareFamily(transport)
            DnsMode.CloudflareSecurity -> DnsPresets.cloudflareSecurity(transport)
            DnsMode.Google -> DnsPresets.google(transport)
            DnsMode.OpenDns -> DnsPresets.openDns(transport)
            DnsMode.Quad9 -> DnsPresets.quad9(transport)
            DnsMode.Custom -> config.directCustomDns
        }
        require((mode == DnsMode.System) || rawServers.isNotEmpty()) { "Direct DNS needs at least one server" }
        val parsedServers = rawServers.map { raw ->
            val parsed = DnsServer.parseEndpoint(raw, transport) as? DnsServerEndpointParse.Valid
            requireNotNull(parsed) { "Invalid Direct DNS server: $raw" }.endpoint
        }
        val servers = parsedServers.map { it.normalized }
        val configuredBootstrap = config.directDnsBootstrap.mapKeys { (key) -> key.lowercase() }
        val bootstrap = buildMap {
            for (endpoint in parsedServers) {
                if (endpoint.isIpLiteral) continue
                val host = endpoint.host.lowercase()
                require(host.isNotEmpty()) { "Invalid Direct DNS server host: ${endpoint.normalized}" }
                val addresses = when (mode) {
                    DnsMode.AdGuard -> DnsPresets.adGuardAddresses()
                    DnsMode.Cloudflare -> DnsPresets.cloudflareAddresses()
                    DnsMode.CloudflareFamily -> DnsPresets.cloudflareFamilyAddresses()
                    DnsMode.CloudflareSecurity -> DnsPresets.cloudflareSecurityAddresses()
                    DnsMode.Google -> DnsPresets.googleAddresses()
                    DnsMode.OpenDns -> if (transport == DnsTransport.Https) {
                        DnsPresets.openDnsHttpsAddresses()
                    } else {
                        DnsPresets.openDnsAddresses()
                    }
                    DnsMode.Quad9 -> DnsPresets.quad9Addresses()
                    else -> configuredBootstrap[host].orEmpty()
                }
                require(addresses.isNotEmpty()) { "Direct DNS server $host needs bootstrap IP addresses" }
                val normalizedAddresses = addresses.map { rawIp ->
                    val ip = rawIp.trim().removePrefix("[").removeSuffix("]")
                    require(isValidIpLiteral(ip)) { "Invalid bootstrap IP address for $host: $rawIp" }
                    ip
                }
                put(host, normalizedAddresses)
            }
        }
        return DirectDnsConfig(
            transport = transport,
            servers = servers,
            bootstrap = bootstrap,
            domains = config.sources.mapNotNull { (source) ->
                val domain = source as? DirectRouteSource.Domain
                if ((domain != null) && domain.enabled) {
                    DirectRouteSource.Domain.normalizeOrNull(domain.hostname)?.let { normalized ->
                        DirectDnsDomain(domain.id, normalized)
                    }
                } else {
                    null
                }
            }.distinctBy { it.name },
        )
    }

    private fun isValidIpLiteral(ip: String): Boolean {
        if (ip.isEmpty()) return false
        val suffix = if (':' in ip) "/128" else "/32"
        return ru.shapovalov.bedlam.core.routing.domain.model.Cidr.parseOrNull("$ip$suffix") != null
    }
}
