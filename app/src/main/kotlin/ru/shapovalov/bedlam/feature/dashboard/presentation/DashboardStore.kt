package ru.shapovalov.bedlam.feature.dashboard.presentation

import com.arkivanov.mvikotlin.core.store.Store
import ru.shapovalov.bedlam.core.latency.LatencyResult
import ru.shapovalov.bedlam.core.profile.domain.model.Profile
import ru.shapovalov.bedlam.core.profile.domain.model.ProfileImportFailure
import ru.shapovalov.bedlam.core.profile.domain.model.ProfileImportFormat
import ru.shapovalov.hysteria.ConnectionState

interface DashboardStore :
    Store<DashboardStore.Intent, DashboardStore.State, DashboardStore.Label> {

    sealed interface Intent {
        data object ToggleConnection : Intent
        data class SelectProfile(val id: String) : Intent
        data object ConfirmSwitch : Intent
        data object CancelSwitch : Intent
        data class RetrySwitch(val id: String) : Intent
        data class OpenImport(val prefill: String, val overEditor: Boolean = false) : Intent
        data object CloseImport : Intent
        data class ImportProfile(
            val format: ProfileImportFormat,
            val text: String,
            val name: String,
        ) : Intent

        data object DismissError : Intent
        data class PingProfile(val id: String) : Intent
        data object PingAllProfiles : Intent
    }

    data class State(
        val profiles: List<Profile> = emptyList(),
        val profilesLoaded: Boolean = false,
        val activeProfileId: String? = null,
        val tunnelProfileId: String? = null,
        val pendingSwitchProfileId: String? = null,
        val isSwitching: Boolean = false,
        val connectionState: ConnectionState = ConnectionState.Disconnected(),
        val connectedSinceMillis: Long? = null,
        val importSheet: ImportSheetSeed? = null,
        val importSheetClosing: Boolean = false,
        val isImporting: Boolean = false,
        val importError: String? = null,
        val importFailures: List<ProfileImportFailure> = emptyList(),
        val importImportedCount: Int = 0,
        val importAttemptedTotal: Int = 0,
        val error: ErrorReason? = null,
        val latencies: Map<String, LatencyResult> = emptyMap(),
        val latencyMeasuredAt: Map<String, Long> = emptyMap(),
    ) {
        // Selection is persisted before a switch. Until the old tunnel stops,
        // its runtime identity still owns the status, profile badge and latency.
        val displayedProfileId: String? get() = tunnelProfileId ?: activeProfileId
        val activeProfile: Profile? get() = profiles.firstOrNull { it.id == displayedProfileId }
        val pendingSwitchProfile: Profile?
            get() = profiles.firstOrNull { it.id == pendingSwitchProfileId }
        val displayedConnectionState: ConnectionState
            get() = if (isSwitching && connectionState is ConnectionState.Disconnected) {
                ConnectionState.Connecting
            } else {
                connectionState
            }
    }

    data class ImportSheetSeed(
        val text: String,
        val format: ProfileImportFormat,
        val overEditor: Boolean = false,
    )

    sealed interface ErrorReason {
        data object NoActiveProfile : ErrorReason
        data class DuplicateProfile(val name: String) : ErrorReason
        data class ConnectionFailed(val message: String) : ErrorReason
        data class SwitchFailed(
            val targetId: String,
            val targetName: String,
            val currentName: String?,
        ) : ErrorReason
        data class ImportFailed(val message: String) : ErrorReason
        data class ProfilesImported(
            val imported: Int,
            val total: Int,
            val failures: List<ProfileImportFailure>,
        ) : ErrorReason
    }

    sealed interface Label {
        data class RequestStartVpn(val profile: Profile) : Label
        data object RequestStopVpn : Label
    }
}
