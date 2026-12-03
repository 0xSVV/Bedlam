package ru.shapovalov.bedlam.feature.session.ui

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.MotionDurationScale
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.currentCoroutineContext
import ru.shapovalov.bedlam.R
import ru.shapovalov.bedlam.feature.session.domain.model.MapLabelKind
import ru.shapovalov.bedlam.feature.session.domain.model.WorldMapData
import java.util.Locale
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.roundToInt

internal val SessionLocationMapHeight = 148.dp

private const val RoseCycleDurationMs = 14_000
private const val GraticuleStepDegrees = 10
private const val GraticuleLongitudeDivisions = 360 / GraticuleStepDegrees

private const val DarkBorderAlpha = 0.65f
private const val LightBorderAlpha = 0.72f
private const val DarkGraticuleAlpha = 0.22f
private const val LightGraticuleAlpha = 0.30f
private const val DarkCountryLabelAlpha = 0.56f
private const val LightCountryLabelAlpha = 0.58f
private const val CapitalLabelAlpha = 0.80f
private const val CityLabelAlpha = 0.78f
private const val CityDotAlpha = 0.68f
private const val LabelHaloAlpha = 0.86f

private val GraticuleStrokeWidth = 0.5.dp
private val BorderStrokeWidth = 0.75.dp
private val LabelHaloStrokeWidth = 2.5.dp
private val LabelEdgePadding = 8.dp
private val LabelMinGap = 5.dp
private val RoseOuterRadius = 9.5.dp
private val PinKeepOutRadius = 11.5.dp
private val PinNearbyThreshold = 12.dp
private val CityDotRadius = 1.75.dp
private val CityDotRingThickness = 0.75.dp
private val CityDotTextGap = 3.5.dp

private val GraticuleLatitudesY: FloatArray = FloatArray(17) { index ->
    projectToMercator(latitude = -80.0 + index * GraticuleStepDegrees, longitude = 0.0).y
}

@Composable
internal fun SessionLocationMap(
    latitude: Double,
    longitude: Double,
    locationLabel: String?,
    mapData: WorldMapData?,
    modifier: Modifier = Modifier,
    sharedRosePhase: State<Float>? = null,
    onClick: (() -> Unit)? = null,
) {
    val colorScheme = MaterialTheme.colorScheme
    val typography = MaterialTheme.typography
    val isDark = colorScheme.surface.luminance() < 0.5f

    val oceanColor = if (isDark) colorScheme.surfaceContainerLowest else colorScheme.surfaceContainerHigh
    val landColor = if (isDark) colorScheme.surfaceContainerHigh else colorScheme.surfaceContainerLowest
    val borderColor = lerp(
        landColor,
        colorScheme.outlineVariant,
        if (isDark) DarkBorderAlpha else LightBorderAlpha,
    )
    val graticuleColor = colorScheme.outlineVariant.copy(
        alpha = if (isDark) DarkGraticuleAlpha else LightGraticuleAlpha,
    )
    val countryLabelColor = colorScheme.onSurfaceVariant.copy(
        alpha = if (isDark) DarkCountryLabelAlpha else LightCountryLabelAlpha,
    )
    val capitalLabelColor = colorScheme.onSurface.copy(alpha = CapitalLabelAlpha)
    val cityLabelColor = colorScheme.onSurfaceVariant.copy(alpha = CityLabelAlpha)
    val cityDotColor = colorScheme.onSurfaceVariant.copy(alpha = CityDotAlpha)
    val labelHaloColor = landColor.copy(alpha = LabelHaloAlpha)
    val roseColor = colorScheme.primary

    val countryTextStyle = remember(typography) {
        typography.labelSmall.copy(
            fontSize = 8.5.sp,
            lineHeight = 10.sp,
            letterSpacing = 0.85.sp,
            fontWeight = FontWeight.Medium,
        )
    }
    val capitalTextStyle = remember(typography) {
        typography.labelSmall.copy(
            fontSize = 10.sp,
            lineHeight = 12.sp,
            letterSpacing = 0.1.sp,
            fontWeight = FontWeight.Medium,
        )
    }
    val cityTextStyle = remember(typography) {
        typography.labelSmall.copy(
            fontSize = 9.5.sp,
            lineHeight = 11.5.sp,
            letterSpacing = 0.1.sp,
            fontWeight = FontWeight.Normal,
        )
    }

    val textMeasurer = rememberTextMeasurer(cacheSize = 32)

    val isPreview = LocalInspectionMode.current
    var motionEnabled by remember { mutableStateOf(true) }
    LaunchedEffect(Unit) {
        val motionDurationScale = currentCoroutineContext()[MotionDurationScale] ?: return@LaunchedEffect
        snapshotFlow { motionDurationScale.scaleFactor > 0f }.collect { motionEnabled = it }
    }

    val rosePhase = sharedRosePhase ?: if (motionEnabled && !isPreview) {
        rememberInfiniteTransition(label = "session-location-rose").animateFloat(
            initialValue = 0f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = RoseCycleDurationMs, easing = LinearEasing),
                repeatMode = RepeatMode.Restart,
            ),
            label = "session-location-rose-phase",
        )
    } else {
        null
    }

    val descriptionTarget = remember(locationLabel, latitude, longitude) {
        locationLabel?.trim()?.takeIf { it.isNotEmpty() }
            ?: String.format(Locale.ROOT, "%.4f, %.4f", latitude, longitude)
    }
    val mapContentDescription = stringResource(R.string.session_map_cd, descriptionTarget)
    val exploreMapLabel = stringResource(R.string.session_map_explore)

    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(SessionLocationMapHeight)
            .then(
                if (onClick != null) {
                    Modifier.clickable(
                        onClickLabel = exploreMapLabel,
                        role = Role.Button,
                        onClick = onClick,
                    )
                } else {
                    Modifier
                },
            )
            .semantics { contentDescription = mapContentDescription },
    ) {
        // Static map + label layer: pre-rasterized once into an ImageBitmap using frustum-culled
        // polygons so 120Hz rose animation frames never re-tessellate vector paths or stroked text.
        Spacer(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer()
                .drawWithCache {
                    val bmpWidth = size.width.roundToInt()
                    val bmpHeight = size.height.roundToInt()
                    val cachedBitmap = if (bmpWidth > 0 && bmpHeight > 0) {
                        val viewport = computeMapViewport(
                            latitude = latitude,
                            longitude = longitude,
                            canvasWidthPx = size.width,
                            canvasHeightPx = size.height,
                        )
                        val graticuleStrokePx = GraticuleStrokeWidth.toPx()
                        val borderStroke = if (viewport.scale > 0f) {
                            Stroke(
                                width = BorderStrokeWidth.toPx() / viewport.scale,
                                join = StrokeJoin.Bevel,
                            )
                        } else {
                            null
                        }
                        val labelHaloStroke = Stroke(
                            width = LabelHaloStrokeWidth.toPx(),
                            join = StrokeJoin.Round,
                        )
                        val cityDotRadiusPx = CityDotRadius.toPx()
                        val cityDotRingRadiusPx = (CityDotRadius + CityDotRingThickness).toPx()
                        val placedLabels: List<PlacedMapLabel<TextLayoutResult>> =
                            if (mapData != null && mapData.labels.isNotEmpty() && viewport.scale > 0f) {
                                val keepOutPx = PinKeepOutRadius.toPx()
                                val metrics = LabelPlacementMetrics(
                                    edgePaddingPx = LabelEdgePadding.toPx(),
                                    labelGapPx = LabelMinGap.toPx(),
                                    pinKeepOutHorizontalPx = keepOutPx,
                                    pinKeepOutTopPx = keepOutPx,
                                    pinKeepOutBottomPx = keepOutPx,
                                    pinNearbyThresholdPx = PinNearbyThreshold.toPx(),
                                    cityDotRadiusPx = cityDotRadiusPx,
                                    cityDotTextGapPx = CityDotTextGap.toPx(),
                                )
                                placeMapLabels(
                                    labels = mapData.labels,
                                    viewport = viewport,
                                    canvasWidthPx = size.width,
                                    canvasHeightPx = size.height,
                                    metrics = metrics,
                                ) { _, label ->
                                    val displayText = if (label.kind == MapLabelKind.Country) {
                                        label.name.uppercase(Locale.ROOT)
                                    } else {
                                        label.name
                                    }
                                    val style = when (label.kind) {
                                        MapLabelKind.Country -> countryTextStyle
                                        MapLabelKind.Capital -> capitalTextStyle
                                        MapLabelKind.City -> cityTextStyle
                                    }
                                    val layout = textMeasurer.measure(
                                        text = displayText,
                                        style = style,
                                        maxLines = 1,
                                        softWrap = false,
                                    )
                                    LabelTextBounds(
                                        widthPx = layout.size.width.toFloat(),
                                        heightPx = layout.size.height.toFloat(),
                                    ) to layout
                                }
                            } else {
                                emptyList()
                            }

                        val bitmap = ImageBitmap(bmpWidth, bmpHeight)
                        val drawScope = CanvasDrawScope()
                        drawScope.draw(
                            density = this,
                            layoutDirection = layoutDirection,
                            canvas = Canvas(bitmap),
                            size = Size(bmpWidth.toFloat(), bmpHeight.toFloat()),
                        ) {
                            drawRect(color = oceanColor)
                            if (viewport.scale > 0f) {
                                drawGraticule(
                                    viewport = viewport,
                                    color = graticuleColor,
                                    strokeWidthPx = graticuleStrokePx,
                                )
                                if (mapData != null && borderStroke != null) {
                                    val visMinY = -viewport.translateY / viewport.scale
                                    val visMaxY = (size.height - viewport.translateY) / viewport.scale
                                    for (copyOffset in viewport.worldCopyOffsets) {
                                        val copyTx = viewport.translateX + copyOffset * viewport.scale
                                        val visMinX = -copyTx / viewport.scale
                                        val visMaxX = (size.width - copyTx) / viewport.scale
                                        val visiblePath = mapData.buildVisiblePath(
                                            visMinX = visMinX,
                                            visMinY = visMinY,
                                            visMaxX = visMaxX,
                                            visMaxY = visMaxY,
                                        )
                                        if (!visiblePath.isEmpty) {
                                            withTransform({
                                                translate(left = copyTx, top = viewport.translateY)
                                                scale(
                                                    scaleX = viewport.scale,
                                                    scaleY = viewport.scale,
                                                    pivot = Offset.Zero,
                                                )
                                            }) {
                                                drawPath(path = visiblePath, color = landColor)
                                                drawPath(
                                                    path = visiblePath,
                                                    color = borderColor,
                                                    style = borderStroke,
                                                )
                                            }
                                        }
                                    }
                                }
                                drawPlacedLabels(
                                    placedLabels = placedLabels,
                                    countryColor = countryLabelColor,
                                    capitalColor = capitalLabelColor,
                                    cityColor = cityLabelColor,
                                    cityDotColor = cityDotColor,
                                    haloColor = labelHaloColor,
                                    haloStroke = labelHaloStroke,
                                    cityDotRadiusPx = cityDotRadiusPx,
                                    cityDotRingRadiusPx = cityDotRingRadiusPx,
                                )
                            }
                        }
                        bitmap
                    } else {
                        null
                    }

                    onDrawBehind {
                        if (cachedBitmap != null) {
                            drawImage(cachedBitmap)
                        }
                    }
                },
        )

        // Isolated RenderNode for the spinning vector rose marker: only this tiny 2-path layer
        // invalidates at display refresh rate, leaving the static map bitmap untouched.
        Spacer(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer()
                .drawWithCache {
                    val viewport = computeMapViewport(
                        latitude = latitude,
                        longitude = longitude,
                        canvasWidthPx = size.width,
                        canvasHeightPx = size.height,
                    )
                    val pinCenter = Offset(viewport.pinX, viewport.pinY)
                    val roseResources = RoseMarkerResources(
                        outerRadiusPx = RoseOuterRadius.toPx(),
                    )

                    onDrawBehind {
                        if (viewport.scale <= 0f) return@onDrawBehind
                        clipRect {
                            drawRoseLocationMarker(
                                center = pinCenter,
                                resources = roseResources,
                                color = roseColor,
                                phase = rosePhase?.value,
                            )
                        }
                    }
                },
        )
    }
}

private fun DrawScope.drawPlacedLabels(
    placedLabels: List<PlacedMapLabel<TextLayoutResult>>,
    countryColor: Color,
    capitalColor: Color,
    cityColor: Color,
    cityDotColor: Color,
    haloColor: Color,
    haloStroke: Stroke,
    cityDotRadiusPx: Float,
    cityDotRingRadiusPx: Float,
) {
    for (item in placedLabels) {
        if (item.drawDot) {
            val dotCenter = Offset(item.dotCenterXPx, item.dotCenterYPx)
            drawCircle(
                color = haloColor,
                radius = cityDotRingRadiusPx,
                center = dotCenter,
            )
            drawCircle(
                color = cityDotColor,
                radius = cityDotRadiusPx,
                center = dotCenter,
            )
        }
        val textOffset = Offset(item.textLeftPx, item.textTopPx)
        val textColor = when (item.label.kind) {
            MapLabelKind.Country -> countryColor
            MapLabelKind.Capital -> capitalColor
            MapLabelKind.City -> cityColor
        }
        drawText(
            textLayoutResult = item.payload,
            color = haloColor,
            topLeft = textOffset,
            drawStyle = haloStroke,
        )
        drawText(
            textLayoutResult = item.payload,
            color = textColor,
            topLeft = textOffset,
        )
    }
}

private fun DrawScope.drawGraticule(
    viewport: MapViewport,
    color: Color,
    strokeWidthPx: Float,
) {
    val width = size.width
    val height = size.height
    val scale = viewport.scale

    for (latY in GraticuleLatitudesY) {
        val sy = viewport.translateY + latY * scale
        if (sy in 0f..height) {
            drawLine(
                color = color,
                start = Offset(0f, sy),
                end = Offset(width, sy),
                strokeWidth = strokeWidthPx,
            )
        }
    }

    val minNormX = -viewport.translateX / scale
    val maxNormX = (width - viewport.translateX) / scale
    val firstStep = ceil((minNormX * GraticuleLongitudeDivisions).toDouble()).toInt()
    val lastStep = floor((maxNormX * GraticuleLongitudeDivisions).toDouble()).toInt()
    for (step in firstStep..lastStep) {
        val sx = viewport.translateX + (step.toFloat() / GraticuleLongitudeDivisions) * scale
        if (sx in 0f..width) {
            drawLine(
                color = color,
                start = Offset(sx, 0f),
                end = Offset(sx, height),
                strokeWidth = strokeWidthPx,
            )
        }
    }
}

/**
 * Builds a [Path] containing only polygon rings whose precomputed bounding box intersects the
 * visible normalized Web Mercator rectangle.
 */
internal fun WorldMapData.buildVisiblePath(
    visMinX: Float,
    visMinY: Float,
    visMaxX: Float,
    visMaxY: Float,
): Path = Path().apply {
    fillType = PathFillType.NonZero
    for (ringIndex in 0 until ringCount) {
        val b = ringIndex * 4
        if (ringBounds[b + 2] < visMinX || ringBounds[b] > visMaxX ||
            ringBounds[b + 3] < visMinY || ringBounds[b + 1] > visMaxY
        ) {
            continue
        }
        val start = ringOffsets[ringIndex]
        val end = ringOffsets[ringIndex + 1]
        if (end - start < 6) continue
        moveTo(coords[start], coords[start + 1])
        var i = start + 2
        while (i < end) {
            lineTo(coords[i], coords[i + 1])
            i += 2
        }
        close()
    }
}
