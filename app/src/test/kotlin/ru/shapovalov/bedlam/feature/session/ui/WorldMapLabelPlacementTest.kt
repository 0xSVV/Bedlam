package ru.shapovalov.bedlam.feature.session.ui

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import ru.shapovalov.bedlam.feature.session.data.decodeWorldMap
import ru.shapovalov.bedlam.feature.session.domain.model.MapLabelKind
import ru.shapovalov.bedlam.feature.session.domain.model.WorldMapLabel
import java.io.ByteArrayInputStream
import java.io.File

class WorldMapLabelPlacementTest {

    private val defaultMetrics = LabelPlacementMetrics(
        edgePaddingPx = 8f,
        labelGapPx = 6f,
        pinKeepOutHorizontalPx = 14f,
        pinKeepOutTopPx = 33f,
        pinKeepOutBottomPx = 4f,
        pinNearbyThresholdPx = 16f,
        cityDotRadiusPx = 2f,
        cityDotTextGapPx = 4f,
        maxCountries = 5,
        maxCities = 6,
    )

    private val fixedMeasure: (Int, WorldMapLabel) -> Pair<LabelTextBounds, String> = { _, label ->
        LabelTextBounds(widthPx = label.name.length * 7f, heightPx = 12f) to label.name
    }

    @Test
    fun `places non-overlapping countries and cities while culling colliding lower-priority ones`() {
        val viewport = computeMapViewport(
            latitude = 52.3676,
            longitude = 4.9041,
            canvasWidthPx = 400f,
            canvasHeightPx = 180f,
        )
        val germanyPt = projectToMercator(51.1, 10.4)
        val francePt = projectToMercator(46.6, 2.2)
        val londonPt = projectToMercator(51.5074, -0.1278)
        val duplicateNearLondonPt = projectToMercator(51.51, -0.12)

        val labels = listOf(
            WorldMapLabel(germanyPt.x, germanyPt.y, MapLabelKind.Country, rank = 2, name = "Germany"),
            WorldMapLabel(francePt.x, francePt.y, MapLabelKind.Country, rank = 2, name = "France"),
            WorldMapLabel(londonPt.x, londonPt.y, MapLabelKind.Capital, rank = 0, name = "London"),
            WorldMapLabel(duplicateNearLondonPt.x, duplicateNearLondonPt.y, MapLabelKind.City, rank = 4, name = "Westminster"),
        )

        val placed = placeMapLabels(
            labels = labels,
            viewport = viewport,
            canvasWidthPx = 400f,
            canvasHeightPx = 180f,
            metrics = defaultMetrics,
            measure = fixedMeasure,
        )

        val placedNames = placed.map { it.label.name }
        assertTrue("Germany" in placedNames)
        assertTrue("London" in placedNames)
        assertFalse("Westminster" in placedNames, "Lower-priority label right on top of London's dot should be culled")

        // Verify no placed label intersects any other placed label.
        for (i in placed.indices) {
            val a = placed[i]
            val (aw, ah) = fixedMeasure(i, a.label).first
            for (j in i + 1 until placed.size) {
                val b = placed[j]
                val (bw, bh) = fixedMeasure(j, b.label).first
                val overlaps = a.textLeftPx < b.textLeftPx + bw &&
                    a.textLeftPx + aw > b.textLeftPx &&
                    a.textTopPx < b.textTopPx + bh &&
                    a.textTopPx + ah > b.textTopPx
                assertFalse(overlaps, "Labels ${a.label.name} and ${b.label.name} must not overlap")
            }
        }
    }

    @Test
    fun `city near pin suppresses duplicate dot and places cleanly outside pin keep-out box`() {
        val viewport = computeMapViewport(
            latitude = 52.3676,
            longitude = 4.9041,
            canvasWidthPx = 400f,
            canvasHeightPx = 180f,
        )
        val amsterdamPt = projectToMercator(52.3676, 4.9041)
        val labels = listOf(
            WorldMapLabel(amsterdamPt.x, amsterdamPt.y, MapLabelKind.Capital, rank = 1, name = "Amsterdam"),
        )

        val placed = placeMapLabels(
            labels = labels,
            viewport = viewport,
            canvasWidthPx = 400f,
            canvasHeightPx = 180f,
            metrics = defaultMetrics,
            measure = fixedMeasure,
        )

        assertEquals(1, placed.size)
        val item = placed.single()
        assertFalse(item.drawDot, "City coincident with active pin should not draw a duplicate dot")
        assertTrue(item.textLeftPx >= viewport.pinX + defaultMetrics.pinKeepOutHorizontalPx - 0.01f)
    }

    @Test
    fun `deduplicates identical city-state country and city names`() {
        val viewport = computeMapViewport(
            latitude = 1.3521,
            longitude = 103.8198,
            canvasWidthPx = 400f,
            canvasHeightPx = 180f,
        )
        val sgPt = projectToMercator(1.3521, 103.8198)
        val labels = listOf(
            WorldMapLabel(sgPt.x, sgPt.y, MapLabelKind.Country, rank = 6, name = "Singapore"),
            WorldMapLabel(sgPt.x, sgPt.y, MapLabelKind.Capital, rank = 0, name = "Singapore"),
        )

        val placed = placeMapLabels(
            labels = labels,
            viewport = viewport,
            canvasWidthPx = 400f,
            canvasHeightPx = 180f,
            metrics = defaultMetrics,
            measure = fixedMeasure,
        )

        assertEquals(1, placed.size)
    }

    @Test
    fun `places labels across the antimeridian using wrapped world copies`() {
        val viewport = computeMapViewport(
            latitude = -18.0,
            longitude = 178.0,
            canvasWidthPx = 400f,
            canvasHeightPx = 180f,
        )
        // Samoa sits east of the antimeridian (-171.75 deg) and must appear in world copy +1.
        val samoaPt = projectToMercator(-13.83, -171.75)
        val suvaPt = projectToMercator(-18.14, 178.44)
        val labels = listOf(
            WorldMapLabel(suvaPt.x, suvaPt.y, MapLabelKind.Capital, rank = 3, name = "Suva"),
            WorldMapLabel(samoaPt.x, samoaPt.y, MapLabelKind.Capital, rank = 4, name = "Apia"),
        )

        val placed = placeMapLabels(
            labels = labels,
            viewport = viewport,
            canvasWidthPx = 400f,
            canvasHeightPx = 180f,
            metrics = defaultMetrics,
            measure = fixedMeasure,
        )

        val placedNames = placed.map { it.label.name }
        assertTrue("Suva" in placedNames)
        assertTrue("Apia" in placedNames, "Label across ±180° dateline should be placed via copy +1")
    }

    @Test
    fun `skips measuring off-screen labels and respects country and city caps`() {
        val viewport = computeMapViewport(
            latitude = 0.0,
            longitude = 0.0,
            canvasWidthPx = 400f,
            canvasHeightPx = 180f,
        )
        val offscreenPt = projectToMercator(35.6762, 139.6503) // Tokyo, far off-screen
        val visibleCities = (0 until 10).map { i ->
            val pt = projectToMercator(-4.0 + i * 0.9, -12.0 + i * 2.4)
            WorldMapLabel(pt.x, pt.y, MapLabelKind.City, rank = i, name = "City$i")
        }
        val labels = listOf(
            WorldMapLabel(offscreenPt.x, offscreenPt.y, MapLabelKind.Capital, rank = 0, name = "Tokyo"),
        ) + visibleCities

        val measuredNames = mutableListOf<String>()
        val placed = placeMapLabels(
            labels = labels,
            viewport = viewport,
            canvasWidthPx = 400f,
            canvasHeightPx = 180f,
            metrics = defaultMetrics.copy(maxCities = 3),
        ) { index, label ->
            measuredNames.add(label.name)
            fixedMeasure(index, label)
        }

        assertFalse("Tokyo" in measuredNames, "Off-screen labels must be filtered before text measurement")
        assertTrue(placed.size <= 3, "Expected at most 3 cities, got ${placed.size}")
    }

    @Test
    fun `colliding country never teleports toward distant or offscreen pin`() {
        val viewport = MapViewport(
            scale = 2000f,
            translateX = -600f,
            translateY = -500f,
            pinX = -10_000f,
            pinY = 50f,
            worldCopyOffsets = listOf(0f),
        )
        // Two overlapping countries at the bottom of the screen (sy = 350px) while pinY is at 50px.
        val anchorY = (350f - viewport.translateY) / viewport.scale
        val anchorX = (200f - viewport.translateX) / viewport.scale
        val labels = listOf(
            WorldMapLabel(anchorX, anchorY, MapLabelKind.Country, rank = 2, name = "CountryA"),
            WorldMapLabel(anchorX, anchorY, MapLabelKind.Country, rank = 3, name = "CountryB"),
        )

        val placed = placeMapLabels(
            labels = labels,
            viewport = viewport,
            canvasWidthPx = 400f,
            canvasHeightPx = 400f,
            metrics = defaultMetrics,
            measure = fixedMeasure,
        )

        assertEquals(listOf("CountryA"), placed.map { it.label.name })
    }

    @Test
    fun `explorer mode lets labels slide smoothly past edges without flipping sides`() {
        val viewport = MapViewport(
            scale = 2000f,
            translateX = 0f,
            translateY = 0f,
            pinX = -10_000f,
            pinY = -10_000f,
            worldCopyOffsets = listOf(0f),
        )
        // City near the right edge whose text extends past canvasWidthPx = 400f.
        val edgeCity = WorldMapLabel(
            x = 385f / viewport.scale,
            y = 100f / viewport.scale,
            kind = MapLabelKind.City,
            rank = 1,
            name = "EdgeCity",
        )
        val placed = placeMapLabels(
            labels = listOf(edgeCity),
            viewport = viewport,
            canvasWidthPx = 400f,
            canvasHeightPx = 200f,
            metrics = defaultMetrics.copy(
                clipToEdges = false,
                allowMultiPositionFallback = false,
                offscreenMarginPx = 120f,
            ),
            measure = fixedMeasure,
        )

        assertEquals(1, placed.size)
        // Text remains consistently to the right of its dot rather than flipping left.
        assertTrue(placed.single().textLeftPx > placed.single().dotCenterXPx)
    }

    @Test
    fun `offscreen margin match on world copy -1 does not suppress visible copy 0`() {
        // Low zoom (1.0x on 400px canvas) with copies -1, 0, +1 visible/in-margin.
        val viewport = MapViewport(
            scale = 400f,
            translateX = 0f,
            translateY = 0f,
            pinX = -10_000f,
            pinY = -10_000f,
            worldCopyOffsets = listOf(-1f, 0f, 1f),
        )
        // x = 0.85 -> copy -1 lands at sx = -60px (inside 140px offscreen margin, completely off-screen
        // because text right = -60 + 2 + 4 + 42 = -12 < 0), while copy 0 lands at sx = +340px (visible!).
        val tokyo = WorldMapLabel(
            x = 0.85f,
            y = 0.25f,
            kind = MapLabelKind.Capital,
            rank = 0,
            name = "Tokyo",
        )
        val scratch = LabelPlacementScratch<String>(16)
        val placed = placeMapLabels(
            labels = listOf(tokyo),
            viewport = viewport,
            canvasWidthPx = 400f,
            canvasHeightPx = 200f,
            metrics = defaultMetrics.copy(
                clipToEdges = false,
                allowMultiPositionFallback = false,
                offscreenMarginPx = 140f,
                maxCountries = Int.MAX_VALUE,
                maxCities = Int.MAX_VALUE,
            ),
            scratch = scratch,
            measure = fixedMeasure,
        )

        assertEquals(1, placed.size, "Visible copy 0 must still be placed even when copy -1 is in offscreen margin")
        assertEquals(340f, placed.single().dotCenterXPx, 0.01f)
    }

    @Test
    fun `world-space placement culls collisions across the antimeridian seam`() {
        val labels = listOf(
            WorldMapLabel(x = 0.998f, y = 0.5f, kind = MapLabelKind.Capital, rank = 0, name = "Suva"),
            WorldMapLabel(x = 0.002f, y = 0.5f, kind = MapLabelKind.City, rank = 3, name = "Apia"),
        )
        val bounds = floatArrayOf(40f, 14f, 40f, 14f)
        val config = WorldLabelPlacementConfig(
            labelGapPx = 10f,
            pinKeepOutHorizontalPx = 12f,
            pinKeepOutTopPx = 12f,
            pinKeepOutBottomPx = 12f,
            pinNearbyThresholdPx = 13f,
            cityDotRadiusPx = 2f,
            cityDotTextGapPx = 4f,
        )
        val scratch = WorldLabelPlacementScratch(16)

        placeWorldMapLabels(
            labels = labels,
            labelBoundsPx = bounds,
            scale = 2000f,
            pinNormX = 0f,
            pinNormY = 0f,
            hasPin = false,
            config = config,
            scratch = scratch,
        )

        assertEquals(1, scratch.placedCount, "Lower-priority label colliding across ±180° must be culled")
        assertEquals(0, scratch.placedIndices[0])
    }

    @Test
    fun `world-space placement deduplicates city-states but keeps distant cities with same name`() {
        val sg = projectToMercator(1.3521, 103.8198)
        val londonUk = projectToMercator(51.5074, -0.1278)
        val londonCa = projectToMercator(42.9849, -81.2453)
        val labels = listOf(
            WorldMapLabel(sg.x, sg.y, MapLabelKind.Country, rank = 6, name = "Singapore"),
            WorldMapLabel(sg.x, sg.y, MapLabelKind.Capital, rank = 0, name = "Singapore"),
            WorldMapLabel(londonUk.x, londonUk.y, MapLabelKind.Capital, rank = 0, name = "London"),
            WorldMapLabel(londonCa.x, londonCa.y, MapLabelKind.City, rank = 5, name = "London"),
        )
        val bounds = FloatArray(labels.size * 2) { i -> if (i % 2 == 0) 60f else 14f }
        val config = WorldLabelPlacementConfig(
            labelGapPx = 10f,
            pinKeepOutHorizontalPx = 12f,
            pinKeepOutTopPx = 12f,
            pinKeepOutBottomPx = 12f,
            pinNearbyThresholdPx = 13f,
            cityDotRadiusPx = 2f,
            cityDotTextGapPx = 4f,
        )
        val scratch = WorldLabelPlacementScratch(16)

        placeWorldMapLabels(
            labels = labels,
            labelBoundsPx = bounds,
            scale = 4000f,
            pinNormX = 0f,
            pinNormY = 0f,
            hasPin = false,
            config = config,
            scratch = scratch,
        )

        val placedIndices = (0 until scratch.placedCount).map { scratch.placedIndices[it] }
        assertEquals(listOf(0, 2, 3), placedIndices)
    }

    @Test
    fun `world-space placement places near-pin city cleanly and avoids all overlaps on bundled world map`() {
        val assetFile = listOf(
            File("src/main/assets/world_map.bin"),
            File("app/src/main/assets/world_map.bin"),
        ).firstOrNull { it.isFile }
            ?: error("Bundled world_map.bin asset not found")
        val mapData = decodeWorldMap(ByteArrayInputStream(assetFile.readBytes()))
        val bounds = FloatArray(mapData.labels.size * 2) { idx ->
            val label = mapData.labels[idx / 2]
            if (idx % 2 == 0) label.name.length * 7f else 13f
        }
        val config = WorldLabelPlacementConfig(
            labelGapPx = 10f,
            pinKeepOutHorizontalPx = 12f,
            pinKeepOutTopPx = 12f,
            pinKeepOutBottomPx = 12f,
            pinNearbyThresholdPx = 13f,
            cityDotRadiusPx = 2f,
            cityDotTextGapPx = 4f,
        )
        val pin = projectToMercator(52.3676, 4.9041) // Amsterdam
        val scratch = WorldLabelPlacementScratch(512)

        for (scale in listOf(1080f, 4320f, 12960f)) {
            placeWorldMapLabels(
                labels = mapData.labels,
                labelBoundsPx = bounds,
                scale = scale,
                pinNormX = pin.x,
                pinNormY = pin.y,
                hasPin = true,
                config = config,
                scratch = scratch,
            )

            assertTrue(scratch.placedCount > 40, "Expected > 40 labels at scale=$scale, got ${scratch.placedCount}")
            if (scale >= 4320f) {
                val amsterdamPlacedIdx = (0 until scratch.placedCount).firstOrNull {
                    mapData.labels[scratch.placedIndices[it]].name == "Amsterdam"
                }
                assertTrue(amsterdamPlacedIdx != null, "Amsterdam near active pin must be placed at scale=$scale")
                assertTrue(
                    scratch.placedNearPin[amsterdamPlacedIdx!!],
                    "Amsterdam should be marked nearPin at scale=$scale",
                )
            }

            // Verify zero pairwise bounding-box overlaps among placed labels (including ±scale wrap).
            val rects = Array(scratch.placedCount) { i ->
                val li = scratch.placedIndices[i]
                val lbl = mapData.labels[li]
                val bw = bounds[li * 2]
                val bh = bounds[li * 2 + 1]
                val wx = lbl.x * scale
                val wy = lbl.y * scale
                val nearPin = scratch.placedNearPin[i]
                val left = when {
                    lbl.kind == MapLabelKind.Country -> wx - bw * 0.5f
                    nearPin -> pin.x * scale + config.pinKeepOutHorizontalPx
                    else -> wx + config.cityDotRadiusPx + config.cityDotTextGapPx
                }
                val top = (if (nearPin) pin.y * scale else wy) - bh * 0.5f
                floatArrayOf(left, top, left + bw, top + bh)
            }
            for (i in rects.indices) {
                val a = rects[i]
                for (j in i + 1 until rects.size) {
                    val b = rects[j]
                    if (a[1] < b[3] && a[3] > b[1]) {
                        val overlapsX = (a[0] < b[2] && a[2] > b[0]) ||
                            (a[0] < b[2] - scale && a[2] > b[0] - scale) ||
                            (a[0] < b[2] + scale && a[2] > b[0] + scale)
                        assertFalse(
                            overlapsX,
                            "Labels ${mapData.labels[scratch.placedIndices[i]].name} and " +
                                "${mapData.labels[scratch.placedIndices[j]].name} overlapped at scale=$scale",
                        )
                    }
                }
            }
        }
    }
}
