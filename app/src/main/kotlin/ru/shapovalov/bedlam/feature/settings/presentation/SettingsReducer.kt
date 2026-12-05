package ru.shapovalov.bedlam.feature.settings.presentation

import com.arkivanov.mvikotlin.core.store.Reducer
import ru.shapovalov.bedlam.core.power.domain.model.PowerReliabilitySnapshot
import ru.shapovalov.bedlam.feature.settings.presentation.SettingsStore.State.AppFilterSummary
import ru.shapovalov.bedlam.feature.settings.presentation.SettingsStore.State.RoutingSummary

internal sealed interface Msg {
    data class QuickSettingsTileAddedChanged(val added: Boolean) : Msg
    data class ReliabilitySnapshotChanged(val snapshot: PowerReliabilitySnapshot) : Msg
    data class ConfirmedReliabilityFingerprintChanged(val fingerprint: String?) : Msg
    data class AvailableVersionChanged(val version: String?) : Msg
    data class UpdateCheckChanged(val check: SettingsStore.State.UpdateCheck) : Msg
    data class AppFilterSummaryChanged(val summary: AppFilterSummary) : Msg
    data class RoutingSummaryChanged(val summary: RoutingSummary) : Msg
}

internal object SettingsReducer : Reducer<SettingsStore.State, Msg> {
    override fun SettingsStore.State.reduce(msg: Msg): SettingsStore.State = when (msg) {
        is Msg.QuickSettingsTileAddedChanged -> copy(
            quickSettingsTileAdded = msg.added,
            quickSettingsTileLoaded = true,
        )
        is Msg.ReliabilitySnapshotChanged -> copy(reliabilitySnapshot = msg.snapshot)
        is Msg.ConfirmedReliabilityFingerprintChanged ->
            copy(confirmedReliabilityFingerprint = msg.fingerprint)

        is Msg.AvailableVersionChanged -> copy(availableVersion = msg.version)
        is Msg.UpdateCheckChanged -> copy(updateCheck = msg.check)
        is Msg.AppFilterSummaryChanged -> copy(appFilterSummary = msg.summary)
        is Msg.RoutingSummaryChanged -> copy(routingSummary = msg.summary)
    }
}
