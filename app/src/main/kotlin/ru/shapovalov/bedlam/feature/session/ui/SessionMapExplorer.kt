package ru.shapovalov.bedlam.feature.session.ui

import android.graphics.Paint
import android.graphics.Typeface
import android.text.TextPaint
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.exponentialDecay
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.gestures.calculateCentroidSize
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.MotionDurationScale
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.input.pointer.PointerInputScope
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFontFamilyResolver
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontSynthesis
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.util.lerp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import ru.shapovalov.bedlam.R
import ru.shapovalov.bedlam.feature.session.domain.model.MapLabelKind
import ru.shapovalov.bedlam.feature.session.domain.model.WorldMapData
import ru.shapovalov.bedlam.feature.session.domain.model.WorldMapLabel
import java.util.Locale
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.ln
import kotlin.math.pow
import kotlin.math.roundToInt

private const val VectorDetailZoomThreshold = 2.8f
private const val BaseWorldTextureSizePx = 1600
private const val ExplorerRoseSpinMs = 14_000
private const val CameraAnimationDurationMs = 240
private const val MapRevealDurationMs = 380
private const val FineGraticuleZoomThreshold = 3.0f
private const val FineGraticuleStepDeg = 10
private const val FineGraticuleDivisions = 360 / FineGraticuleStepDeg
private const val CoarseGraticuleStepDeg = 20
private const val CoarseGraticuleDivisions = 360 / CoarseGraticuleStepDeg
private const val MinVisibleRingScreenSizePx = 1.75f
private const val FlingFrictionMultiplier = 2.4f
private const val MinFlingSpeedPxPerSec = 120f
private const val DoubleTapTimeoutMs = 280L
private const val LabelZoomOutRecomputeRatio = 0.985f
private const val LabelZoomInRecomputeRatio = 1.04f

private val MapRevealEasing = CubicBezierEasing(0.2f, 0f, 0f, 1f)

private val FineExplorerLatitudesY: FloatArray = FloatArray(17) { idx ->
    projectToMercator(latitude = -80.0 + idx * FineGraticuleStepDeg, longitude = 0.0).y
}
private val CoarseExplorerLatitudesY: FloatArray = FloatArray(9) { idx ->
    projectToMercator(latitude = -80.0 + idx * CoarseGraticuleStepDeg, longitude = 0.0).y
}

@Stable
private class SessionMapCameraState(
    initialX: Float,
    initialY: Float,
    initialZoom: Float,
    initialCanvasSize: IntSize,
    private val scope: CoroutineScope,
) {
    var zoom by mutableFloatStateOf(initialZoom)
    var centerX by mutableFloatStateOf(initialX)
    var centerY by mutableFloatStateOf(initialY)
    var canvasSize: IntSize = initialCanvasSize
    var motionEnabled: Boolean = true

    private var activeMotionJob: Job? = null

    fun snapshot(): MapCameraSnapshot = MapCameraSnapshot(centerX = centerX, centerY = centerY, zoom = zoom)

    fun snapTo(target: MapCameraSnapshot) {
        zoom = target.zoom
        centerX = target.centerX
        centerY = target.centerY
    }

    fun cancelMotion() {
        activeMotionJob?.cancel()
        activeMotionJob = null
    }

    fun applyImmediate(factor: Float, focalPoint: Offset, pan: Offset = Offset.Zero) {
        cancelMotion()
        val next = applyCameraTransform(
            current = snapshot(),
            widthPx = canvasSize.width.toFloat(),
            heightPx = canvasSize.height.toFloat(),
            zoomFactor = factor,
            focalX = focalPoint.x,
            focalY = focalPoint.y,
            panX = pan.x,
            panY = pan.y,
        )
        zoom = next.zoom
        centerX = next.centerX
        centerY = next.centerY
    }

    fun animateZoomAround(factor: Float, focalPoint: Offset) {
        val w = canvasSize.width.toFloat()
        val h = canvasSize.height.toFloat()
        if (w <= 0f || h <= 0f) return
        cancelMotion()
        val start = snapshot()
        val targetZoom = (start.zoom * factor).coerceIn(MAP_EXPLORER_MIN_ZOOM, MAP_EXPLORER_MAX_ZOOM)
        val actualFactor = (targetZoom / start.zoom).toDouble()
        if (abs(actualFactor - 1.0) < 1e-4) return

        if (!motionEnabled) {
            val end = applyCameraTransform(
                current = start,
                widthPx = w,
                heightPx = h,
                zoomFactor = actualFactor.toFloat(),
                focalX = focalPoint.x,
                focalY = focalPoint.y,
            )
            zoom = end.zoom
            centerX = end.centerX
            centerY = end.centerY
            return
        }

        // Interpolate zoom exponentially while re-anchoring around focalPoint every frame so the
        // tapped/centered point never drifts in an arc during the animation.
        activeMotionJob = scope.launch {
            val anim = Animatable(0f)
            anim.animateTo(
                targetValue = 1f,
                animationSpec = tween(durationMillis = CameraAnimationDurationMs, easing = FastOutSlowInEasing),
            ) {
                val currentFactor = actualFactor.pow(value.toDouble()).toFloat()
                val next = applyCameraTransform(
                    current = start,
                    widthPx = canvasSize.width.toFloat(),
                    heightPx = canvasSize.height.toFloat(),
                    zoomFactor = currentFactor,
                    focalX = focalPoint.x,
                    focalY = focalPoint.y,
                )
                zoom = next.zoom
                centerX = next.centerX
                centerY = next.centerY
            }
        }
    }

    fun animateTo(target: MapCameraSnapshot) {
        cancelMotion()
        val start = snapshot()
        val dx = shortestNormalizedDeltaX(start.centerX, target.centerX)
        val dy = target.centerY - start.centerY
        val targetZoom = target.zoom.coerceIn(MAP_EXPLORER_MIN_ZOOM, MAP_EXPLORER_MAX_ZOOM)
        if (abs(dx) < 1e-6f && abs(dy) < 1e-6f && abs(targetZoom - start.zoom) < 1e-4f) return

        val clampedTarget = MapCameraSnapshot(
            centerX = wrapNormalizedX(target.centerX),
            centerY = target.centerY,
            zoom = targetZoom,
        )

        if (!motionEnabled) {
            val w = canvasSize.width.toFloat()
            val h = canvasSize.height.toFloat()
            snapTo(interpolateCameraFlight(start, clampedTarget, t = 1f, widthPx = w, heightPx = h))
            return
        }

        val zoomLogDist = abs(ln((targetZoom / start.zoom).toDouble())).toFloat()
        val panDist = hypot(dx, dy)
        val durationMs = (240f + zoomLogDist * 110f + panDist * 300f)
            .roundToInt()
            .coerceIn(240, 560)

        activeMotionJob = scope.launch {
            val anim = Animatable(0f)
            anim.animateTo(
                targetValue = 1f,
                animationSpec = tween(durationMillis = durationMs, easing = MapRevealEasing),
            ) {
                val w = canvasSize.width.toFloat()
                val h = canvasSize.height.toFloat()
                snapTo(interpolateCameraFlight(start, clampedTarget, t = value, widthPx = w, heightPx = h))
            }
        }
    }

    fun fling(velocityX: Float, velocityY: Float) {
        if (!motionEnabled) return
        val speed = hypot(velocityX, velocityY)
        if (speed < MinFlingSpeedPxPerSec) return
        val w = canvasSize.width.toFloat()
        val h = canvasSize.height.toFloat()
        if (w <= 0f || h <= 0f) return

        cancelMotion()
        val decaySpec = exponentialDecay<Float>(frictionMultiplier = FlingFrictionMultiplier)
        val dirX = velocityX / speed
        val dirY = velocityY / speed
        activeMotionJob = scope.launch {
            val distance = Animatable(0f)
            var lastDist = 0f
            distance.animateDecay(initialVelocity = speed, animationSpec = decaySpec) {
                val step = value - lastDist
                lastDist = value
                val currentScale = canvasSize.width.toFloat() * zoom
                if (currentScale > 0f) {
                    centerX = wrapNormalizedX(centerX - (dirX * step) / currentScale)
                    centerY = clampExplorerCenterY(
                        rawCenterY = centerY - (dirY * step) / currentScale,
                        scale = currentScale,
                        heightPx = canvasSize.height.toFloat(),
                    )
                }
            }
        }
    }
}

@Stable
internal class SessionMapExplorerAssets(
    val ringPaths: Array<Path>?,
    val labelBoundsPx: FloatArray?,
)

@Composable
internal fun rememberSessionMapExplorerAssets(mapData: WorldMapData?): SessionMapExplorerAssets {
    val typography = MaterialTheme.typography
    val density = LocalDensity.current
    val fontFamilyResolver = LocalFontFamilyResolver.current

    val countryTextStyle = remember(typography) { explorerCountryTextStyle(typography) }
    val capitalTextStyle = remember(typography) { explorerCapitalTextStyle(typography) }
    val cityTextStyle = remember(typography) { explorerCityTextStyle(typography) }

    val countryTypeface = remember(fontFamilyResolver, countryTextStyle) {
        fontFamilyResolver.resolve(
            fontFamily = countryTextStyle.fontFamily,
            fontWeight = countryTextStyle.fontWeight ?: FontWeight.Normal,
            fontStyle = countryTextStyle.fontStyle ?: FontStyle.Normal,
            fontSynthesis = countryTextStyle.fontSynthesis ?: FontSynthesis.All,
        )
    }.value as? Typeface
    val capitalTypeface = remember(fontFamilyResolver, capitalTextStyle) {
        fontFamilyResolver.resolve(
            fontFamily = capitalTextStyle.fontFamily,
            fontWeight = capitalTextStyle.fontWeight ?: FontWeight.Normal,
            fontStyle = capitalTextStyle.fontStyle ?: FontStyle.Normal,
            fontSynthesis = capitalTextStyle.fontSynthesis ?: FontSynthesis.All,
        )
    }.value as? Typeface
    val cityTypeface = remember(fontFamilyResolver, cityTextStyle) {
        fontFamilyResolver.resolve(
            fontFamily = cityTextStyle.fontFamily,
            fontWeight = cityTextStyle.fontWeight ?: FontWeight.Normal,
            fontStyle = cityTextStyle.fontStyle ?: FontStyle.Normal,
            fontSynthesis = cityTextStyle.fontSynthesis ?: FontSynthesis.All,
        )
    }.value as? Typeface

    val assets by produceState(
        initialValue = SessionMapExplorerAssets(ringPaths = null, labelBoundsPx = null),
        mapData,
        countryTextStyle,
        capitalTextStyle,
        cityTextStyle,
        countryTypeface,
        capitalTypeface,
        cityTypeface,
        density,
    ) {
        if (mapData == null) {
            value = SessionMapExplorerAssets(ringPaths = null, labelBoundsPx = null)
            return@produceState
        }
        value = withContext(Dispatchers.Default) {
            SessionMapExplorerAssets(
                ringPaths = mapData.buildExplorerRingPaths(),
                labelBoundsPx = if (mapData.labels.isNotEmpty()) {
                    measureAllWorldLabelBounds(
                        labels = mapData.labels,
                        countryStyle = countryTextStyle,
                        capitalStyle = capitalTextStyle,
                        cityStyle = cityTextStyle,
                        countryTypeface = countryTypeface,
                        capitalTypeface = capitalTypeface,
                        cityTypeface = cityTypeface,
                        density = density,
                    )
                } else {
                    null
                },
            )
        }
    }
    return assets
}

private fun explorerCountryTextStyle(typography: androidx.compose.material3.Typography): TextStyle =
    typography.labelSmall.copy(
        fontSize = 9.sp,
        lineHeight = 11.sp,
        letterSpacing = 0.85.sp,
        fontWeight = FontWeight.Medium,
    )

private fun explorerCapitalTextStyle(typography: androidx.compose.material3.Typography): TextStyle =
    typography.labelSmall.copy(
        fontSize = 10.5.sp,
        lineHeight = 12.5.sp,
        letterSpacing = 0.1.sp,
        fontWeight = FontWeight.Medium,
    )

private fun explorerCityTextStyle(typography: androidx.compose.material3.Typography): TextStyle =
    typography.labelSmall.copy(
        fontSize = 9.5.sp,
        lineHeight = 11.5.sp,
        letterSpacing = 0.1.sp,
        fontWeight = FontWeight.Normal,
    )

/**
 * Fullscreen interactive offline world map with inertial pan, focal pinch-to-zoom, double-tap
 * zoom, zoom buttons, and recenter control.
 *
 * Uses a hybrid two-tier renderer for smooth 120 FPS interaction:
 * - Low zoom (`< 2.8x`): background-rendered `1600x1600` world texture (1–2 GPU quads).
 * - High zoom (`>= 2.8x`): frustum + LOD culled per-ring vector paths with two-pass opaque borders.
 */
@Composable
internal fun SessionMapExplorer(
    mapData: WorldMapData?,
    markerLatitude: Double?,
    markerLongitude: Double?,
    isOpen: Boolean,
    sourceBoundsInParent: Rect?,
    parentSize: IntSize,
    onRequestClose: () -> Unit,
    onDismissed: () -> Unit,
    modifier: Modifier = Modifier,
    precomputedRingPaths: Array<Path>? = null,
    precomputedLabelBoundsPx: FloatArray? = null,
    sharedRosePhase: State<Float>? = null,
    locationLabel: String? = null,
    lastCheckedText: String? = null,
    onRetry: (() -> Unit)? = null,
    retryEnabled: Boolean = true,
) {
    val colorScheme = MaterialTheme.colorScheme
    val typography = MaterialTheme.typography
    val density = LocalDensity.current
    val layoutDirection = LocalLayoutDirection.current
    val scope = rememberCoroutineScope()
    val isDark = colorScheme.surface.luminance() < 0.5f

    val oceanColor = if (isDark) colorScheme.surfaceContainerLowest else colorScheme.surfaceContainerHigh
    val landColor = if (isDark) colorScheme.surfaceContainerHigh else colorScheme.surfaceContainerLowest
    val borderColor = lerp(landColor, colorScheme.outlineVariant, if (isDark) 0.65f else 0.72f)
    val graticuleColor = colorScheme.outlineVariant.copy(alpha = if (isDark) 0.22f else 0.30f)
    val countryLabelColor = colorScheme.onSurfaceVariant.copy(alpha = if (isDark) 0.62f else 0.64f)
    val capitalLabelColor = colorScheme.onSurface.copy(alpha = 0.86f)
    val cityLabelColor = colorScheme.onSurfaceVariant.copy(alpha = 0.82f)
    val cityDotColor = colorScheme.onSurfaceVariant.copy(alpha = 0.72f)
    val labelShadowColor = landColor.copy(alpha = 0.90f)
    val roseColor = colorScheme.primary

    val countryTextStyle = remember(typography) { explorerCountryTextStyle(typography) }
    val capitalTextStyle = remember(typography) { explorerCapitalTextStyle(typography) }
    val cityTextStyle = remember(typography) { explorerCityTextStyle(typography) }

    val markerPoint = remember(markerLatitude, markerLongitude) {
        if (markerLatitude != null && markerLongitude != null &&
            markerLatitude.isFinite() && markerLongitude.isFinite()
        ) {
            projectToMercator(markerLatitude, markerLongitude)
        } else {
            null
        }
    }

    val cardSnapshot = remember(markerLatitude, markerLongitude, sourceBoundsInParent, parentSize) {
        if (markerLatitude != null && markerLongitude != null &&
            markerLatitude.isFinite() && markerLongitude.isFinite() &&
            sourceBoundsInParent != null &&
            sourceBoundsInParent.width > 0f && sourceBoundsInParent.height > 0f &&
            parentSize.width > 0 && parentSize.height > 0
        ) {
            computeCardCameraSnapshot(
                latitude = markerLatitude,
                longitude = markerLongitude,
                cardLeftPx = sourceBoundsInParent.left,
                cardTopPx = sourceBoundsInParent.top,
                cardWidthPx = sourceBoundsInParent.width,
                cardHeightPx = sourceBoundsInParent.height,
                fullWidthPx = parentSize.width.toFloat(),
                fullHeightPx = parentSize.height.toFloat(),
            )
        } else if (markerPoint != null) {
            MapCameraSnapshot(
                centerX = markerPoint.x,
                centerY = markerPoint.y,
                zoom = MAP_EXPLORER_DEFAULT_ZOOM,
            )
        } else {
            MapCameraSnapshot(centerX = 0.5f, centerY = 0.45f, zoom = 1.2f)
        }
    }

    // Preserve user pan/zoom across background SessionInfo refreshes while starting on the exact
    // framing of the Session card so the reveal opens seamlessly in place.
    val camera = remember(scope) {
        SessionMapCameraState(
            initialX = cardSnapshot.centerX,
            initialY = cardSnapshot.centerY,
            initialZoom = cardSnapshot.zoom,
            initialCanvasSize = parentSize,
            scope = scope,
        )
    }

    var hasUserMoved by remember { mutableStateOf(false) }
    var lastSettledMarker by remember { mutableStateOf(markerPoint) }
    var hasPendingNewLocation by remember { mutableStateOf(false) }

    LaunchedEffect(markerPoint) {
        if (markerPoint == null) {
            hasPendingNewLocation = false
            return@LaunchedEffect
        }
        val prev = lastSettledMarker
        if (prev != null && prev != markerPoint) {
            if (hasUserMoved) {
                hasPendingNewLocation = true
            } else {
                camera.animateTo(
                    MapCameraSnapshot(
                        centerX = markerPoint.x,
                        centerY = markerPoint.y,
                        zoom = camera.zoom.coerceAtLeast(MAP_EXPLORER_DEFAULT_ZOOM),
                    ),
                )
            }
        }
        lastSettledMarker = markerPoint
    }

    val revealProgress = remember {
        val hasSource = sourceBoundsInParent != null &&
            sourceBoundsInParent.width > 0f && sourceBoundsInParent.height > 0f &&
            parentSize.width > 0 && parentSize.height > 0
        Animatable(if (hasSource) 0f else 1f)
    }
    val currentCardSnapshot by rememberUpdatedState(cardSnapshot)
    val currentOnDismissed by rememberUpdatedState(onDismissed)
    val currentIsOpen by rememberUpdatedState(isOpen)

    LaunchedEffect(isOpen) {
        if (isOpen) {
            revealProgress.animateTo(
                targetValue = 1f,
                animationSpec = tween(durationMillis = MapRevealDurationMs, easing = MapRevealEasing),
            )
        } else {
            camera.cancelMotion()
            val closeStart = camera.snapshot()
            val closeTarget = currentCardSnapshot
            val startProgress = revealProgress.value.coerceAtLeast(1e-4f)
            val w = camera.canvasSize.width.toFloat().takeIf { it > 0f } ?: parentSize.width.toFloat()
            val h = camera.canvasSize.height.toFloat().takeIf { it > 0f } ?: parentSize.height.toFloat()
            revealProgress.animateTo(
                targetValue = 0f,
                animationSpec = tween(durationMillis = MapRevealDurationMs, easing = MapRevealEasing),
            ) {
                if (w > 0f && h > 0f) {
                    val closeT = (1f - value / startProgress).coerceIn(0f, 1f)
                    camera.snapTo(
                        interpolateCameraFlight(
                            start = closeStart,
                            target = closeTarget,
                            t = closeT,
                            widthPx = w,
                            heightPx = h,
                        ),
                    )
                }
            }
            if (!currentIsOpen) {
                currentOnDismissed()
            }
        }
    }

    val ringPaths = precomputedRingPaths ?: remember(mapData) { mapData?.buildExplorerRingPaths() }

    val worldBaseBitmap by produceState<ImageBitmap?>(
        initialValue = null,
        mapData,
        landColor,
        borderColor,
        density,
        layoutDirection,
    ) {
        if (mapData == null) {
            value = null
            return@produceState
        }
        value = withContext(Dispatchers.Default) {
            renderBaseWorldBitmap(
                mapData = mapData,
                landColor = landColor,
                borderColor = borderColor,
                density = density,
                layoutDirection = layoutDirection,
            )
        }
    }

    val textMeasurer = rememberTextMeasurer(cacheSize = 256)
    val labelLayoutCache = remember(mapData, countryTextStyle, capitalTextStyle, cityTextStyle) {
        arrayOfNulls<TextLayoutResult>(mapData?.labels?.size ?: 0)
    }

    val fontFamilyResolver = LocalFontFamilyResolver.current
    val countryTypeface = remember(fontFamilyResolver, countryTextStyle) {
        fontFamilyResolver.resolve(
            fontFamily = countryTextStyle.fontFamily,
            fontWeight = countryTextStyle.fontWeight ?: FontWeight.Normal,
            fontStyle = countryTextStyle.fontStyle ?: FontStyle.Normal,
            fontSynthesis = countryTextStyle.fontSynthesis ?: FontSynthesis.All,
        )
    }.value as? Typeface
    val capitalTypeface = remember(fontFamilyResolver, capitalTextStyle) {
        fontFamilyResolver.resolve(
            fontFamily = capitalTextStyle.fontFamily,
            fontWeight = capitalTextStyle.fontWeight ?: FontWeight.Normal,
            fontStyle = capitalTextStyle.fontStyle ?: FontStyle.Normal,
            fontSynthesis = capitalTextStyle.fontSynthesis ?: FontSynthesis.All,
        )
    }.value as? Typeface
    val cityTypeface = remember(fontFamilyResolver, cityTextStyle) {
        fontFamilyResolver.resolve(
            fontFamily = cityTextStyle.fontFamily,
            fontWeight = cityTextStyle.fontWeight ?: FontWeight.Normal,
            fontStyle = cityTextStyle.fontStyle ?: FontStyle.Normal,
            fontSynthesis = cityTextStyle.fontSynthesis ?: FontSynthesis.All,
        )
    }.value as? Typeface

    val fallbackLabelBounds by produceState<FloatArray?>(
        initialValue = precomputedLabelBoundsPx,
        mapData,
        precomputedLabelBoundsPx,
        countryTextStyle,
        capitalTextStyle,
        cityTextStyle,
        countryTypeface,
        capitalTypeface,
        cityTypeface,
        density,
    ) {
        if (precomputedLabelBoundsPx != null) {
            value = precomputedLabelBoundsPx
            return@produceState
        }
        val labels = mapData?.labels
        if (labels.isNullOrEmpty()) {
            value = null
            return@produceState
        }
        value = withContext(Dispatchers.Default) {
            measureAllWorldLabelBounds(
                labels = labels,
                countryStyle = countryTextStyle,
                capitalStyle = capitalTextStyle,
                cityStyle = cityTextStyle,
                countryTypeface = countryTypeface,
                capitalTypeface = capitalTypeface,
                cityTypeface = cityTypeface,
                density = density,
            )
        }
    }
    val worldLabelBounds = precomputedLabelBoundsPx ?: fallbackLabelBounds

    val isPreview = LocalInspectionMode.current
    var motionEnabled by remember { mutableStateOf(true) }
    LaunchedEffect(Unit) {
        val motionScale = currentCoroutineContext()[MotionDurationScale] ?: return@LaunchedEffect
        snapshotFlow { motionScale.scaleFactor > 0f }.collect { motionEnabled = it }
    }
    SideEffect {
        camera.motionEnabled = motionEnabled
    }
    val rosePhase = sharedRosePhase ?: if (motionEnabled && !isPreview) {
        rememberInfiniteTransition(label = "explorer-rose").animateFloat(
            initialValue = 0f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = ExplorerRoseSpinMs, easing = LinearEasing),
                repeatMode = RepeatMode.Restart,
            ),
            label = "explorer-rose-phase",
        )
    } else {
        null
    }

    val cardTopCornerRadiusPx = with(density) { 20.dp.toPx() }
    val currentSourceBounds by rememberUpdatedState(sourceBoundsInParent)
    val closeButtonFocusRequester = remember { FocusRequester() }
    LaunchedEffect(isOpen) {
        if (isOpen) {
            try {
                closeButtonFocusRequester.requestFocus()
            } catch (_: Exception) {
                // Close button not attached yet.
            }
        }
    }
    val mapCanvasCd = if (!locationLabel.isNullOrBlank()) {
        stringResource(R.string.session_map_cd, locationLabel)
    } else {
        stringResource(R.string.session_map_explorer_cd)
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .graphicsLayer {
                val p = revealProgress.value.coerceIn(0f, 1f)
                val src = currentSourceBounds
                if (p < 0.999f) {
                    if (src != null && src.width > 0f && src.height > 0f) {
                        clip = true
                        alpha = 1f
                        shape = MapRevealClipShape(
                            sourceRect = src,
                            progress = p,
                            sourceTopCornerRadiusPx = cardTopCornerRadiusPx,
                        )
                    } else {
                        clip = false
                        alpha = p
                        shape = RectangleShape
                    }
                } else {
                    clip = false
                    alpha = 1f
                    shape = RectangleShape
                }
            }
            .onSizeChanged { camera.canvasSize = it },
    ) {
        // Isolated RenderNode #1: Hybrid bitmap/vector map + stable GPU-atlas labels.
        // Pointer input is attached here (below floating button overlays) so tapping zoom, back,
        // or recenter buttons never triggers map touch cancellation or double-tap gestures.
        Spacer(
            modifier = Modifier
                .fillMaxSize()
                .semantics { contentDescription = mapCanvasCd }
                .pointerInput(camera) {
                    detectMapCameraGestures(
                        onTouchStart = { if (currentIsOpen) camera.cancelMotion() },
                        onTransform = { centroid, pan, gestureZoom ->
                            if (currentIsOpen) {
                                hasUserMoved = true
                                camera.applyImmediate(factor = gestureZoom, focalPoint = centroid, pan = pan)
                            }
                        },
                        onFling = { vx, vy -> if (currentIsOpen) camera.fling(vx, vy) },
                        onDoubleTap = { tapOffset ->
                            if (currentIsOpen) {
                                hasUserMoved = true
                                val factor = if (camera.zoom >= 12f) {
                                    MAP_EXPLORER_DEFAULT_ZOOM / camera.zoom
                                } else {
                                    2.2f
                                }
                                camera.animateZoomAround(factor = factor, focalPoint = tapOffset)
                            }
                        },
                    )
                }
                .graphicsLayer()
                .drawWithCache {
                    val graticuleStrokePx = 0.5.dp.toPx()
                    val borderWidthPx = 0.75.dp.toPx()
                    val cityDotRadiusPx = 1.75.dp.toPx()
                    val cityDotRingRadiusPx = 2.5.dp.toPx()
                    val cityDotTextGapPx = 3.5.dp.toPx()
                    val textShadowOffsetPx = 0.85.dp.toPx()
                    val pinKeepOutPx = 12.dp.toPx()
                    val labelPlacementConfig = WorldLabelPlacementConfig(
                        labelGapPx = 10.dp.toPx(),
                        pinKeepOutHorizontalPx = pinKeepOutPx,
                        pinKeepOutTopPx = pinKeepOutPx,
                        pinKeepOutBottomPx = pinKeepOutPx,
                        pinNearbyThresholdPx = 13.dp.toPx(),
                        cityDotRadiusPx = cityDotRadiusPx,
                        cityDotTextGapPx = cityDotTextGapPx,
                    )
                    val worldLabelScratch = WorldLabelPlacementScratch(512)
                    var cachedBoundsPx: FloatArray? = null
                    var cachedMarkerPoint: MercatorPoint? = null
                    var cachedPlacementScale = -1f

                    var cachedStrokeScale = -1f
                    var cachedBorderStroke = Stroke(width = 1f, join = StrokeJoin.Bevel)
                    var visibleRingIndices = IntArray(128)

                    onDrawBehind {
                        val w = size.width
                        val h = size.height
                        if (w <= 0f || h <= 0f) return@onDrawBehind

                        val currentZoom = camera.zoom
                        val currentCenterX = camera.centerX
                        val currentCenterY = camera.centerY
                        val scale = w * currentZoom
                        val translateX = w / 2f - currentCenterX * scale
                        val translateY = computeExplorerTranslateY(currentCenterY, scale, h)
                        val copyOffsets = computeWorldCopyOffsets(translateX, scale, w)

                        clipRect {
                            drawRect(color = oceanColor)

                            // 1. Subtle lat/lon graticule lines (10° grid at >= 3x matches card map).
                            val useFineGraticule = currentZoom >= FineGraticuleZoomThreshold
                            val latitudesY = if (useFineGraticule) FineExplorerLatitudesY else CoarseExplorerLatitudesY
                            val lonDivisions = if (useFineGraticule) FineGraticuleDivisions else CoarseGraticuleDivisions
                            for (latY in latitudesY) {
                                val sy = translateY + latY * scale
                                if (sy in 0f..h) {
                                    drawLine(
                                        color = graticuleColor,
                                        start = Offset(0f, sy),
                                        end = Offset(w, sy),
                                        strokeWidth = graticuleStrokePx,
                                    )
                                }
                            }
                            val minNormX = -translateX / scale
                            val maxNormX = (w - translateX) / scale
                            val firstStep = ceil((minNormX * lonDivisions).toDouble()).toInt()
                            val lastStep = floor((maxNormX * lonDivisions).toDouble()).toInt()
                            for (step in firstStep..lastStep) {
                                val sx = translateX + (step.toFloat() / lonDivisions) * scale
                                if (sx in 0f..w) {
                                    drawLine(
                                        color = graticuleColor,
                                        start = Offset(sx, 0f),
                                        end = Offset(sx, h),
                                        strokeWidth = graticuleStrokePx,
                                    )
                                }
                            }

                            // 2. Hybrid land rendering: pre-rasterized world texture at low zoom
                            // drawn with sub-pixel float transforms to stay locked to labels/dots,
                            // and two-pass frustum + LOD culled vector rings at high zoom.
                            val baseBmp = worldBaseBitmap
                            if (baseBmp != null && currentZoom < VectorDetailZoomThreshold) {
                                val texScale = scale / baseBmp.width.toFloat()
                                for (copy in copyOffsets) {
                                    withTransform({
                                        translate(left = translateX + copy * scale, top = translateY)
                                        scale(scaleX = texScale, scaleY = texScale, pivot = Offset.Zero)
                                    }) {
                                        drawImage(
                                            image = baseBmp,
                                            dstOffset = IntOffset.Zero,
                                            filterQuality = FilterQuality.Medium,
                                        )
                                    }
                                }
                            } else if (mapData != null && ringPaths != null) {
                                if (cachedStrokeScale != scale) {
                                    cachedStrokeScale = scale
                                    cachedBorderStroke = Stroke(
                                        width = borderWidthPx / scale,
                                        join = StrokeJoin.Bevel,
                                    )
                                }
                                val bounds = mapData.ringBounds
                                val visMinY = -translateY / scale
                                val visMaxY = (h - translateY) / scale
                                val minSpanNorm = MinVisibleRingScreenSizePx / scale

                                for (copy in copyOffsets) {
                                    val copyTx = translateX + copy * scale
                                    val visMinX = -copyTx / scale
                                    val visMaxX = (w - copyTx) / scale

                                    var visibleCount = 0
                                    for (ringIdx in ringPaths.indices) {
                                        val b = ringIdx * 4
                                        val rMinX = bounds[b]
                                        val rMinY = bounds[b + 1]
                                        val rMaxX = bounds[b + 2]
                                        val rMaxY = bounds[b + 3]
                                        if (rMaxX < visMinX || rMinX > visMaxX ||
                                            rMaxY < visMinY || rMinY > visMaxY
                                        ) {
                                            continue
                                        }
                                        if ((rMaxX - rMinX) < minSpanNorm &&
                                            (rMaxY - rMinY) < minSpanNorm
                                        ) {
                                            continue
                                        }
                                        if (visibleCount == visibleRingIndices.size) {
                                            visibleRingIndices = visibleRingIndices.copyOf(visibleCount * 2)
                                        }
                                        visibleRingIndices[visibleCount++] = ringIdx
                                    }

                                    if (visibleCount > 0) {
                                        withTransform({
                                            translate(left = copyTx, top = translateY)
                                            scale(scaleX = scale, scaleY = scale, pivot = Offset.Zero)
                                        }) {
                                            for (i in 0 until visibleCount) {
                                                drawPath(
                                                    path = ringPaths[visibleRingIndices[i]],
                                                    color = landColor,
                                                )
                                            }
                                            for (i in 0 until visibleCount) {
                                                drawPath(
                                                    path = ringPaths[visibleRingIndices[i]],
                                                    color = borderColor,
                                                    style = cachedBorderStroke,
                                                )
                                            }
                                        }
                                    }
                                }
                            }

                            // 3. Viewport-independent world-space cartographic labels:
                            // collision is solved once globally per zoom tier (never per viewport),
                            // so panning/flinging never pops or cascades labels near screen edges.
                            val boundsPx = worldLabelBounds
                            if (mapData != null && mapData.labels.isNotEmpty() && boundsPx != null) {
                                val needsRecompute = cachedBoundsPx !== boundsPx ||
                                    cachedMarkerPoint != markerPoint ||
                                    cachedPlacementScale <= 0f ||
                                    scale < cachedPlacementScale * LabelZoomOutRecomputeRatio ||
                                    scale > cachedPlacementScale * LabelZoomInRecomputeRatio
                                if (needsRecompute) {
                                    placeWorldMapLabels(
                                        labels = mapData.labels,
                                        labelBoundsPx = boundsPx,
                                        scale = scale,
                                        pinNormX = markerPoint?.x ?: 0f,
                                        pinNormY = markerPoint?.y ?: 0f,
                                        hasPin = markerPoint != null,
                                        config = labelPlacementConfig,
                                        scratch = worldLabelScratch,
                                    )
                                    cachedBoundsPx = boundsPx
                                    cachedMarkerPoint = markerPoint
                                    cachedPlacementScale = scale
                                }

                                val labels = mapData.labels
                                val placedIndices = worldLabelScratch.placedIndices
                                val placedNearPin = worldLabelScratch.placedNearPin
                                val placedCount = worldLabelScratch.placedCount
                                val pinNormX = markerPoint?.x ?: 0f
                                val pinScreenY = if (markerPoint != null) {
                                    translateY + markerPoint.y * scale
                                } else {
                                    0f
                                }
                                val cityOffsetPx = cityDotRadiusPx + cityDotTextGapPx

                                for (i in 0 until placedCount) {
                                    val labelIndex = placedIndices[i]
                                    val label = labels[labelIndex]
                                    val nearPin = placedNearPin[i] && markerPoint != null
                                    val bw = boundsPx[labelIndex * 2]
                                    val bh = boundsPx[labelIndex * 2 + 1]

                                    val anchorY = if (nearPin) pinScreenY else translateY + label.y * scale
                                    val halfH = bh * 0.5f
                                    if (anchorY + halfH <= 0f || anchorY - halfH >= h) continue

                                    val isCountry = label.kind == MapLabelKind.Country
                                    for (copy in copyOffsets) {
                                        val sx = translateX + (label.x + copy) * scale
                                        val approxLeft: Float
                                        val approxRight: Float
                                        val pinCopyX: Float
                                        if (isCountry) {
                                            approxLeft = sx - bw * 0.5f
                                            approxRight = approxLeft + bw
                                            pinCopyX = 0f
                                        } else if (nearPin) {
                                            val rawDx = pinNormX - label.x
                                            val wrappedDx = when {
                                                rawDx > 0.5f -> rawDx - 1f
                                                rawDx < -0.5f -> rawDx + 1f
                                                else -> rawDx
                                            }
                                            pinCopyX = sx + wrappedDx * scale
                                            approxLeft = pinCopyX + pinKeepOutPx
                                            approxRight = approxLeft + bw
                                        } else {
                                            approxLeft = sx - cityDotRingRadiusPx
                                            approxRight = sx + cityOffsetPx + bw
                                            pinCopyX = 0f
                                        }
                                        if (approxRight <= 0f || approxLeft >= w) continue

                                        val layout = labelLayoutCache[labelIndex] ?: run {
                                            val displayText = if (isCountry) {
                                                label.name.uppercase(Locale.ROOT)
                                            } else {
                                                label.name
                                            }
                                            val style = when (label.kind) {
                                                MapLabelKind.Country -> countryTextStyle
                                                MapLabelKind.Capital -> capitalTextStyle
                                                MapLabelKind.City -> cityTextStyle
                                            }
                                            textMeasurer.measure(
                                                text = displayText,
                                                style = style,
                                                maxLines = 1,
                                                softWrap = false,
                                            ).also { labelLayoutCache[labelIndex] = it }
                                        }

                                        if (!isCountry && !nearPin) {
                                            val dotCenter = Offset(sx, anchorY)
                                            drawCircle(
                                                color = labelShadowColor,
                                                radius = cityDotRingRadiusPx,
                                                center = dotCenter,
                                            )
                                            drawCircle(
                                                color = cityDotColor,
                                                radius = cityDotRadiusPx,
                                                center = dotCenter,
                                            )
                                        }

                                        val textLeft = when {
                                            isCountry -> sx - layout.size.width * 0.5f
                                            nearPin -> pinCopyX + pinKeepOutPx
                                            else -> sx + cityOffsetPx
                                        }
                                        val textTop = anchorY - layout.size.height * 0.5f
                                        val textColor = when (label.kind) {
                                            MapLabelKind.Country -> countryLabelColor
                                            MapLabelKind.Capital -> capitalLabelColor
                                            MapLabelKind.City -> cityLabelColor
                                        }
                                        drawText(
                                            textLayoutResult = layout,
                                            color = labelShadowColor,
                                            topLeft = Offset(
                                                textLeft + textShadowOffsetPx,
                                                textTop + textShadowOffsetPx,
                                            ),
                                        )
                                        drawText(
                                            textLayoutResult = layout,
                                            color = textColor,
                                            topLeft = Offset(textLeft, textTop),
                                        )
                                    }
                                }
                            }
                        }
                    }
                },
        )

        // Isolated RenderNode #2: Spinning rose marker overlay.
        if (markerPoint != null) {
            Spacer(
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer()
                    .drawWithCache {
                        val roseResources = RoseMarkerResources(outerRadiusPx = 9.5.dp.toPx())
                        onDrawBehind {
                            val w = size.width
                            val h = size.height
                            if (w <= 0f || h <= 0f) return@onDrawBehind

                            val scale = w * camera.zoom
                            val translateX = w / 2f - camera.centerX * scale
                            val translateY = computeExplorerTranslateY(camera.centerY, scale, h)
                            val copyOffsets = computeWorldCopyOffsets(translateX, scale, w)
                            val markerY = translateY + markerPoint.y * scale

                            clipRect {
                                val phase = rosePhase?.value
                                for (copy in copyOffsets) {
                                    val markerX = translateX + (markerPoint.x + copy) * scale
                                    if (markerX in -48f..(w + 48f) && markerY in -48f..(h + 48f)) {
                                        drawRoseLocationMarker(
                                            center = Offset(markerX, markerY),
                                            resources = roseResources,
                                            color = roseColor,
                                            phase = phase,
                                        )
                                    }
                                }
                            }
                        }
                    },
            )
        }

        // Floating controls overlay fades in as the map reveals and fades out as it collapses.
        Box(
            modifier = Modifier
                .fillMaxSize()
                .windowInsetsPadding(WindowInsets.safeDrawing)
                .graphicsLayer {
                    alpha = ((revealProgress.value - 0.35f) / 0.65f).coerceIn(0f, 1f)
                },
        ) {
            // Top-left floating close button (distinct name from parent screen Back).
            SessionFloatingCircleButton(
                onClick = onRequestClose,
                iconRes = R.drawable.ic_arrow_back,
                contentDescription = stringResource(R.string.session_map_close_cd),
                enabled = isOpen,
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .focusRequester(closeButtonFocusRequester)
                    .padding(16.dp),
            )

            if (markerPoint == null) {
                Surface(
                    shape = RoundedCornerShape(999.dp),
                    color = colorScheme.surfaceContainerHigh.copy(alpha = 0.94f),
                    tonalElevation = 2.dp,
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .padding(top = 16.dp, start = 76.dp, end = 16.dp),
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                        modifier = Modifier.padding(start = 14.dp, end = 6.dp, top = 4.dp, bottom = 4.dp),
                    ) {
                        Text(
                            text = stringResource(R.string.session_map_location_unavailable),
                            style = typography.labelLarge,
                            color = colorScheme.onSurface,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false),
                        )
                        if (onRetry != null) {
                            TextButton(onClick = onRetry, enabled = isOpen && retryEnabled) {
                                Text(stringResource(R.string.session_action_retry))
                            }
                        }
                    }
                }
            }

            // Right-center floating zoom controls as two separate circular buttons (isolated from
            // SessionMapExplorer composition so zoom-limit state changes never recompose the map).
            SessionMapZoomButtons(
                camera = camera,
                enabled = isOpen,
                onUserZoom = { hasUserMoved = true },
                modifier = Modifier
                    .align(Alignment.CenterEnd)
                    .padding(end = 16.dp),
            )

            // Bottom-start subtle location + freshness pill or "Show new location" chip when panned.
            if (markerPoint != null) {
                if (hasPendingNewLocation) {
                    AssistChip(
                        onClick = {
                            hasPendingNewLocation = false
                            hasUserMoved = false
                            camera.animateTo(
                                MapCameraSnapshot(
                                    centerX = markerPoint.x,
                                    centerY = markerPoint.y,
                                    zoom = camera.zoom.coerceAtLeast(MAP_EXPLORER_DEFAULT_ZOOM),
                                ),
                            )
                        },
                        enabled = isOpen,
                        label = {
                            Text(
                                text = stringResource(R.string.session_map_show_new_location),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        },
                        modifier = Modifier
                            .align(Alignment.BottomStart)
                            .padding(start = 16.dp, end = 80.dp, bottom = 16.dp),
                    )
                } else if (!locationLabel.isNullOrBlank()) {
                    val pillText = if (!lastCheckedText.isNullOrBlank()) {
                        stringResource(R.string.session_map_freshness_pill, locationLabel, lastCheckedText)
                    } else {
                        locationLabel
                    }
                    Surface(
                        shape = RoundedCornerShape(999.dp),
                        color = colorScheme.surfaceContainerLow.copy(alpha = 0.92f),
                        tonalElevation = 2.dp,
                        modifier = Modifier
                            .align(Alignment.BottomStart)
                            .padding(start = 16.dp, end = 80.dp, bottom = 20.dp),
                    ) {
                        Text(
                            text = pillText,
                            style = typography.labelMedium,
                            color = colorScheme.onSurface,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                        )
                    }
                }
            }

            // Bottom-right recenter button: flies smoothly to the marker at maximum zoom.
            if (markerPoint != null) {
                SessionFloatingCircleButton(
                    onClick = {
                        hasPendingNewLocation = false
                        hasUserMoved = false
                        camera.animateTo(
                            MapCameraSnapshot(
                                centerX = markerPoint.x,
                                centerY = markerPoint.y,
                                zoom = MAP_EXPLORER_MAX_ZOOM,
                            ),
                        )
                    },
                    iconRes = R.drawable.ic_my_location,
                    contentDescription = stringResource(R.string.session_map_recenter_cd),
                    enabled = isOpen,
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(16.dp),
                )
            }
        }
    }
}

@Composable
internal fun SessionFloatingCircleButton(
    onClick: () -> Unit,
    iconRes: Int,
    contentDescription: String,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    shadowElevation: Dp = 0.dp,
) {
    val colorScheme = MaterialTheme.colorScheme
    Surface(
        onClick = onClick,
        modifier = modifier.size(48.dp),
        enabled = enabled,
        shape = CircleShape,
        color = colorScheme.surfaceContainerLow.copy(alpha = 0.92f),
        tonalElevation = 2.dp,
        shadowElevation = shadowElevation,
    ) {
        Box(contentAlignment = Alignment.Center) {
            Icon(
                painter = painterResource(iconRes),
                contentDescription = contentDescription,
                tint = if (enabled) {
                    colorScheme.onSurface
                } else {
                    colorScheme.onSurface.copy(alpha = 0.38f)
                },
            )
        }
    }
}

@Composable
private fun SessionMapZoomButtons(
    camera: SessionMapCameraState,
    enabled: Boolean,
    onUserZoom: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val canZoomIn by remember(camera) {
        derivedStateOf { camera.zoom < MAP_EXPLORER_MAX_ZOOM - 0.01f }
    }
    val canZoomOut by remember(camera) {
        derivedStateOf { camera.zoom > MAP_EXPLORER_MIN_ZOOM + 0.01f }
    }

    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        SessionFloatingCircleButton(
            onClick = {
                onUserZoom()
                val mid = Offset(camera.canvasSize.width / 2f, camera.canvasSize.height / 2f)
                camera.animateZoomAround(factor = 1.6f, focalPoint = mid)
            },
            iconRes = R.drawable.ic_add,
            contentDescription = stringResource(R.string.session_map_zoom_in_cd),
            enabled = enabled && canZoomIn,
        )

        SessionFloatingCircleButton(
            onClick = {
                onUserZoom()
                val mid = Offset(camera.canvasSize.width / 2f, camera.canvasSize.height / 2f)
                camera.animateZoomAround(factor = 1f / 1.6f, focalPoint = mid)
            },
            iconRes = R.drawable.ic_remove,
            contentDescription = stringResource(R.string.session_map_zoom_out_cd),
            enabled = enabled && canZoomOut,
        )
    }
}

private data class MapRevealClipShape(
    val sourceRect: Rect,
    val progress: Float,
    val sourceTopCornerRadiusPx: Float,
) : Shape {
    override fun createOutline(
        size: Size,
        layoutDirection: LayoutDirection,
        density: Density,
    ): Outline {
        val left = lerp(sourceRect.left, 0f, progress)
        val top = lerp(sourceRect.top, 0f, progress)
        val right = lerp(sourceRect.right, size.width, progress)
        val bottom = lerp(sourceRect.bottom, size.height, progress)
        val topRadius = lerp(sourceTopCornerRadiusPx, 0f, progress)
        val corner = CornerRadius(topRadius, topRadius)
        return Outline.Rounded(
            RoundRect(
                left = left,
                top = top,
                right = right,
                bottom = bottom,
                topLeftCornerRadius = corner,
                topRightCornerRadius = corner,
                bottomRightCornerRadius = CornerRadius.Zero,
                bottomLeftCornerRadius = CornerRadius.Zero,
            ),
        )
    }
}

/**
 * Unified map gesture handler supporting simultaneous pan + focal pinch-to-zoom, single-finger
 * inertial fling decay, and double-tap zoom without competing pointer recognizers.
 */
private suspend fun PointerInputScope.detectMapCameraGestures(
    onTouchStart: () -> Unit,
    onTransform: (centroid: Offset, pan: Offset, zoom: Float) -> Unit,
    onFling: (velocityX: Float, velocityY: Float) -> Unit,
    onDoubleTap: (Offset) -> Unit,
) {
    val touchSlop = viewConfiguration.touchSlop
    val doubleTapSlop = touchSlop * 4f
    var lastTapTimeMs = 0L
    var lastTapPos = Offset.Unspecified

    awaitEachGesture {
        val firstDown = awaitFirstDown(requireUnconsumed = true)
        onTouchStart()

        var pastSlop = false
        var multiTouchSeen = false
        var canceled = false
        var zoomAccum = 1f
        var panAccum = Offset.Zero
        val velocityTracker = VelocityTracker()
        velocityTracker.addPosition(firstDown.uptimeMillis, firstDown.position)

        var lastUpTimeMs = firstDown.uptimeMillis
        var lastUpPos = firstDown.position

        do {
            val event = awaitPointerEvent()
            if (event.changes.any { it.isConsumed }) {
                canceled = true
                break
            }

            val pressedCount = event.changes.count { it.pressed }
            if (pressedCount > 1) {
                multiTouchSeen = true
            }

            val zoomChange = event.calculateZoom()
            val panChange = event.calculatePan()

            if (!pastSlop) {
                zoomAccum *= zoomChange
                panAccum += panChange
                val centroidSize = event.calculateCentroidSize(useCurrent = false)
                val zoomMotion = abs(1f - zoomAccum) * centroidSize
                val panMotion = panAccum.getDistance()
                if (zoomMotion > touchSlop || panMotion > touchSlop) {
                    pastSlop = true
                }
            }

            if (pastSlop && (zoomChange != 1f || panChange != Offset.Zero)) {
                val centroid = event.calculateCentroid(useCurrent = false)
                if (centroid != Offset.Unspecified) {
                    onTransform(centroid, panChange, zoomChange)
                }
                if (pressedCount == 1 && !multiTouchSeen) {
                    val active = event.changes.firstOrNull { it.pressed }
                    if (active != null) {
                        velocityTracker.addPosition(active.uptimeMillis, active.position)
                    }
                }
                event.changes.forEach { change ->
                    if (change.positionChanged()) change.consume()
                }
            }

            if (pressedCount == 0) {
                val released = event.changes.firstOrNull()
                if (released != null) {
                    lastUpTimeMs = released.uptimeMillis
                    lastUpPos = released.position
                }
            }
        } while (event.changes.any { it.pressed })

        if (canceled) return@awaitEachGesture

        if (pastSlop && !multiTouchSeen) {
            val velocity = velocityTracker.calculateVelocity()
            onFling(velocity.x, velocity.y)
        } else if (!pastSlop && !multiTouchSeen) {
            val dt = lastUpTimeMs - lastTapTimeMs
            if (lastTapPos != Offset.Unspecified &&
                dt in 1L..DoubleTapTimeoutMs &&
                (lastUpPos - lastTapPos).getDistance() <= doubleTapSlop
            ) {
                onDoubleTap(lastUpPos)
                lastTapTimeMs = 0L
                lastTapPos = Offset.Unspecified
            } else {
                lastTapTimeMs = lastUpTimeMs
                lastTapPos = lastUpPos
            }
        }
    }
}

private fun renderBaseWorldBitmap(
    mapData: WorldMapData,
    landColor: Color,
    borderColor: Color,
    density: Density,
    layoutDirection: LayoutDirection,
): ImageBitmap {
    val texSize = BaseWorldTextureSizePx
    val bitmap = ImageBitmap(texSize, texSize)
    val fullPath = Path().apply {
        fillType = PathFillType.NonZero
        for (ringIndex in 0 until mapData.ringCount) {
            val start = mapData.ringOffsets[ringIndex]
            val end = mapData.ringOffsets[ringIndex + 1]
            if (end - start < 6) continue
            moveTo(mapData.coords[start], mapData.coords[start + 1])
            var i = start + 2
            while (i < end) {
                lineTo(mapData.coords[i], mapData.coords[i + 1])
                i += 2
            }
            close()
        }
    }
    val borderStroke = Stroke(
        width = 1.25f / texSize,
        join = StrokeJoin.Bevel,
    )
    CanvasDrawScope().draw(
        density = density,
        layoutDirection = layoutDirection,
        canvas = Canvas(bitmap),
        size = Size(texSize.toFloat(), texSize.toFloat()),
    ) {
        withTransform({
            scale(scaleX = texSize.toFloat(), scaleY = texSize.toFloat(), pivot = Offset.Zero)
        }) {
            drawPath(path = fullPath, color = landColor)
            drawPath(path = fullPath, color = borderColor, style = borderStroke)
        }
    }
    return bitmap
}

internal fun WorldMapData.buildExplorerRingPaths(): Array<Path> = Array(ringCount) { ringIndex ->
    Path().apply {
        fillType = PathFillType.NonZero
        val start = ringOffsets[ringIndex]
        val end = ringOffsets[ringIndex + 1]
        if (end - start >= 6) {
            moveTo(coords[start], coords[start + 1])
            var i = start + 2
            while (i < end) {
                lineTo(coords[i], coords[i + 1])
                i += 2
            }
            close()
        }
    }
}

internal fun measureAllWorldLabelBounds(
    labels: List<WorldMapLabel>,
    countryStyle: TextStyle,
    capitalStyle: TextStyle,
    cityStyle: TextStyle,
    countryTypeface: Typeface?,
    capitalTypeface: Typeface?,
    cityTypeface: Typeface?,
    density: Density,
): FloatArray {
    fun buildPaint(style: TextStyle, tf: Typeface?): TextPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
        typeface = tf ?: Typeface.DEFAULT
        textSize = with(density) { style.fontSize.toPx() }
        if (style.letterSpacing.isSp && style.fontSize.isSp && style.fontSize.value > 0f) {
            letterSpacing = style.letterSpacing.value / style.fontSize.value
        }
    }

    val countryPaint = buildPaint(countryStyle, countryTypeface)
    val capitalPaint = buildPaint(capitalStyle, capitalTypeface)
    val cityPaint = buildPaint(cityStyle, cityTypeface)

    val countryHeight = with(density) { countryStyle.lineHeight.toPx() }.coerceAtLeast(countryPaint.textSize)
    val capitalHeight = with(density) { capitalStyle.lineHeight.toPx() }.coerceAtLeast(capitalPaint.textSize)
    val cityHeight = with(density) { cityStyle.lineHeight.toPx() }.coerceAtLeast(cityPaint.textSize)

    val bounds = FloatArray(labels.size * 2)
    for (i in labels.indices) {
        val label = labels[i]
        val text: String
        val paint: TextPaint
        val height: Float
        when (label.kind) {
            MapLabelKind.Country -> {
                text = label.name.uppercase(Locale.ROOT)
                paint = countryPaint
                height = countryHeight
            }

            MapLabelKind.Capital -> {
                text = label.name
                paint = capitalPaint
                height = capitalHeight
            }

            MapLabelKind.City -> {
                text = label.name
                paint = cityPaint
                height = cityHeight
            }
        }
        // 4% horizontal cushion guarantees collision widths stay >= Compose TextMeasurer layout
        // width across variable-font kerning and sub-pixel hinting.
        bounds[i * 2] = ceil(paint.measureText(text) * 1.04f)
        bounds[i * 2 + 1] = ceil(height)
    }
    return bounds
}
