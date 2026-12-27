package ru.shapovalov.bedlam.feature.session.presentation

import com.arkivanov.mvikotlin.main.store.DefaultStoreFactory
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.extension.ExtendWith
import ru.shapovalov.bedlam.core.appfilter.domain.usecase.ObserveAppFilterUseCase
import ru.shapovalov.bedlam.core.profile.domain.usecase.ObserveActiveProfileUseCase
import ru.shapovalov.bedlam.core.vpn.VpnRuntimeStateRepository
import ru.shapovalov.bedlam.core.vpn.VpnSessionCoordinator
import ru.shapovalov.bedlam.feature.session.domain.model.SessionInfo
import ru.shapovalov.bedlam.feature.session.domain.repository.SessionInfoRepository
import ru.shapovalov.bedlam.testing.FakeAppFilterRepository
import ru.shapovalov.bedlam.testing.FakeHysteriaClient
import ru.shapovalov.bedlam.testing.FakeProfileRepository
import ru.shapovalov.bedlam.testing.FakeSessionInfoRepository
import ru.shapovalov.bedlam.testing.InMemoryPreferencesDataStore
import ru.shapovalov.bedlam.testing.MainDispatcherExtension
import ru.shapovalov.bedlam.testing.disposeAfter
import ru.shapovalov.bedlam.testing.sessionInfo
import ru.shapovalov.bedlam.testing.testConnected
import ru.shapovalov.bedlam.testing.testProfile
import ru.shapovalov.hysteria.ConnectionState
import java.io.IOException

@ExtendWith(MainDispatcherExtension::class)
class SessionRaceTest {

    private fun createStore(
        repo: SessionInfoRepository,
        client: FakeHysteriaClient,
        runtime: VpnRuntimeStateRepository = VpnRuntimeStateRepository(InMemoryPreferencesDataStore()),
        profiles: FakeProfileRepository = FakeProfileRepository(),
        coordinator: VpnSessionCoordinator = VpnSessionCoordinator(),
    ): SessionStore = SessionStoreFactory(
        storeFactory = DefaultStoreFactory(),
        repository = repo,
        client = client,
        observeActiveProfile = ObserveActiveProfileUseCase(profiles),
        observeAppFilter = ObserveAppFilterUseCase(FakeAppFilterRepository()),
        vpnSessionCoordinator = coordinator,
        runtimeStateRepository = runtime,
    ).create(clock = { 1_000L }).also { it.accept(SessionStore.Intent.SetForeground(true)) }

    @Test
    fun `pending switch displays the target once the previous tunnel has stopped`() = runTest {
        val runtime = VpnRuntimeStateRepository(InMemoryPreferencesDataStore())
        runtime.markStarting(1L, "a", "Home")
        runtime.markStopping(1L, "USER", "switch")
        runtime.markStopped("USER")
        val coordinator = VpnSessionCoordinator()
        coordinator.beginProfileSwitch("switch")
        val profiles = FakeProfileRepository(listOf(testProfile("b", name = "Work")), activeId = "b")
        val repo = FakeSessionInfoRepository()
        createStore(repo, FakeHysteriaClient(), runtime, profiles, coordinator).disposeAfter { store ->
            assertEquals(ConnectionState.Connecting, store.state.connectionState)
            assertEquals("Work", store.state.activeProfileName)
            assertEquals(0, repo.fetchCount)
        }
    }

    @Test
    fun `pending network startup shows the tunnel owner and never does a direct lookup`() = runTest {
        val runtime = VpnRuntimeStateRepository(InMemoryPreferencesDataStore())
        runtime.markStarting(1L, "a", "Home")
        val client = FakeHysteriaClient()
        val repo = FakeSessionInfoRepository()
        val profiles = FakeProfileRepository(listOf(testProfile("b", name = "Work")), activeId = "b")

        createStore(repo, client, runtime, profiles).disposeAfter { store ->
            assertEquals(ConnectionState.Connecting, store.state.connectionState)
            assertEquals("Home", store.state.activeProfileName)
            store.accept(SessionStore.Intent.Refresh)
            assertEquals(0, repo.fetchCount)

            client.connectionState.value = testConnected()
            assertEquals("Home", store.state.activeProfileName)
            assertEquals(1, repo.fetchCount)

            runtime.markStopping(1L, "USER", null)
            client.connectionState.value = ConnectionState.Disconnected()
            assertEquals("Work", store.state.activeProfileName)
            assertEquals(2, repo.fetchCount)
        }
    }

    @Test
    fun `stale fetch completing after route change cannot overwrite newer info`() = runTest {
        val first = CompletableDeferred<Result<SessionInfo>>()
        val second = CompletableDeferred<Result<SessionInfo>>()
        var calls = 0
        val client = FakeHysteriaClient()
        val repo = object : SessionInfoRepository {
            override suspend fun fetch(): Result<SessionInfo> =
                if (++calls == 1) first.await() else second.await()
        }
        createStore(repo, client).disposeAfter { s ->
            assertEquals(true, s.state.isLoading)

            client.connectionState.value = testConnected()
            assertEquals(2, calls)

            second.complete(Result.success(sessionInfo(ipv4 = "198.51.100.20")))
            assertEquals("198.51.100.20", s.state.info?.ipv4)
            assertFalse(s.state.isLoading)

            first.complete(Result.success(sessionInfo(ipv4 = "203.0.113.10")))
            assertEquals("198.51.100.20", s.state.info?.ipv4)
        }
    }

    @Test
    fun `disconnect followed by failed lookup clears previous IP and timestamp`() = runTest {
        var calls = 0
        val client = FakeHysteriaClient().apply {
            connectionState.value = testConnected()
        }
        val repo = object : SessionInfoRepository {
            override suspend fun fetch(): Result<SessionInfo> =
                if (++calls == 1) Result.success(sessionInfo(ipv4 = "198.51.100.20"))
                else Result.failure(IOException("offline"))
        }
        createStore(repo, client).disposeAfter { s ->
            assertEquals("198.51.100.20", s.state.info?.ipv4)
            assertEquals(1_000L, s.state.lastCheckedAtMillis)

            client.connectionState.value = ConnectionState.Disconnected()

            assertEquals(2, calls)
            assertNull(s.state.info)
            assertNull(s.state.lastCheckedAtMillis)
            assertEquals("offline", s.state.errorMessage)
            assertFalse(s.state.isLoading)
        }
    }
}
