package ru.shapovalov.bedlam.feature.session.ui

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class WorldMapProjectionTest {

    @Test
    fun `origin maps to center of normalized Mercator plane`() {
        val origin = projectToMercator(latitude = 0.0, longitude = 0.0)

        assertEquals(0.5f, origin.x, 1e-6f)
        assertEquals(0.5f, origin.y, 1e-6f)
    }

    @Test
    fun `longitude bounds map to 0 and 1`() {
        assertEquals(0f, projectToMercator(latitude = 0.0, longitude = -180.0).x, 1e-6f)
        assertEquals(1f, projectToMercator(latitude = 0.0, longitude = 180.0).x, 1e-6f)
    }

    @Test
    fun `northern and southern hemispheres map to upper and lower halves`() {
        val north = projectToMercator(latitude = 52.3676, longitude = 4.9041)
        val south = projectToMercator(latitude = -36.8485, longitude = 174.7633)

        assertTrue(north.y < 0.5f)
        assertTrue(south.y > 0.5f)
    }

    @Test
    fun `extreme latitudes clamp cleanly without NaN or Infinity`() {
        val northPole = projectToMercator(latitude = 89.9, longitude = 0.0)
        val southPole = projectToMercator(latitude = -89.9, longitude = 0.0)
        val beyondNorth = projectToMercator(latitude = 95.0, longitude = 200.0)
        val nonFinite = projectToMercator(latitude = Double.NaN, longitude = Double.POSITIVE_INFINITY)

        for (pt in listOf(northPole, southPole, beyondNorth, nonFinite)) {
            assertTrue(pt.x.isFinite() && pt.x in 0f..1f, "Expected finite x in [0, 1], got ${pt.x}")
            assertTrue(pt.y.isFinite() && pt.y in 0f..1f, "Expected finite y in [0, 1], got ${pt.y}")
        }
        assertEquals(0f, northPole.y, 1e-4f)
        assertEquals(1f, southPole.y, 1e-4f)
    }

    @Test
    fun `mid-latitude viewport centers pin and renders single world copy`() {
        val viewport = computeMapViewport(
            latitude = 52.3676,
            longitude = 4.9041,
            canvasWidthPx = 1000f,
            canvasHeightPx = 444f,
        )

        assertEquals(500f, viewport.pinX, 1e-3f)
        assertEquals(222f, viewport.pinY, 1e-3f)
        assertEquals(listOf(0f), viewport.worldCopyOffsets)
        assertTrue(viewport.scale > 1000f)
    }

    @Test
    fun `pole-adjacent viewport clamps vertical translation within world bounds`() {
        val northViewport = computeMapViewport(
            latitude = 84.5,
            longitude = 0.0,
            canvasWidthPx = 1000f,
            canvasHeightPx = 444f,
        )
        assertTrue(northViewport.translateY <= 0f)
        assertTrue(northViewport.translateY + northViewport.scale >= 444f)
        assertTrue(northViewport.pinY in 0f..444f)

        val southViewport = computeMapViewport(
            latitude = -84.5,
            longitude = 0.0,
            canvasWidthPx = 1000f,
            canvasHeightPx = 444f,
        )
        assertTrue(southViewport.translateY <= 0f)
        assertTrue(southViewport.translateY + southViewport.scale >= 444f)
        assertTrue(southViewport.pinY in 0f..444f)
    }

    @Test
    fun `dateline-adjacent longitudes emit adjacent world copy offset`() {
        val eastDateline = computeMapViewport(
            latitude = -36.8485,
            longitude = 175.0,
            canvasWidthPx = 1000f,
            canvasHeightPx = 444f,
        )
        assertEquals(listOf(0f, 1f), eastDateline.worldCopyOffsets)

        val westDateline = computeMapViewport(
            latitude = 51.88,
            longitude = -175.0,
            canvasWidthPx = 1000f,
            canvasHeightPx = 444f,
        )
        assertEquals(listOf(-1f, 0f), westDateline.worldCopyOffsets)
    }

    @Test
    fun `zero canvas size yields safe empty viewport`() {
        val viewport = computeMapViewport(
            latitude = 52.3676,
            longitude = 4.9041,
            canvasWidthPx = 0f,
            canvasHeightPx = 0f,
        )

        assertEquals(0f, viewport.scale)
        assertTrue(viewport.worldCopyOffsets.isEmpty())
    }
}
