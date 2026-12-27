package ru.shapovalov.bedlam.testing

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import ru.shapovalov.bedlam.core.routing.domain.model.Cidr
import ru.shapovalov.bedlam.core.routing.domain.model.DirectRouteSource
import ru.shapovalov.bedlam.core.routing.domain.model.DnsMode
import ru.shapovalov.bedlam.core.routing.domain.model.Ipv6Mode
import ru.shapovalov.bedlam.core.routing.domain.model.ResolvedSource
import ru.shapovalov.bedlam.core.routing.domain.model.RoutingConfig
import ru.shapovalov.bedlam.core.routing.domain.repository.RoutingRepository
import ru.shapovalov.hysteria.api.DnsTransport

class FakeRoutingRepository(
    initial: RoutingConfig = RoutingConfig(),
) : RoutingRepository {

    val config = MutableStateFlow(initial)
    var resolvedAtMillis = 1_000L

    override fun observe(): Flow<RoutingConfig> = config

    override suspend fun get(): RoutingConfig = config.value

    override suspend fun setBypassLan(enabled: Boolean) =
        config.update { it.copy(bypassLan = enabled) }

    override suspend fun setIpv6Mode(mode: Ipv6Mode) =
        config.update { it.copy(ipv6Mode = mode) }

    override suspend fun setDnsMode(mode: DnsMode) =
        config.update { it.copy(dnsMode = mode) }

    override suspend fun setDnsTransport(transport: DnsTransport) =
        config.update { it.copy(dnsTransport = transport) }

    override suspend fun setCustomDns(servers: List<String>) =
        config.update { it.copy(customDns = servers) }

    override suspend fun setRemoteDns(
        mode: DnsMode,
        transport: DnsTransport,
        servers: List<String>,
    ) = config.update {
        it.copy(
            dnsMode = mode,
            dnsTransport = transport,
            customDns = servers,
        )
    }

    override suspend fun setDirectDns(
        mode: DnsMode,
        transport: DnsTransport,
        servers: List<String>,
        bootstrap: Map<String, List<String>>,
    ) = config.update {
        it.copy(
            directDnsMode = mode,
            directDnsTransport = transport,
            directCustomDns = servers,
            directDnsBootstrap = bootstrap,
        )
    }

    override suspend fun setDirectDnsMode(mode: DnsMode) =
        config.update { it.copy(directDnsMode = mode) }

    override suspend fun setDirectDnsTransport(transport: DnsTransport) =
        config.update { it.copy(directDnsTransport = transport) }

    override suspend fun setDirectCustomDns(servers: List<String>) =
        config.update { it.copy(directCustomDns = servers) }

    override suspend fun setDnsCacheEnabled(enabled: Boolean) =
        config.update { it.copy(dnsCacheEnabled = enabled) }

    override suspend fun setMtu(mtu: Int) =
        config.update { it.copy(mtu = mtu) }

    override suspend fun upsertSource(source: DirectRouteSource) = updateSources { sources ->
        sources.filterNot { it.source.id == source.id } +
                ResolvedSource(source, emptyList(), null, null)
    }

    override suspend fun removeSource(id: String) = updateSources { sources ->
        sources.filterNot { it.source.id == id }
    }

    override suspend fun restoreSource(source: ResolvedSource) = updateSources { sources ->
        sources.filterNot { it.source.id == source.source.id } + source
    }

    override suspend fun setSourceEnabled(id: String, enabled: Boolean) = updateSource(id) {
        it.copy(source = it.source.withEnabled(enabled))
    }

    override suspend fun insertMissingSources(sources: List<DirectRouteSource>): List<DirectRouteSource> {
        var inserted = emptyList<DirectRouteSource>()
        updateSources { current ->
            val keys = current.mapTo(mutableSetOf()) { it.source.dedupeKey() }
            inserted = sources.filter { keys.add(it.dedupeKey()) }
            current + inserted.map { ResolvedSource(it, emptyList(), null, null) }
        }
        return inserted
    }

    override suspend fun recordResolution(source: DirectRouteSource, cidrs: List<Cidr>, error: String?) =
        updateSource(source.id) {
            if (it.source != source) return@updateSource it
            it.copy(cidrs = cidrs, lastResolvedMillis = resolvedAtMillis, lastError = error)
        }

    override suspend fun recordResolutionError(source: DirectRouteSource, error: String?) =
        updateSource(source.id) {
            if (it.source != source) return@updateSource it
            it.copy(lastError = error)
        }

    private fun updateSources(transform: (List<ResolvedSource>) -> List<ResolvedSource>) =
        config.update { current ->
            current.copy(
                sources = transform(current.sources)
                    .sortedWith(compareBy({ it.source.orderIndex }, { it.source.id })),
            )
        }

    private fun updateSource(id: String, transform: (ResolvedSource) -> ResolvedSource) =
        updateSources { sources ->
            sources.map { if (it.source.id == id) transform(it) else it }
        }

    private fun DirectRouteSource.withEnabled(enabled: Boolean): DirectRouteSource = when (this) {
        is DirectRouteSource.Cidr -> copy(enabled = enabled)
        is DirectRouteSource.Asn -> copy(enabled = enabled)
        is DirectRouteSource.Domain -> copy(enabled = enabled)
    }
}
