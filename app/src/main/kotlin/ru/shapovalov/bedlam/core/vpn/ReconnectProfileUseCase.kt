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
    private val startTunnel: (Profile) -> Unit,
    private val loadProfile: suspend (String) -> Profile?,
) {
    @Inject
    constructor(
        client: HysteriaClient,
        launcher: VpnServiceLauncher,
        runtimeStateRepository: VpnRuntimeStateRepository,
        profileRepository: ProfileRepository,
    ) : this(
        clientState = client.state,
        runtimeState = runtimeStateRepository.state,
        consentRequired = { launcher.prepareIntent() != null },
        stopTunnel = launcher::stop,
        startTunnel = { launcher.start(it, userInitiated = true) },
        loadProfile = profileRepository::get,
    )

    suspend fun isTunnelUsing(profileId: String): Boolean =
        clientState.value.isActiveTunnel && runtimeState.first().profileId == profileId

    suspend fun stopIfUsing(profileId: String) {
        withContext(NonCancellable) {
            if (isTunnelUsing(profileId)) {
                stopTunnel(UUID.randomUUID().toString())
            }
        }
    }

    suspend operator fun invoke(profileId: String) {
        withContext(NonCancellable) {
            if (isTunnelUsing(profileId)) restartWith(profileId)
        }
    }

    suspend fun switchTo(profileId: String): ProfileSwitchResult =
        withContext(NonCancellable) {
            if (!clientState.value.isActiveTunnel) {
                return@withContext ProfileSwitchResult.Switched
            }
            when (val restart = restartWith(profileId)) {
                is RestartOutcome.Started -> awaitTunnelStarting(restart.stopRequestId)
                RestartOutcome.Superseded -> ProfileSwitchResult.Superseded
                is RestartOutcome.Failed -> ProfileSwitchResult.Failed(
                    reason = restart.reason,
                    previousTunnelStillActive = restart.previousTunnelStillActive,
                )
            }
        }

    private sealed interface RestartOutcome {
        data class Started(val stopRequestId: String) : RestartOutcome
        data object Superseded : RestartOutcome
        data class Failed(
            val reason: ProfileSwitchResult.Failed.Reason,
            val previousTunnelStillActive: Boolean,
        ) : RestartOutcome
    }

    private suspend fun awaitTunnelStarting(stopRequestId: String): ProfileSwitchResult {
        val observed = withTimeoutOrNull(START_TIMEOUT_MS) {
            combine(clientState, runtimeState) { state, runtime ->
                val superseded = runtime.status == VpnRuntimeStatus.Stopped &&
                    runtime.stopRequestId != null &&
                    runtime.stopRequestId != stopRequestId
                if (superseded) {
                    ProfileSwitchResult.Superseded
                } else {
                    when (state.effectiveWith(runtime)) {
                        is ConnectionState.Disconnected -> null
                        is ConnectionState.Error -> ProfileSwitchResult.Failed(
                            reason = ProfileSwitchResult.Failed.Reason.StartFailed,
                            previousTunnelStillActive = false,
                        )
                        else -> ProfileSwitchResult.Switched
                    }
                }
            }.filterNotNull().first()
        }
        return observed ?: ProfileSwitchResult.Failed(
            reason = ProfileSwitchResult.Failed.Reason.StartTimeout,
            previousTunnelStillActive = false,
        )
    }

    private suspend fun restartWith(profileId: String): RestartOutcome {
        if (consentRequired()) {
            return RestartOutcome.Failed(
                reason = ProfileSwitchResult.Failed.Reason.ConsentRequired,
                previousTunnelStillActive = clientState.value.isActiveTunnel,
            )
        }
        val stopRequestId = UUID.randomUUID().toString()
        try {
            stopTunnel(stopRequestId)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "Failed to request tunnel stop", e)
            return RestartOutcome.Failed(
                reason = ProfileSwitchResult.Failed.Reason.StartFailed,
                previousTunnelStillActive = clientState.value.isActiveTunnel,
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
            return RestartOutcome.Failed(
                reason = ProfileSwitchResult.Failed.Reason.StopTimeout,
                previousTunnelStillActive = clientState.value.isActiveTunnel,
            )
        }
        if (stopped.stopRequestId != stopRequestId) {
            Log.i(TAG, "Another stop request followed the reconnect, not restarting")
            return RestartOutcome.Superseded
        }
        val profile = try {
            loadProfile(profileId)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "Failed to load target profile $profileId", e)
            null
        } ?: return RestartOutcome.Failed(
            reason = ProfileSwitchResult.Failed.Reason.MissingTarget,
            previousTunnelStillActive = false,
        )

        return try {
            startTunnel(profile)
            RestartOutcome.Started(stopRequestId)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "Failed to start target profile $profileId after stopping previous tunnel", e)
            RestartOutcome.Failed(
                reason = ProfileSwitchResult.Failed.Reason.StartFailed,
                previousTunnelStillActive = false,
            )
        }
    }

    private companion object {
        const val TAG = "ReconnectProfile"
        const val STOP_TIMEOUT_MS = 30_000L
        const val START_TIMEOUT_MS = 10_000L
    }
}
