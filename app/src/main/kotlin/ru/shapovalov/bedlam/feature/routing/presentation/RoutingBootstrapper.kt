package ru.shapovalov.bedlam.feature.routing.presentation

import com.arkivanov.mvikotlin.extensions.coroutines.CoroutineBootstrapper
import kotlinx.coroutines.launch
import ru.shapovalov.bedlam.core.appfilter.domain.model.AppFilter
import ru.shapovalov.bedlam.core.appfilter.domain.repository.AppFilterRepository
import ru.shapovalov.bedlam.core.routing.domain.model.RoutingConfig
import ru.shapovalov.bedlam.core.routing.domain.repository.RoutingRepository
import ru.shapovalov.bedlam.core.vpn.VpnAppliedState
import ru.shapovalov.bedlam.core.vpn.VpnSessionCoordinator

internal sealed interface Action {
    data class ConfigChanged(val config: RoutingConfig) : Action
    data class AppFilterChanged(val appFilter: AppFilter) : Action
    data class AppliedStateChanged(val appliedState: VpnAppliedState) : Action
}

internal class RoutingBootstrapper(
    private val routingRepository: RoutingRepository,
    private val appFilterRepository: AppFilterRepository,
    private val vpnSessionCoordinator: VpnSessionCoordinator,
) : CoroutineBootstrapper<Action>() {

    override fun invoke() {
        scope.launch {
            routingRepository.observe().collect { dispatch(Action.ConfigChanged(it)) }
        }
        scope.launch {
            appFilterRepository.observe().collect { dispatch(Action.AppFilterChanged(it)) }
        }
        scope.launch {
            vpnSessionCoordinator.appliedState.collect { dispatch(Action.AppliedStateChanged(it)) }
        }
    }
}
