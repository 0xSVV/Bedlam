package ru.shapovalov.bedlam

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertHasClickAction
import androidx.compose.ui.test.assertHeightIsEqualTo
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertWidthIsEqualTo
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import ru.shapovalov.bedlam.feature.dashboard.ui.ConnectionHero
import ru.shapovalov.bedlam.feature.dashboard.ui.LongConnectionDelayMillis
import ru.shapovalov.bedlam.ui.theme.BedlamTheme
import ru.shapovalov.hysteria.ConnectionState
import ru.shapovalov.hysteria.api.ConnectionInfo

@RunWith(AndroidJUnit4::class)
class RoseConnectionTest {
    @get:Rule val compose = createComposeRule()

    @Test
    fun buttonKeepsItsTouchTargetAndActionThroughInterruptedBlooms() {
        var state by mutableStateOf<ConnectionState>(ConnectionState.Disconnected())
        var clicks = 0
        compose.mainClock.autoAdvance = false
        compose.setContent {
            BedlamTheme {
                ConnectionHero(
                    roseButton = true,
                    seasonalDetails = true,
                    connectionState = state,
                    connectedSinceMillis = null,
                    hasActiveProfile = true,
                    pendingSwitchName = null,
                    onToggle = { clicks++ },
                    onConfirmSwitch = {},
                    onCancelSwitch = {},
                    onOpenSession = {},
                )
            }
        }

        fun checkAction(next: ConnectionState, label: String) {
            compose.runOnIdle { state = next }
            compose.mainClock.advanceTimeBy(160)
            compose.onNodeWithContentDescription(label)
                .assertIsDisplayed()
                .assertHasClickAction()
                .assertWidthIsEqualTo(152.dp)
                .assertHeightIsEqualTo(152.dp)
                .performClick()
        }

        checkAction(state, "Connect")
        checkAction(ConnectionState.Connecting, "Cancel")
        checkAction(ConnectionState.Disconnected(), "Connect")
        checkAction(ConnectionState.Connecting, "Cancel")
        checkAction(ConnectionState.Connected(ConnectionInfo("example.com:443", true, 1, 1L), 1L, 1L), "Disconnect")
        checkAction(ConnectionState.Reconnecting(1, "offline"), "Cancel")
        checkAction(ConnectionState.Error("offline"), "Reconnect")
        compose.runOnIdle { assertEquals(7, clicks) }
    }

    @Test
    fun slowAttemptCanFailRetryAndReconnectWithoutStaleStatus() {
        var state by mutableStateOf<ConnectionState>(ConnectionState.Connecting)
        val taps = mutableListOf<ConnectionState>()
        compose.mainClock.autoAdvance = false
        compose.setContent {
            BedlamTheme(darkTheme = true) {
                ConnectionHero(
                    roseButton = true,
                    connectionState = state,
                    connectedSinceMillis = null,
                    hasActiveProfile = true,
                    pendingSwitchName = null,
                    onToggle = { taps += state },
                    onConfirmSwitch = {},
                    onCancelSwitch = {},
                    onOpenSession = {},
                )
            }
        }

        fun action(label: String, status: String) = compose.onNodeWithContentDescription(label)
            .assertIsDisplayed()
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, status))
            .assertHasClickAction()

        fun change(next: ConnectionState) {
            compose.runOnIdle { state = next }
            compose.mainClock.advanceTimeBy(640)
        }

        compose.mainClock.advanceTimeBy(LongConnectionDelayMillis - 500)
        action("Cancel", "Connecting…")
        compose.mainClock.advanceTimeBy(1_200)
        action("Cancel", "Still connecting…")
        compose.onNodeWithText("Session · Connecting").assertIsDisplayed()
        val failure = ConnectionState.Error("Server did not respond")
        change(failure)
        compose.onNodeWithText(failure.message).assertIsDisplayed()
        compose.onNodeWithText("Session").assertIsDisplayed()
        action("Reconnect", "Failed").performClick()
        change(ConnectionState.Connecting)
        action("Cancel", "Connecting…")
        val connected = ConnectionState.Connected(ConnectionInfo("example.com:443", true, 1, 1L), 1L, 1L)
        change(connected)
        compose.mainClock.advanceTimeBy(LongConnectionDelayMillis)
        action("Disconnect", "Connected")
        compose.onNodeWithText("Session · VPN").assertIsDisplayed()
        change(ConnectionState.Reconnecting(1, "offline"))
        action("Cancel", "Reconnecting (#1)")
        val secondAttempt = ConnectionState.Reconnecting(2, "offline")
        change(secondAttempt)
        compose.onNodeWithText("Session · Reconnecting").assertIsDisplayed()
        action("Cancel", "Reconnecting (#2)").performClick()
        change(ConnectionState.Disconnected())
        action("Connect", "Disconnected")
        compose.onNodeWithText("Session · Direct").assertIsDisplayed()
        compose.runOnIdle { assertEquals(listOf(failure, secondAttempt), taps) }
    }

    @Test
    fun emptyImportAndBothProfileSwitchButtonsKeepTheirOwnActions() {
        var hasProfiles by mutableStateOf(false)
        var pending by mutableStateOf<String?>(null)
        val actions = mutableListOf<String>()
        compose.setContent {
            BedlamTheme(darkTheme = true) {
                ConnectionHero(
                    roseButton = true,
                    seasonalDetails = true,
                    connectionState = ConnectionState.Disconnected(),
                    connectedSinceMillis = null,
                    hasActiveProfile = hasProfiles,
                    compactHeight = true,
                    pendingSwitchName = pending,
                    onToggle = { actions += "toggle" },
                    onConfirmSwitch = { actions += "confirm" },
                    onCancelSwitch = { actions += "cancel" },
                    onOpenSession = {},
                    onImport = { actions += "import" },
                )
            }
        }
        compose.onNodeWithContentDescription("Import profile").assertWidthIsEqualTo(96.dp).performClick()
        compose.runOnIdle { hasProfiles = true }
        compose.onNodeWithContentDescription("Connect").assertWidthIsEqualTo(120.dp).performClick()
        compose.runOnIdle { pending = "Work" }
        compose.onNodeWithContentDescription("Cancel profile switch").performClick()
        compose.onNodeWithContentDescription("Switch to Work").assertWidthIsEqualTo(96.dp).performClick()
        compose.mainClock.autoAdvance = false
        compose.runOnIdle { pending = null }
        // The two button faces are still merging, but cancellation is no longer an action.
        compose.mainClock.advanceTimeBy(64)
        compose.onNodeWithContentDescription("Cancel profile switch").assertDoesNotExist()
        compose.onNodeWithContentDescription("Connect").assertIsDisplayed()
        assertEquals(listOf("import", "toggle", "cancel", "confirm"), actions)
    }
}
