package ru.shapovalov.bedlam

import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import org.junit.Rule
import org.junit.Test
import ru.shapovalov.bedlam.feature.profileconfig.ui.TransportSection
import ru.shapovalov.bedlam.ui.theme.BedlamTheme
import ru.shapovalov.hysteria.config.TransportOptions

class HopIntervalHintTest {
    @get:Rule val compose = createComposeRule()

    @Test
    fun editorExplainsThatHopIntervalIsClientOnly() {
        compose.setContent {
            BedlamTheme {
                TransportSection(
                    transportOptions = TransportOptions(),
                    editMode = true,
                    onTransportChanged = {},
                )
            }
        }
        compose.onNodeWithText("Client-side interval for switching between server ports").assertExists()
        compose.onNodeWithText("Hop intervals must agree with the server").assertDoesNotExist()
    }
}
