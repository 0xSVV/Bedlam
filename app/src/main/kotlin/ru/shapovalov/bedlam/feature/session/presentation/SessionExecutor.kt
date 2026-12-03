package ru.shapovalov.bedlam.feature.session.presentation

import com.arkivanov.mvikotlin.extensions.coroutines.CoroutineExecutor
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import ru.shapovalov.bedlam.feature.session.domain.repository.SessionInfoRepository

internal class SessionExecutor(
    private val repository: SessionInfoRepository,
) : CoroutineExecutor<SessionStore.Intent, Action, SessionStore.State, Msg, Nothing>() {

    private var loadJob: Job? = null
    private var loadGeneration: Long = 0L

    override fun executeAction(action: Action) {
        when (action) {
            Action.Load -> load(force = false)
            Action.RouteChanged -> load(force = true)
        }
    }

    override fun executeIntent(intent: SessionStore.Intent) {
        when (intent) {
            SessionStore.Intent.Refresh -> load(force = false)
        }
    }

    private fun load(force: Boolean) {
        if (!force && state().isLoading) return
        val generation = ++loadGeneration
        loadJob?.cancel()
        dispatch(Msg.LoadingStarted)
        loadJob = scope.launch {
            repository.fetch()
                .onSuccess { info ->
                    if (generation == loadGeneration) {
                        dispatch(Msg.LoadingSucceeded(info))
                    }
                }
                .onFailure { error ->
                    if (generation == loadGeneration) {
                        dispatch(Msg.LoadingFailed(error.message))
                    }
                }
        }
    }
}
