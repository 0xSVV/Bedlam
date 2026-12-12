package ru.shapovalov.bedlam.feature.session.presentation

import com.arkivanov.mvikotlin.core.store.Store
import com.arkivanov.mvikotlin.main.store.DefaultStoreFactory
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.extension.ExtendWith
import ru.shapovalov.bedlam.testing.FakeSessionInfoRepository
import ru.shapovalov.bedlam.testing.MainDispatcherExtension
import ru.shapovalov.bedlam.testing.TestBootstrapper
import ru.shapovalov.bedlam.testing.disposeAfter
import ru.shapovalov.bedlam.testing.sessionInfo
import java.io.IOException

@ExtendWith(MainDispatcherExtension::class)
class SessionExecutorTest {

    private fun store(
        repository: FakeSessionInfoRepository,
        bootstrapper: TestBootstrapper<Action>,
        clock: () -> Long = { 5_000L },
    ): Store<SessionStore.Intent, SessionStore.State, Nothing> = DefaultStoreFactory().create(
        initialState = SessionStore.State(),
        bootstrapper = bootstrapper,
        executorFactory = { SessionExecutor(repository, clock) },
        reducer = SessionReducer,
    )

    @Test
    fun `initial load fetches session info even without a tunnel`() = runTest {
        val repository = FakeSessionInfoRepository()
        val actions = TestBootstrapper<Action>()
        store(repository, actions).disposeAfter { store ->
            actions.send(Action.Load)

            assertEquals(1, repository.fetchCount)
            assertEquals(sessionInfo(), store.state.info)
            assertFalse(store.state.isLoading)
        }
    }

    @Test
    fun `refresh while loading does not fetch again`() = runTest {
        val gate = CompletableDeferred<Unit>()
        val repository = FakeSessionInfoRepository()
        repository.gate = gate
        val actions = TestBootstrapper<Action>()
        store(repository, actions).disposeAfter { store ->
            actions.send(Action.Load)
            assertTrue(store.state.isLoading)

            store.accept(SessionStore.Intent.Refresh)
            assertEquals(1, repository.fetchCount)

            gate.complete(Unit)

            assertEquals(1, repository.fetchCount)
            assertEquals(sessionInfo(), store.state.info)
            assertFalse(store.state.isLoading)
        }
    }

    @Test
    fun `route change forces a fresh load`() = runTest {
        val repository = FakeSessionInfoRepository()
        val actions = TestBootstrapper<Action>()
        store(repository, actions).disposeAfter { store ->
            actions.send(Action.Load)
            assertEquals(1, repository.fetchCount)

            repository.result = Result.success(sessionInfo(ipv4 = "198.51.100.4"))
            actions.send(Action.RouteChanged)

            assertEquals(2, repository.fetchCount)
            assertEquals("198.51.100.4", store.state.info?.ipv4)
        }
    }

    @Test
    fun `refresh fetches again after a completed load`() = runTest {
        val repository = FakeSessionInfoRepository()
        val actions = TestBootstrapper<Action>()
        store(repository, actions).disposeAfter { store ->
            actions.send(Action.Load)
            repository.result = Result.success(sessionInfo(ipv4 = "198.51.100.9"))

            store.accept(SessionStore.Intent.Refresh)

            assertEquals(2, repository.fetchCount)
            assertEquals("198.51.100.9", store.state.info?.ipv4)
        }
    }

    @Test
    fun `a failed load reports its message`() = runTest {
        val repository = FakeSessionInfoRepository(Result.failure(IOException("offline")))
        val actions = TestBootstrapper<Action>()
        store(repository, actions).disposeAfter { store ->
            actions.send(Action.Load)

            assertEquals("offline", store.state.errorMessage)
            assertFalse(store.state.isLoading)
        }
    }

    @Test
    fun `route change invalidates previous info when the follow-up lookup fails`() = runTest {
        val repository = FakeSessionInfoRepository()
        val actions = TestBootstrapper<Action>()
        store(repository, actions).disposeAfter { store ->
            actions.send(Action.Load)
            assertEquals(sessionInfo(), store.state.info)
            assertEquals(5_000L, store.state.lastCheckedAtMillis)

            repository.result = Result.failure(IOException("offline"))
            actions.send(Action.RouteChanged)

            assertEquals(null, store.state.info)
            assertEquals(null, store.state.lastCheckedAtMillis)
            assertEquals("offline", store.state.errorMessage)
        }
    }

    @Test
    fun `manual refresh failure preserves previous info and last checked timestamp`() = runTest {
        val repository = FakeSessionInfoRepository()
        val actions = TestBootstrapper<Action>()
        store(repository, actions).disposeAfter { store ->
            actions.send(Action.Load)
            repository.result = Result.failure(IOException("timeout"))

            store.accept(SessionStore.Intent.Refresh)

            assertEquals(sessionInfo(), store.state.info)
            assertEquals(5_000L, store.state.lastCheckedAtMillis)
            assertEquals("timeout", store.state.errorMessage)
        }
    }

    @Test
    fun `privacy mask toggles on and off`() = runTest {
        val repository = FakeSessionInfoRepository()
        val actions = TestBootstrapper<Action>()
        store(repository, actions).disposeAfter { store ->
            assertFalse(store.state.privacyMasked)
            store.accept(SessionStore.Intent.TogglePrivacyMask)
            assertTrue(store.state.privacyMasked)
            store.accept(SessionStore.Intent.TogglePrivacyMask)
            assertFalse(store.state.privacyMasked)
        }
    }
}
