package ru.shapovalov.bedlam.feature.dashboard.ui

import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import ru.shapovalov.bedlam.core.latency.LatencyResult
import ru.shapovalov.bedlam.feature.dashboard.presentation.DashboardStore
import ru.shapovalov.hysteria.ConnectionState
import ru.shapovalov.hysteria.api.ConnectionInfo

class DashboardWinterTest {
    @Test
    fun `fireworks follow the tunnel independently of route checks`() {
        val connected = DashboardStore.State(
            activeProfileId = "active",
            connectionState = ConnectionState.Connected(ConnectionInfo("example.com:443", true, 1, 1L), 1L, 1L),
        )
        for (result in listOf(
            LatencyResult.Idle, LatencyResult.Measuring, LatencyResult.Success(34),
            LatencyResult.Unreachable, LatencyResult.TimedOut, LatencyResult.NoNetwork,
            LatencyResult.ConnectionFailed,
        )) {
            val testing = connected.copy(latencies = mapOf("active" to result, "other" to LatencyResult.Measuring))
            assertTrue(testing.showFireworks)
            assertFalse(testing.copy(connectionState = ConnectionState.Disconnected()).showFireworks)
        }
        assertFalse(connected.copy(isSwitching = true).showFireworks)
        assertFalse(connected.copy(pendingSwitchProfileId = "other").showFireworks)
        assertFalse(connected.copy(connectionState = ConnectionState.Reconnecting(1, "offline")).showFireworks)
    }
}
