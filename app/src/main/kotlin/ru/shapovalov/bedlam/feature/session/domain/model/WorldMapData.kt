package ru.shapovalov.bedlam.feature.session.domain.model

import androidx.compose.runtime.Immutable
import java.util.Locale

@Immutable
enum class MapLabelKind {
    Country,
    Capital,
    City,
}

/**
 * A cartographic place label in normalized Web Mercator coordinates (`[0f, 1f] x [0f, 1f]`).
 */
@Immutable
data class WorldMapLabel(
    val x: Float,
    val y: Float,
    val kind: MapLabelKind,
    val rank: Int,
    val name: String,
) {
    /** Precomputed lowercase name for allocation-free deduplication during draw passes. */
    val normalizedName: String = name.lowercase(Locale.ROOT)
}

/**
 * Immutable vector world map geometry and cartographic labels in normalized Web Mercator
 * coordinates (`[0f, 1f] x [0f, 1f]`).
 *
 * All polygon exterior rings are stored flat in [coords] as interleaved `[x0, y0, x1, y1, ...]`
 * pairs. Ring `i` spans `coords[ringOffsets[i] until ringOffsets[i + 1]]`.
 * [ringBounds] stores precomputed axis-aligned bounding boxes for O(1) frustum and LOD culling as
 * 4 floats per ring: `[minX, minY, maxX, maxY]`.
 * [labels] is pre-sorted in descending rendering priority order.
 */
@Immutable
class WorldMapData(
    val coords: FloatArray,
    val ringOffsets: IntArray,
    val labels: List<WorldMapLabel> = emptyList(),
) {
    init {
        require(coords.size % 2 == 0) { "Coordinate array length must be even" }
        require(ringOffsets.isNotEmpty()) { "Ring offsets must contain at least one sentinel entry" }
        require(ringOffsets.first() == 0) { "First ring offset must be 0" }
        require(ringOffsets.last() == coords.size) { "Last ring offset must equal coords.size" }
        for (i in 0 until ringOffsets.size - 1) {
            val start = ringOffsets[i]
            val end = ringOffsets[i + 1]
            require(start % 2 == 0 && end % 2 == 0) { "Ring offsets must be even" }
            require(start <= end) { "Ring offsets must be non-decreasing" }
        }
    }

    val ringCount: Int get() = ringOffsets.size - 1
    val vertexCount: Int get() = coords.size / 2

    val ringBounds: FloatArray = computeRingBounds(coords, ringOffsets)
}

private fun computeRingBounds(coords: FloatArray, ringOffsets: IntArray): FloatArray {
    val count = ringOffsets.size - 1
    val bounds = FloatArray(count * 4)
    for (ringIndex in 0 until count) {
        val start = ringOffsets[ringIndex]
        val end = ringOffsets[ringIndex + 1]
        if (start >= end) continue
        var minX = Float.POSITIVE_INFINITY
        var minY = Float.POSITIVE_INFINITY
        var maxX = Float.NEGATIVE_INFINITY
        var maxY = Float.NEGATIVE_INFINITY
        var i = start
        while (i < end) {
            val x = coords[i]
            val y = coords[i + 1]
            if (x < minX) minX = x
            if (x > maxX) maxX = x
            if (y < minY) minY = y
            if (y > maxY) maxY = y
            i += 2
        }
        val base = ringIndex * 4
        bounds[base] = minX
        bounds[base + 1] = minY
        bounds[base + 2] = maxX
        bounds[base + 3] = maxY
    }
    return bounds
}
