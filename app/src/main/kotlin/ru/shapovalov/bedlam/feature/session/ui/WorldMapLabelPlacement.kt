package ru.shapovalov.bedlam.feature.session.ui

import ru.shapovalov.bedlam.feature.session.domain.model.MapLabelKind
import ru.shapovalov.bedlam.feature.session.domain.model.WorldMapLabel
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.hypot

internal data class LabelTextBounds(
    val widthPx: Float,
    val heightPx: Float,
)

internal data class LabelPlacementMetrics(
    val edgePaddingPx: Float,
    val labelGapPx: Float,
    val pinKeepOutHorizontalPx: Float,
    val pinKeepOutTopPx: Float,
    val pinKeepOutBottomPx: Float,
    val pinNearbyThresholdPx: Float,
    val cityDotRadiusPx: Float,
    val cityDotTextGapPx: Float,
    val maxCountries: Int = 5,
    val maxCities: Int = 6,
    val clipToEdges: Boolean = true,
    val allowMultiPositionFallback: Boolean = true,
    val offscreenMarginPx: Float = 0f,
)

internal data class PlacedMapLabel<T>(
    val label: WorldMapLabel,
    val textLeftPx: Float,
    val textTopPx: Float,
    val dotCenterXPx: Float,
    val dotCenterYPx: Float,
    val drawDot: Boolean,
    val payload: T,
)

/**
 * Reusable primitive scratch buffers for [placeMapLabels] so interactive 120 Hz pan/zoom frames
 * avoid per-frame `Rect` and collection allocations.
 */
internal class LabelPlacementScratch<T>(initialCapacity: Int = 64) {
    internal val placed = ArrayList<PlacedMapLabel<T>>(initialCapacity)
    internal var occupiedRects = FloatArray(initialCapacity * 4)
    internal var occupiedCount = 0
    internal val placedNamesByCopy = HashMap<Int, HashSet<String>>(4)

    internal fun reset() {
        placed.clear()
        occupiedCount = 0
        for (names in placedNamesByCopy.values) {
            names.clear()
        }
    }

    internal fun addOccupied(left: Float, top: Float, right: Float, bottom: Float) {
        val base = occupiedCount * 4
        if (base + 4 > occupiedRects.size) {
            occupiedRects = occupiedRects.copyOf(occupiedRects.size * 2)
        }
        occupiedRects[base] = left
        occupiedRects[base + 1] = top
        occupiedRects[base + 2] = right
        occupiedRects[base + 3] = bottom
        occupiedCount++
    }

    internal fun intersectsAny(left: Float, top: Float, right: Float, bottom: Float): Boolean {
        val rects = occupiedRects
        val limit = occupiedCount * 4
        var i = 0
        while (i < limit) {
            if (left < rects[i + 2] && right > rects[i] && top < rects[i + 3] && bottom > rects[i + 1]) {
                return true
            }
            i += 4
        }
        return false
    }

    internal fun namesForCopy(copyKey: Int): HashSet<String> =
        placedNamesByCopy.getOrPut(copyKey) { HashSet(64) }
}

/**
 * Selects and places non-overlapping country and city labels visible in [viewport], respecting
 * the location marker's keep-out zone and all visible `±180°` antimeridian world copies.
 *
 * When [LabelPlacementMetrics.clipToEdges] is `false` (interactive panning/zooming), labels may
 * extend past canvas edges so they glide smoothly off-screen instead of popping out early, and
 * [LabelPlacementMetrics.allowMultiPositionFallback] can be disabled so labels never jump between
 * sides of their dot while scrolling.
 *
 * [measure] is invoked only for labels whose anchor falls inside the candidate viewport window,
 * passing both the label's index in [labels] and the [WorldMapLabel] itself.
 */
internal fun <T> placeMapLabels(
    labels: List<WorldMapLabel>,
    viewport: MapViewport,
    canvasWidthPx: Float,
    canvasHeightPx: Float,
    metrics: LabelPlacementMetrics,
    scratch: LabelPlacementScratch<T> = LabelPlacementScratch(),
    measure: (index: Int, label: WorldMapLabel) -> Pair<LabelTextBounds, T>,
): List<PlacedMapLabel<T>> {
    scratch.reset()
    if (labels.isEmpty() || viewport.scale <= 0f || canvasWidthPx <= 0f || canvasHeightPx <= 0f) {
        return emptyList()
    }

    val minX = metrics.edgePaddingPx
    val maxX = canvasWidthPx - metrics.edgePaddingPx
    val minY = metrics.edgePaddingPx
    val maxY = canvasHeightPx - metrics.edgePaddingPx
    if (minX >= maxX || minY >= maxY) return emptyList()

    val anchorMinX = if (metrics.clipToEdges) minX else -metrics.offscreenMarginPx
    val anchorMaxX = if (metrics.clipToEdges) maxX else canvasWidthPx + metrics.offscreenMarginPx
    val anchorMinY = if (metrics.clipToEdges) minY else -metrics.offscreenMarginPx
    val anchorMaxY = if (metrics.clipToEdges) maxY else canvasHeightPx + metrics.offscreenMarginPx

    val pinLeft = viewport.pinX - metrics.pinKeepOutHorizontalPx
    val pinTop = viewport.pinY - metrics.pinKeepOutTopPx
    val pinRight = viewport.pinX + metrics.pinKeepOutHorizontalPx
    val pinBottom = viewport.pinY + metrics.pinKeepOutBottomPx

    val copies = viewport.worldCopyOffsets
    var countryCount = 0
    var cityCount = 0

    for (labelIndex in labels.indices) {
        val label = labels[labelIndex]
        val isCountry = label.kind == MapLabelKind.Country
        if (isCountry && countryCount >= metrics.maxCountries) continue
        if (!isCountry && cityCount >= metrics.maxCities) continue
        if (countryCount >= metrics.maxCountries && cityCount >= metrics.maxCities) break

        val sy = viewport.translateY + label.y * viewport.scale
        if (sy < anchorMinY || sy > anchorMaxY) continue

        var measuredBounds: LabelTextBounds? = null
        var measuredPayload: T? = null

        // Evaluate every visible horizontal world copy so an offscreen margin match on copy -1
        // never suppresses a visible copy 0 or +1 at low zoom.
        for (copyIdx in copies.indices) {
            if (isCountry && countryCount >= metrics.maxCountries) break
            if (!isCountry && cityCount >= metrics.maxCities) break

            val copyOffset = copies[copyIdx]
            val sx = viewport.translateX + (label.x + copyOffset) * viewport.scale
            if (sx < anchorMinX || sx > anchorMaxX) continue

            val copyKey = copyOffset.toInt()
            val copyNames = scratch.namesForCopy(copyKey)
            if (label.normalizedName in copyNames) continue

            if (measuredBounds == null) {
                val measured = measure(labelIndex, label)
                if (measured.first.widthPx <= 0f || measured.first.heightPx <= 0f) break
                measuredBounds = measured.first
                measuredPayload = measured.second
            }
            @Suppress("UNCHECKED_CAST")
            val payload = measuredPayload as T
            val w = measuredBounds.widthPx
            val h = measuredBounds.heightPx

            val placedItem = if (isCountry) {
                tryPlaceCountry(
                    label = label,
                    sx = sx,
                    sy = sy,
                    w = w,
                    h = h,
                    payload = payload,
                    minX = minX,
                    maxX = maxX,
                    minY = minY,
                    maxY = maxY,
                    canvasWidthPx = canvasWidthPx,
                    canvasHeightPx = canvasHeightPx,
                    metrics = metrics,
                    pinLeft = pinLeft,
                    pinTop = pinTop,
                    pinRight = pinRight,
                    pinBottom = pinBottom,
                    scratch = scratch,
                )
            } else {
                tryPlaceCity(
                    label = label,
                    sx = sx,
                    sy = sy,
                    w = w,
                    h = h,
                    viewport = viewport,
                    payload = payload,
                    minX = minX,
                    maxX = maxX,
                    minY = minY,
                    maxY = maxY,
                    canvasWidthPx = canvasWidthPx,
                    canvasHeightPx = canvasHeightPx,
                    metrics = metrics,
                    pinLeft = pinLeft,
                    pinTop = pinTop,
                    pinRight = pinRight,
                    pinBottom = pinBottom,
                    scratch = scratch,
                )
            } ?: continue

            scratch.placed.add(placedItem)
            copyNames.add(label.normalizedName)
            if (isCountry) countryCount++ else cityCount++
        }
    }

    return scratch.placed
}

private fun <T> tryPlaceCountry(
    label: WorldMapLabel,
    sx: Float,
    sy: Float,
    w: Float,
    h: Float,
    payload: T,
    minX: Float,
    maxX: Float,
    minY: Float,
    maxY: Float,
    canvasWidthPx: Float,
    canvasHeightPx: Float,
    metrics: LabelPlacementMetrics,
    pinLeft: Float,
    pinTop: Float,
    pinRight: Float,
    pinBottom: Float,
    scratch: LabelPlacementScratch<T>,
): PlacedMapLabel<T>? {
    val left = sx - w / 2f
    val right = left + w
    if (metrics.clipToEdges && (left < minX || right > maxX)) return null

    val centeredTop = sy - h / 2f
    val centeredBottom = centeredTop + h
    if (fits(
            left = left,
            top = centeredTop,
            right = right,
            bottom = centeredBottom,
            minX = minX,
            maxX = maxX,
            minY = minY,
            maxY = maxY,
            canvasWidthPx = canvasWidthPx,
            canvasHeightPx = canvasHeightPx,
            clipToEdges = metrics.clipToEdges,
            pinLeft = pinLeft,
            pinTop = pinTop,
            pinRight = pinRight,
            pinBottom = pinBottom,
            scratch = scratch,
            gapPx = metrics.labelGapPx,
        )
    ) {
        scratch.addOccupied(left, centeredTop, right, centeredBottom)
        return PlacedMapLabel(
            label = label,
            textLeftPx = left,
            textTopPx = centeredTop,
            dotCenterXPx = sx,
            dotCenterYPx = sy,
            drawDot = false,
            payload = payload,
        )
    }

    // Only nudge slightly relative to the country's own anchor if it actually intersects the pin.
    val hitsPin = left < pinRight && right > pinLeft && centeredTop < pinBottom && centeredBottom > pinTop
    if (!metrics.allowMultiPositionFallback || !hitsPin) return null

    val nudgeDown = sy + metrics.pinKeepOutBottomPx + metrics.labelGapPx
    if (fits(
            left = left,
            top = nudgeDown,
            right = right,
            bottom = nudgeDown + h,
            minX = minX,
            maxX = maxX,
            minY = minY,
            maxY = maxY,
            canvasWidthPx = canvasWidthPx,
            canvasHeightPx = canvasHeightPx,
            clipToEdges = metrics.clipToEdges,
            pinLeft = pinLeft,
            pinTop = pinTop,
            pinRight = pinRight,
            pinBottom = pinBottom,
            scratch = scratch,
            gapPx = metrics.labelGapPx,
        )
    ) {
        scratch.addOccupied(left, nudgeDown, right, nudgeDown + h)
        return PlacedMapLabel(
            label = label,
            textLeftPx = left,
            textTopPx = nudgeDown,
            dotCenterXPx = sx,
            dotCenterYPx = sy,
            drawDot = false,
            payload = payload,
        )
    }

    val nudgeUp = sy - metrics.pinKeepOutTopPx - metrics.labelGapPx - h
    if (fits(
            left = left,
            top = nudgeUp,
            right = right,
            bottom = nudgeUp + h,
            minX = minX,
            maxX = maxX,
            minY = minY,
            maxY = maxY,
            canvasWidthPx = canvasWidthPx,
            canvasHeightPx = canvasHeightPx,
            clipToEdges = metrics.clipToEdges,
            pinLeft = pinLeft,
            pinTop = pinTop,
            pinRight = pinRight,
            pinBottom = pinBottom,
            scratch = scratch,
            gapPx = metrics.labelGapPx,
        )
    ) {
        scratch.addOccupied(left, nudgeUp, right, nudgeUp + h)
        return PlacedMapLabel(
            label = label,
            textLeftPx = left,
            textTopPx = nudgeUp,
            dotCenterXPx = sx,
            dotCenterYPx = sy,
            drawDot = false,
            payload = payload,
        )
    }

    return null
}

private fun <T> tryPlaceCity(
    label: WorldMapLabel,
    sx: Float,
    sy: Float,
    w: Float,
    h: Float,
    viewport: MapViewport,
    payload: T,
    minX: Float,
    maxX: Float,
    minY: Float,
    maxY: Float,
    canvasWidthPx: Float,
    canvasHeightPx: Float,
    metrics: LabelPlacementMetrics,
    pinLeft: Float,
    pinTop: Float,
    pinRight: Float,
    pinBottom: Float,
    scratch: LabelPlacementScratch<T>,
): PlacedMapLabel<T>? {
    val distToPin = hypot(sx - viewport.pinX, sy - viewport.pinY)
    val nearPin = distToPin <= metrics.pinNearbyThresholdPx
    val drawDot = !nearPin

    val dotRadius = metrics.cityDotRadiusPx
    val dotLeft = sx - dotRadius
    val dotTop = sy - dotRadius
    val dotRight = sx + dotRadius
    val dotBottom = sy + dotRadius
    if (drawDot) {
        if (dotLeft < pinRight && dotRight > pinLeft && dotTop < pinBottom && dotBottom > pinTop) {
            return null
        }
        if (scratch.intersectsAny(dotLeft, dotTop, dotRight, dotBottom)) {
            return null
        }
    }

    val offset = dotRadius + metrics.cityDotTextGapPx
    val candidateCount = if (metrics.allowMultiPositionFallback) 4 else 1

    for (i in 0 until candidateCount) {
        val left: Float
        val top: Float
        if (nearPin) {
            when (i) {
                0 -> {
                    left = pinRight
                    top = viewport.pinY - h / 2f
                }

                1 -> {
                    left = pinLeft - w
                    top = viewport.pinY - h / 2f
                }

                2 -> {
                    left = viewport.pinX - w / 2f
                    top = pinBottom
                }

                else -> {
                    left = viewport.pinX - w / 2f
                    top = pinTop - h
                }
            }
        } else {
            when (i) {
                0 -> {
                    left = sx + offset
                    top = sy - h / 2f
                }

                1 -> {
                    left = sx - offset - w
                    top = sy - h / 2f
                }

                2 -> {
                    left = sx - w / 2f
                    top = sy - offset - h
                }

                else -> {
                    left = sx - w / 2f
                    top = sy + offset
                }
            }
        }

        val right = left + w
        val bottom = top + h
        if (!fits(
                left = left,
                top = top,
                right = right,
                bottom = bottom,
                minX = minX,
                maxX = maxX,
                minY = minY,
                maxY = maxY,
                canvasWidthPx = canvasWidthPx,
                canvasHeightPx = canvasHeightPx,
                clipToEdges = metrics.clipToEdges,
                pinLeft = pinLeft,
                pinTop = pinTop,
                pinRight = pinRight,
                pinBottom = pinBottom,
                scratch = scratch,
                gapPx = metrics.labelGapPx,
            )
        ) {
            continue
        }

        if (drawDot) {
            scratch.addOccupied(
                left = minOf(left, dotLeft),
                top = minOf(top, dotTop),
                right = maxOf(right, dotRight),
                bottom = maxOf(bottom, dotBottom),
            )
        } else {
            scratch.addOccupied(left, top, right, bottom)
        }
        return PlacedMapLabel(
            label = label,
            textLeftPx = left,
            textTopPx = top,
            dotCenterXPx = sx,
            dotCenterYPx = sy,
            drawDot = drawDot,
            payload = payload,
        )
    }

    return null
}

private fun fits(
    left: Float,
    top: Float,
    right: Float,
    bottom: Float,
    minX: Float,
    maxX: Float,
    minY: Float,
    maxY: Float,
    canvasWidthPx: Float,
    canvasHeightPx: Float,
    clipToEdges: Boolean,
    pinLeft: Float,
    pinTop: Float,
    pinRight: Float,
    pinBottom: Float,
    scratch: LabelPlacementScratch<*>,
    gapPx: Float,
): Boolean {
    if (clipToEdges) {
        if (left < minX || right > maxX || top < minY || bottom > maxY) {
            return false
        }
    } else {
        // Skip only if the entire label lies completely outside the canvas.
        if (right <= 0f || left >= canvasWidthPx || bottom <= 0f || top >= canvasHeightPx) {
            return false
        }
    }
    if (left < pinRight && right > pinLeft && top < pinBottom && bottom > pinTop) {
        return false
    }
    return !scratch.intersectsAny(
        left = left - gapPx,
        top = top - gapPx,
        right = right + gapPx,
        bottom = bottom + gapPx,
    )
}

internal data class WorldLabelPlacementConfig(
    val labelGapPx: Float,
    val pinKeepOutHorizontalPx: Float,
    val pinKeepOutTopPx: Float,
    val pinKeepOutBottomPx: Float,
    val pinNearbyThresholdPx: Float,
    val cityDotRadiusPx: Float,
    val cityDotTextGapPx: Float,
)

private const val WorldSpatialGridSize = 64
private const val WorldSpatialCellCount = WorldSpatialGridSize * WorldSpatialGridSize
private const val DuplicateNameProximityNorm = 0.02f

/**
 * Reusable zero-allocation scratch state and output buffers for [placeWorldMapLabels].
 *
 * Uses a flat intrusive linked-list spatial hash grid (`64×64` over normalized Mercator `[0, 1]²`)
 * so resolving collisions for the entire world (~1,452 labels) runs in sub-millisecond time
 * without per-zoom heap allocations.
 */
internal class WorldLabelPlacementScratch(initialCapacity: Int = 512) {
    var placedCount: Int = 0
        internal set
    var placedIndices: IntArray = IntArray(initialCapacity)
        internal set
    var placedNearPin: BooleanArray = BooleanArray(initialCapacity)
        internal set

    private var occupiedRects: FloatArray = FloatArray(initialCapacity * 4)
    private val cellHead: IntArray = IntArray(WorldSpatialCellCount) { -1 }
    private var nodeRectIdx: IntArray = IntArray(initialCapacity * 4)
    private var nodeNext: IntArray = IntArray(initialCapacity * 4)
    private var nodeCount: Int = 0
    private val placedNameFirstIndex: HashMap<String, Int> = HashMap(initialCapacity)
    private val placedNameOverflow: HashMap<String, ArrayList<Int>> = HashMap(16)

    internal fun reset() {
        placedCount = 0
        nodeCount = 0
        cellHead.fill(-1)
        placedNameFirstIndex.clear()
        for (list in placedNameOverflow.values) {
            list.clear()
        }
    }

    internal fun hasNearbyDuplicateName(
        labels: List<WorldMapLabel>,
        normalizedName: String,
        x: Float,
        y: Float,
    ): Boolean {
        val firstIdx = placedNameFirstIndex[normalizedName] ?: return false
        if (isWithinDuplicateProximity(labels[firstIdx], x, y)) return true
        val extra = placedNameOverflow[normalizedName] ?: return false
        for (i in 0 until extra.size) {
            if (isWithinDuplicateProximity(labels[extra[i]], x, y)) return true
        }
        return false
    }

    internal fun recordPlacedName(normalizedName: String, labelIndex: Int) {
        val existing = placedNameFirstIndex.putIfAbsent(normalizedName, labelIndex)
        if (existing != null) {
            placedNameOverflow.getOrPut(normalizedName) { ArrayList(2) }.add(labelIndex)
        }
    }

    internal fun addPlaced(
        labelIndex: Int,
        nearPin: Boolean,
        occLeft: Float,
        occTop: Float,
        occRight: Float,
        occBottom: Float,
        scale: Float,
    ) {
        val idx = placedCount
        if (idx == placedIndices.size) {
            val nextCap = idx * 2
            placedIndices = placedIndices.copyOf(nextCap)
            placedNearPin = placedNearPin.copyOf(nextCap)
            occupiedRects = occupiedRects.copyOf(nextCap * 4)
        }
        placedIndices[idx] = labelIndex
        placedNearPin[idx] = nearPin
        val base = idx * 4
        occupiedRects[base] = occLeft
        occupiedRects[base + 1] = occTop
        occupiedRects[base + 2] = occRight
        occupiedRects[base + 3] = occBottom
        placedCount = idx + 1

        val invCell = WorldSpatialGridSize / scale
        val r0 = floor(occTop * invCell).toInt().coerceIn(0, WorldSpatialGridSize - 1)
        val r1 = floor(occBottom * invCell).toInt().coerceIn(0, WorldSpatialGridSize - 1)
        val rawC0 = floor(occLeft * invCell).toInt()
        val rawC1 = floor(occRight * invCell).toInt()
        val cSpanEnd = if (rawC1 - rawC0 >= WorldSpatialGridSize) rawC0 + WorldSpatialGridSize - 1 else rawC1

        for (r in r0..r1) {
            val rowOffset = r * WorldSpatialGridSize
            for (rc in rawC0..cSpanEnd) {
                val c = wrapGridCol(rc)
                val cell = rowOffset + c
                val node = nodeCount
                if (node == nodeRectIdx.size) {
                    val nextCap = node * 2
                    nodeRectIdx = nodeRectIdx.copyOf(nextCap)
                    nodeNext = nodeNext.copyOf(nextCap)
                }
                nodeRectIdx[node] = idx
                nodeNext[node] = cellHead[cell]
                cellHead[cell] = node
                nodeCount = node + 1
            }
        }
    }

    internal fun intersectsAny(
        qLeft: Float,
        qTop: Float,
        qRight: Float,
        qBottom: Float,
        scale: Float,
    ): Boolean {
        val invCell = WorldSpatialGridSize / scale
        val r0 = floor(qTop * invCell).toInt().coerceIn(0, WorldSpatialGridSize - 1)
        val r1 = floor(qBottom * invCell).toInt().coerceIn(0, WorldSpatialGridSize - 1)
        val rawC0 = floor(qLeft * invCell).toInt()
        val rawC1 = floor(qRight * invCell).toInt()
        val cSpanEnd = if (rawC1 - rawC0 >= WorldSpatialGridSize) rawC0 + WorldSpatialGridSize - 1 else rawC1

        val rects = occupiedRects
        val heads = cellHead
        val rIdx = nodeRectIdx
        val next = nodeNext

        for (r in r0..r1) {
            val rowOffset = r * WorldSpatialGridSize
            for (rc in rawC0..cSpanEnd) {
                var node = heads[rowOffset + wrapGridCol(rc)]
                while (node != -1) {
                    val base = rIdx[node] * 4
                    val oTop = rects[base + 1]
                    val oBottom = rects[base + 3]
                    if (qTop < oBottom && qBottom > oTop) {
                        val oLeft = rects[base]
                        val oRight = rects[base + 2]
                        if ((qLeft < oRight && qRight > oLeft) ||
                            (qLeft < oRight - scale && qRight > oLeft - scale) ||
                            (qLeft < oRight + scale && qRight > oLeft + scale)
                        ) {
                            return true
                        }
                    }
                    node = next[node]
                }
            }
        }
        return false
    }

    private fun wrapGridCol(rawCol: Int): Int {
        val mod = rawCol % WorldSpatialGridSize
        return if (mod < 0) mod + WorldSpatialGridSize else mod
    }

    private fun isWithinDuplicateProximity(existing: WorldMapLabel, x: Float, y: Float): Boolean {
        if (abs(existing.y - y) >= DuplicateNameProximityNorm) return false
        val dx = abs(existing.x - x)
        val wrappedDx = if (dx > 0.5f) 1f - dx else dx
        return wrappedDx < DuplicateNameProximityNorm
    }
}

/**
 * Computes globally consistent, viewport-independent label placement across the entire world at a
 * given map [scale] (world width in pixels).
 *
 * Because placement depends only on [scale] and the geographic pin position—never on the camera
 * center or screen edges—panning and flinging can never trigger edge label popping or cascading
 * visibility changes. Results are written directly into [scratch] (`placedIndices`,
 * `placedNearPin`, `placedCount`).
 *
 * [labelBoundsPx] stores packed `(widthPx, heightPx)` pairs of length `>= labels.size * 2`.
 */
internal fun placeWorldMapLabels(
    labels: List<WorldMapLabel>,
    labelBoundsPx: FloatArray,
    scale: Float,
    pinNormX: Float,
    pinNormY: Float,
    hasPin: Boolean,
    config: WorldLabelPlacementConfig,
    scratch: WorldLabelPlacementScratch,
) {
    scratch.reset()
    if (labels.isEmpty() || scale <= 0f || labelBoundsPx.size < labels.size * 2) return

    val pinWx = if (hasPin) pinNormX * scale else 0f
    val pinWy = if (hasPin) pinNormY * scale else 0f
    val pinLeft = pinWx - config.pinKeepOutHorizontalPx
    val pinTop = pinWy - config.pinKeepOutTopPx
    val pinRight = pinWx + config.pinKeepOutHorizontalPx
    val pinBottom = pinWy + config.pinKeepOutBottomPx
    val dotRadius = config.cityDotRadiusPx
    val cityOffset = dotRadius + config.cityDotTextGapPx
    val gap = config.labelGapPx
    val halfScale = scale * 0.5f

    for (labelIndex in labels.indices) {
        val bw = labelBoundsPx[labelIndex * 2]
        val bh = labelBoundsPx[labelIndex * 2 + 1]
        if (bw <= 0f || bh <= 0f) continue

        val label = labels[labelIndex]
        if (scratch.hasNearbyDuplicateName(labels, label.normalizedName, label.x, label.y)) continue

        val wx = label.x * scale
        val wy = label.y * scale

        if (label.kind == MapLabelKind.Country) {
            val left = wx - bw * 0.5f
            val top = wy - bh * 0.5f
            val right = left + bw
            val bottom = top + bh

            if (hasPin && rectsOverlapWrapped(left, top, right, bottom, pinLeft, pinTop, pinRight, pinBottom, scale)) {
                continue
            }
            if (scratch.intersectsAny(left - gap, top - gap, right + gap, bottom + gap, scale)) {
                continue
            }

            scratch.addPlaced(
                labelIndex = labelIndex,
                nearPin = false,
                occLeft = left,
                occTop = top,
                occRight = right,
                occBottom = bottom,
                scale = scale,
            )
            scratch.recordPlacedName(label.normalizedName, labelIndex)
        } else {
            val nearPin: Boolean
            val pinLocalX: Float
            if (hasPin) {
                val rawDx = wx - pinWx
                val wrappedDx = when {
                    rawDx > halfScale -> rawDx - scale
                    rawDx < -halfScale -> rawDx + scale
                    else -> rawDx
                }
                nearPin = hypot(wrappedDx, wy - pinWy) <= config.pinNearbyThresholdPx
                pinLocalX = when {
                    rawDx > halfScale -> pinWx + scale
                    rawDx < -halfScale -> pinWx - scale
                    else -> pinWx
                }
            } else {
                nearPin = false
                pinLocalX = 0f
            }

            val dotLeft = wx - dotRadius
            val dotTop = wy - dotRadius
            val dotRight = wx + dotRadius
            val dotBottom = wy + dotRadius

            if (!nearPin) {
                if (hasPin &&
                    rectsOverlapWrapped(dotLeft, dotTop, dotRight, dotBottom, pinLeft, pinTop, pinRight, pinBottom, scale)
                ) {
                    continue
                }
                if (scratch.intersectsAny(dotLeft, dotTop, dotRight, dotBottom, scale)) {
                    continue
                }
            }

            val left = if (nearPin) pinLocalX + config.pinKeepOutHorizontalPx else wx + cityOffset
            val top = if (nearPin) pinWy - bh * 0.5f else wy - bh * 0.5f
            val right = left + bw
            val bottom = top + bh

            if (!nearPin && hasPin &&
                rectsOverlapWrapped(left, top, right, bottom, pinLeft, pinTop, pinRight, pinBottom, scale)
            ) {
                continue
            }
            if (scratch.intersectsAny(left - gap, top - gap, right + gap, bottom + gap, scale)) {
                continue
            }

            val occLeft = if (nearPin) left else minOf(left, dotLeft)
            val occTop = if (nearPin) top else minOf(top, dotTop)
            val occRight = if (nearPin) right else maxOf(right, dotRight)
            val occBottom = if (nearPin) bottom else maxOf(bottom, dotBottom)

            scratch.addPlaced(
                labelIndex = labelIndex,
                nearPin = nearPin,
                occLeft = occLeft,
                occTop = occTop,
                occRight = occRight,
                occBottom = occBottom,
                scale = scale,
            )
            scratch.recordPlacedName(label.normalizedName, labelIndex)
        }
    }
}

private fun rectsOverlapWrapped(
    aLeft: Float,
    aTop: Float,
    aRight: Float,
    aBottom: Float,
    bLeft: Float,
    bTop: Float,
    bRight: Float,
    bBottom: Float,
    scale: Float,
): Boolean {
    if (aTop >= bBottom || aBottom <= bTop) return false
    return (aLeft < bRight && aRight > bLeft) ||
        (aLeft < bRight - scale && aRight > bLeft - scale) ||
        (aLeft < bRight + scale && aRight > bLeft + scale)
}
