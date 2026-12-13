package ru.shapovalov.bedlam.core.vpn

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import ru.shapovalov.bedlam.testing.FakeProfileRepository
import ru.shapovalov.bedlam.testing.testConnected
import ru.shapovalov.bedlam.testing.testProfile
import ru.shapovalov.hysteria.ConnectionState

@OptIn(ExperimentalCoroutinesApi::class)
class ReconnectProfileUseCaseTest {

    private val saved = testProfile("p1", name = "Home", address = "saved.example:443")
    private val other = testProfile("p2", name = "Work", address = "other.example:443")
    private val clientState = MutableStateFlow<ConnectionState>(testConnected())
    private val runtimeState = MutableStateFlow(
        VpnRuntimeState(desiredRunning = true, status = VpnRuntimeStatus.Running, profileId = "p1"),
    )
    private val events = mutableListOf<String>()
    private var consentRequired = false
    private var requestedStopId: String? = null

    private fun useCase(): ReconnectProfileUseCase = ReconnectProfileUseCase(
        clientState = clientState,
        runtimeState = runtimeState,
        consentRequired = { consentRequired },
        stopTunnel = {
            events += "stop"
            requestedStopId = it
        },
        startTunnel = { events += "start ${it.config.server.address}" },
        loadProfile = FakeProfileRepository(listOf(saved, other))::get,
    )

    private fun clientStopped() {
        clientState.value = ConnectionState.Disconnected()
    }

    private fun markStopping(stopRequestId: String? = requestedStopId) {
        runtimeState.update {
            it.copy(
                desiredRunning = false,
                status = VpnRuntimeStatus.Stopping,
                stopRequestId = stopRequestId,
            )
        }
    }

    private fun markStopped() {
        runtimeState.update { it.copy(desiredRunning = false, status = VpnRuntimeStatus.Stopped) }
    }

    @Test
    fun `reconnect starts the saved profile only after the tunnel has stopped`() = runTest {
        val reconnect = launch { useCase()("p1") }
        runCurrent()
        assertEquals(listOf("stop"), events)

        clientStopped()
        markStopping()
        runCurrent()
        assertEquals(listOf("stop"), events)

        advanceTimeBy(29_999)
        markStopped()
        runCurrent()
        assertEquals(listOf("stop", "start saved.example:443"), events)
        assertTrue(reconnect.isCompleted)
    }

    @Test
    fun `reconnect waits for the client as well as the stopped record`() = runTest {
        launch { useCase()("p1") }
        runCurrent()

        markStopping()
        markStopped()
        runCurrent()
        assertEquals(listOf("stop"), events)

        clientStopped()
        runCurrent()
        assertEquals(listOf("stop", "start saved.example:443"), events)
    }

    @Test
    fun `reconnect gives up when the tunnel does not stop in time`() = runTest {
        val reconnect = launch { useCase()("p1") }
        runCurrent()

        advanceTimeBy(30_001)
        runCurrent()
        assertTrue(reconnect.isCompleted)

        clientStopped()
        markStopping()
        markStopped()
        runCurrent()
        assertEquals(listOf("stop"), events)
    }

    @Test
    fun `reconnect does not restart after a later stop request`() = runTest {
        val reconnect = launch { useCase()("p1") }
        runCurrent()
        markStopping()
        runCurrent()

        markStopping(stopRequestId = null)
        clientStopped()
        markStopped()
        runCurrent()

        assertEquals(listOf("stop"), events)
        assertTrue(reconnect.isCompleted)
    }

    @Test
    fun `only the later of two reconnects starts the profile`() = runTest {
        val useCase = useCase()
        launch { useCase("p1") }
        runCurrent()
        markStopping()

        launch { useCase("p1") }
        runCurrent()
        markStopping()
        clientStopped()
        markStopped()
        runCurrent()

        assertEquals(listOf("stop", "stop", "start saved.example:443"), events)
    }

    @Test
    fun `reconnect finishes after its caller is cancelled`() = runTest {
        val reconnect = launch { useCase()("p1") }
        runCurrent()

        reconnect.cancel()
        clientStopped()
        markStopping()
        markStopped()
        runCurrent()

        assertEquals(listOf("stop", "start saved.example:443"), events)
    }

    @Test
    fun `reconnect leaves a tunnel of another profile alone`() = runTest {
        runtimeState.update { it.copy(profileId = "p2") }

        useCase()("p1")

        assertEquals(emptyList<String>(), events)
    }

    @Test
    fun `reconnect leaves the tunnel running without VPN consent`() = runTest {
        consentRequired = true

        useCase()("p1")

        assertEquals(emptyList<String>(), events)
    }

    @Test
    fun `reconnect does nothing without a running tunnel`() = runTest {
        clientStopped()

        useCase()("p1")

        assertEquals(emptyList<String>(), events)
    }

    @Test
    fun `switching starts the other profile once the tunnel has stopped`() = runTest {
        val switch = launch { useCase().switchTo("p2") }
        runCurrent()
        assertEquals(listOf("stop"), events)

        clientStopped()
        markStopping()
        markStopped()
        runCurrent()

        assertEquals(listOf("stop", "start other.example:443"), events)
        assertFalse(switch.isCompleted)

        clientState.value = ConnectionState.Connecting
        runCurrent()

        assertTrue(switch.isCompleted)
    }

    @Test
    fun `switching gives up waiting for a tunnel that never starts and returns StartTimeout`() = runTest {
        val switch = async { useCase().switchTo("p2") }
        runCurrent()
        clientStopped()
        markStopping()
        markStopped()

        advanceTimeBy(10_001)

        assertEquals(listOf("stop", "start other.example:443"), events)
        assertEquals(
            ProfileSwitchResult.Failed(
                reason = ProfileSwitchResult.Failed.Reason.StartTimeout,
                previousTunnelStillActive = false,
            ),
            switch.await(),
        )
    }

    @Test
    fun `switching returns StopTimeout with previous tunnel still active when stop never finishes`() = runTest {
        val switch = async { useCase().switchTo("p2") }
        runCurrent()
        advanceTimeBy(30_001)

        assertEquals(
            ProfileSwitchResult.Failed(
                reason = ProfileSwitchResult.Failed.Reason.StopTimeout,
                previousTunnelStillActive = true,
            ),
            switch.await(),
        )
    }

    @Test
    fun `switching returns StartFailed with previousTunnelStillActive false when start throws after stop`() = runTest {
        val failingUseCase = ReconnectProfileUseCase(
            clientState = clientState,
            runtimeState = runtimeState,
            consentRequired = { false },
            stopTunnel = {
                events += "stop"
                requestedStopId = it
            },
            startTunnel = { throw IllegalStateException("start failed") },
            loadProfile = FakeProfileRepository(listOf(saved, other))::get,
        )
        val switch = async { failingUseCase.switchTo("p2") }
        runCurrent()
        clientStopped()
        markStopping()
        markStopped()
        runCurrent()

        assertEquals(
            ProfileSwitchResult.Failed(
                reason = ProfileSwitchResult.Failed.Reason.StartFailed,
                previousTunnelStillActive = false,
            ),
            switch.await(),
        )
    }

    @Test
    fun `switching returns Superseded when a later stop request interrupts it`() = runTest {
        val switch = async { useCase().switchTo("p2") }
        runCurrent()
        clientStopped()
        markStopping(stopRequestId = "later-user-disconnect")
        markStopped()
        runCurrent()

        assertEquals(ProfileSwitchResult.Superseded, switch.await())
        assertEquals(listOf("stop"), events)
    }

    @Test
    fun `switching returns Failed on unmet VPN consent and missing target`() = runTest {
        consentRequired = true
        assertEquals(
            ProfileSwitchResult.Failed(
                reason = ProfileSwitchResult.Failed.Reason.ConsentRequired,
                previousTunnelStillActive = true,
            ),
            useCase().switchTo("p2"),
        )
        assertEquals(emptyList<String>(), events)

        consentRequired = false
        val missing = async { useCase().switchTo("missing") }
        runCurrent()
        clientStopped()
        markStopping()
        markStopped()
        runCurrent()
        assertEquals(
            ProfileSwitchResult.Failed(
                reason = ProfileSwitchResult.Failed.Reason.MissingTarget,
                previousTunnelStillActive = false,
            ),
            missing.await(),
        )
    }

    @Test
    fun `switching does nothing without a running tunnel`() = runTest {
        clientStopped()

        assertEquals(ProfileSwitchResult.Switched, useCase().switchTo("p2"))

        assertEquals(emptyList<String>(), events)
    }

    @Test
    fun `the tunnel uses a profile only while it runs with that profile`() = runTest {
        val useCase = useCase()
        assertTrue(useCase.isTunnelUsing("p1"))
        assertFalse(useCase.isTunnelUsing("p2"))

        clientStopped()
        assertFalse(useCase.isTunnelUsing("p1"))
    }
}
