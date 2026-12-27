package ru.shapovalov.bedlam.feature.routing.presentation

import ru.shapovalov.bedlam.core.routing.domain.model.DnsMode
import ru.shapovalov.bedlam.core.routing.domain.model.DnsServer
import ru.shapovalov.bedlam.core.routing.domain.model.DnsServerEndpointParse
import ru.shapovalov.hysteria.api.DnsTransport

internal sealed interface RemoteDnsValidation {
    data class Valid(val servers: List<String>) : RemoteDnsValidation
    data object LanServer : RemoteDnsValidation
    data object EmptyServers : RemoteDnsValidation
    data class InvalidServer(val raw: String) : RemoteDnsValidation
}

/** Validates an unsaved Tunnel DNS custom editor draft. */
internal object RemoteDnsInput {

    fun validate(
        mode: DnsMode,
        transport: DnsTransport,
        servers: String,
    ): RemoteDnsValidation {
        if (mode != DnsMode.Custom) {
            return RemoteDnsValidation.Valid(emptyList())
        }
        val rawServers = servers.split(',', '\n').map(String::trim).filter(String::isNotEmpty)
        if (rawServers.isEmpty()) return RemoteDnsValidation.EmptyServers

        val normalized = mutableListOf<String>()
        for (raw in rawServers) {
            val parsed = DnsServer.parseEndpoint(raw, transport) as? DnsServerEndpointParse.Valid
                ?: return RemoteDnsValidation.InvalidServer(raw)
            if (parsed.endpoint.host.isEmpty()) {
                return RemoteDnsValidation.InvalidServer(raw)
            }
            if (parsed.endpoint.isLanResolver) return RemoteDnsValidation.LanServer
            normalized += parsed.endpoint.normalized
        }
        return RemoteDnsValidation.Valid(normalized)
    }
}
