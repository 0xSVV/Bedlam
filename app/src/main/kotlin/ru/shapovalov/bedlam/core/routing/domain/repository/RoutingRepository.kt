package ru.shapovalov.bedlam.core.routing.domain.repository

import kotlinx.coroutines.flow.Flow
import ru.shapovalov.bedlam.core.routing.domain.model.Cidr
import ru.shapovalov.bedlam.core.routing.domain.model.DirectRouteSource
import ru.shapovalov.bedlam.core.routing.domain.model.DnsMode
import ru.shapovalov.bedlam.core.routing.domain.model.Ipv6Mode
import ru.shapovalov.bedlam.core.routing.domain.model.ResolvedSource
import ru.shapovalov.bedlam.core.routing.domain.model.RoutingConfig
import ru.shapovalov.hysteria.api.DnsTransport

interface RoutingRepository {
    fun observe(): Flow<RoutingConfig>
    suspend fun get(): RoutingConfig

    suspend fun setBypassLan(enabled: Boolean)
    suspend fun setIpv6Mode(mode: Ipv6Mode)
    suspend fun setDnsMode(mode: DnsMode)
    suspend fun setDnsTransport(transport: DnsTransport)
    suspend fun setCustomDns(servers: List<String>)
    suspend fun setRemoteDns(
        mode: DnsMode,
        transport: DnsTransport,
        servers: List<String>,
    )
    suspend fun setDirectDns(
        mode: DnsMode,
        transport: DnsTransport,
        servers: List<String>,
        bootstrap: Map<String, List<String>>,
    )
    suspend fun setDirectDnsMode(mode: DnsMode)
    suspend fun setDirectDnsTransport(transport: DnsTransport)
    suspend fun setDirectCustomDns(servers: List<String>)
    suspend fun setDnsCacheEnabled(enabled: Boolean)
    suspend fun setMtu(mtu: Int)

    suspend fun upsertSource(source: DirectRouteSource)
    suspend fun removeSource(id: String)
    suspend fun restoreSource(source: ResolvedSource)
    suspend fun setSourceEnabled(id: String, enabled: Boolean)

    /** Atomically add all non-duplicate sources and return only newly inserted entries. */
    suspend fun insertMissingSources(sources: List<DirectRouteSource>): List<DirectRouteSource>

    suspend fun recordResolution(source: DirectRouteSource, cidrs: List<Cidr>, error: String?)
    suspend fun recordResolutionError(source: DirectRouteSource, error: String?)
}
