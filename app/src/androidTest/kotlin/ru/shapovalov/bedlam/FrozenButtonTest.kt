package ru.shapovalov.bedlam

import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import ru.shapovalov.bedlam.feature.dashboard.ui.ConnectionButton
import ru.shapovalov.bedlam.feature.dashboard.ui.ConnectionButtonStage
import ru.shapovalov.bedlam.ui.theme.BedlamTheme

@RunWith(AndroidJUnit4::class)
class FrozenButtonTest {
    @get:Rule val compose = createComposeRule()

    @Test
    fun classicKeepsIceOnLoadingPolygons() = checkIntermediateIce(rose = false)

    @Test
    fun roseKeepsIceAsPetalsOpenAndRetract() = checkIntermediateIce(rose = true)

    private fun checkIntermediateIce(rose: Boolean) {
        var stage by mutableStateOf(ConnectionButtonStage.Idle)
        compose.mainClock.autoAdvance = false
        compose.setContent {
            BedlamTheme(darkTheme = false) {
                Column {
                    for (frozen in listOf(false, true)) {
                        ConnectionButton(
                            stage = stage,
                            roseButton = rose,
                            seasonalDetails = frozen,
                            compactHeight = true,
                            onClick = {},
                            modifier = Modifier.testTag(if (frozen) "frozen" else "plain"),
                        )
                    }
                }
            }
        }

        fun checkStage(next: ConnectionButtonStage) {
            compose.runOnIdle { stage = next }
            // Both controls share a paused clock, so the two captures show the same pose.
            compose.mainClock.advanceTimeBy(384)
            val plain = compose.onNodeWithTag("plain").captureToImage().toPixelMap()
            val frozen = compose.onNodeWithTag("frozen").captureToImage().toPixelMap()
            assertEquals(plain.width, frozen.width)
            assertEquals(plain.height, frozen.height)

            // Require a blue ice wash over at least 5% of the target. A change to the
            // plum container tone, a glyph or a few antialiased edge pixels is insufficient.
            var icyPixels = 0
            for (y in 0 until frozen.height) {
                for (x in 0 until frozen.width) {
                    val ice = frozen[x, y]
                    if (ice.blue > ice.red + 0.06f && ice.blue > plain[x, y].blue + 0.10f) icyPixels++
                }
            }
            val area = frozen.width * frozen.height
            assertTrue("rose=$rose, stage=$next, icy pixels=$icyPixels/$area", icyPixels >= area * 0.05f)
        }

        checkStage(ConnectionButtonStage.Connecting)
        checkStage(ConnectionButtonStage.Waiting)
        checkStage(ConnectionButtonStage.Reconnecting)
    }
}
