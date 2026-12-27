package ru.shapovalov.bedlam.feature.session.presentation

import com.arkivanov.mvikotlin.extensions.coroutines.CoroutineBootstrapper
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import ru.shapovalov.bedlam.core.appfilter.domain.model.AppFilterMode
import ru.shapovalov.bedlam.core.appfilter.domain.usecase.ObserveAppFilterUseCase
import ru.shapovalov.bedlam.core.profile.domain.usecase.ObserveActiveProfileUseCase
import ru.shapovalov.bedlam.core.vpn.VpnAppliedState
import ru.shapovalov.bedlam.core.vpn.VpnRuntimeState
import ru.shapovalov.bedlam.core.vpn.VpnSessionCoordinator
import ru.shapovalov.bedlam.core.vpn.effectiveWith
import ru.shapovalov.hysteria.ConnectionState
import ru.shapovalov.hysteria.api.HysteriaClient
import ru.shapovalov.hysteria.isActiveTunnel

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
    private val runtimeState: Flow<VpnRuntimeState> = flowOf(VpnRuntimeState()),
) : CoroutineBootstrapper<Action>() {

    override fun invoke() {
        // Wait for the service snapshot before the first lookup. The native client is
        // still Disconnected while the service waits for an underlying network.
        val appliedFlow = vpnSessionCoordinator?.appliedState ?: flowOf(VpnAppliedState())
        val profileFlow = observeActiveProfile?.invoke() ?: flowOf(null)
        scope.launch {
            var previous: RouteTrigger? = null
            combine(client.state, runtimeState, appliedFlow, profileFlow) { raw, runtime, applied, selected ->
                // Native shutdown emits Disconnected before the replacement can start.
                // Keep the lookup paused across this gap, including when opening Session.
                val effective = raw.effectiveWith(runtime)
                val state = if (applied.pendingSwitchId != null) ConnectionState.Connecting else effective
                val profileName = if (effective.isActiveTunnel && runtime.profileId != null && runtime.profileId != selected?.id) {
                    runtime.profileName
                } else {
                    selected?.name
                }
                SessionSnapshot(state, profileName, applied)
            }.distinctUntilChanged().collect { (state, profileName, applied) ->
                dispatch(Action.ConnectionStateChanged(state))
                dispatch(Action.ActiveProfileChanged(profileName))
                val trigger = RouteTrigger(
                    inFlux = state.isInFlux(),
                    connectionSequence = (state as? ConnectionState.Connected)?.info?.connectionSequence,
                    policyRevision = applied.policyRevision,
                    networkRevision = applied.networkRevision,
                )
                if (trigger != previous) {
                    when {
                        trigger.inFlux -> dispatch(Action.RouteInFlux)
                        previous == null -> dispatch(Action.Load)
                        else -> dispatch(Action.RouteChanged)
                    }
                    previous = trigger
                }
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

    private data class SessionSnapshot(
        val state: ConnectionState,
        val profileName: String?,
        val applied: VpnAppliedState,
    )

    private data class RouteTrigger(
        val inFlux: Boolean,
        val connectionSequence: Long?,
        val policyRevision: Long,
        val networkRevision: Long,
    )

    private fun ConnectionState.isInFlux(): Boolean =
        this is ConnectionState.Connecting || this is ConnectionState.Reconnecting
}
