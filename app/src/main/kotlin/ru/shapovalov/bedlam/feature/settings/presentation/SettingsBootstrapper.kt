package ru.shapovalov.bedlam.feature.settings.presentation

import com.arkivanov.mvikotlin.extensions.coroutines.CoroutineBootstrapper
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import ru.shapovalov.bedlam.core.appfilter.domain.usecase.ObserveAppFilterUseCase
import ru.shapovalov.bedlam.core.power.domain.repository.PowerReliabilityRepository
import ru.shapovalov.bedlam.core.routing.domain.repository.RoutingRepository
import ru.shapovalov.bedlam.core.vpn.tile.domain.repository.QuickSettingsTileRepository
import ru.shapovalov.bedlam.feature.settings.presentation.SettingsStore.State.AppFilterSummary
import ru.shapovalov.bedlam.feature.settings.presentation.SettingsStore.State.RoutingSummary
import ru.shapovalov.bedlam.feature.update.domain.usecase.ObserveAvailableVersionUseCase

internal sealed interface Action {
    data class QuickSettingsTileAddedChanged(val added: Boolean) : Action
    data class ConfirmedReliabilityFingerprintChanged(val fingerprint: String?) : Action
    data class AvailableVersionChanged(val version: String?) : Action
    data class AppFilterSummaryChanged(val summary: AppFilterSummary) : Action
    data class RoutingSummaryChanged(val summary: RoutingSummary) : Action
}

internal class SettingsBootstrapper(
    private val powerReliabilityRepository: PowerReliabilityRepository,
    private val quickSettingsTileRepository: QuickSettingsTileRepository,
    private val observeAvailableVersion: ObserveAvailableVersionUseCase,
    private val observeAppFilter: ObserveAppFilterUseCase,
    private val routingRepository: RoutingRepository,
) : CoroutineBootstrapper<Action>() {

    override fun invoke() {
        scope.launch {
            quickSettingsTileRepository.added.collect {
                dispatch(Action.QuickSettingsTileAddedChanged(it))
            }
        }
        scope.launch {
            powerReliabilityRepository.confirmedFingerprint.collect {
                dispatch(Action.ConfirmedReliabilityFingerprintChanged(it))
            }
        }
        scope.launch {
            observeAvailableVersion().collect {
                dispatch(Action.AvailableVersionChanged(it))
            }
        }
        scope.launch {
            observeAppFilter()
                .map { AppFilterSummary(mode = it.mode, selectedCount = it.packages.size) }
                .distinctUntilChanged()
                .collect { dispatch(Action.AppFilterSummaryChanged(it)) }
        }
        scope.launch {
            routingRepository.observe()
                .map { config ->
                    RoutingSummary(
                        bypassLan = config.bypassLan,
                        dnsMode = config.effectiveRemoteDnsMode,
                        activeDirectRulesCount = config.sources.count { it.source.enabled },
                    )
                }
                .distinctUntilChanged()
                .collect { dispatch(Action.RoutingSummaryChanged(it)) }
        }
    }
}
