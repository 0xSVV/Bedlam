package ru.shapovalov.bedlam.feature.session.presentation

import com.arkivanov.mvikotlin.extensions.coroutines.CoroutineBootstrapper
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import ru.shapovalov.bedlam.core.appfilter.domain.model.AppFilterMode
import ru.shapovalov.bedlam.core.appfilter.domain.usecase.ObserveAppFilterUseCase
import ru.shapovalov.bedlam.core.profile.domain.usecase.ObserveActiveProfileUseCase
import ru.shapovalov.bedlam.core.vpn.VpnAppliedState
import ru.shapovalov.bedlam.core.vpn.VpnSessionCoordinator
import ru.shapovalov.hysteria.ConnectionState
import ru.shapovalov.hysteria.api.HysteriaClient

internal sealed interface Action {
    data object Load : Action
    data object RouteChanged : Action
    data object RouteInFlux : Action
    data class ConnectionStateChanged(val state: ConnectionState) : Action
    data class ActiveProfileChanged(val name: String?) : Action
    data class AppFilterChanged(val mode: AppFilterMode, val selectedCount: Int) : Action
    data class AppliedStateChanged(val applied: VpnAppliedState) : Action
}

internal class SessionBootstrapper(
    private val client: HysteriaClient,
    private val observeActiveProfile: ObserveActiveProfileUseCase? = null,
    private val observeAppFilter: ObserveAppFilterUseCase? = null,
    private val vpnSessionCoordinator: VpnSessionCoordinator? = null,
) : CoroutineBootstrapper<Action>() {

    override fun invoke() {
        val initialState = client.state.value
        dispatch(Action.ConnectionStateChanged(initialState))
        if (initialState.isInFlux()) {
            dispatch(Action.RouteInFlux)
        } else {
            dispatch(Action.Load)
        }

        scope.launch {
            client.state.collect { state ->
                dispatch(Action.ConnectionStateChanged(state))
            }
        }

        val appliedFlow = vpnSessionCoordinator?.appliedState ?: flowOf(VpnAppliedState())
        scope.launch {
            combine(client.state, appliedFlow) { state, applied ->
                RouteTrigger(
                    inFlux = state.isInFlux(),
                    connectionSequence = (state as? ConnectionState.Connected)?.info?.connectionSequence,
                    policyRevision = applied.policyRevision,
                    networkRevision = applied.networkRevision,
                )
            }
                .distinctUntilChanged()
                .drop(1)
                .collect { trigger ->
                    if (trigger.inFlux) {
                        dispatch(Action.RouteInFlux)
                    } else {
                        dispatch(Action.RouteChanged)
                    }
                }
        }

        if (observeActiveProfile != null) {
            scope.launch {
                observeActiveProfile()
                    .map { it?.name }
                    .distinctUntilChanged()
                    .collect { dispatch(Action.ActiveProfileChanged(it)) }
            }
        }

        if (observeAppFilter != null) {
            scope.launch {
                observeAppFilter()
                    .map { it.mode to it.packages.size }
                    .distinctUntilChanged()
                    .collect { (mode, count) ->
                        dispatch(Action.AppFilterChanged(mode, count))
                    }
            }
        }

        if (vpnSessionCoordinator != null) {
            scope.launch {
                vpnSessionCoordinator.appliedState.collect { applied ->
                    dispatch(Action.AppliedStateChanged(applied))
                }
            }
        }
    }

    private data class RouteTrigger(
        val inFlux: Boolean,
        val connectionSequence: Long?,
        val policyRevision: Long,
        val networkRevision: Long,
    )

    private fun ConnectionState.isInFlux(): Boolean =
        this is ConnectionState.Connecting || this is ConnectionState.Reconnecting
}
