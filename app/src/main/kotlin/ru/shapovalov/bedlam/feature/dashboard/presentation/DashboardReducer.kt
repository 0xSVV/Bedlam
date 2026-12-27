package ru.shapovalov.bedlam.feature.dashboard.presentation

import com.arkivanov.mvikotlin.core.store.Reducer
import ru.shapovalov.bedlam.core.latency.LatencyResult
import ru.shapovalov.bedlam.core.profile.domain.model.Profile
import ru.shapovalov.bedlam.core.profile.domain.model.ProfileImportFailure
import ru.shapovalov.hysteria.ConnectionState
import ru.shapovalov.hysteria.isActiveTunnel

internal sealed interface Msg {
    data class ProfilesLoaded(val profiles: List<Profile>, val activeId: String?) : Msg
    data class ConnectionChanged(
        val state: ConnectionState,
        val connectedSinceMillis: Long?,
        val tunnelProfileId: String? = null,
    ) : Msg
    data class SwitchRequested(val id: String) : Msg
    data object SwitchCleared : Msg
    data object SwitchConfirmed : Msg
    data object SwitchFinished : Msg
    data class ImportSheetOpened(val seed: DashboardStore.ImportSheetSeed) : Msg
    data object ImportSheetClosed : Msg
    data object ImportStarted : Msg
    data object ImportSucceeded : Msg
    data class ImportFailed(val message: String) : Msg
    data class ImportRejectedAsDuplicate(val name: String) : Msg
    data class LinksImported(
        val imported: Int,
        val total: Int,
        val failures: List<ProfileImportFailure>,
        val failedEntries: List<String> = emptyList(),
    ) : Msg
    data class LinksFailed(val failures: List<ProfileImportFailure>) : Msg
    data class ErrorRaised(val reason: DashboardStore.ErrorReason) : Msg
    data object ErrorDismissed : Msg
    data object LatenciesCleared : Msg
    data class LatencyUpdated(
        val id: String,
        val result: LatencyResult,
        val measuredAtMillis: Long? = null,
    ) : Msg
}

internal object DashboardReducer : Reducer<DashboardStore.State, Msg> {
    override fun DashboardStore.State.reduce(msg: Msg): DashboardStore.State = when (msg) {
        is Msg.ProfilesLoaded -> {
            val ids = msg.profiles.mapTo(HashSet()) { it.id }
            val retainedLatencyIds = latencies.keys.filterTo(HashSet()) { id ->
                val before = profiles.firstOrNull { it.id == id }
                val after = msg.profiles.firstOrNull { it.id == id }
                before != null && after != null && before.config == after.config
            }
            copy(
                profiles = msg.profiles,
                profilesLoaded = true,
                activeProfileId = msg.activeId,
                pendingSwitchProfileId = pendingSwitchProfileId?.takeIf { pending ->
                    pending in ids && pending != msg.activeId
                },
                latencies = latencies.filterKeys { it in retainedLatencyIds },
                latencyMeasuredAt = latencyMeasuredAt.filterKeys { it in retainedLatencyIds },
            )
        }

        is Msg.ConnectionChanged -> copy(
            connectionState = msg.state,
            connectedSinceMillis = msg.connectedSinceMillis,
            tunnelProfileId = msg.tunnelProfileId,
            error = errorAfterConnectionChange(msg.state),
        )

        is Msg.SwitchRequested -> copy(pendingSwitchProfileId = msg.id)
        Msg.SwitchCleared -> copy(pendingSwitchProfileId = null)
        Msg.SwitchConfirmed -> copy(pendingSwitchProfileId = null, isSwitching = true)
        Msg.SwitchFinished -> copy(isSwitching = false)

        is Msg.ImportSheetOpened -> copy(
            importSheet = msg.seed,
            importSheetClosing = false,
            importError = null,
            importFailures = emptyList(),
            importImportedCount = 0,
            importAttemptedTotal = 0,
        )

        Msg.ImportSheetClosed -> copy(
            importSheet = null,
            importSheetClosing = false,
            importError = null,
            importFailures = emptyList(),
            importImportedCount = 0,
            importAttemptedTotal = 0,
        )

        Msg.ImportStarted -> copy(
            isImporting = true,
            importError = null,
            importFailures = emptyList(),
            importImportedCount = 0,
            importAttemptedTotal = 0,
        )

        Msg.ImportSucceeded -> copy(
            isImporting = false,
            importSheetClosing = importSheet != null,
            importError = null,
            importImportedCount = 0,
            importAttemptedTotal = 0,
        )

        is Msg.ImportFailed ->
            if (importSheet != null) {
                copy(isImporting = false, importError = msg.message)
            } else {
                copy(isImporting = false, error = DashboardStore.ErrorReason.ImportFailed(msg.message))
            }

        is Msg.ImportRejectedAsDuplicate ->
            if (importSheet?.overEditor == true) {
                // Home's snackbar is not visible while the editor owns the screen.
                copy(
                    isImporting = false,
                    importFailures = listOf(ProfileImportFailure.Duplicate(1, msg.name)),
                )
            } else {
                copy(
                    isImporting = false,
                    importSheetClosing = importSheet != null,
                    importError = null,
                    error = DashboardStore.ErrorReason.DuplicateProfile(msg.name),
                )
            }

        is Msg.LinksImported ->
            if (importSheet != null && msg.failures.isNotEmpty() && msg.failedEntries.isNotEmpty()) {
                copy(
                    isImporting = false,
                    importSheet = importSheet.copy(text = msg.failedEntries.joinToString("\n")),
                    importSheetClosing = false,
                    importError = null,
                    // The sheet now contains only failed entries, in failure order.
                    importFailures = msg.failures.mapIndexed { index, failure ->
                        when (failure) {
                            is ProfileImportFailure.Duplicate -> failure.copy(position = index + 1)
                            is ProfileImportFailure.Invalid -> failure.copy(position = index + 1)
                        }
                    },
                    importImportedCount = msg.imported,
                    importAttemptedTotal = msg.total,
                )
            } else {
                copy(
                    isImporting = false,
                    importSheetClosing = importSheet != null,
                    importError = null,
                    importFailures = emptyList(),
                    importImportedCount = 0,
                    importAttemptedTotal = 0,
                    error = DashboardStore.ErrorReason.ProfilesImported(msg.imported, msg.total, msg.failures),
                )
            }

        is Msg.LinksFailed ->
            if (importSheet != null) {
                copy(isImporting = false, importFailures = msg.failures)
            } else {
                copy(
                    isImporting = false,
                    error = DashboardStore.ErrorReason.ProfilesImported(0, msg.failures.size, msg.failures),
                )
            }

        is Msg.ErrorRaised -> copy(error = msg.reason)
        Msg.ErrorDismissed -> copy(error = null)
        Msg.LatenciesCleared -> copy(latencies = emptyMap(), latencyMeasuredAt = emptyMap())
        is Msg.LatencyUpdated ->
            if (profiles.none { it.id == msg.id }) this
            else copy(
                latencies = latencies + (msg.id to msg.result),
                latencyMeasuredAt = when {
                    msg.measuredAtMillis != null -> latencyMeasuredAt + (msg.id to msg.measuredAtMillis)
                    msg.result == LatencyResult.Measuring -> latencyMeasuredAt - msg.id
                    else -> latencyMeasuredAt
                },
            )
    }

    private fun DashboardStore.State.errorAfterConnectionChange(
        next: ConnectionState,
    ): DashboardStore.ErrorReason? = when {
        next is ConnectionState.Error && connectionState.isActiveTunnel ->
            DashboardStore.ErrorReason.ConnectionFailed(next.message)

        next !is ConnectionState.Error && error is DashboardStore.ErrorReason.ConnectionFailed -> null
        else -> error
    }
}
