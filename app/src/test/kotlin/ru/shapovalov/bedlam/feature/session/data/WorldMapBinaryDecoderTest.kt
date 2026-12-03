package ru.shapovalov.bedlam.feature.session.data

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import ru.shapovalov.bedlam.feature.session.domain.model.MapLabelKind
import ru.shapovalov.bedlam.feature.session.domain.model.WorldMapData
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.DataOutputStream
import java.io.EOFException
import java.io.File
import java.util.zip.Deflater
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class WorldMapBinaryDecoderTest {

    @Test
    fun `decodes valid v1 multi-ring payload without labels`() {
        val ring1 = listOf(0 to 0, 65_535 to 0, 32_768 to 65_535)
        val ring2 = listOf(10_000 to 20_000, 30_000 to 20_000, 30_000 to 40_000, 10_000 to 40_000)
        val payload = encodeBmap(version = BMAP_VERSION_1, rings = listOf(ring1, ring2))

        val decoded = decodeWorldMap(ByteArrayInputStream(payload))

        assertEquals(2, decoded.ringCount)
        assertEquals(7, decoded.vertexCount)
        assertEquals(listOf(0, 6, 14), decoded.ringOffsets.toList())
        assertTrue(decoded.labels.isEmpty())
        assertEquals(0f, decoded.coords[0], 1e-6f)
        assertEquals(0f, decoded.coords[1], 1e-6f)
        assertEquals(1f, decoded.coords[2], 1e-6f)
        assertEquals(0f, decoded.coords[3], 1e-6f)
        assertEquals(32_768f / 65_535f, decoded.coords[4], 1e-6f)
        assertEquals(1f, decoded.coords[5], 1e-6f)
        assertEquals(10_000f / 65_535f, decoded.coords[6], 1e-6f)
        assertEquals(20_000f / 65_535f, decoded.coords[7], 1e-6f)
    }

    @Test
    fun `decodes valid v2 payload with UTF-8 country, capital, and city labels`() {
        val ring = listOf(0 to 0, 65_535 to 0, 32_768 to 65_535)
        val labels = listOf(
            EncodedLabel(x = 32_768, y = 21_000, kind = 0, rank = 2, name = "Switzerland"),
            EncodedLabel(x = 34_000, y = 22_000, kind = 1, rank = 1, name = "Amsterdam"),
            EncodedLabel(x = 35_000, y = 23_000, kind = 2, rank = 2, name = "Zürich"),
            EncodedLabel(x = 24_000, y = 37_000, kind = 2, rank = 0, name = "São Paulo"),
        )
        val payload = encodeBmap(version = BMAP_VERSION_2, rings = listOf(ring), labels = labels)

        val decoded = decodeWorldMap(ByteArrayInputStream(payload))

        assertEquals(1, decoded.ringCount)
        assertEquals(4, decoded.labels.size)
        assertEquals("Switzerland", decoded.labels[0].name)
        assertEquals(MapLabelKind.Country, decoded.labels[0].kind)
        assertEquals(2, decoded.labels[0].rank)
        assertEquals(32_768f / 65_535f, decoded.labels[0].x, 1e-6f)
        assertEquals(MapLabelKind.Capital, decoded.labels[1].kind)
        assertEquals("Zürich", decoded.labels[2].name)
        assertEquals(MapLabelKind.City, decoded.labels[2].kind)
        assertEquals("São Paulo", decoded.labels[3].name)
    }

    @Test
    fun `decodes empty polygon and label tables`() {
        val payload = encodeBmap(version = BMAP_VERSION_2, rings = emptyList(), labels = emptyList())

        val decoded = decodeWorldMap(ByteArrayInputStream(payload))

        assertEquals(0, decoded.ringCount)
        assertEquals(0, decoded.vertexCount)
        assertEquals(listOf(0), decoded.ringOffsets.toList())
        assertTrue(decoded.labels.isEmpty())
    }

    @Test
    fun `rejects invalid magic bytes`() {
        val payload = encodeBmap(magic = 0x4E4F5045, rings = emptyList())

        assertThrows(IllegalArgumentException::class.java) {
            decodeWorldMap(ByteArrayInputStream(payload))
        }
    }

    @Test
    fun `rejects unsupported version`() {
        val payload = encodeBmap(version = 3, rings = emptyList())

        assertThrows(IllegalArgumentException::class.java) {
            decodeWorldMap(ByteArrayInputStream(payload))
        }
    }

    @Test
    fun `rejects polygon count above maximum`() {
        val out = ByteArrayOutputStream()
        DataOutputStream(out).apply {
            writeInt(BMAP_MAGIC)
            writeShort(BMAP_VERSION_2)
            writeShort(0)
            writeShort(BMAP_MAX_POLYGONS + 1)
        }

        assertThrows(IllegalArgumentException::class.java) {
            decodeWorldMap(ByteArrayInputStream(out.toByteArray()))
        }
    }

    @Test
    fun `rejects ring with fewer than 3 vertices`() {
        val payload = encodeBmap(rings = listOf(listOf(10 to 10, 20 to 20)))

        assertThrows(IllegalArgumentException::class.java) {
            decodeWorldMap(ByteArrayInputStream(payload))
        }
    }

    @Test
    fun `rejects total vertices above maximum`() {
        val out = ByteArrayOutputStream()
        val verticesPerRing = 55_000
        val emptyRingBytes = ByteArray(verticesPerRing * 4)
        DataOutputStream(out).apply {
            writeInt(BMAP_MAGIC)
            writeShort(BMAP_VERSION_2)
            writeShort(0)
            writeShort(4)
            repeat(3) {
                writeShort(verticesPerRing)
                write(emptyRingBytes)
            }
            // Fourth ring pushes total to 220_000 > BMAP_MAX_TOTAL_VERTICES before reading its body.
            writeShort(verticesPerRing)
        }

        assertThrows(IllegalArgumentException::class.java) {
            decodeWorldMap(ByteArrayInputStream(out.toByteArray()))
        }
    }

    @Test
    fun `rejects invalid label count, kind, and name length`() {
        val tooManyLabels = ByteArrayOutputStream().apply {
            DataOutputStream(this).apply {
                writeInt(BMAP_MAGIC)
                writeShort(BMAP_VERSION_2)
                writeShort(0)
                writeShort(0)
                writeShort(BMAP_MAX_LABELS + 1)
            }
        }.toByteArray()
        assertThrows(IllegalArgumentException::class.java) {
            decodeWorldMap(ByteArrayInputStream(tooManyLabels))
        }

        val badKind = encodeBmap(
            version = BMAP_VERSION_2,
            rings = emptyList(),
            labels = listOf(EncodedLabel(x = 100, y = 100, kind = 9, rank = 0, name = "Test")),
        )
        assertThrows(IllegalArgumentException::class.java) {
            decodeWorldMap(ByteArrayInputStream(badKind))
        }

        val emptyName = encodeBmap(
            version = BMAP_VERSION_2,
            rings = emptyList(),
            labels = listOf(EncodedLabel(x = 100, y = 100, kind = 0, rank = 0, name = "")),
        )
        assertThrows(IllegalArgumentException::class.java) {
            decodeWorldMap(ByteArrayInputStream(emptyName))
        }
    }

    @Test
    fun `throws EOFException on truncated header, vertex data, or label table`() {
        val truncatedHeader = byteArrayOf(0x42, 0x4D, 0x41)
        assertThrows(EOFException::class.java) {
            decodeWorldMap(ByteArrayInputStream(truncatedHeader))
        }

        val fullV1 = encodeBmap(version = BMAP_VERSION_1, rings = listOf(listOf(0 to 0, 100 to 0, 50 to 100)))
        assertThrows(EOFException::class.java) {
            decodeWorldMap(ByteArrayInputStream(fullV1.copyOf(fullV1.size - 3)))
        }

        val fullV2 = encodeBmap(
            version = BMAP_VERSION_2,
            rings = emptyList(),
            labels = listOf(EncodedLabel(x = 100, y = 200, kind = 1, rank = 0, name = "Amsterdam")),
        )
        assertThrows(EOFException::class.java) {
            decodeWorldMap(ByteArrayInputStream(fullV2.copyOf(fullV2.size - 2)))
        }
    }

    @Test
    fun `WorldMapData rejects odd or decreasing ring offsets`() {
        val coords = FloatArray(12)
        assertThrows(IllegalArgumentException::class.java) {
            WorldMapData(
                coords = coords,
                ringOffsets = intArrayOf(0, 5, 12),
            )
        }
        assertThrows(IllegalArgumentException::class.java) {
            WorldMapData(
                coords = coords,
                ringOffsets = intArrayOf(0, 8, 6),
            )
        }
    }

    @Test
    fun `bundled world_map asset decodes polygons and labels cleanly within 120 KiB budget`() {
        val assetFile = listOf(
            File("src/main/assets/world_map.bin"),
            File("app/src/main/assets/world_map.bin"),
        ).firstOrNull { it.isFile }
            ?: error("Bundled world_map.bin asset not found")

        val rawBytes = assetFile.readBytes()
        val decoded = decodeWorldMap(ByteArrayInputStream(rawBytes))

        assertTrue(decoded.ringCount > 100, "Expected > 100 rings, got ${decoded.ringCount}")
        assertTrue(decoded.vertexCount > 1_000, "Expected > 1000 vertices, got ${decoded.vertexCount}")

        val countries = decoded.labels.count { it.kind == MapLabelKind.Country }
        val cities = decoded.labels.count { it.kind != MapLabelKind.Country }
        assertTrue(countries >= 200, "Expected >= 200 country labels, got $countries")
        assertTrue(cities >= 500, "Expected >= 500 city labels, got $cities")

        for (i in 0 until decoded.ringCount) {
            val start = decoded.ringOffsets[i]
            val end = decoded.ringOffsets[i + 1]
            assertEquals(0, start % 2, "Ring $i start offset must be even")
            assertTrue(end - start >= 6, "Ring $i must have at least 3 vertices")
        }

        for (coord in decoded.coords) {
            assertTrue(coord.isFinite() && coord in 0f..1f, "Coordinate out of [0, 1]: $coord")
        }

        for (label in decoded.labels) {
            assertTrue(label.x.isFinite() && label.x in 0f..1f, "Label x out of [0, 1]: $label")
            assertTrue(label.y.isFinite() && label.y in 0f..1f, "Label y out of [0, 1]: $label")
            assertTrue(label.name.isNotBlank(), "Label name must not be blank")
        }

        // Verify topology-preserving simplification: shared country borders must reuse exact
        // quantized vertex pairs across adjacent polygons.
        val edgeCounts = HashMap<Long, Int>(decoded.vertexCount)
        for (ringIdx in 0 until decoded.ringCount) {
            val start = decoded.ringOffsets[ringIdx]
            val end = decoded.ringOffsets[ringIdx + 1]
            val n = (end - start) / 2
            for (v in 0 until n) {
                val i0 = start + v * 2
                val i1 = start + ((v + 1) % n) * 2
                val ax = Math.round(decoded.coords[i0] * 65_535f)
                val ay = Math.round(decoded.coords[i0 + 1] * 65_535f)
                val bx = Math.round(decoded.coords[i1] * 65_535f)
                val by = Math.round(decoded.coords[i1 + 1] * 65_535f)
                val p0 = (ax.toLong() shl 16) or ay.toLong()
                val p1 = (bx.toLong() shl 16) or by.toLong()
                val key = if (p0 <= p1) (p0 shl 32) or p1 else (p1 shl 32) or p0
                edgeCounts[key] = (edgeCounts[key] ?: 0) + 1
            }
        }
        val sharedEdges = edgeCounts.values.count { it >= 2 }
        assertTrue(sharedEdges > 1_000, "Expected > 1000 topology-shared border edges, got $sharedEdges")

        val zipDeflatedBytes = measureZipDeflatedBytes(rawBytes)
        assertTrue(
            zipDeflatedBytes <= MAX_COMPRESSED_ASSET_BYTES,
            "Compressed world_map.bin ($zipDeflatedBytes bytes) exceeds $MAX_COMPRESSED_ASSET_BYTES byte budget",
        )
    }

    private data class EncodedLabel(
        val x: Int,
        val y: Int,
        val kind: Int,
        val rank: Int,
        val name: String,
    )

    private fun encodeBmap(
        magic: Int = BMAP_MAGIC,
        version: Int = BMAP_VERSION_2,
        flags: Int = 0,
        rings: List<List<Pair<Int, Int>>>,
        labels: List<EncodedLabel> = emptyList(),
    ): ByteArray {
        val out = ByteArrayOutputStream()
        DataOutputStream(out).apply {
            writeInt(magic)
            writeShort(version)
            writeShort(flags)
            writeShort(rings.size)
            for (ring in rings) {
                writeShort(ring.size)
                for ((x, y) in ring) {
                    writeShort(x)
                    writeShort(y)
                }
            }
            if (version >= BMAP_VERSION_2) {
                writeShort(labels.size)
                for (label in labels) {
                    val bytes = label.name.toByteArray(Charsets.UTF_8)
                    writeShort(label.x)
                    writeShort(label.y)
                    writeByte(label.kind)
                    writeByte(label.rank)
                    writeByte(bytes.size)
                    write(bytes)
                }
            }
        }
        return out.toByteArray()
    }

    private fun measureZipDeflatedBytes(payload: ByteArray): Int {
        val out = ByteArrayOutputStream()
        val entry = ZipEntry("world_map.bin")
        ZipOutputStream(out).use { zos ->
            zos.setLevel(Deflater.DEFAULT_COMPRESSION)
            zos.putNextEntry(entry)
            zos.write(payload)
            zos.closeEntry()
        }
        return entry.compressedSize.toInt()
    }

    private companion object {
        const val MAX_COMPRESSED_ASSET_BYTES = 120 * 1024
    }
}
