package ru.shapovalov.bedlam.feature.session.presentation

import com.arkivanov.mvikotlin.main.store.DefaultStoreFactory
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.extension.ExtendWith
import ru.shapovalov.bedlam.core.appfilter.domain.model.AppFilterMode
import ru.shapovalov.bedlam.core.vpn.AppliedAppPolicy
import ru.shapovalov.bedlam.core.vpn.BedlamLookupPolicy
import ru.shapovalov.bedlam.core.vpn.VpnSessionCoordinator
import ru.shapovalov.bedlam.core.vpn.resolveBedlamLookupPolicy
import ru.shapovalov.bedlam.testing.FakeHysteriaClient
import ru.shapovalov.bedlam.testing.FakeSessionInfoRepository
import ru.shapovalov.bedlam.testing.MainDispatcherExtension
import ru.shapovalov.bedlam.testing.disposeAfter
import ru.shapovalov.bedlam.testing.sessionInfo
import ru.shapovalov.bedlam.testing.testConnected
import ru.shapovalov.hysteria.ConnectionState
import ru.shapovalov.hysteria.api.ConnectionInfo

@ExtendWith(MainDispatcherExtension::class)
class SessionPolicyAndSummaryTest {

    @Test
    fun `lookup policy distinguishes allowlist exclusion from empty fallback`() {
        assertEquals(
            BedlamLookupPolicy.ExcludedByAllowlist,
            resolveBedlamLookupPolicy(
                appliedPolicy = AppliedAppPolicy.Allowlist(appliedCount = 2, requestedCount = 2),
                configuredMode = AppFilterMode.Allowlist,
                configuredSelectedCount = 2,
            ),
        )
        assertEquals(
            BedlamLookupPolicy.IncludedBedlamOnlyFallback,
            resolveBedlamLookupPolicy(
                appliedPolicy = AppliedAppPolicy.Allowlist(appliedCount = 0, requestedCount = 1, bedlamOnlyFallback = true),
                configuredMode = AppFilterMode.Allowlist,
                configuredSelectedCount = 1,
            ),
        )
        assertEquals(
            BedlamLookupPolicy.IncludedBlocklist,
            resolveBedlamLookupPolicy(
                appliedPolicy = AppliedAppPolicy.Blocklist(appliedCount = 3, requestedCount = 3),
                configuredMode = AppFilterMode.Blocklist,
                configuredSelectedCount = 3,
            ),
        )
    }

    @Test
    fun `session opened between tunnels waits for the replacement instead of looking up a direct address`() = runTest {
        val client = FakeHysteriaClient(ConnectionState.Disconnected())
        val repo = FakeSessionInfoRepository()
        val coordinator = VpnSessionCoordinator()
        coordinator.beginProfileSwitch("first")
        val store = DefaultStoreFactory().create(
            initialState = SessionStore.State(),
            bootstrapper = SessionBootstrapper(client = client, vpnSessionCoordinator = coordinator),
            executorFactory = { SessionExecutor(repo) },
            reducer = SessionReducer,
        )
        store.disposeAfter { s ->
            s.accept(SessionStore.Intent.SetForeground(true))
            assertEquals(ConnectionState.Connecting, s.state.connectionState)
            coordinator.beginProfileSwitch("replacement")
            coordinator.finishProfileSwitch("first")
            s.accept(SessionStore.Intent.Refresh)
            assertEquals(0, repo.fetchCount)
            client.connectionState.value = testConnected()
            coordinator.finishProfileSwitch("replacement")
            assertEquals(1, repo.fetchCount)
            assertTrue(s.state.connectionState is ConnectionState.Connected)
        }
    }

    @Test
    fun `policy reapply and network changes invalidate previous session result and guard refresh during reconnect`() = runTest {
        val client = FakeHysteriaClient(testConnected())
        val repo = FakeSessionInfoRepository()
        val coordinator = VpnSessionCoordinator()
        val store = DefaultStoreFactory().create(
            initialState = SessionStore.State(),
            bootstrapper = SessionBootstrapper(
                client = client,
                vpnSessionCoordinator = coordinator,
            ),
            executorFactory = {
                SessionExecutor(
                    repository = repo,
                    clock = { 1000L },
                )
            },
            reducer = SessionReducer,
        )
        store.disposeAfter { s ->
            assertEquals(0, repo.fetchCount)
            s.accept(SessionStore.Intent.SetForeground(true))
            assertEquals(1, repo.fetchCount)
            assertEquals("203.0.113.7", s.state.info?.ipv4)

            repo.result = Result.success(sessionInfo(ipv4 = "198.51.100.2"))
            coordinator.recordPolicyApplied(AppliedAppPolicy.Allowlist(1, 1))
            assertEquals(2, repo.fetchCount)
            assertEquals("198.51.100.2", s.state.info?.ipv4)

            repo.result = Result.success(sessionInfo(ipv4 = "198.51.100.3"))
            s.accept(SessionStore.Intent.SetForeground(false))
            coordinator.recordNetworkChanged()
            coordinator.recordNetworkChanged()
            assertEquals(2, repo.fetchCount)
            assertNull(s.state.info)
            s.accept(SessionStore.Intent.SetForeground(true))
            assertEquals(3, repo.fetchCount)
            assertEquals("198.51.100.3", s.state.info?.ipv4)

            // Reconnecting clears previous location/IP so stale data never looks current.
            client.connectionState.value = ConnectionState.Reconnecting(2, "lost")
            assertNull(s.state.info)
            assertNull(s.state.lastCheckedAtMillis)
            assertTrue(s.state.isRouteInFlux)

            // Manual refresh while route is in flux must be ignored until route stabilizes.
            repo.result = Result.success(sessionInfo(ipv4 = "198.51.100.4"))
            s.accept(SessionStore.Intent.Refresh)
            assertEquals(3, repo.fetchCount)
            assertNull(s.state.info)

            // Once the tunnel reconnects, exactly one new lookup runs.
            client.connectionState.value = ConnectionState.Connected(
                info = ConnectionInfo(
                    serverAddress = "example.com:443",
                    udpEnabled = true,
                    attempt = 2,
                    connectionSequence = 2L,
                ),
                connectedSinceMillis = 2_000L,
                connectedSinceElapsedRealtime = 2_000L,
            )
            assertFalse(s.state.isRouteInFlux)
            assertEquals(4, repo.fetchCount)
            assertEquals("198.51.100.4", s.state.info?.ipv4)
        }
    }
}
