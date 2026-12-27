package ru.shapovalov.bedlam.feature.dashboard.presentation

import android.util.Log
import com.arkivanov.mvikotlin.extensions.coroutines.CoroutineBootstrapper
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch
import ru.shapovalov.bedlam.core.profile.domain.model.Profile
import ru.shapovalov.bedlam.core.profile.domain.usecase.GetProfilesUseCase
import ru.shapovalov.bedlam.core.profile.domain.usecase.ObserveActiveProfileIdUseCase
import ru.shapovalov.bedlam.core.vpn.ReconcileConnectionStateUseCase
import ru.shapovalov.bedlam.core.vpn.VpnRuntimeStateRepository
import ru.shapovalov.bedlam.core.vpn.effectiveWith
import ru.shapovalov.hysteria.ConnectionState
import ru.shapovalov.hysteria.api.HysteriaClient
import ru.shapovalov.hysteria.isActiveTunnel

internal sealed interface Action {
    data class ProfilesLoaded(val profiles: List<Profile>, val activeId: String?) : Action
    data class ConnectionStateChanged(
        val state: ConnectionState,
        val connectedSinceMillis: Long?,
        val tunnelProfileId: String? = null,
    ) : Action
}

internal class DashboardBootstrapper(
    private val getProfiles: GetProfilesUseCase,
    private val observeActiveId: ObserveActiveProfileIdUseCase,
    private val client: HysteriaClient,
    private val runtimeStateRepository: VpnRuntimeStateRepository,
    private val reconcileConnectionState: ReconcileConnectionStateUseCase,
) : CoroutineBootstrapper<Action>() {

    override fun invoke() {
        scope.launch {
            combine(getProfiles(), observeActiveId()) { profiles, activeId ->
                Action.ProfilesLoaded(profiles, activeId)
            }.catch { error ->
                Log.w(TAG, "Profile stream failed", error)
                emit(Action.ProfilesLoaded(emptyList(), null))
            }.collect(::dispatch)
        }
        scope.launch {
            runCatching { reconcileConnectionState() }.onFailure {
                if (it is kotlinx.coroutines.CancellationException) throw it
                Log.w(TAG, "Connection reconciliation failed", it)
            }
            combine(client.state, runtimeStateRepository.state) { state, runtimeState ->
                val effective = state.effectiveWith(runtimeState)
                Action.ConnectionStateChanged(
                    state = effective,
                    connectedSinceMillis = (effective as? ConnectionState.Connected)?.connectedSinceElapsedRealtime,
                    tunnelProfileId = runtimeState.profileId.takeIf { effective.isActiveTunnel },
                )
            }.collect(::dispatch)
        }
    }

    private companion object {
        const val TAG = "DashboardBootstrapper"
    }
}
