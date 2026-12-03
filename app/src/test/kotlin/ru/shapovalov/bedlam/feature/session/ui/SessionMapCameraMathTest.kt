package ru.shapovalov.bedlam.feature.session.ui

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class SessionMapCameraMathTest {

    @Test
    fun `wrapNormalizedX wraps negative and above-one coordinates into 0 until 1`() {
        assertEquals(0f, wrapNormalizedX(0f), 1e-6f)
        assertEquals(0f, wrapNormalizedX(1f), 1e-6f)
        assertEquals(0.25f, wrapNormalizedX(1.25f), 1e-6f)
        assertEquals(0.75f, wrapNormalizedX(-0.25f), 1e-6f)
        assertEquals(0.5f, wrapNormalizedX(-2.5f), 1e-6f)
    }

    @Test
    fun `shortestNormalizedDeltaX chooses shortest path across antimeridian seam`() {
        assertEquals(0.04f, shortestNormalizedDeltaX(fromX = 0.98f, toX = 0.02f), 1e-5f)
        assertEquals(-0.04f, shortestNormalizedDeltaX(fromX = 0.02f, toX = 0.98f), 1e-5f)
        assertEquals(0.20f, shortestNormalizedDeltaX(fromX = 0.30f, toX = 0.50f), 1e-5f)
    }

    @Test
    fun `focal zoom preserves world point underneath gesture centroid`() {
        val start = MapCameraSnapshot(centerX = 0.5f, centerY = 0.4f, zoom = 2f)
        val w = 1000f
        val h = 2000f
        val focalX = 750f
        val focalY = 600f

        val oldScale = w * start.zoom
        val oldTx = w / 2f - start.centerX * oldScale
        val oldTy = computeExplorerTranslateY(start.centerY, oldScale, h)
        val worldXBefore = (focalX - oldTx) / oldScale
        val worldYBefore = (focalY - oldTy) / oldScale

        val after = applyCameraTransform(
            current = start,
            widthPx = w,
            heightPx = h,
            zoomFactor = 2.5f,
            focalX = focalX,
            focalY = focalY,
        )

        val newScale = w * after.zoom
        val newTx = w / 2f - after.centerX * newScale
        val newTy = computeExplorerTranslateY(after.centerY, newScale, h)
        val screenXAfter = newTx + worldXBefore * newScale
        val screenYAfter = newTy + worldYBefore * newScale

        assertEquals(5f, after.zoom, 1e-5f)
        assertEquals(focalX, screenXAfter, 0.05f)
        assertEquals(focalY, screenYAfter, 0.05f)
    }

    @Test
    fun `applyCameraTransform clamps zoom bounds and vertical poles`() {
        val zoomedOut = applyCameraTransform(
            current = MapCameraSnapshot(centerX = 0.5f, centerY = 0.1f, zoom = 2f),
            widthPx = 1000f,
            heightPx = 2000f,
            zoomFactor = 0.1f,
            focalX = 500f,
            focalY = 1000f,
        )
        assertEquals(MAP_EXPLORER_MIN_ZOOM, zoomedOut.zoom, 1e-6f)

        val zoomedIn = applyCameraTransform(
            current = MapCameraSnapshot(centerX = 0.5f, centerY = 0.01f, zoom = 10f),
            widthPx = 1000f,
            heightPx = 2000f,
            zoomFactor = 10f,
            focalX = 500f,
            focalY = 0f,
            panY = 5000f,
        )
        assertEquals(MAP_EXPLORER_MAX_ZOOM, zoomedIn.zoom, 1e-6f)
        val scale = 1000f * zoomedIn.zoom
        val ty = computeExplorerTranslateY(zoomedIn.centerY, scale, 2000f)
        assertTrue(ty <= 0f, "Top edge must not drop below 0: $ty")
        assertTrue(ty + scale >= 2000f, "Bottom edge must not rise above canvas height")
    }

    @Test
    fun `computeWorldCopyOffsets emits adjacent world copies across dateline`() {
        val w = 1000f
        val scale = w * 2f
        val txNearEastEdge = w / 2f - 0.95f * scale
        assertEquals(listOf(0f, 1f), computeWorldCopyOffsets(txNearEastEdge, scale, w))

        val txNearWestEdge = w / 2f - 0.05f * scale
        assertEquals(listOf(-1f, 0f), computeWorldCopyOffsets(txNearWestEdge, scale, w))
    }

    @Test
    fun `computeCardCameraSnapshot aligns fullscreen pin and scale exactly with SessionLocationMap card`() {
        val lat = 52.3676
        val lon = 4.9041
        val fullW = 1080f
        val fullH = 2340f
        val cardLeft = 48f
        val cardTop = 280f
        val cardW = 984f
        val cardH = 444f

        val cardViewport = computeMapViewport(lat, lon, cardW, cardH)
        val snap = computeCardCameraSnapshot(
            latitude = lat,
            longitude = lon,
            cardLeftPx = cardLeft,
            cardTopPx = cardTop,
            cardWidthPx = cardW,
            cardHeightPx = cardH,
            fullWidthPx = fullW,
            fullHeightPx = fullH,
        )

        val pin = projectToMercator(lat, lon)
        val fullScale = fullW * snap.zoom
        val fullTx = fullW / 2f - snap.centerX * fullScale
        val fullTy = computeExplorerTranslateY(snap.centerY, fullScale, fullH)

        assertEquals(cardViewport.scale, fullScale, 0.05f)
        assertEquals(cardLeft + cardViewport.pinX, fullTx + pin.x * fullScale, 0.05f)
        assertEquals(cardTop + cardViewport.pinY, fullTy + pin.y * fullScale, 0.05f)
    }

    @Test
    fun `interpolateCameraFlight covers geographic distance early when zooming in to max zoom`() {
        val start = MapCameraSnapshot(centerX = 0.2f, centerY = 0.5f, zoom = 2f)
        val target = MapCameraSnapshot(centerX = 0.6f, centerY = 0.3f, zoom = MAP_EXPLORER_MAX_ZOOM)

        val atZero = interpolateCameraFlight(start, target, 0f, 1080f, 2340f)
        val atHalf = interpolateCameraFlight(start, target, 0.5f, 1080f, 2340f)
        val atOne = interpolateCameraFlight(start, target, 1f, 1080f, 2340f)

        assertEquals(start.zoom, atZero.zoom, 1e-4f)
        assertEquals(start.centerX, atZero.centerX, 1e-4f)
        assertEquals(target.zoom, atOne.zoom, 1e-4f)
        assertEquals(target.centerX, atOne.centerX, 1e-4f)
        assertEquals(target.centerY, atOne.centerY, 1e-4f)
        // Exponential midpoint zoom is sqrt(2 * 20) ≈ 6.32x, and inverse-scale position progress > 0.7.
        assertEquals(6.3246f, atHalf.zoom, 0.01f)
        assertTrue(atHalf.centerX > 0.48f, "Expected early pan progress while zoomed out, got ${atHalf.centerX}")
    }
}
