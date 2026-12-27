package ru.shapovalov.bedlam.core.vpn

import android.util.Log
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import me.tatarka.inject.annotations.Inject
import ru.shapovalov.bedlam.core.profile.domain.model.Profile
import ru.shapovalov.bedlam.core.profile.domain.repository.ProfileRepository
import ru.shapovalov.hysteria.ConnectionState
import ru.shapovalov.hysteria.api.HysteriaClient
import ru.shapovalov.hysteria.isActiveTunnel
import java.util.UUID

sealed interface ProfileSwitchResult {
    /** Tunnel started with the target profile (or no tunnel was active). */
    data object Switched : ProfileSwitchResult

    /** A newer stop request or disconnect superseded this switch attempt. */
    data object Superseded : ProfileSwitchResult

    /**
     * Switch did not complete. [previousTunnelStillActive] is true only when the previous
     * tunnel was never stopped (e.g., missing VPN consent or stop timeout while still active).
     */
    data class Failed(
        val reason: Reason,
        val previousTunnelStillActive: Boolean,
    ) : ProfileSwitchResult {
        enum class Reason {
            ConsentRequired,
            StopTimeout,
            MissingTarget,
            StartFailed,
            StartTimeout,
        }
    }
}

class ReconnectProfileUseCase internal constructor(
    private val clientState: StateFlow<ConnectionState>,
    private val runtimeState: Flow<VpnRuntimeState>,
    private val consentRequired: () -> Boolean,
    private val stopTunnel: (String) -> Unit,
    private val startTunnel: (Profile, String) -> Unit,
    private val loadProfile: suspend (String) -> Profile?,
    private val coordinator: VpnSessionCoordinator = VpnSessionCoordinator(),
) {
    @Inject
    constructor(
        client: HysteriaClient,
        launcher: VpnServiceLauncher,
        runtimeStateRepository: VpnRuntimeStateRepository,
        profileRepository: ProfileRepository,
        coordinator: VpnSessionCoordinator,
    ) : this(
        clientState = client.state,
        runtimeState = runtimeStateRepository.state,
        consentRequired = { launcher.prepareIntent() != null },
        stopTunnel = launcher::stop,
        startTunnel = { profile, requestId ->
            launcher.start(profile, userInitiated = true, expectedStopId = requestId)
        },
        loadProfile = profileRepository::get,
        coordinator = coordinator,
    )

    private suspend fun hasActiveTunnel(): Boolean {
        val runtime = runtimeState.first()
        return clientState.value.effectiveWith(runtime).isActiveTunnel
    }

    suspend fun isTunnelUsing(profileId: String): Boolean {
        val runtime = runtimeState.first()
        return runtime.profileId == profileId && clientState.value.effectiveWith(runtime).isActiveTunnel
    }

    suspend operator fun invoke(profileId: String) {
        withContext(NonCancellable) {
            if (isTunnelUsing(profileId)) restartWith(profileId)
        }
    }

    suspend fun switchTo(profileId: String): ProfileSwitchResult =
        withContext(NonCancellable) {
            if (!hasActiveTunnel()) {
                return@withContext ProfileSwitchResult.Switched
            }
            restartWith(profileId)
        }

    private suspend fun restartWith(profileId: String): ProfileSwitchResult {
        val stopRequestId = UUID.randomUUID().toString()
        coordinator.beginProfileSwitch(stopRequestId)
        return try {
            stopAndRestart(profileId, stopRequestId)
        } finally {
            coordinator.finishProfileSwitch(stopRequestId)
        }
    }

    private suspend fun awaitTunnelStarting(profileId: String, stopRequestId: String): ProfileSwitchResult {
        val observed = withTimeoutOrNull(START_TIMEOUT_MS) {
            combine(clientState, runtimeState) { state, runtime ->
                if (runtime.stopRequestId != stopRequestId) {
                    ProfileSwitchResult.Superseded
                } else {
                    when (state.effectiveWith(runtime)) {
                        is ConnectionState.Disconnected -> null
                        is ConnectionState.Error -> ProfileSwitchResult.Failed(
                            reason = ProfileSwitchResult.Failed.Reason.StartFailed,
                            previousTunnelStillActive = false,
                        )
                        else -> if (runtime.profileId == profileId) {
                            ProfileSwitchResult.Switched
                        } else {
                            ProfileSwitchResult.Superseded
                        }
                    }
                }
            }.filterNotNull().first()
        }
        return observed ?: ProfileSwitchResult.Failed(
            reason = ProfileSwitchResult.Failed.Reason.StartTimeout,
            previousTunnelStillActive = false,
        )
    }

    private suspend fun stopAndRestart(profileId: String, stopRequestId: String): ProfileSwitchResult {
        if (consentRequired()) {
            return ProfileSwitchResult.Failed(
                reason = ProfileSwitchResult.Failed.Reason.ConsentRequired,
                previousTunnelStillActive = hasActiveTunnel(),
            )
        }
        try {
            stopTunnel(stopRequestId)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "Failed to request tunnel stop", e)
            return ProfileSwitchResult.Failed(
                reason = ProfileSwitchResult.Failed.Reason.StartFailed,
                previousTunnelStillActive = hasActiveTunnel(),
            )
        }
        val stopped = withTimeoutOrNull(STOP_TIMEOUT_MS) {
            combine(clientState, runtimeState) { state, runtime ->
                runtime.takeIf {
                    !state.isActiveTunnel && it.status == VpnRuntimeStatus.Stopped
                }
            }.filterNotNull().first()
        }
        if (stopped == null) {
            Log.w(TAG, "Tunnel did not stop within $STOP_TIMEOUT_MS ms, not restarting")
            return ProfileSwitchResult.Failed(
                reason = ProfileSwitchResult.Failed.Reason.StopTimeout,
                previousTunnelStillActive = hasActiveTunnel(),
            )
        }
        if (stopped.stopRequestId != stopRequestId) {
            Log.i(TAG, "Another stop request followed the reconnect, not restarting")
            return ProfileSwitchResult.Superseded
        }
        val profile = try {
            loadProfile(profileId)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "Failed to load target profile $profileId", e)
            null
        } ?: return ProfileSwitchResult.Failed(
            reason = ProfileSwitchResult.Failed.Reason.MissingTarget,
            previousTunnelStillActive = false,
        )

        // Reading the profile can suspend past a later manual disconnect or another switch.
        val current = runtimeState.first()
        if (!current.canRestartAfter(stopRequestId) || clientState.value.isActiveTunnel) {
            return ProfileSwitchResult.Superseded
        }

        try {
            startTunnel(profile, stopRequestId)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "Failed to start target profile $profileId after stopping previous tunnel", e)
            return ProfileSwitchResult.Failed(
                reason = ProfileSwitchResult.Failed.Reason.StartFailed,
                previousTunnelStillActive = false,
            )
        }
        return awaitTunnelStarting(profileId, stopRequestId)
    }

    private companion object {
        const val TAG = "ReconnectProfile"
        const val STOP_TIMEOUT_MS = 30_000L
        const val START_TIMEOUT_MS = 10_000L
    }
}
