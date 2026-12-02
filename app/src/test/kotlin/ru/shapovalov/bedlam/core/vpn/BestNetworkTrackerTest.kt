package ru.shapovalov.bedlam.core.vpn

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test

class BestNetworkTrackerTest {

    @Test
    fun `promotes newly available best network even without losing previous network`() {
        val tracker = BestNetworkTracker<String>()
        tracker.onAvailable("cellular")
        assertEquals("cellular", tracker.select(setOf("cellular")))

        // Android 12+ registerBestMatchingNetworkCallback calls onAvailable(wifi)
        // without calling onLost(cellular) while cellular remains in standby.
        tracker.onAvailable("wifi")
        assertEquals("wifi", tracker.select(setOf("cellular", "wifi")))
    }

    @Test
    fun `falls back to previous eligible network when current best is lost`() {
        val tracker = BestNetworkTracker<String>()
        tracker.onAvailable("cellular")
        tracker.onAvailable("wifi")
        tracker.onLost("wifi")

        assertEquals("cellular", tracker.select(setOf("cellular")))
    }

    @Test
    fun `re-promoting an earlier network moves it ahead of newer standby networks`() {
        val tracker = BestNetworkTracker<String>()
        tracker.onAvailable("cellular")
        tracker.onAvailable("wifi")
        tracker.onAvailable("cellular")

        assertEquals("cellular", tracker.select(setOf("cellular", "wifi")))
    }

    @Test
    fun `returns null when no eligible candidates remain`() {
        val tracker = BestNetworkTracker<String>()
        tracker.onAvailable("wifi")
        tracker.onLost("wifi")

        assertNull(tracker.select(emptySet()))
    }
}
