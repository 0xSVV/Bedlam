package ru.shapovalov.bedlam

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import ru.shapovalov.bedlam.core.appfilter.domain.model.AppFilter
import ru.shapovalov.bedlam.core.appfilter.domain.model.AppFilterMode
import ru.shapovalov.bedlam.core.routing.domain.model.Ipv6Mode
import ru.shapovalov.bedlam.core.routing.domain.model.RoutingConfig
import ru.shapovalov.bedlam.core.routing.engine.RoutePlanner
import ru.shapovalov.bedlam.core.vpn.AppliedAppPolicy
import ru.shapovalov.bedlam.feature.logs.data.DroppedLines
import ru.shapovalov.bedlam.feature.logs.data.FrozenLogExportSnapshot
import ru.shapovalov.bedlam.feature.logs.ui.ShareLogDialog
import ru.shapovalov.bedlam.feature.profileconfig.ui.ProfileExportDialog
import ru.shapovalov.bedlam.feature.profileconfig.ui.TlsSection
import ru.shapovalov.bedlam.feature.routing.ui.Ipv6Card
import ru.shapovalov.bedlam.feature.routing.ui.MtuCard
import ru.shapovalov.bedlam.feature.routing.ui.RoutesTabContent
import ru.shapovalov.bedlam.feature.session.domain.model.SessionInfo
import ru.shapovalov.bedlam.feature.session.presentation.SessionStore
import ru.shapovalov.bedlam.feature.session.ui.InfoCard
import ru.shapovalov.bedlam.feature.session.ui.SessionScreen
import ru.shapovalov.bedlam.feature.update.domain.model.AppUpdate
import ru.shapovalov.bedlam.feature.update.presentation.UpdateStore
import ru.shapovalov.bedlam.feature.update.ui.UpdateScreen
import ru.shapovalov.bedlam.ui.theme.BedlamTheme
import ru.shapovalov.hysteria.ConnectionState
import ru.shapovalov.hysteria.api.ConnectionInfo
import ru.shapovalov.hysteria.api.HysteriaClient
import ru.shapovalov.hysteria.config.BandwidthOptions
import ru.shapovalov.hysteria.config.CongestionOptions
import ru.shapovalov.hysteria.config.HysteriaConfig
import ru.shapovalov.hysteria.config.QuicOptions
import ru.shapovalov.hysteria.config.ServerCredentials
import ru.shapovalov.hysteria.config.TlsOptions
import java.time.ZoneOffset
import java.time.ZonedDateTime

@RunWith(AndroidJUnit4::class)
class RedesignedScreensTest {
    @get:Rule val compose = createComposeRule()

    @Test
    fun sessionRouteChangeFailureInvalidatesOldIpWithSingleMapSurface() {
        val sample = SessionInfo(
            ipv4 = "203.0.113.77",
            ipv6 = null,
            asn = "64500",
            asOrganization = "Example Net",
            country = "Netherlands",
            city = "Amsterdam",
            region = "North Holland",
            latitude = 52.3676,
            longitude = 4.9041,
            geoIp = "203.0.113.77",
        )
        var masked by mutableStateOf(false)
        var screenState by mutableStateOf(
            SessionStore.State(
                info = sample,
                lastCheckedAtMillis = 1_700_000_000_000L,
                connectionState = ConnectionState.Connected(
                    info = ConnectionInfo("example.com:443", true, 1, 1L),
                    connectedSinceMillis = 1L,
                    connectedSinceElapsedRealtime = 1L,
                ),
            ),
        )
        compose.setContent {
            BedlamTheme {
                SessionScreen(
                    masked = masked,
                    onMaskedChange = { masked = it },
                    state = screenState,
                    worldMapData = null,
                    onRefresh = {},
                    onBack = {},
                    onOpenSpeedTest = {},
                )
            }
        }
        compose.onNodeWithText("203.0.113.77").assertExists()

        compose.onNodeWithContentDescription("Hide session details").performClick()
        compose.onNodeWithText("203.0.113.77", useUnmergedTree = true).assertDoesNotExist()
        compose.onNodeWithText("Example Net", substring = true, useUnmergedTree = true).assertDoesNotExist()
        compose.onNodeWithContentDescription("Map showing", substring = true, useUnmergedTree = true)
            .assertDoesNotExist()
        compose.onNodeWithContentDescription("Show session details").performClick()
        compose.onNodeWithText("203.0.113.77").assertExists()

        // Open fullscreen map, verify single close path ("Close map") and background isolated.
        compose.onNodeWithContentDescription("Map showing Amsterdam, North Holland, Netherlands").performClick()
        compose.onNodeWithContentDescription("Close map").assertExists()
        compose.onNodeWithContentDescription("Back").assertDoesNotExist()

        // Simulate disconnect + failed lookup while map is open.
        compose.runOnIdle {
            screenState = screenState.copy(
                info = null,
                lastCheckedAtMillis = null,
                isLoading = false,
                errorMessage = "Network unreachable",
                connectionState = ConnectionState.Disconnected(),
            )
        }
        compose.onNodeWithText("Location unavailable").assertExists()

        // Close the map and verify the previous IP is gone and error card is shown.
        compose.onNodeWithContentDescription("Close map").performClick()
        compose.onNodeWithText("203.0.113.77").assertDoesNotExist()
        compose.onNodeWithText("Network unreachable").assertExists()
        compose.onNodeWithText("Retry").assertExists()
    }

    @Test
    fun clientKeyKeepsMaskingByDefaultAndRoundTripsPastedLineBreaks() {
        val pem = "-----BEGIN PRIVATE KEY-----\nLINE2\n-----END PRIVATE KEY-----"
        var tls by mutableStateOf(TlsOptions(tlsClientKey = pem))
        compose.setContent {
            BedlamTheme {
                TlsSection(
                    tls = tls,
                    editMode = true,
                    onTlsChanged = { tls = it },
                )
            }
        }
        compose.onNodeWithContentDescription("Show tlsClientKey").assertExists().performClick()
        compose.onNodeWithContentDescription("Hide tlsClientKey").assertExists()
        val updated = "-----BEGIN PRIVATE KEY-----\nUPDATED\n-----END PRIVATE KEY-----"
        compose.onNodeWithText("tlsClientKey").performTextReplacement(updated)
        compose.runOnIdle {
            assertEquals(updated, tls.tlsClientKey)
        }
    }

    @Test
    fun largeTextLayoutsRenderFullLabelsAtNarrowWidth() {
        var widthDp by mutableIntStateOf(320)
        var fontScale by mutableFloatStateOf(1.0f)
        compose.setContent {
            BedlamTheme {
                val current = LocalDensity.current
                CompositionLocalProvider(
                    LocalDensity provides Density(current.density, fontScale = fontScale),
                ) {
                    Box(Modifier.width(widthDp.dp)) {
                        Ipv6Card(ipv6Mode = Ipv6Mode.Enabled, onSetIpv6Mode = {})
                    }
                }
            }
        }
        for (w in listOf(320, 360)) {
            for (scale in listOf(1.0f, 1.5f, 2.0f)) {
                compose.runOnIdle {
                    widthDp = w
                    fontScale = scale
                }
                compose.onNodeWithText("Tunnel").assertIsDisplayed()
                compose.onNodeWithText("Disabled").assertIsDisplayed()
                compose.onNodeWithText("Direct").assertIsDisplayed()
            }
        }
    }

    @Test
    fun sessionIpv4StaysVisibleAtLargeText() {
        val sample = SessionInfo(
            ipv4 = "203.0.113.245",
            ipv6 = null,
            asn = null,
            asOrganization = null,
            country = null,
            city = null,
            region = null,
            latitude = null,
            longitude = null,
        )
        compose.setContent {
            BedlamTheme {
                val current = LocalDensity.current
                CompositionLocalProvider(
                    LocalDensity provides Density(current.density, fontScale = 1.5f),
                ) {
                    Box(Modifier.width(320.dp)) {
                        InfoCard(info = sample)
                    }
                }
            }
        }
        compose.onNodeWithText("203.0.113.245").assertIsDisplayed()
    }

    @Test
    fun mtuChipsStayVisibleAtLargeText() {
        compose.setContent {
            BedlamTheme {
                val current = LocalDensity.current
                CompositionLocalProvider(
                    LocalDensity provides Density(current.density, fontScale = 1.5f),
                ) {
                    Box(Modifier.width(320.dp)) {
                        MtuCard(mtu = 1280, onSetMtu = {})
                    }
                }
            }
        }
        compose.onNodeWithText("Auto").assertIsDisplayed()
        compose.onNodeWithText("1400").assertIsDisplayed()
        compose.onNodeWithText("1280").assertIsDisplayed()
        compose.onNodeWithText("Custom").assertIsDisplayed()
    }

    @Test
    fun updateScreenChoicesReachableAtLargeTextAndConstrainedSize() {
        val update = AppUpdate(
            versionName = "2.0.0",
            releaseNotes = "## Changes\n- Better layout\n- Final release note line",
            assetName = "bedlam-2.0.0-universal.apk",
            downloadUrl = "https://example.com/bedlam.apk",
            sizeBytes = 12_500_000L,
        )
        var skips = 0
        compose.setContent {
            BedlamTheme {
                val current = LocalDensity.current
                CompositionLocalProvider(
                    LocalDensity provides Density(current.density, fontScale = 2.0f),
                ) {
                    Box(Modifier.size(width = 320.dp, height = 700.dp)) {
                        UpdateScreen(
                            state = UpdateStore.State(
                                update = update,
                                currentVersion = "1.7.1",
                                lastReminder = true,
                            ),
                            onInstall = {},
                            onSkip = { skips++ },
                            onBack = {},
                        )
                    }
                }
            }
        }
        compose.onNodeWithText("Not now").performScrollTo().assertIsDisplayed().performClick()
        compose.runOnIdle { assertEquals(1, skips) }
    }

    @Test
    fun routesTabCheckerReflectsAllowlistBlocklistMissingPackagesAndLockdown() {
        var filter by mutableStateOf(AppFilter(AppFilterMode.Allowlist, setOf("com.example.browser")))
        var applied by mutableStateOf<AppliedAppPolicy?>(null)
        var lockdown by mutableStateOf(false)
        compose.setContent {
            BedlamTheme {
                RoutesTabContent(
                    config = RoutingConfig(),
                    appFilter = filter,
                    appliedAppPolicy = applied,
                    lockdownEnabled = lockdown,
                    routePlanner = RoutePlanner.offlineDefault(),
                    isRefreshing = false,
                    listState = rememberLazyListState(),
                    onSetBypassLan = {},
                    onAddSource = {},
                    onOpenPresets = {},
                    onToggleSource = { _, _ -> },
                    onDeleteSource = {},
                )
            }
        }

        // Expand Check a route, select Bedlam, enter 203.0.113.8 -> must show Direct under allowlist.
        compose.onNodeWithText("Check a route").performClick()
        compose.onNodeWithText("Selected app").assertExists()
        compose.onNodeWithText("Bedlam").performClick()
        compose.onNodeWithText("IP address or domain").performTextReplacement("203.0.113.8")
        compose.onNodeWithText("Expected path: Direct (bypasses VPN)").assertExists()

        // Enable lockdown -> Bedlam outside allowlist reports May be blocked (lockdown).
        compose.runOnIdle { lockdown = true }
        compose.onNodeWithText("Expected path: May be blocked (lockdown)").assertExists()

        // All selected allowlist packages missing -> Bedlam-only fallback puts Bedlam on VPN.
        compose.runOnIdle {
            lockdown = false
            applied = AppliedAppPolicy.Allowlist(
                appliedCount = 0,
                requestedCount = 1,
                missingPackages = setOf("com.example.browser"),
                bedlamOnlyFallback = true,
            )
        }
        compose.onNodeWithText("Expected path: VPN tunnel").assertExists()

        // Blocklist excludes selected app and keeps Bedlam on VPN.
        compose.runOnIdle {
            filter = AppFilter(AppFilterMode.Blocklist, setOf("com.example.bank"))
            applied = AppliedAppPolicy.Blocklist(appliedCount = 1, requestedCount = 1)
        }
        compose.onNodeWithText("Selected app").performClick()
        compose.onNodeWithText("Expected path: Direct (bypasses VPN)").assertExists()
    }

    @Test
    fun profileExportDialogWarningsAreScrollableAtLandscapeLargeText() {
        val config = HysteriaConfig(
            server = ServerCredentials(address = "example.com:443", auth = "secret-pass"),
            tls = TlsOptions(tlsInsecure = true),
            quic = QuicOptions(initStreamReceiveWindow = 1_048_576),
            congestion = CongestionOptions(congestionType = "bbr"),
            bandwidth = BandwidthOptions(maxTxMbps = 100, maxRxMbps = 200),
        )
        compose.setContent {
            BedlamTheme {
                val current = LocalDensity.current
                CompositionLocalProvider(
                    LocalDensity provides Density(current.density, fontScale = 2.0f),
                ) {
                    Box(Modifier.size(width = 770.dp, height = 360.dp)) {
                        ProfileExportDialog(
                            config = config,
                            profileName = "Home",
                            onDeliver = { _, _, _ -> },
                            onDismiss = {},
                        )
                    }
                }
            }
        }
        val warning = compose.onNodeWithText("Includes server password and credentials", substring = true)
            .performScrollTo()
            .assertIsDisplayed()
            .fetchSemanticsNode()
        // The entire warning must fit, not just a clipped fragment of one line.
        assertEquals(warning.size.height.toFloat(), warning.boundsInRoot.height, 1f)
        compose.onNodeWithText("• Bandwidth limits", substring = true)
            .performScrollTo()
            .assertIsDisplayed()
        compose.onNodeWithText("Copy").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("Share").performScrollTo().assertIsDisplayed()
    }

    @Test
    fun shareLogDialogExposesFinalLineBeyond4000Characters() {
        val paddingLines = (1..90).joinToString("\n") { i ->
            "12:00:00.000 WARN vpn line-$i " + "a".repeat(50)
        }
        val marker = "FINAL-LINE-PAST-4000"
        val bigText = "$paddingLines\n12:01:00.000 ERROR vpn $marker"
        val entry = HysteriaClient.LogEntry(
            level = HysteriaClient.LogLevel.ERROR,
            source = "vpn",
            message = marker,
            timestampMillis = 1_000L,
            seq = 1L,
        )
        val snapshot = FrozenLogExportSnapshot(
            visibleEntries = listOf(entry),
            fullEntries = listOf(entry),
            dropped = DroppedLines(0L, 0L),
            minLevel = HysteriaClient.LogLevel.WARN,
            isPaused = true,
            capturedAt = ZonedDateTime.of(2026, 1, 1, 12, 0, 0, 0, ZoneOffset.UTC),
            visibleRedactedText = bigText,
            visibleRawText = bigText,
            fullRedactedText = bigText,
            fullRawText = bigText,
        )
        compose.setContent {
            BedlamTheme {
                ShareLogDialog(
                    snapshot = snapshot,
                    onRefreshSnapshot = {},
                    onShare = {},
                    onDismiss = {},
                )
            }
        }
        compose.onNodeWithText("Jump to end").performClick()
        compose.onNodeWithText(marker, substring = true).assertIsDisplayed()
    }

    @Test
    fun sessionRefreshDisabledWhileReconnecting() {
        compose.setContent {
            BedlamTheme {
                SessionScreen(
                    masked = false,
                    onMaskedChange = {},
                    state = SessionStore.State(
                        connectionState = ConnectionState.Reconnecting(2, "timeout"),
                    ),
                    worldMapData = null,
                    onRefresh = {},
                    onBack = {},
                    onOpenSpeedTest = {},
                )
            }
        }
        compose.onNodeWithContentDescription("Refresh").assertIsNotEnabled()
    }
}
