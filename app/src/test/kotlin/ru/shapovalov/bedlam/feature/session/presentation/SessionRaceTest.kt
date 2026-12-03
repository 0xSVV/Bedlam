package ru.shapovalov.bedlam.feature.session.presentation

import com.arkivanov.mvikotlin.main.store.DefaultStoreFactory
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.extension.ExtendWith
import ru.shapovalov.bedlam.feature.session.domain.model.SessionInfo
import ru.shapovalov.bedlam.feature.session.domain.repository.SessionInfoRepository
import ru.shapovalov.bedlam.testing.FakeHysteriaClient
import ru.shapovalov.bedlam.testing.MainDispatcherExtension
import ru.shapovalov.bedlam.testing.disposeAfter
import ru.shapovalov.bedlam.testing.sessionInfo
import ru.shapovalov.bedlam.testing.testConnected

@ExtendWith(MainDispatcherExtension::class)
class SessionRaceTest {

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
        val store = SessionStoreFactory(DefaultStoreFactory(), repo, client).create()
        store.disposeAfter { s ->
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
}
