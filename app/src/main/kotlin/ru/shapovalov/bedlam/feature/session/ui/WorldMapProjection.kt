package ru.shapovalov.bedlam.feature.session.ui

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.ln
import kotlin.math.tan

internal const val MAX_MERCATOR_LATITUDE: Double = 85.05112877980659
internal const val DEFAULT_VISIBLE_LONGITUDE_SPAN_DEGREES: Double = 34.0

/**
 * Normalized Web Mercator coordinate in `[0f, 1f] x [0f, 1f]`.
 */
internal data class MercatorPoint(
    val x: Float,
    val y: Float,
)

/**
 * Affine camera framing for rendering the normalized `[0..1]` world map onto a canvas of size
 * `(widthPx, heightPx)`, including which horizontal world copies intersect the viewport for
 * seamless antimeridian (`±180°`) wrapping.
 */
internal data class MapViewport(
    val scale: Float,
    val translateX: Float,
    val translateY: Float,
    val pinX: Float,
    val pinY: Float,
    val worldCopyOffsets: List<Float>,
)

/**
 * Projects WGS84 `(latitude, longitude)` in degrees into normalized Web Mercator `[0f, 1f]`.
 */
internal fun projectToMercator(latitude: Double, longitude: Double): MercatorPoint {
    val x = if (longitude.isFinite()) {
        ((longitude + 180.0) / 360.0).toFloat().coerceIn(0f, 1f)
    } else {
        0.5f
    }
    val y = if (latitude.isFinite()) {
        val clampedLat = latitude.coerceIn(-MAX_MERCATOR_LATITUDE, MAX_MERCATOR_LATITUDE)
        val latRad = Math.toRadians(clampedLat)
        ((1.0 - ln(tan(latRad) + 1.0 / cos(latRad)) / PI) / 2.0).toFloat().coerceIn(0f, 1f)
    } else {
        0.5f
    }
    return MercatorPoint(x = x, y = y)
}

/**
 * Computes the regional viewport transform centered on `(latitude, longitude)` with vertical pole
 * clamping and horizontal dateline wrapping.
 */
internal fun computeMapViewport(
    latitude: Double,
    longitude: Double,
    canvasWidthPx: Float,
    canvasHeightPx: Float,
    visibleLongitudeSpanDegrees: Double = DEFAULT_VISIBLE_LONGITUDE_SPAN_DEGREES,
): MapViewport {
    if (canvasWidthPx <= 0f || canvasHeightPx <= 0f || visibleLongitudeSpanDegrees <= 0.0) {
        return MapViewport(
            scale = 0f,
            translateX = 0f,
            translateY = 0f,
            pinX = 0f,
            pinY = 0f,
            worldCopyOffsets = emptyList(),
        )
    }

    val pin = projectToMercator(latitude = latitude, longitude = longitude)
    val scale = (canvasWidthPx / (visibleLongitudeSpanDegrees / 360.0)).toFloat()

    val pinX = canvasWidthPx / 2f
    val translateX = pinX - pin.x * scale

    val rawTranslateY = canvasHeightPx / 2f - pin.y * scale
    val translateY = if (scale >= canvasHeightPx) {
        rawTranslateY.coerceIn(canvasHeightPx - scale, 0f)
    } else {
        (canvasHeightPx - scale) / 2f
    }
    val pinY = translateY + pin.y * scale
    val worldCopyOffsets = computeWorldCopyOffsets(
        translateX = translateX,
        scale = scale,
        widthPx = canvasWidthPx,
    )

    return MapViewport(
        scale = scale,
        translateX = translateX,
        translateY = translateY,
        pinX = pinX,
        pinY = pinY,
        worldCopyOffsets = worldCopyOffsets,
    )
}
