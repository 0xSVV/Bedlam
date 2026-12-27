package ru.shapovalov.bedlam

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertHeightIsEqualTo
import androidx.compose.ui.test.assertWidthIsEqualTo
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import ru.shapovalov.bedlam.feature.dashboard.ui.ConnectionButton
import ru.shapovalov.bedlam.feature.dashboard.ui.ConnectionButtonStage
import ru.shapovalov.bedlam.ui.theme.BedlamTheme

@RunWith(AndroidJUnit4::class)
class RoseBreathingTest {
    @get:Rule val compose = createComposeRule()

    @Test
    fun bothRoseStylesBreatheWithinAFixedTargetThroughoutLoading() {
        var stage by mutableStateOf(ConnectionButtonStage.Connecting)
        val styles = listOf("plain", "frozen")
        compose.mainClock.autoAdvance = false
        compose.setContent {
            BedlamTheme(darkTheme = true) {
                // Start each stage at its settled pose so the initial bloom can't pass this test.
                key(stage) {
                    Column(Modifier.background(Color.Green)) {
                        for (style in styles) {
                            ConnectionButton(
                                stage = stage,
                                roseButton = true,
                                seasonalDetails = style == "frozen",
                                compactHeight = true,
                                onClick = {},
                                modifier = Modifier.testTag(style),
                            )
                        }
                    }
                }
            }
        }

        for (next in ConnectionButtonStage.entries.filter { it.isLoading }) {
            compose.runOnIdle { stage = next }
            val halfCycle = next.waveMillis / 2L
            compose.mainClock.advanceTimeBy(halfCycle / 2)
            val inhale = styles.associateWith(::silhouette)
            compose.mainClock.advanceTimeBy(halfCycle)
            val exhale = styles.associateWith(::silhouette)
            compose.mainClock.advanceTimeBy(halfCycle)
            for (style in styles) {
                val first = inhale.getValue(style)
                val low = exhale.getValue(style)
                val second = silhouette(style)
                assertTrue(
                    "$next $style area, inhale=$first, exhale=$low, next inhale=$second",
                    minOf(first, second) > low * 1.16f,
                )
            }
        }
    }

    // Measure coverage against the green background. Highlights or moving glyphs alone
    // cannot change the measured area of a solid petal.
    private fun silhouette(style: String): Int {
        val pixels = compose.onNodeWithTag(style)
            .assertWidthIsEqualTo(120.dp)
            .assertHeightIsEqualTo(120.dp)
            .captureToImage().toPixelMap()
        var area = 0
        var clipped = false
        for (y in 0 until pixels.height) {
            for (x in 0 until pixels.width) {
                val pixel = pixels[x, y]
                if (pixel.green - maxOf(pixel.red, pixel.blue) > 0.5f) continue
                area++
                if (x == 0 || y == 0 || x == pixels.width - 1 || y == pixels.height - 1) clipped = true
            }
        }
        assertFalse("$style rose reached the edge of its target", clipped)
        return area
    }
}
