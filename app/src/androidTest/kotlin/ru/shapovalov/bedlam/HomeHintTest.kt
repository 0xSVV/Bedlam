package ru.shapovalov.bedlam

import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.test.assertIsNotEnabled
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
        compose.onNodeWithText("Import to enable connection").assertDoesNotExist()
    }

    @Test
    fun emptyLibraryShowsBlueprintStateAndTriggersImport() {
        var imports = 0
        showHero(hasProfiles = false, onImport = { imports++ })
        compose.onNodeWithText("No profile").assertExists()
        compose.onNodeWithText("Import to enable connection").assertExists()
        compose.onNodeWithText("Select a profile to connect").assertDoesNotExist()
        compose.onNodeWithText("Session").assertIsNotEnabled()
        compose.onNodeWithContentDescription("Import profile").performClick()
        assertEquals(1, imports)
    }

    private fun showHero(hasProfiles: Boolean, onImport: (() -> Unit)? = null) = compose.setContent {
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
                onOpenSession = {},
                onImport = onImport,
            )
        }
    }
}
