package ru.shapovalov.bedlam.feature.routing.presentation

import com.arkivanov.mvikotlin.core.store.Reducer
import ru.shapovalov.bedlam.core.appfilter.domain.model.AppFilter
import ru.shapovalov.bedlam.core.routing.domain.model.ResolvedSource
import ru.shapovalov.bedlam.core.routing.domain.model.RoutingConfig
import ru.shapovalov.bedlam.core.vpn.VpnAppliedState

internal sealed interface Msg {
    data class ConfigChanged(val config: RoutingConfig) : Msg
    data class AppFilterChanged(val appFilter: AppFilter) : Msg
    data class AppliedStateChanged(val appliedState: VpnAppliedState) : Msg
    data class RefreshingChanged(val isRefreshing: Boolean) : Msg
    data class SourceRemoved(val source: ResolvedSource) : Msg
    data class RemovalDismissed(val id: String) : Msg
    data object RemoteDnsSaved : Msg
    data object DirectDnsSaved : Msg
}

internal object RoutingReducer : Reducer<RoutingStore.State, Msg> {
    override fun RoutingStore.State.reduce(msg: Msg): RoutingStore.State = when (msg) {
        is Msg.ConfigChanged -> copy(config = msg.config)
        is Msg.AppFilterChanged -> copy(appFilter = msg.appFilter)
        is Msg.AppliedStateChanged -> copy(
            appliedAppPolicy = msg.appliedState.policy,
            lockdownEnabled = msg.appliedState.lockdownEnabled,
        )
        is Msg.RefreshingChanged -> copy(isRefreshing = msg.isRefreshing)
        is Msg.SourceRemoved -> copy(removedSource = msg.source)
        is Msg.RemovalDismissed -> if (removedSource?.source?.id == msg.id) copy(removedSource = null) else this
        Msg.RemoteDnsSaved -> copy(remoteDnsSaveRevision = remoteDnsSaveRevision + 1L)
        Msg.DirectDnsSaved -> copy(directDnsSaveRevision = directDnsSaveRevision + 1L)
    }
}
