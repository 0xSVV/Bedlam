package ru.shapovalov.bedlam.feature.routing.presentation

import com.arkivanov.mvikotlin.core.store.Store
import ru.shapovalov.bedlam.core.appfilter.domain.model.AppFilter
import ru.shapovalov.bedlam.core.routing.domain.model.DirectRouteSource
import ru.shapovalov.bedlam.core.routing.domain.model.DnsMode
import ru.shapovalov.bedlam.core.routing.domain.model.Ipv6Mode
import ru.shapovalov.bedlam.core.routing.domain.model.ResolvedSource
import ru.shapovalov.bedlam.core.routing.domain.model.RoutingConfig
import ru.shapovalov.bedlam.core.vpn.AppliedAppPolicy
import ru.shapovalov.hysteria.api.DnsTransport

interface RoutingStore : Store<RoutingStore.Intent, RoutingStore.State, Nothing> {

    sealed interface Intent {
        data class SetBypassLan(val enabled: Boolean) : Intent
        data class SetIpv6Mode(val mode: Ipv6Mode) : Intent
        data class SetDnsMode(val mode: DnsMode) : Intent
        data class SetDnsTransport(val transport: DnsTransport) : Intent
        data class SetCustomDns(val servers: List<String>) : Intent
        data class SetRemoteDns(
            val mode: DnsMode,
            val transport: DnsTransport,
            val servers: List<String>,
        ) : Intent
        data class SetDirectDns(
            val mode: DnsMode,
            val transport: DnsTransport,
            val servers: List<String>,
            val bootstrap: Map<String, List<String>>,
        ) : Intent
        data class SetDirectDnsMode(val mode: DnsMode) : Intent
        data class SetDirectDnsTransport(val transport: DnsTransport) : Intent
        data class SetDirectCustomDns(val servers: List<String>) : Intent
        data class SetDnsCacheEnabled(val enabled: Boolean) : Intent
        data class SetMtu(val mtu: Int) : Intent
        data class AddSource(val source: DirectRouteSource) : Intent
        data class RemoveSource(val id: String) : Intent
        data class UndoRemoveSource(val id: String) : Intent
        data class DismissRemoval(val id: String) : Intent
        data class SetSourceEnabled(val id: String, val enabled: Boolean) : Intent
        data class AddPreset(val presetId: String) : Intent
        data object RefreshAll : Intent
    }

    data class State(
        val config: RoutingConfig = RoutingConfig(),
        val appFilter: AppFilter = AppFilter(),
        val appliedAppPolicy: AppliedAppPolicy? = null,
        val lockdownEnabled: Boolean = false,
        val isRefreshing: Boolean = false,
        val removedSource: ResolvedSource? = null,
        val remoteDnsSaveRevision: Long = 0L,
        val directDnsSaveRevision: Long = 0L,
    )
}
