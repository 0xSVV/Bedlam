package ru.shapovalov.bedlam

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import ru.shapovalov.bedlam.core.latency.LatencyResult
import ru.shapovalov.bedlam.feature.dashboard.ui.ConnectionHero
import ru.shapovalov.hysteria.ConnectionState
import ru.shapovalov.hysteria.api.ConnectionInfo

@RunWith(AndroidJUnit4::class)
class HomeHintTest {
    @get:Rule val compose = createComposeRule()

    @Test
    fun profileCheckIsSeparateFromTunnelStateAndClearsAfterSuccess() {
        val result = mutableStateOf<LatencyResult>(LatencyResult.Measuring)
        val connected = ConnectionState.Connected(ConnectionInfo("vpn.test:443", true, 0), 0, 0)
        compose.setContent {
            MaterialTheme {
                ConnectionHero(
                    connectionState = connected,
                    connectedSinceMillis = null,
                    hasActiveProfile = true,
                    activeLatency = result.value,
                    pendingSwitchName = null,
                    onToggle = {},
                    onConfirmSwitch = {},
                    onCancelSwitch = {},
                    onOpenSession = {},
                )
            }
        }
        compose.onNodeWithText("Checking HTTPS…", substring = true).assertExists()
        compose.runOnIdle { result.value = LatencyResult.TimedOut }
        compose.onNodeWithText("HTTPS check timed out", substring = true).assertExists()
        compose.onNodeWithText("Connected").assertExists()
        compose.onNodeWithContentDescription("Disconnect").assertIsEnabled()
        compose.runOnIdle { result.value = LatencyResult.Success(85) }
        compose.onNodeWithText("HTTPS check timed out", substring = true).assertDoesNotExist()
        compose.onNodeWithText("Connected").assertExists()
    }

    @Test
    fun existingProfilesWithoutSelectionPromptForSelection() {
        showHero(hasProfiles = true)
        compose.onNodeWithText("Select a profile to connect").assertExists()
        compose.onNodeWithText("Paste a Hysteria link or Bedlam JSON").assertDoesNotExist()
    }

    @Test
    fun emptyLibraryShowsBlueprintStateEnablesSessionAndTriggersImport() {
        var imports = 0
        var sessionOpens = 0
        showHero(
            hasProfiles = false,
            onImport = { imports++ },
            onOpenSession = { sessionOpens++ },
        )
        compose.onNodeWithText("Paste a Hysteria link or Bedlam JSON").assertExists()
        compose.onNodeWithText("Where do I get one?").assertExists()
        compose.onNodeWithText("Select a profile to connect").assertDoesNotExist()
        compose.onNodeWithText("Session · Direct").assertIsEnabled().performClick()
        assertEquals(1, sessionOpens)
        compose.onNodeWithContentDescription("Import profile").performClick()
        assertEquals(1, imports)
    }

    private fun showHero(
        hasProfiles: Boolean,
        onImport: (() -> Unit)? = null,
        onOpenSession: () -> Unit = {},
    ) = compose.setContent {
        MaterialTheme {
            ConnectionHero(
                connectionState = ConnectionState.Disconnected(),
                connectedSinceMillis = null,
                hasActiveProfile = false,
                hasProfiles = hasProfiles,
                pendingSwitchName = null,
                onToggle = {},
                onConfirmSwitch = {},
                onCancelSwitch = {},
                onOpenSession = onOpenSession,
                onImport = onImport,
            )
        }
    }
}
