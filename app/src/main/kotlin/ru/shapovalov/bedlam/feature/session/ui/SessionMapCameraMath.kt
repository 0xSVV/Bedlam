package ru.shapovalov.bedlam.feature.session.ui

import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.pow

internal const val MAP_EXPLORER_MIN_ZOOM: Float = 1f
internal const val MAP_EXPLORER_MAX_ZOOM: Float = 20f
internal const val MAP_EXPLORER_DEFAULT_ZOOM: Float = 4f

/**
 * Immutable snapshot of an interactive Web Mercator map camera.
 *
 * [centerX] is wrapped into `[0f, 1f)` for seamless horizontal `±180°` panning; [centerY] is
 * clamped within `[0f, 1f]` so the north/south poles never expose blank void when zoomed in.
 */
internal data class MapCameraSnapshot(
    val centerX: Float,
    val centerY: Float,
    val zoom: Float,
)

internal fun wrapNormalizedX(x: Float): Float {
    val wrapped = x - floor(x.toDouble()).toFloat()
    return if (wrapped >= 1f) 0f else wrapped
}

/**
 * Shortest signed horizontal delta from [fromX] to [toX] across the `[0f, 1f)` periodic seam,
 * lying in `[-0.5f, 0.5f]`.
 */
internal fun shortestNormalizedDeltaX(fromX: Float, toX: Float): Float {
    var delta = wrapNormalizedX(toX) - wrapNormalizedX(fromX)
    if (delta > 0.5f) delta -= 1f
    if (delta < -0.5f) delta += 1f
    return delta
}

internal fun computeExplorerTranslateY(
    centerY: Float,
    scale: Float,
    heightPx: Float,
): Float {
    val raw = heightPx / 2f - centerY * scale
    return if (scale >= heightPx) {
        raw.coerceIn(heightPx - scale, 0f)
    } else {
        (heightPx - scale) / 2f
    }
}

internal fun clampExplorerCenterY(
    rawCenterY: Float,
    scale: Float,
    heightPx: Float,
): Float {
    if (scale <= heightPx || scale <= 0f) return 0.5f
    val halfSpan = (heightPx / 2f) / scale
    return rawCenterY.coerceIn(halfSpan, 1f - halfSpan)
}

internal fun computeWorldCopyOffsets(
    translateX: Float,
    scale: Float,
    widthPx: Float,
): List<Float> {
    if (scale <= 0f || widthPx <= 0f) return emptyList()
    val minCopy = floor((-translateX / scale).toDouble()).toInt()
    val maxCopy = ceil(((widthPx - translateX) / scale).toDouble()).toInt() - 1
    return if (minCopy <= maxCopy) {
        List(maxCopy - minCopy + 1) { index -> (minCopy + index).toFloat() }
    } else {
        listOf(0f)
    }
}

/**
 * Computes the next camera snapshot after applying a zoom [zoomFactor] anchored at
 * `(focalX, focalY)` and a translation `(panX, panY)` in screen pixels.
 */
internal fun applyCameraTransform(
    current: MapCameraSnapshot,
    widthPx: Float,
    heightPx: Float,
    zoomFactor: Float,
    focalX: Float,
    focalY: Float,
    panX: Float = 0f,
    panY: Float = 0f,
    minZoom: Float = MAP_EXPLORER_MIN_ZOOM,
    maxZoom: Float = MAP_EXPLORER_MAX_ZOOM,
): MapCameraSnapshot {
    if (widthPx <= 0f || heightPx <= 0f || zoomFactor <= 0f) return current

    val oldScale = widthPx * current.zoom
    val oldTranslateX = widthPx / 2f - current.centerX * oldScale
    val oldTranslateY = computeExplorerTranslateY(current.centerY, oldScale, heightPx)

    val worldX = (focalX - oldTranslateX) / oldScale
    val worldY = (focalY - oldTranslateY) / oldScale

    val newZoom = (current.zoom * zoomFactor).coerceIn(minZoom, maxZoom)
    val newScale = widthPx * newZoom

    val newTranslateX = focalX + panX - worldX * newScale
    val newTranslateY = focalY + panY - worldY * newScale

    val newCenterX = wrapNormalizedX((widthPx / 2f - newTranslateX) / newScale)
    val newCenterY = clampExplorerCenterY(
        rawCenterY = (heightPx / 2f - newTranslateY) / newScale,
        scale = newScale,
        heightPx = heightPx,
    )

    return MapCameraSnapshot(
        centerX = newCenterX,
        centerY = newCenterY,
        zoom = newZoom,
    )
}

/**
 * Computes the fullscreen explorer [MapCameraSnapshot] whose world scale and pin screen position
 * match the regional card map rendered inside `(cardLeftPx, cardTopPx, cardWidthPx, cardHeightPx)`
 * within a fullscreen canvas of `(fullWidthPx, fullHeightPx)`.
 */
internal fun computeCardCameraSnapshot(
    latitude: Double,
    longitude: Double,
    cardLeftPx: Float,
    cardTopPx: Float,
    cardWidthPx: Float,
    cardHeightPx: Float,
    fullWidthPx: Float,
    fullHeightPx: Float,
    visibleLongitudeSpanDegrees: Double = DEFAULT_VISIBLE_LONGITUDE_SPAN_DEGREES,
): MapCameraSnapshot {
    val pin = projectToMercator(latitude = latitude, longitude = longitude)
    if (cardWidthPx <= 0f || cardHeightPx <= 0f || fullWidthPx <= 0f || fullHeightPx <= 0f) {
        return MapCameraSnapshot(centerX = pin.x, centerY = pin.y, zoom = MAP_EXPLORER_DEFAULT_ZOOM)
    }

    val cardViewport = computeMapViewport(
        latitude = latitude,
        longitude = longitude,
        canvasWidthPx = cardWidthPx,
        canvasHeightPx = cardHeightPx,
        visibleLongitudeSpanDegrees = visibleLongitudeSpanDegrees,
    )
    val zoom = (cardViewport.scale / fullWidthPx).coerceIn(MAP_EXPLORER_MIN_ZOOM, MAP_EXPLORER_MAX_ZOOM)
    val effectiveScale = fullWidthPx * zoom
    val pinFullX = cardLeftPx + cardViewport.pinX
    val pinFullY = cardTopPx + cardViewport.pinY

    val centerX = wrapNormalizedX(pin.x + (fullWidthPx / 2f - pinFullX) / effectiveScale)
    val centerY = clampExplorerCenterY(
        rawCenterY = pin.y + (fullHeightPx / 2f - pinFullY) / effectiveScale,
        scale = effectiveScale,
        heightPx = fullHeightPx,
    )
    return MapCameraSnapshot(centerX = centerX, centerY = centerY, zoom = zoom)
}

/**
 * Smoothly interpolates between [start] and [target] at progress [t] in `[0f, 1f]`.
 *
 * Uses exponential zoom interpolation combined with inverse-scale position parameterization so
 * combined pan + zoom flights travel across the globe while zoomed out and settle smoothly onto
 * the destination as they zoom in.
 */
internal fun interpolateCameraFlight(
    start: MapCameraSnapshot,
    target: MapCameraSnapshot,
    t: Float,
    widthPx: Float,
    heightPx: Float,
): MapCameraSnapshot {
    val clampedT = t.coerceIn(0f, 1f)
    val startZoom = start.zoom.coerceIn(MAP_EXPLORER_MIN_ZOOM, MAP_EXPLORER_MAX_ZOOM)
    val targetZoom = target.zoom.coerceIn(MAP_EXPLORER_MIN_ZOOM, MAP_EXPLORER_MAX_ZOOM)
    val zoomRatio = (targetZoom / startZoom).toDouble()
    val currentZoom = (startZoom * zoomRatio.pow(clampedT.toDouble())).toFloat()
        .coerceIn(MAP_EXPLORER_MIN_ZOOM, MAP_EXPLORER_MAX_ZOOM)

    val posT = if (abs(targetZoom - startZoom) > 1e-3f) {
        val invStart = 1.0 / startZoom
        val invTarget = 1.0 / targetZoom
        val invCurrent = 1.0 / currentZoom
        ((invCurrent - invStart) / (invTarget - invStart)).toFloat().coerceIn(0f, 1f)
    } else {
        clampedT
    }

    val dx = shortestNormalizedDeltaX(start.centerX, target.centerX)
    val dy = target.centerY - start.centerY
    val nextCenterX = wrapNormalizedX(start.centerX + dx * posT)
    val nextCenterY = clampExplorerCenterY(
        rawCenterY = start.centerY + dy * posT,
        scale = widthPx * currentZoom,
        heightPx = heightPx,
    )
    return MapCameraSnapshot(
        centerX = nextCenterX,
        centerY = nextCenterY,
        zoom = currentZoom,
    )
}
