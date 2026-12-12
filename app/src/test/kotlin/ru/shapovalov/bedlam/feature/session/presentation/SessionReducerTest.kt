package ru.shapovalov.bedlam.feature.session.presentation

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test
import ru.shapovalov.bedlam.testing.reduceAll
import ru.shapovalov.bedlam.testing.sessionInfo

class SessionReducerTest {

    private val info = sessionInfo()

    @Test
    fun `loading messages track the request`() {
        val failed = SessionStore.State(errorMessage = "old")

        val started = SessionReducer.reduceAll(failed, Msg.LoadingStarted())
        assertEquals(SessionStore.State(isLoading = true), started)

        val succeeded = SessionReducer.reduceAll(started, Msg.LoadingSucceeded(info, checkedAtMillis = 42L))
        assertEquals(SessionStore.State(info = info, lastCheckedAtMillis = 42L), succeeded)

        val retried = SessionReducer.reduceAll(
            succeeded,
            Msg.LoadingStarted(invalidatePrevious = false),
            Msg.LoadingFailed("offline"),
        )
        assertEquals(
            SessionStore.State(info = info, lastCheckedAtMillis = 42L, errorMessage = "offline"),
            retried,
        )

        val invalidated = SessionReducer.reduceAll(
            succeeded,
            Msg.LoadingStarted(invalidatePrevious = true),
            Msg.LoadingFailed("offline"),
        )
        assertNull(invalidated.info)
        assertNull(invalidated.lastCheckedAtMillis)
        assertEquals("offline", invalidated.errorMessage)
    }
}
