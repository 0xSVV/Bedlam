package ru.shapovalov.bedlam.feature.session.presentation

import com.arkivanov.mvikotlin.extensions.coroutines.CoroutineBootstrapper
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import ru.shapovalov.hysteria.ConnectionState
import ru.shapovalov.hysteria.api.HysteriaClient

internal sealed interface Action {
    data object Load : Action
    data object RouteChanged : Action
}

internal class SessionBootstrapper(
    private val client: HysteriaClient,
) : CoroutineBootstrapper<Action>() {

    override fun invoke() {
        dispatch(Action.Load)
        scope.launch {
            client.state
                .map { it is ConnectionState.Connected }
                .distinctUntilChanged()
                .drop(1)
                .collect { dispatch(Action.RouteChanged) }
        }
    }
}
