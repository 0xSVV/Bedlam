package ru.shapovalov.bedlam.core.vpn

import kotlinx.coroutines.CompletableDeferred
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
import ru.shapovalov.bedlam.core.profile.domain.model.Profile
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
    private val coordinator = VpnSessionCoordinator()
    private var consentRequired = false
    private var requestedStopId: String? = null

    private fun useCase(
        load: suspend (String) -> Profile? = FakeProfileRepository(listOf(saved, other))::get,
    ): ReconnectProfileUseCase = ReconnectProfileUseCase(
        clientState = clientState,
        runtimeState = runtimeState,
        consentRequired = { consentRequired },
        stopTunnel = {
            events += "stop"
            requestedStopId = it
        },
        startTunnel = { profile, stopId ->
            assertEquals(requestedStopId, stopId)
            events += "start ${profile.config.server.address}"
        },
        loadProfile = load,
        coordinator = coordinator,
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

    private fun markStarting(profileId: String) {
        runtimeState.update {
            it.copy(
                desiredRunning = true,
                status = VpnRuntimeStatus.Starting,
                profileId = profileId,
                heartbeatAtMillis = System.currentTimeMillis(),
            )
        }
    }

    @Test
    fun `switch cancels an offline startup and waits for the replacement owner`() = runTest {
        clientStopped()
        markStarting("p1")
        val switch = async { useCase().switchTo("p2") }
        runCurrent()
        assertEquals(listOf("stop"), events)

        markStopping()
        markStopped()
        runCurrent()
        assertEquals(listOf("stop", "start other.example:443"), events)
        assertFalse(switch.isCompleted)

        markStarting("p2")
        assertEquals(ProfileSwitchResult.Switched, switch.await())
    }

    @Test
    fun `an offline startup belongs only to its runtime profile`() = runTest {
        clientStopped()
        markStarting("p1")
        val reconnect = useCase()
        assertTrue(reconnect.isTunnelUsing("p1"))
        assertFalse(reconnect.isTunnelUsing("p2"))
    }

    @Test
    fun `manual disconnect while loading the target prevents a later restart`() = runTest {
        val read = CompletableDeferred<Profile>()
        val switch = async { useCase { read.await() }.switchTo("p2") }
        runCurrent()
        clientStopped()
        markStopping()
        markStopped()
        runCurrent()
        assertFalse(switch.isCompleted)

        markStopping(stopRequestId = null)
        markStopped()
        read.complete(other)
        assertEquals(ProfileSwitchResult.Superseded, switch.await())
        assertEquals(listOf("stop"), events)
    }

    @Test
    fun `manual disconnect after submitting a start supersedes the switch immediately`() = runTest {
        val switch = async { useCase().switchTo("p2") }
        runCurrent()
        clientStopped()
        markStopping()
        markStopped()
        runCurrent()
        assertEquals(listOf("stop", "start other.example:443"), events)

        markStopping(stopRequestId = null)
        runCurrent()
        assertTrue(switch.isCompleted)
        assertEquals(ProfileSwitchResult.Superseded, switch.await())
    }

    @Test
    fun `another profile starting cannot complete a switch to the target`() = runTest {
        val switch = async { useCase().switchTo("p2") }
        runCurrent()
        clientStopped()
        markStopping()
        markStopped()
        runCurrent()
        markStarting("p1")
        assertEquals(ProfileSwitchResult.Superseded, switch.await())
    }

    @Test
    fun `service revalidates the stored profile before dialing after a network wait`() = runTest {
        val profiles = FakeProfileRepository(listOf(saved, other), activeId = "p1")
        assertEquals(saved, profiles.profileForStart("p1"))
        profiles.setActiveId("p2")
        assertEquals(null, profiles.profileForStart("p1"))
        assertEquals(other, profiles.profileForStart(null))
        profiles.delete("p2")
        assertEquals(null, profiles.profileForStart("p2"))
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
        assertEquals(requestedStopId, coordinator.appliedState.value.pendingSwitchId)
        markStarting("p1")
        runCurrent()
        assertTrue(reconnect.isCompleted)
        assertEquals(null, coordinator.appliedState.value.pendingSwitchId)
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
        val switch = async { useCase().switchTo("p2") }
        runCurrent()
        assertEquals(listOf("stop"), events)

        clientStopped()
        markStopping()
        markStopped()
        runCurrent()

        assertEquals(listOf("stop", "start other.example:443"), events)
        assertFalse(switch.isCompleted)

        markStarting("p2")
        clientState.value = ConnectionState.Connecting
        runCurrent()

        assertEquals(ProfileSwitchResult.Switched, switch.await())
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
            startTunnel = { _, _ -> throw IllegalStateException("start failed") },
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
