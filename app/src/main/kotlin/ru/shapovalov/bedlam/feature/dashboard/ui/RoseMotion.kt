package ru.shapovalov.bedlam.feature.dashboard.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.withInfiniteAnimationFrameNanos
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.MotionDurationScale
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.roundToInt

internal enum class ConnectionButtonStage(val roseOpenness: Float, val waveMillis: Int = 0) {
    Idle(0f),
    Connecting(0.56f, 2_600),
    Waiting(0.43f, 4_800),
    Connected(1f),
    Reconnecting(0.27f, 3_200),
    Failed(0f);

    val isLoading get() = waveMillis != 0
}

internal const val LongConnectionDelayMillis = 8_000L

// This effect exists only during an initial dial. Leaving it cancels the delay,
// so an old attempt cannot change the label or the icon on a later one.
@Composable
internal fun rememberDialStage(): ConnectionButtonStage {
    var takingLonger by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        delay(LongConnectionDelayMillis)
        takingLonger = true
    }
    return if (takingLonger) ConnectionButtonStage.Waiting else ConnectionButtonStage.Connecting
}

/**
 * The tunnel owns the last part of the bloom. A slow handshake can hold a living,
 * half-open flower indefinitely, but only a successful connection opens the heart.
 * Both values are read in the draw phase. Retargeting keeps the current pose.
 */
internal class RoseMotion(initial: ConnectionButtonStage) {
    private val bloom = Animatable(initial.roseOpenness)
    val openness get() = bloom.value

    var phase by mutableFloatStateOf(0f)
        private set

    var motionDisabled by mutableStateOf(false)
        private set

    suspend fun moveTo(stage: ConnectionButtonStage) = coroutineScope {
        val scale = currentCoroutineContext()[MotionDurationScale]
        motionDisabled = scale?.scaleFactor == 0f
        if (bloom.value != stage.roseOpenness) {
            if (motionDisabled) {
                bloom.snapTo(stage.roseOpenness)
            } else {
                val distance = abs(bloom.value - stage.roseOpenness)
                val duration = when (stage) {
                    ConnectionButtonStage.Idle, ConnectionButtonStage.Failed -> 190 + 300 * distance
                    ConnectionButtonStage.Waiting, ConnectionButtonStage.Reconnecting -> 350 + 400 * distance
                    ConnectionButtonStage.Connecting -> 360 + 740 * distance
                    ConnectionButtonStage.Connected -> 380 + 540 * distance
                }
                launch {
                    bloom.animateTo(stage.roseOpenness, tween(duration.roundToInt(), easing = FastOutSlowInEasing))
                }
            }
        }
        if (stage.isLoading) {
            val periodNanos = stage.waveMillis * 1_000_000f
            var lastFrame = 0L
            while (true) {
                if (scale != null && scale.scaleFactor == 0f) {
                    motionDisabled = true
                    snapshotFlow { scale.scaleFactor }.first { it > 0f }
                    motionDisabled = false
                    lastFrame = 0L
                }
                val time = withInfiniteAnimationFrameNanos { it }
                val speed = scale?.scaleFactor ?: 1f
                if (lastFrame != 0L && speed > 0f) {
                    val delta = (time - lastFrame).coerceIn(0L, 80_000_000L)
                    phase = (phase + delta * Turn / (periodNanos * speed)) % Turn
                }
                lastFrame = time
            }
        }
    }

    private companion object {
        const val Turn = (2 * PI).toFloat()
    }
}
