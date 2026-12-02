package ru.shapovalov.bedlam.feature.session.presentation

import com.arkivanov.mvikotlin.extensions.coroutines.CoroutineExecutor
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import ru.shapovalov.bedlam.feature.session.domain.repository.SessionInfoRepository
import ru.shapovalov.hysteria.ConnectionState

internal class SessionExecutor(
    private val repository: SessionInfoRepository,
) : CoroutineExecutor<SessionStore.Intent, Action, SessionStore.State, Msg, Nothing>() {

    private var loadJob: Job? = null
    private var loadGeneration: Long = 0L

    override fun executeAction(action: Action) {
        when (action) {
            is Action.TunnelStateChanged -> onTunnelState(action.state)
        }
    }

    override fun executeIntent(intent: SessionStore.Intent) {
        when (intent) {
            SessionStore.Intent.Refresh -> load()
        }
    }

    private fun onTunnelState(tunnel: ConnectionState) {
        when (tunnel) {
            is ConnectionState.Connected -> {
                dispatch(Msg.TunnelUp)
                if (state().info == null || state().isStale) {
                    load()
                }
            }

            is ConnectionState.Connecting, is ConnectionState.Reconnecting -> {
                cancelInFlightLoad()
                dispatch(Msg.TunnelWobbling)
            }

            is ConnectionState.Disconnected, is ConnectionState.Error -> {
                cancelInFlightLoad()
                dispatch(Msg.TunnelDown)
            }
        }
    }

    private fun cancelInFlightLoad() {
        loadGeneration++
        loadJob?.cancel()
        loadJob = null
    }

    private fun load() {
        if (state().isLoading || !state().tunnelUp) return
        val generation = ++loadGeneration
        dispatch(Msg.LoadingStarted)
        loadJob = scope.launch {
            repository.fetch()
                .onSuccess { info ->
                    if (generation == loadGeneration && state().tunnelUp) {
                        dispatch(Msg.LoadingSucceeded(info))
                    }
                }
                .onFailure { error ->
                    if (generation == loadGeneration && state().tunnelUp) {
                        dispatch(Msg.LoadingFailed(error.message))
                    }
                }
        }
    }
}
