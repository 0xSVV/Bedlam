package ru.shapovalov.bedlam.feature.session.presentation

import com.arkivanov.mvikotlin.extensions.coroutines.CoroutineBootstrapper
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import ru.shapovalov.bedlam.core.appfilter.domain.model.AppFilterMode
import ru.shapovalov.bedlam.core.appfilter.domain.usecase.ObserveAppFilterUseCase
import ru.shapovalov.bedlam.core.profile.domain.usecase.ObserveActiveProfileUseCase
import ru.shapovalov.hysteria.ConnectionState
import ru.shapovalov.hysteria.api.HysteriaClient

internal sealed interface Action {
    data object Load : Action
    data object RouteChanged : Action
    data class ConnectionStateChanged(val state: ConnectionState) : Action
    data class ActiveProfileChanged(val name: String?) : Action
    data class AppFilterChanged(val mode: AppFilterMode, val selectedCount: Int) : Action
}

internal class SessionBootstrapper(
    private val client: HysteriaClient,
    private val observeActiveProfile: ObserveActiveProfileUseCase? = null,
    private val observeAppFilter: ObserveAppFilterUseCase? = null,
) : CoroutineBootstrapper<Action>() {

    override fun invoke() {
        dispatch(Action.Load)
        scope.launch {
            client.state.collect { state ->
                dispatch(Action.ConnectionStateChanged(state))
            }
        }
        scope.launch {
            client.state
                .map { state -> (state as? ConnectionState.Connected)?.info?.connectionSequence }
                .distinctUntilChanged()
                .drop(1)
                .collect { dispatch(Action.RouteChanged) }
        }
        if (observeActiveProfile != null) {
            scope.launch {
                observeActiveProfile()
                    .map { it?.name }
                    .distinctUntilChanged()
                    .collect { dispatch(Action.ActiveProfileChanged(it)) }
            }
        }
        if (observeAppFilter != null) {
            scope.launch {
                observeAppFilter()
                    .map { it.mode to it.packages.size }
                    .distinctUntilChanged()
                    .collect { (mode, count) ->
                        dispatch(Action.AppFilterChanged(mode, count))
                    }
            }
        }
    }
}
