package ru.shapovalov.bedlam.feature.dashboard.ui

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import ru.shapovalov.bedlam.testing.FakeFrameClock
import ru.shapovalov.bedlam.testing.FakeMotionDurationScale
import ru.shapovalov.bedlam.testing.FrameIntervalMillis

@OptIn(ExperimentalCoroutinesApi::class)
class RoseMotionTest {
    @Test
    fun `returning to Home shows the actual state on the first frame`() {
        for (stage in ConnectionButtonStage.entries) {
            assertEquals(stage.roseOpenness, RoseMotion(stage).openness)
        }
        assertTrue(ConnectionButtonStage.Reconnecting.roseOpenness < ConnectionButtonStage.Waiting.roseOpenness)
        assertTrue(ConnectionButtonStage.Waiting.roseOpenness < ConnectionButtonStage.Connecting.roseOpenness)
        assertTrue(ConnectionButtonStage.Connecting.roseOpenness < ConnectionButtonStage.Connected.roseOpenness)
    }

    @Test
    fun `a long handshake keeps breathing without ever claiming success`() = runTest {
        val clock = FakeFrameClock()
        val rose = RoseMotion(ConnectionButtonStage.Idle)
        val opening = launch(clock) { rose.moveTo(ConnectionButtonStage.Connecting) }
        advanceTimeBy(LongConnectionDelayMillis)
        opening.cancelAndJoin()
        val previousPhase = rose.phase
        val loop = backgroundScope.launch(clock) { rose.moveTo(ConnectionButtonStage.Waiting) }
        advanceTimeBy(FrameIntervalMillis + 1)
        assertEquals(previousPhase, rose.phase)
        assertTrue(ConnectionButtonStage.Waiting.waveMillis > ConnectionButtonStage.Connecting.waveMillis)
        advanceTimeBy(60_000)
        val phase = rose.phase
        advanceTimeBy(400)
        assertTrue(loop.isActive)
        assertNotEquals(phase, rose.phase)
        assertEquals(ConnectionButtonStage.Waiting.roseOpenness, rose.openness)
        loop.cancelAndJoin()
        launch(clock) { rose.moveTo(ConnectionButtonStage.Failed) }.join()
        assertEquals(0f, rose.openness)
        val frames = clock.frameCount
        advanceTimeBy(1_000)
        assertEquals(frames, clock.frameCount)
    }

    @Test
    fun `a reconnect can recover or fail without restarting the motion`() = runTest {
        for (next in listOf(ConnectionButtonStage.Connected, ConnectionButtonStage.Failed)) {
            val clock = FakeFrameClock()
            val rose = RoseMotion(ConnectionButtonStage.Connected)
            val reconnect = launch(clock) { rose.moveTo(ConnectionButtonStage.Reconnecting) }
            advanceTimeBy(260)
            reconnect.cancelAndJoin()
            val interrupted = rose.openness
            assertTrue(interrupted > ConnectionButtonStage.Reconnecting.roseOpenness && interrupted < 1f)
            val finish = launch(clock) { rose.moveTo(next) }
            advanceTimeBy(FrameIntervalMillis + 1)
            assertEquals(interrupted, rose.openness, 0.001f)
            finish.join()
            assertEquals(next.roseOpenness, rose.openness)
        }
    }

    @Test
    fun `success mid opening retargets from the current pose and comes to rest`() = runTest {
        val clock = FakeFrameClock()
        val rose = RoseMotion(ConnectionButtonStage.Idle)
        val connecting = launch(clock) { rose.moveTo(ConnectionButtonStage.Connecting) }
        advanceTimeBy(300)
        connecting.cancelAndJoin()
        val interrupted = rose.openness
        assertTrue(interrupted > 0f && interrupted < ConnectionButtonStage.Connecting.roseOpenness)
        val connected = launch(clock) { rose.moveTo(ConnectionButtonStage.Connected) }
        advanceTimeBy(FrameIntervalMillis + 1)
        assertEquals(interrupted, rose.openness, 0.001f)
        connected.join()
        assertEquals(1f, rose.openness)
        val frames = clock.frameCount
        advanceTimeBy(60_000)
        assertEquals(frames, clock.frameCount)
    }

    @Test
    fun `losing connectivity partially closes the flower and cancellation folds it to a bud`() = runTest {
        val clock = FakeFrameClock()
        val rose = RoseMotion(ConnectionButtonStage.Connected)
        val recovering = launch(clock) { rose.moveTo(ConnectionButtonStage.Reconnecting) }
        advanceTimeBy(2_000)
        assertEquals(ConnectionButtonStage.Reconnecting.roseOpenness, rose.openness)
        recovering.cancelAndJoin()
        launch(clock) { rose.moveTo(ConnectionButtonStage.Idle) }.join()
        assertEquals(0f, rose.openness)
    }

    @Test
    fun `zero animation scale chooses each pose without requesting a frame or polling`() = runTest {
        val clock = FakeFrameClock()
        val motion = FakeMotionDurationScale(0f)
        val rose = RoseMotion(ConnectionButtonStage.Idle)
        for (stage in ConnectionButtonStage.entries) {
            val job = launch(clock + motion) { rose.moveTo(stage) }
            advanceTimeBy(100)
            val reads = motion.scaleFactorReads
            advanceTimeBy(60_000)
            assertEquals(reads, motion.scaleFactorReads)
            assertEquals(0, clock.frameCount)
            assertTrue(rose.motionDisabled)
            assertEquals(stage.roseOpenness, rose.openness)
            job.cancelAndJoin()
        }
    }

    @Test
    fun `turning off motion mid bloom parks the loop until re-enabled`() = runTest {
        val clock = FakeFrameClock()
        val scale = FakeMotionDurationScale(1f)
        val rose = RoseMotion(ConnectionButtonStage.Idle)
        val loop = backgroundScope.launch(clock + scale) { rose.moveTo(ConnectionButtonStage.Connecting) }
        advanceTimeBy(300)
        scale.changeSystemScale(0f)
        advanceTimeBy(100)
        assertTrue(rose.motionDisabled)
        val frames = clock.frameCount
        val phase = rose.phase
        advanceTimeBy(60_000)
        assertEquals(frames, clock.frameCount)
        assertEquals(ConnectionButtonStage.Connecting.roseOpenness, rose.openness)
        scale.changeSystemScale(1f)
        advanceTimeBy(500)
        assertFalse(rose.motionDisabled)
        assertNotEquals(phase, rose.phase)
        assertTrue(loop.isActive)
    }
}
