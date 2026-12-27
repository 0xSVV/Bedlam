package ru.shapovalov.bedlam

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import ru.shapovalov.bedlam.core.latency.LatencyResult
import ru.shapovalov.bedlam.feature.dashboard.ui.ConnectionHero
import ru.shapovalov.bedlam.feature.dashboard.ui.WinterParticles
import ru.shapovalov.bedlam.ui.theme.BedlamTheme
import ru.shapovalov.hysteria.ConnectionState

@RunWith(AndroidJUnit4::class)
class WinterParticlesTest {
    @get:Rule val compose = createComposeRule()

    @Test
    fun frostMovesAcrossTheBackground() {
        compose.mainClock.autoAdvance = false
        compose.setContent {
            BedlamTheme {
                Box(
                    Modifier.size(272.dp, 280.dp).background(Color.Black).testTag("field"),
                    contentAlignment = Alignment.Center,
                ) {
                    WinterParticles(fireworks = false, modifier = Modifier.matchParentSize())
                    Box(Modifier.size(100.dp).background(Color.Red))
                }
            }
        }

        val field = compose.onNodeWithTag("field")
        compose.mainClock.advanceTimeBy(800)
        val before = field.captureToImage().toPixelMap()
        compose.mainClock.advanceTimeBy(800)
        val after = field.captureToImage().toPixelMap()
        val moved = IntArray(3)
        for (y in 0 until before.height) {
            for (x in 0 until before.width) {
                if (before[x, y] != after[x, y]) moved[3 * y / before.height]++
                // The center fifth lies entirely inside the opaque foreground in both frames.
                if (x in before.width * 2 / 5 until before.width * 3 / 5 &&
                    y in before.height * 2 / 5 until before.height * 3 / 5
                ) {
                    assertEquals(Color.Red, before[x, y])
                    assertEquals(Color.Red, after[x, y])
                }
            }
        }
        assertTrue("Expected motion above, beside and below content: ${moved.toList()}", moved.all { it > 20 })
    }

    @Test
    fun midnightKeepsFiringIndependentlyOfSnow() {
        compose.mainClock.autoAdvance = false
        compose.setContent {
            BedlamTheme {
                Column(Modifier.background(Color.Black)) {
                    val field = Modifier.size(240.dp, 120.dp)
                    WinterParticles(false, field.testTag("snow"))
                    WinterParticles(true, field.testTag("midnight"))
                }
            }
        }

        fun burstPixels(centerX: Float, centerY: Float): Set<Int> {
            // Same seed, size and test clock. Subtract the snow to isolate the fireworks.
            val snow = compose.onNodeWithTag("snow").captureToImage().toPixelMap().buffer
            val frame = compose.onNodeWithTag("midnight").captureToImage().toPixelMap()
            val x = (frame.width * centerX).toInt()
            val y = (frame.height * centerY).toInt()
            val r = frame.width / 120
            for (dx in -r..r) for (dy in -r..r) {
                assertEquals("The burst center should stay clear", Color.Black, frame[x + dx, y + dy])
            }
            val midnight = frame.buffer
            // A hole cleared in the snowfall alone must not count as a visible burst.
            val black = Color.Black.toArgb()
            return snow.indices.filterTo(mutableSetOf()) { snow[it] == black && midnight[it] != black }
        }
        compose.mainClock.advanceTimeBy(480)
        val first = burstPixels(0.15f, 0.32f)
        compose.mainClock.advanceTimeBy(400)
        burstPixels(0.15f, 0.32f)
        compose.mainClock.advanceTimeBy(800)
        val second = burstPixels(0.85f, 0.56f)
        assertTrue("A burst was missing", first.size > 20 && second.size > 20)
        assertTrue("The firework did not move", (second - first).size > 20)
    }

    @Test
    fun testingProfilesKeepsTheIdleButtonFrozenEvenWhenChecksFail() {
        var latency by mutableStateOf<LatencyResult>(LatencyResult.Idle)
        compose.mainClock.autoAdvance = false
        compose.setContent {
            BedlamTheme {
                ConnectionHero(
                    connectionState = ConnectionState.Disconnected(),
                    connectedSinceMillis = null,
                    hasActiveProfile = true,
                    activeLatency = latency,
                    roseButton = false,
                    seasonalDetails = true,
                    pendingSwitchName = null,
                    onToggle = {},
                    onConfirmSwitch = {},
                    onCancelSwitch = {},
                    onOpenSession = {},
                )
            }
        }
        val button = compose.onNodeWithContentDescription("Connect")
        compose.mainClock.advanceTimeBy(600)
        val initial = button.captureToImage().toPixelMap().buffer
        for (result in listOf(LatencyResult.Measuring, LatencyResult.TimedOut, LatencyResult.ConnectionFailed)) {
            compose.runOnIdle { latency = result }
            compose.mainClock.advanceTimeBy(600)
            assertArrayEquals(initial, button.captureToImage().toPixelMap().buffer)
        }
    }
}
