package ru.shapovalov.bedlam.core.vpn

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class VpnServiceCommandsTest {
    @Test
    fun `new foreground survives an old native stop completing after a restart`() = runTest {
        val closed = CompletableDeferred<Unit>()
        var foreground = true
        val stops = mutableListOf<Int>()
        val commands = VpnServiceCommands(
            stopSelfResult = { stops.add(it) },
            clearForeground = { foreground = false },
        )
        commands.received(1)
        commands.received(2)
        val oldStop = launch(start = CoroutineStart.UNDISPATCHED) {
            closed.await()
            commands.finishStop(2)
        }
        commands.received(3)
        closed.complete(Unit)
        oldStop.join()
        assertTrue(foreground)
        assertTrue(stops.isEmpty())

        commands.received(4)
        commands.finishStop(4)
        assertFalse(foreground)
        assertEquals(listOf(4), stops)
    }

    @Test
    fun `Android can already have a newer start queued before onStartCommand delivery`() {
        var foreground = true
        val commands = VpnServiceCommands({ false }, { foreground = false })
        commands.received(1)
        commands.finishStop(1)
        assertTrue(foreground)
    }
}
