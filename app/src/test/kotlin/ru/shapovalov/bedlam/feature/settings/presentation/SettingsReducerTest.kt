package ru.shapovalov.bedlam.feature.settings.presentation

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import ru.shapovalov.bedlam.core.appfilter.domain.model.AppFilterMode
import ru.shapovalov.bedlam.core.power.domain.model.PowerRiskLevel
import ru.shapovalov.bedlam.core.routing.domain.model.DnsMode
import ru.shapovalov.bedlam.feature.settings.presentation.SettingsStore.State.AppFilterSummary
import ru.shapovalov.bedlam.feature.settings.presentation.SettingsStore.State.RoutingSummary
import ru.shapovalov.bedlam.testing.powerSnapshot
import ru.shapovalov.bedlam.testing.reduceAll

class SettingsReducerTest {

    private val initial = SettingsStore.State(reliabilitySnapshot = powerSnapshot())

    @Test
    fun `each message updates only its field`() {
        assertEquals(
            initial.copy(quickSettingsTileAdded = true, quickSettingsTileLoaded = true),
            SettingsReducer.reduceAll(initial, Msg.QuickSettingsTileAddedChanged(true)),
        )

        val risky = powerSnapshot(risk = PowerRiskLevel.High, fingerprint = "fp2")
        assertEquals(
            initial.copy(reliabilitySnapshot = risky),
            SettingsReducer.reduceAll(initial, Msg.ReliabilitySnapshotChanged(risky)),
        )

        assertEquals(
            initial.copy(confirmedReliabilityFingerprint = "fp"),
            SettingsReducer.reduceAll(initial, Msg.ConfirmedReliabilityFingerprintChanged("fp")),
        )

        assertEquals(
            initial.copy(availableVersion = "9.9.9"),
            SettingsReducer.reduceAll(initial, Msg.AvailableVersionChanged("9.9.9")),
        )

        assertEquals(
            initial.copy(updateCheck = SettingsStore.State.UpdateCheck.Failed),
            SettingsReducer.reduceAll(
                initial,
                Msg.UpdateCheckChanged(SettingsStore.State.UpdateCheck.Failed),
            ),
        )

        val appFilterSummary = AppFilterSummary(mode = AppFilterMode.Allowlist, selectedCount = 3)
        assertEquals(
            initial.copy(appFilterSummary = appFilterSummary),
            SettingsReducer.reduceAll(initial, Msg.AppFilterSummaryChanged(appFilterSummary)),
        )

        val routingSummary = RoutingSummary(
            bypassLan = false,
            dnsMode = DnsMode.Google,
            activeDirectRulesCount = 2,
        )
        assertEquals(
            initial.copy(routingSummary = routingSummary),
            SettingsReducer.reduceAll(initial, Msg.RoutingSummaryChanged(routingSummary)),
        )
    }

    @Test
    fun `a cleared confirmation forgets the fingerprint`() {
        val confirmed = initial.copy(confirmedReliabilityFingerprint = "fp")

        assertEquals(
            initial,
            SettingsReducer.reduceAll(confirmed, Msg.ConfirmedReliabilityFingerprintChanged(null)),
        )
    }
}
