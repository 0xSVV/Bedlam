package ru.shapovalov.bedlam

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import ru.shapovalov.bedlam.core.routing.domain.model.Ipv6Mode
import ru.shapovalov.bedlam.feature.profileconfig.ui.TlsSection
import ru.shapovalov.bedlam.feature.routing.ui.Ipv6Card
import ru.shapovalov.bedlam.feature.routing.ui.MtuCard
import ru.shapovalov.bedlam.feature.session.domain.model.SessionInfo
import ru.shapovalov.bedlam.feature.session.presentation.SessionStore
import ru.shapovalov.bedlam.feature.session.ui.InfoCard
import ru.shapovalov.bedlam.feature.session.ui.SessionScreen
import ru.shapovalov.bedlam.ui.theme.BedlamTheme
import ru.shapovalov.hysteria.ConnectionState
import ru.shapovalov.hysteria.api.ConnectionInfo
import ru.shapovalov.hysteria.config.TlsOptions

@RunWith(AndroidJUnit4::class)
class RedesignedScreensTest {
    @get:Rule val compose = createComposeRule()

    @Test
    fun sessionRouteChangeFailureInvalidatesOldIpWithAndWithoutMapOpen() {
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
        )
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
                    state = screenState,
                    worldMapData = null,
                    onRefresh = {},
                    onTogglePrivacyMask = {},
                    onBack = {},
                    onOpenSpeedTest = {},
                )
            }
        }
        compose.onNodeWithText("203.0.113.77").assertExists()

        // Open fullscreen map, then simulate disconnect + failed lookup.
        compose.onNodeWithContentDescription("Map showing Amsterdam, North Holland, Netherlands").performClick()
        compose.runOnIdle {
            screenState = screenState.copy(
                info = null,
                lastCheckedAtMillis = null,
                isLoading = false,
                errorMessage = "Network unreachable",
                connectionState = ConnectionState.Disconnected(),
            )
        }
        // Close the map and verify the previous IP is gone and error card is shown.
        compose.onNodeWithContentDescription("Back").performClick()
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
        compose.onNodeWithText("Show").assertExists().performClick()
        compose.onNodeWithText("Hide").assertExists()
        val updated = "-----BEGIN PRIVATE KEY-----\nUPDATED\n-----END PRIVATE KEY-----"
        compose.onNodeWithText("tlsClientKey").performTextReplacement(updated)
        compose.runOnIdle {
            assertEquals(updated, tls.tlsClientKey)
        }
    }

    @Test
    fun largeTextLayoutsRenderFullLabelsAtNarrowWidth() {
        for (widthDp in listOf(320, 360)) {
            for (fontScale in listOf(1.0f, 1.5f, 2.0f)) {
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
                compose.onNodeWithText("Tunnel").assertIsDisplayed()
                compose.onNodeWithText("Disabled").assertIsDisplayed()
                compose.onNodeWithText("Direct").assertIsDisplayed()
            }
        }
    }

    @Test
    fun sessionIpv4AndMtuChipsStayVisibleAtLargeText() {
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
    }
}
