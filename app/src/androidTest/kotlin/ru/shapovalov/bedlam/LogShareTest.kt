package ru.shapovalov.bedlam

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import ru.shapovalov.bedlam.feature.logs.data.DroppedLines
import ru.shapovalov.bedlam.feature.logs.data.FrozenLogExportSnapshot
import ru.shapovalov.bedlam.feature.logs.ui.ShareLogDialog
import ru.shapovalov.bedlam.feature.logs.ui.createLogShareUri
import ru.shapovalov.bedlam.ui.theme.BedlamTheme
import ru.shapovalov.hysteria.api.HysteriaClient
import java.time.ZonedDateTime

@RunWith(AndroidJUnit4::class)
class LogShareTest {
    @get:Rule val compose = createComposeRule()

    @Test
    fun delayedRecipientsReadTheirOwnSnapshots() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val resolver = context.contentResolver
        val first = context.createLogShareUri("redacted preview")
        val second = context.createLogShareUri("raw 203.0.113.12")
        try {
            assertNotEquals(first, second)
            assertEquals("redacted preview", resolver.openInputStream(first)!!.bufferedReader().use { it.readText() })
            assertEquals("raw 203.0.113.12", resolver.openInputStream(second)!!.bufferedReader().use { it.readText() })
        } finally {
            resolver.delete(first, null, null)
            resolver.delete(second, null, null)
        }
    }

    @Test
    fun emptyFilterRequiresExplicitFullExportAndNewSnapshotResetsBothChoices() {
        val entry = HysteriaClient.LogEntry(
            level = HysteriaClient.LogLevel.INFO,
            source = "vpn",
            message = "raw",
            timestampMillis = 1_000L,
            seq = 1L,
        )
        var snapshot by mutableStateOf(
            FrozenLogExportSnapshot(
                visibleEntries = emptyList(),
                fullEntries = listOf(entry),
                dropped = DroppedLines(0L, 0L),
                minLevel = HysteriaClient.LogLevel.ERROR,
                isPaused = false,
                capturedAt = ZonedDateTime.now(),
                visibleRedactedText = "empty",
                visibleRawText = "empty",
                fullRedactedText = "redacted",
                fullRawText = "raw",
            ),
        )
        compose.setContent {
            BedlamTheme {
                ShareLogDialog(
                    snapshot = snapshot,
                    onRefreshSnapshot = { snapshot = snapshot.copy(capturedAt = snapshot.capturedAt.plusSeconds(1)) },
                    onShare = { error("Unexpected share") },
                    onDismiss = {},
                )
            }
        }
        compose.onNodeWithText("Share 0 entries").assertIsNotEnabled()
        compose.onNodeWithText("Full log (1)").performClick()
        compose.onNodeWithText("Share 1 entry").assertIsEnabled()
        compose.onNodeWithText("Hide addresses").performClick()
        compose.onNodeWithText("raw").assertExists()
        compose.onNodeWithText("Refresh snapshot").performClick()
        compose.onNodeWithText("Share 0 entries").assertIsNotEnabled()
        compose.onNodeWithText("Hide addresses").assertIsOn()
        compose.onNodeWithText("raw").assertDoesNotExist()
    }
}
