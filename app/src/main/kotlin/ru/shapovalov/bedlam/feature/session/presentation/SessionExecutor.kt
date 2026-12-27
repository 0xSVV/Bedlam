package ru.shapovalov.bedlam.feature.session.presentation

import com.arkivanov.mvikotlin.extensions.coroutines.CoroutineExecutor
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import ru.shapovalov.bedlam.feature.session.domain.repository.SessionInfoRepository

internal class SessionExecutor(
    private val repository: SessionInfoRepository,
    private val clock: () -> Long = System::currentTimeMillis,
) : CoroutineExecutor<SessionStore.Intent, Action, SessionStore.State, Msg, Nothing>() {

    private var foreground = false
    private var lookupPending = false
    private var loadJob: Job? = null
    private var loadGeneration: Long = 0L

    override fun executeAction(action: Action) {
        when (action) {
            Action.Load -> if (!state().isRouteInFlux) load(force = false, invalidatePrevious = false)
            Action.RouteChanged -> load(force = true, invalidatePrevious = true)
            Action.RouteInFlux -> {
                lookupPending = false
                invalidateLookup()
            }
            is Action.ConnectionStateChanged -> dispatch(Msg.ConnectionStateChanged(action.state))
            is Action.ActiveProfileChanged -> dispatch(Msg.ActiveProfileChanged(action.name))
            is Action.AppFilterChanged -> dispatch(Msg.AppFilterChanged(action.mode, action.selectedCount))
            is Action.AppliedStateChanged -> dispatch(Msg.AppliedStateChanged(action.applied))
        }
    }

    override fun executeIntent(intent: SessionStore.Intent) {
        when (intent) {
            is SessionStore.Intent.SetForeground -> {
                foreground = intent.visible
                if (!foreground && state().isLoading) {
                    invalidateLookup()
                    lookupPending = true
                } else if (foreground && lookupPending && !state().isRouteInFlux) {
                    load(force = true, invalidatePrevious = true)
                }
            }
            SessionStore.Intent.Refresh -> {
                if (state().isRouteInFlux) return
                load(force = false, invalidatePrevious = false)
            }
        }
    }

    private fun invalidateLookup() {
        ++loadGeneration
        loadJob?.cancel()
        dispatch(Msg.RouteInvalidated)
    }

    private fun load(force: Boolean, invalidatePrevious: Boolean) {
        // The store survives when another screen covers Session. Coalesce route changes
        // without contacting IP providers until Session is visible again.
        if (!foreground) {
            if (invalidatePrevious) invalidateLookup()
            lookupPending = true
            return
        }
        lookupPending = false
        if (!force && state().isLoading) return
        val generation = ++loadGeneration
        loadJob?.cancel()
        dispatch(Msg.LoadingStarted(invalidatePrevious = invalidatePrevious))
        loadJob = scope.launch {
            repository.fetch()
                .onSuccess { info ->
                    if (generation == loadGeneration) {
                        dispatch(Msg.LoadingSucceeded(info = info, checkedAtMillis = clock()))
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
