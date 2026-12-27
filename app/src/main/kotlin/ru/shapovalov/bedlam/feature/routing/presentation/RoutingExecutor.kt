package ru.shapovalov.bedlam.feature.routing.presentation

import com.arkivanov.mvikotlin.extensions.coroutines.CoroutineExecutor
import kotlinx.coroutines.launch
import ru.shapovalov.bedlam.core.routing.domain.repository.RoutingRepository
import ru.shapovalov.bedlam.core.routing.domain.usecase.AddPresetUseCase
import ru.shapovalov.bedlam.core.routing.domain.usecase.AddRouteSourceUseCase
import ru.shapovalov.bedlam.core.routing.domain.usecase.RefreshRouteSourcesUseCase

internal class RoutingExecutor(
    private val routingRepository: RoutingRepository,
    private val addSource: AddRouteSourceUseCase,
    private val addPreset: AddPresetUseCase,
    private val refreshAll: RefreshRouteSourcesUseCase,
) : CoroutineExecutor<RoutingStore.Intent, Action, RoutingStore.State, Msg, Nothing>() {

    private var receivedInitialConfig = false

    override fun executeAction(action: Action) {
        when (action) {
            is Action.ConfigChanged -> {
                dispatch(Msg.ConfigChanged(action.config))
                // Only resume work left by an earlier screen. New inserts have their own lookup.
                if (!receivedInitialConfig) {
                    receivedInitialConfig = true
                    scope.launch { refreshAll.resumePending(action.config.sources) }
                }
            }
            is Action.AppFilterChanged -> dispatch(Msg.AppFilterChanged(action.appFilter))
            is Action.AppliedStateChanged -> dispatch(Msg.AppliedStateChanged(action.appliedState))
        }
    }

    override fun executeIntent(intent: RoutingStore.Intent) {
        when (intent) {
            is RoutingStore.Intent.SetBypassLan -> scope.launch {
                routingRepository.setBypassLan(intent.enabled)
            }

            is RoutingStore.Intent.SetIpv6Mode -> scope.launch {
                routingRepository.setIpv6Mode(intent.mode)
            }

            is RoutingStore.Intent.SetDnsMode -> scope.launch {
                routingRepository.setDnsMode(intent.mode)
            }

            is RoutingStore.Intent.SetDnsTransport -> scope.launch {
                routingRepository.setDnsTransport(intent.transport)
            }

            is RoutingStore.Intent.SetMtu -> scope.launch {
                routingRepository.setMtu(intent.mtu)
            }

            is RoutingStore.Intent.SetCustomDns -> scope.launch {
                routingRepository.setCustomDns(intent.servers)
            }

            is RoutingStore.Intent.SetRemoteDns -> scope.launch {
                routingRepository.setRemoteDns(intent.mode, intent.transport, intent.servers)
                dispatch(Msg.RemoteDnsSaved)
            }

            is RoutingStore.Intent.SetDirectDns -> scope.launch {
                routingRepository.setDirectDns(intent.mode, intent.transport, intent.servers, intent.bootstrap)
                dispatch(Msg.DirectDnsSaved)
            }

            is RoutingStore.Intent.SetDirectDnsMode -> scope.launch {
                routingRepository.setDirectDnsMode(intent.mode)
            }

            is RoutingStore.Intent.SetDirectDnsTransport -> scope.launch {
                routingRepository.setDirectDnsTransport(intent.transport)
            }

            is RoutingStore.Intent.SetDirectCustomDns -> scope.launch {
                routingRepository.setDirectCustomDns(intent.servers)
            }

            is RoutingStore.Intent.SetDnsCacheEnabled -> scope.launch {
                routingRepository.setDnsCacheEnabled(intent.enabled)
            }

            is RoutingStore.Intent.AddSource -> scope.launch {
                addSource(intent.source)
            }

            is RoutingStore.Intent.RemoveSource -> {
                val source = state().config.sources.firstOrNull { it.source.id == intent.id } ?: return
                scope.launch {
                    routingRepository.removeSource(intent.id)
                    dispatch(Msg.SourceRemoved(source))
                }
            }

            is RoutingStore.Intent.UndoRemoveSource -> {
                val source = state().removedSource?.takeIf { it.source.id == intent.id } ?: return
                dispatch(Msg.RemovalDismissed(intent.id))
                scope.launch { routingRepository.restoreSource(source) }
            }

            is RoutingStore.Intent.DismissRemoval -> dispatch(Msg.RemovalDismissed(intent.id))

            is RoutingStore.Intent.SetSourceEnabled -> scope.launch {
                routingRepository.setSourceEnabled(intent.id, intent.enabled)
            }

            is RoutingStore.Intent.AddPreset -> scope.launch {
                addPreset(intent.presetId)
            }

            RoutingStore.Intent.RefreshAll -> scope.launch {
                dispatch(Msg.RefreshingChanged(true))
                try {
                    refreshAll()
                } finally {
                    dispatch(Msg.RefreshingChanged(false))
                }
            }
        }
    }
}
