package ru.shapovalov.bedlam.ui.theme

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.currentStateAsState
import kotlin.math.PI

/** Read the phase in draw, never in composition or cache setup. */
@Composable
internal fun rememberSeasonalPhase(turnMillis: Int = 6_000): State<Float> {
    val lifecycle by LocalLifecycleOwner.current.lifecycle.currentStateAsState()
    if (LocalInspectionMode.current || !lifecycle.isAtLeast(Lifecycle.State.STARTED)) {
        return rememberUpdatedState(0f)
    }
    // InfiniteTransition follows the system duration scale and suspends at zero.
    return rememberInfiniteTransition(label = "seasonal-details").animateFloat(
        initialValue = 0f,
        targetValue = (2 * PI).toFloat(),
        animationSpec = infiniteRepeatable(tween(durationMillis = turnMillis, easing = LinearEasing)),
        label = "seasonal-phase",
    )
}
