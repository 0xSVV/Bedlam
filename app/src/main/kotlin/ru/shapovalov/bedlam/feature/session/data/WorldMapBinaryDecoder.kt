package ru.shapovalov.bedlam.feature.session.data

import ru.shapovalov.bedlam.feature.session.domain.model.MapLabelKind
import ru.shapovalov.bedlam.feature.session.domain.model.WorldMapData
import ru.shapovalov.bedlam.feature.session.domain.model.WorldMapLabel
import java.io.BufferedInputStream
import java.io.DataInputStream
import java.io.EOFException
import java.io.InputStream

internal const val BMAP_MAGIC: Int = 0x424D4150 // "BMAP"
internal const val BMAP_VERSION_1: Int = 1
internal const val BMAP_VERSION_2: Int = 2
internal const val BMAP_MAX_POLYGONS: Int = 16_384
internal const val BMAP_MAX_TOTAL_VERTICES: Int = 200_000
internal const val BMAP_MIN_RING_VERTICES: Int = 3
internal const val BMAP_MAX_LABELS: Int = 4_096
internal const val BMAP_MAX_LABEL_NAME_BYTES: Int = 64

private const val UINT16_SCALE: Float = 65_535f
private const val BYTES_PER_VERTEX: Int = 4

/**
 * Decodes a Version 1 (polygons only) or Version 2 (polygons + labels) `BMAP` binary payload into
 * [WorldMapData].
 *
 * Throws [IllegalArgumentException] on invalid header/bounds and [EOFException] on truncated streams.
 */
internal fun decodeWorldMap(input: InputStream): WorldMapData {
    val stream = DataInputStream(BufferedInputStream(input))

    val magic = stream.readInt()
    require(magic == BMAP_MAGIC) { "Invalid BMAP magic: 0x${magic.toUInt().toString(16)}" }

    val version = stream.readUnsignedShort()
    require(version == BMAP_VERSION_1 || version == BMAP_VERSION_2) {
        "Unsupported BMAP version: $version"
    }

    // Reserved flags field.
    stream.readUnsignedShort()

    val polygonCount = stream.readUnsignedShort()
    require(polygonCount <= BMAP_MAX_POLYGONS) {
        "Polygon count $polygonCount exceeds maximum $BMAP_MAX_POLYGONS"
    }

    val ringOffsets = IntArray(polygonCount + 1)
    var coords = FloatArray((polygonCount * 48).coerceIn(64, BMAP_MAX_TOTAL_VERTICES * 2))
    var coordCursor = 0
    var totalVertices = 0
    var ringBuffer = ByteArray(1024)

    for (ringIndex in 0 until polygonCount) {
        val vertexCount = stream.readUnsignedShort()
        require(vertexCount >= BMAP_MIN_RING_VERTICES) {
            "Ring $ringIndex has $vertexCount vertices (minimum $BMAP_MIN_RING_VERTICES)"
        }
        val nextTotalVertices = totalVertices + vertexCount
        require(nextTotalVertices <= BMAP_MAX_TOTAL_VERTICES) {
            "Total vertex count $nextTotalVertices exceeds maximum $BMAP_MAX_TOTAL_VERTICES"
        }

        val byteCount = vertexCount * BYTES_PER_VERTEX
        if (ringBuffer.size < byteCount) {
            ringBuffer = ByteArray(byteCount)
        }
        stream.readFully(ringBuffer, 0, byteCount)

        val requiredFloats = coordCursor + vertexCount * 2
        if (coords.size < requiredFloats) {
            val grown = (coords.size * 2).coerceAtLeast(requiredFloats)
                .coerceAtMost(BMAP_MAX_TOTAL_VERTICES * 2)
            coords = coords.copyOf(grown)
        }

        var byteOffset = 0
        repeat(vertexCount) {
            val ux = ((ringBuffer[byteOffset].toInt() and 0xFF) shl 8) or
                (ringBuffer[byteOffset + 1].toInt() and 0xFF)
            val uy = ((ringBuffer[byteOffset + 2].toInt() and 0xFF) shl 8) or
                (ringBuffer[byteOffset + 3].toInt() and 0xFF)
            byteOffset += BYTES_PER_VERTEX
            coords[coordCursor++] = ux / UINT16_SCALE
            coords[coordCursor++] = uy / UINT16_SCALE
        }

        totalVertices = nextTotalVertices
        ringOffsets[ringIndex + 1] = coordCursor
    }

    val finalCoords = if (coords.size == coordCursor) coords else coords.copyOf(coordCursor)
    val labels = if (version >= BMAP_VERSION_2) decodeLabels(stream) else emptyList()
    return WorldMapData(coords = finalCoords, ringOffsets = ringOffsets, labels = labels)
}

private fun decodeLabels(stream: DataInputStream): List<WorldMapLabel> {
    val labelCount = stream.readUnsignedShort()
    require(labelCount <= BMAP_MAX_LABELS) {
        "Label count $labelCount exceeds maximum $BMAP_MAX_LABELS"
    }
    if (labelCount == 0) return emptyList()

    val labels = ArrayList<WorldMapLabel>(labelCount)
    val nameBuffer = ByteArray(BMAP_MAX_LABEL_NAME_BYTES)

    for (labelIndex in 0 until labelCount) {
        val ux = stream.readUnsignedShort()
        val uy = stream.readUnsignedShort()
        val rawKind = stream.readUnsignedByte()
        val kind = when (rawKind) {
            0 -> MapLabelKind.Country
            1 -> MapLabelKind.Capital
            2 -> MapLabelKind.City
            else -> throw IllegalArgumentException("Invalid label kind $rawKind at index $labelIndex")
        }
        val rank = stream.readUnsignedByte()
        val nameLen = stream.readUnsignedByte()
        require(nameLen in 1..BMAP_MAX_LABEL_NAME_BYTES) {
            "Label $labelIndex has invalid name length $nameLen"
        }
        stream.readFully(nameBuffer, 0, nameLen)
        val name = String(nameBuffer, 0, nameLen, Charsets.UTF_8)

        labels.add(
            WorldMapLabel(
                x = ux / UINT16_SCALE,
                y = uy / UINT16_SCALE,
                kind = kind,
                rank = rank,
                name = name,
            ),
        )
    }

    return labels
}
