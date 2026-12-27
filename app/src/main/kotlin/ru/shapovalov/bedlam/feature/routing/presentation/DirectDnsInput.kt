package ru.shapovalov.bedlam.feature.routing.presentation

import ru.shapovalov.bedlam.core.routing.domain.model.DnsMode
import ru.shapovalov.bedlam.core.routing.domain.model.DnsServer
import ru.shapovalov.bedlam.core.routing.domain.model.DnsServerEndpointParse
import ru.shapovalov.bedlam.core.routing.domain.model.ParsedDnsServer
import ru.shapovalov.bedlam.core.routing.domain.model.RoutingConfig
import ru.shapovalov.bedlam.core.routing.engine.DirectDnsPlanner
import ru.shapovalov.hysteria.api.DirectDnsConfig
import ru.shapovalov.hysteria.api.DnsTransport
import ru.shapovalov.hysteria.api.isDnsIpLiteral

internal sealed interface DirectDnsValidation {
    data class Valid(val config: DirectDnsConfig) : DirectDnsValidation
    data object InvalidConfig : DirectDnsValidation
    data object EmptyServers : DirectDnsValidation
    data class InvalidServer(val raw: String) : DirectDnsValidation
    data object InvalidBootstrapFormat : DirectDnsValidation
    data class DuplicateBootstrapHost(val host: String) : DirectDnsValidation
    data class MissingBootstrap(val host: String) : DirectDnsValidation
    data class InvalidBootstrapIp(val host: String, val rawIp: String) : DirectDnsValidation
}

/** Parses an unsaved editor draft, using the same validation as VPN startup. */
internal object DirectDnsInput {

    fun parse(mode: DnsMode, transport: DnsTransport, servers: String, bootstrap: String): DirectDnsConfig {
        val addresses = buildMap {
            if (mode == DnsMode.Custom && transport in listOf(DnsTransport.Tls, DnsTransport.Https)) {
                bootstrap.lineSequence().map(String::trim).filter(String::isNotEmpty).forEach { line ->
                    val parts = line.split('=', limit = 2)
                    require(parts.size == 2) { "Bootstrap entries need hostname=IP addresses" }
                    val host = parts[0].trim().lowercase()
                    require(host.isNotEmpty() && host !in this) { "Duplicate or empty bootstrap hostname" }
                    put(host, parts[1].split(',', ' ', '\t').filter(String::isNotBlank))
                }
            }
        }
        return DirectDnsPlanner.plan(
            RoutingConfig(
                directDnsMode = mode,
                directDnsTransport = transport,
                directCustomDns = servers.split(',', '\n').map(String::trim).filter(String::isNotEmpty),
                directDnsBootstrap = addresses,
            ),
            systemServers = emptyList(),
        )
    }

    fun requiredBootstrapHosts(
        mode: DnsMode,
        transport: DnsTransport,
        servers: String,
    ): List<String> {
        if (mode != DnsMode.Custom) return emptyList()
        if (transport != DnsTransport.Tls && transport != DnsTransport.Https) return emptyList()
        return servers.split(',', '\n')
            .map(String::trim)
            .filter(String::isNotEmpty)
            .mapNotNull { raw ->
                val parsed = DnsServer.parseEndpoint(raw, transport) as? DnsServerEndpointParse.Valid
                    ?: return@mapNotNull null
                val endpoint = parsed.endpoint
                if (endpoint.isIpLiteral || endpoint.host.isEmpty()) return@mapNotNull null
                endpoint.host.lowercase()
            }
            .distinct()
    }

    fun validate(
        mode: DnsMode,
        transport: DnsTransport,
        servers: String,
        bootstrap: String,
    ): DirectDnsValidation {
        fun validatedConfig(addresses: String): DirectDnsValidation = try {
            DirectDnsValidation.Valid(parse(mode, transport, servers, addresses))
        } catch (_: IllegalArgumentException) {
            // A draft is evaluated on each keystroke. Keep planner failures in the editor.
            DirectDnsValidation.InvalidConfig
        }
        if (mode != DnsMode.Custom) {
            return validatedConfig(bootstrap)
        }
        val rawServers = servers.split(',', '\n').map(String::trim).filter(String::isNotEmpty)
        if (rawServers.isEmpty()) return DirectDnsValidation.EmptyServers

        val parsed = mutableListOf<ParsedDnsServer>()
        for (raw in rawServers) {
            val result = DnsServer.parseEndpoint(raw, transport) as? DnsServerEndpointParse.Valid
                ?: return DirectDnsValidation.InvalidServer(raw)
            if (result.endpoint.host.isEmpty()) {
                return DirectDnsValidation.InvalidServer(raw)
            }
            parsed += result.endpoint
        }

        val requiredHosts = if (transport == DnsTransport.Tls || transport == DnsTransport.Https) {
            parsed.mapNotNull { endpoint ->
                if (endpoint.isIpLiteral) null else endpoint.host.lowercase()
            }.distinct()
        } else {
            emptyList()
        }

        if (requiredHosts.isEmpty()) {
            return validatedConfig("")
        }

        val parsedBootstrap = linkedMapOf<String, List<String>>()
        for (line in bootstrap.lineSequence().map(String::trim).filter(String::isNotEmpty)) {
            val parts = line.split('=', limit = 2)
            if (parts.size != 2) return DirectDnsValidation.InvalidBootstrapFormat
            val host = parts[0].trim().lowercase()
            if (host.isEmpty()) return DirectDnsValidation.InvalidBootstrapFormat
            if (host in parsedBootstrap) return DirectDnsValidation.DuplicateBootstrapHost(host)
            parsedBootstrap[host] = parts[1].split(',', ' ', '\t').filter(String::isNotBlank)
        }

        for (host in requiredHosts) {
            val ips = parsedBootstrap[host].orEmpty()
            if (ips.isEmpty()) return DirectDnsValidation.MissingBootstrap(host)
            for (rawIp in ips) {
                val ip = rawIp.trim().removeSurrounding("[", "]")
                if (!isDnsIpLiteral(ip)) return DirectDnsValidation.InvalidBootstrapIp(host, rawIp)
            }
        }

        return validatedConfig(bootstrap)
    }
}
