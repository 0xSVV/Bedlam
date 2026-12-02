package ru.shapovalov.bedlam.feature.session.presentation

import com.arkivanov.mvikotlin.main.store.DefaultStoreFactory
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.extension.ExtendWith
import ru.shapovalov.bedlam.feature.session.domain.model.SessionInfo
import ru.shapovalov.bedlam.feature.session.domain.repository.SessionInfoRepository
import ru.shapovalov.bedlam.testing.FakeHysteriaClient
import ru.shapovalov.bedlam.testing.MainDispatcherExtension
import ru.shapovalov.bedlam.testing.disposeAfter
import ru.shapovalov.hysteria.ConnectionState
import ru.shapovalov.hysteria.api.ConnectionInfo

@ExtendWith(MainDispatcherExtension::class)
class SessionRaceTest {

    @Test
    fun `in-flight fetch completing after disconnect cannot overwrite disconnected state`() = runTest {
        val deferred = CompletableDeferred<Result<SessionInfo>>()
        val client = FakeHysteriaClient()
        val repo = object : SessionInfoRepository {
            override suspend fun fetch(): Result<SessionInfo> = deferred.await()
        }
        val store = SessionStoreFactory(DefaultStoreFactory(), repo, client).create()
        store.disposeAfter { s ->
            client.connectionState.value = ConnectionState.Connected(
                info = ConnectionInfo("1.2.3.4:443", true, 1, 1),
                connectedSinceMillis = 1_000L,
                connectedSinceElapsedRealtime = 500L,
            )
            assertEquals(true, s.state.isLoading)

            client.connectionState.value = ConnectionState.Disconnected()
            assertFalse(s.state.tunnelUp)
            assertFalse(s.state.isLoading)
            assertNull(s.state.info)

            deferred.complete(
                Result.success(
                    SessionInfo(
                        ipv4 = "203.0.113.10",
                        ipv6 = null,
                        asn = null,
                        asOrganization = null,
                        country = null,
                        city = null,
                        region = null,
                        latitude = null,
                        longitude = null,
                    ),
                ),
            )
            assertFalse(s.state.tunnelUp)
            assertNull(s.state.info)
        }
    }
}
