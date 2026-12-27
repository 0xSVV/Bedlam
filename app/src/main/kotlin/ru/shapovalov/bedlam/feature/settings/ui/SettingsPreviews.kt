package ru.shapovalov.bedlam.feature.settings.ui

import android.content.res.Configuration
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.tooling.preview.Preview
import ru.shapovalov.bedlam.core.appfilter.domain.model.AppFilterMode
import ru.shapovalov.bedlam.core.power.domain.model.AlwaysOnVpnState
import ru.shapovalov.bedlam.core.power.domain.model.PowerReliabilitySnapshot
import ru.shapovalov.bedlam.core.power.domain.model.PowerRiskLevel
import ru.shapovalov.bedlam.core.power.domain.model.PowerVendor
import ru.shapovalov.bedlam.core.power.domain.model.StandbyBucket
import ru.shapovalov.bedlam.core.routing.domain.model.DnsMode
import ru.shapovalov.bedlam.core.theme.AppearanceSettings
import ru.shapovalov.bedlam.feature.settings.presentation.SettingsStore.State.AppFilterSummary
import ru.shapovalov.bedlam.feature.settings.presentation.SettingsStore.State.RoutingSummary
import ru.shapovalov.bedlam.feature.settings.presentation.SettingsStore.State.UpdateCheck
import ru.shapovalov.bedlam.ui.markdown.MarkdownParser
import ru.shapovalov.bedlam.ui.theme.BedlamTheme

@Preview(name = "Light", showBackground = true, widthDp = 360, heightDp = 760)
@Preview(
    name = "Dark",
    showBackground = true,
    widthDp = 360,
    heightDp = 760,
    uiMode = Configuration.UI_MODE_NIGHT_YES,
)
private annotation class SettingsScreenPreviews

@Preview(name = "Light", showBackground = true, widthDp = 360, heightDp = 1800)
@Preview(
    name = "Dark",
    showBackground = true,
    widthDp = 360,
    heightDp = 1800,
    uiMode = Configuration.UI_MODE_NIGHT_YES,
)
private annotation class ReliabilityScreenPreviews

@Preview(name = "Light", showBackground = true, widthDp = 360, heightDp = 1000)
@Preview(
    name = "Dark",
    showBackground = true,
    widthDp = 360,
    heightDp = 1000,
    uiMode = Configuration.UI_MODE_NIGHT_YES,
)
private annotation class AboutScreenPreviews

private const val PreviewFingerprint = "preview/fingerprint"

private val restrictedXiaomi = PowerReliabilitySnapshot(
    vendor = PowerVendor.Xiaomi,
    batteryUnrestricted = false,
    backgroundRestricted = false,
    standbyBucket = StandbyBucket.Rare,
    notificationsAllowed = false,
    alwaysOnVpnState = AlwaysOnVpnState.Disabled,
    riskLevel = PowerRiskLevel.High,
    buildFingerprint = PreviewFingerprint,
)

private val unrestrictedXiaomi = restrictedXiaomi.copy(
    batteryUnrestricted = true,
    standbyBucket = StandbyBucket.Active,
    notificationsAllowed = true,
    alwaysOnVpnState = AlwaysOnVpnState.Enabled,
)

private val healthyGeneric = PowerReliabilitySnapshot(
    vendor = PowerVendor.Generic,
    batteryUnrestricted = true,
    backgroundRestricted = false,
    standbyBucket = StandbyBucket.Exempted,
    notificationsAllowed = true,
    alwaysOnVpnState = AlwaysOnVpnState.EnabledWithLockdown,
    riskLevel = PowerRiskLevel.Low,
    buildFingerprint = PreviewFingerprint,
)

private val mediumWarningSamsung = healthyGeneric.copy(
    vendor = PowerVendor.Samsung,
    batteryUnrestricted = false,
    riskLevel = PowerRiskLevel.Medium,
)

private val defaultAppFilterSummary = AppFilterSummary(
    mode = AppFilterMode.All,
    selectedCount = 0,
)

private val blocklistAppFilterSummary = AppFilterSummary(
    mode = AppFilterMode.Blocklist,
    selectedCount = 4,
)

private val defaultRoutingSummary = RoutingSummary(
    bypassLan = true,
    dnsMode = DnsMode.Cloudflare,
    activeDirectRulesCount = 0,
)

private val customRoutingSummary = RoutingSummary(
    bypassLan = true,
    dnsMode = DnsMode.AdGuard,
    activeDirectRulesCount = 3,
)

@Composable
private fun SettingsPreview(content: @Composable () -> Unit) {
    BedlamTheme {
        Surface(color = MaterialTheme.colorScheme.background, content = content)
    }
}

@Composable
private fun SettingsRootPreview(
    quickSettingsTileAdded: Boolean,
    reliabilitySnapshot: PowerReliabilitySnapshot?,
    availableVersion: String? = null,
    updateCheck: UpdateCheck = UpdateCheck.Idle,
    appFilterSummary: AppFilterSummary? = defaultAppFilterSummary,
    routingSummary: RoutingSummary? = defaultRoutingSummary,
) {
    SettingsPreview {
        SettingsRoot(
            onOpenAppSelection = {},
            onOpenRouting = {},
            onOpenBatteryReliability = {},
            onOpenAppearance = {},
            onOpenAbout = {},
            showQuickSettingsTile = !quickSettingsTileAdded,
            onQuickSettingsTileAdded = {},
            reliabilitySnapshot = reliabilitySnapshot,
            confirmedReliabilityFingerprint = null,
            availableVersion = availableVersion,
            updateCheck = updateCheck,
            onCheckForUpdates = {},
            appFilterSummary = appFilterSummary,
            routingSummary = routingSummary,
        )
    }
}

@SettingsScreenPreviews
@Composable
private fun AppearancePreview() {
    SettingsPreview {
        AppearanceContent(
            appearance = AppearanceSettings(),
            onSetThemeMode = {},
            onSetDynamicColor = {},
            onSetRoseButton = {},
            onSetSeasonalDetails = {},
            onBack = {},
        )
    }
}

@SettingsScreenPreviews
@Composable
private fun SettingsRootLoadingPreview() {
    SettingsRootPreview(
        quickSettingsTileAdded = true,
        reliabilitySnapshot = null,
        appFilterSummary = null,
        routingSummary = null,
    )
}

@AboutScreenPreviews
@Composable
private fun AboutPreview() {
    SettingsPreview {
        AboutPage(
            appVersion = "1.6.0",
            hysteriaVersion = "2.13.0",
            readme = MarkdownParser().parse(PreviewReadme),
            onBack = {},
            onOpenUrl = {},
        )
    }
}

private val PreviewReadme = """
    # Bedlam

    Hysteria 2 Android client, built directly on the **protocol core**. See [Hysteria 2](https://github.com/apernet/hysteria).

    ## What it does

    - Realm rendezvous mode: give a `realm://` address to reach a peer behind NAT.
    - Per-app allow and block lists, and rule-based split tunnelling.

    | Output | versionCode |
    |---|---|
    | universal | base × 10 + 9 |
    | arm64-v8a | base × 10 + 2 |

    ```sh
    ./gradlew assembleDebug
    ```

    > GeoIP is deliberately out of scope.
""".trimIndent()

@SettingsScreenPreviews
@Composable
private fun SettingsRootNeedsAttentionPreview() {
    SettingsRootPreview(
        quickSettingsTileAdded = false,
        reliabilitySnapshot = restrictedXiaomi,
        appFilterSummary = blocklistAppFilterSummary,
        routingSummary = customRoutingSummary,
    )
}

@SettingsScreenPreviews
@Composable
private fun SettingsRootMediumWarningPreview() {
    SettingsRootPreview(
        quickSettingsTileAdded = true,
        reliabilitySnapshot = mediumWarningSamsung,
        updateCheck = UpdateCheck.Checking,
    )
}

@SettingsScreenPreviews
@Composable
private fun SettingsRootHealthyPreview() {
    SettingsRootPreview(quickSettingsTileAdded = true, reliabilitySnapshot = healthyGeneric)
}

@SettingsScreenPreviews
@Composable
private fun SettingsRootUpdateAvailablePreview() {
    SettingsRootPreview(
        quickSettingsTileAdded = true,
        reliabilitySnapshot = healthyGeneric,
        availableVersion = "1.6.3",
        appFilterSummary = blocklistAppFilterSummary,
        routingSummary = customRoutingSummary,
    )
}

@SettingsScreenPreviews
@Composable
private fun SettingsRootUpdateFailedPreview() {
    SettingsRootPreview(
        quickSettingsTileAdded = true,
        reliabilitySnapshot = healthyGeneric,
        updateCheck = UpdateCheck.Failed,
    )
}

@SettingsScreenPreviews
@Composable
private fun SettingsRootUpToDatePreview() {
    SettingsRootPreview(
        quickSettingsTileAdded = true,
        reliabilitySnapshot = healthyGeneric,
        updateCheck = UpdateCheck.UpToDate,
    )
}

@Composable
private fun ReliabilityPreview(
    snapshot: PowerReliabilitySnapshot?,
    confirmedFingerprint: String? = null,
) {
    SettingsPreview {
        BatteryReliabilityContent(
            snapshot = snapshot,
            confirmedFingerprint = confirmedFingerprint,
            onMarkConfirmed = {},
            onBack = {},
        )
    }
}

@ReliabilityScreenPreviews
@Composable
private fun BatteryReliabilityLoadingPreview() {
    ReliabilityPreview(snapshot = null)
}

@ReliabilityScreenPreviews
@Composable
private fun BatteryReliabilityNeedsAttentionPreview() {
    ReliabilityPreview(snapshot = restrictedXiaomi)
}

@ReliabilityScreenPreviews
@Composable
private fun BatteryReliabilityConfirmedPreview() {
    ReliabilityPreview(snapshot = unrestrictedXiaomi, confirmedFingerprint = PreviewFingerprint)
}

@ReliabilityScreenPreviews
@Composable
private fun BatteryReliabilityHealthyPreview() {
    ReliabilityPreview(snapshot = healthyGeneric)
}
