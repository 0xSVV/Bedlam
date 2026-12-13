package ru.shapovalov.bedlam

import androidx.compose.material3.MaterialTheme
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
import ru.shapovalov.bedlam.feature.dashboard.ui.ConnectionHero
import ru.shapovalov.hysteria.ConnectionState

@RunWith(AndroidJUnit4::class)
class HomeHintTest {
    @get:Rule val compose = createComposeRule()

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
