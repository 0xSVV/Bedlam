package ru.shapovalov.bedlam.feature.session.presentation

import com.arkivanov.mvikotlin.core.store.Store
import com.arkivanov.mvikotlin.core.store.StoreFactory
import me.tatarka.inject.annotations.Inject
import ru.shapovalov.bedlam.core.appfilter.domain.usecase.ObserveAppFilterUseCase
import ru.shapovalov.bedlam.core.profile.domain.usecase.ObserveActiveProfileUseCase
import ru.shapovalov.bedlam.core.vpn.VpnRuntimeStateRepository
import ru.shapovalov.bedlam.core.vpn.VpnSessionCoordinator
import ru.shapovalov.bedlam.feature.session.domain.repository.SessionInfoRepository
import ru.shapovalov.hysteria.api.HysteriaClient

@Inject
class SessionStoreFactory(
    private val storeFactory: StoreFactory,
    private val repository: SessionInfoRepository,
    private val client: HysteriaClient,
    private val observeActiveProfile: ObserveActiveProfileUseCase,
    private val observeAppFilter: ObserveAppFilterUseCase,
    private val vpnSessionCoordinator: VpnSessionCoordinator,
    private val runtimeStateRepository: VpnRuntimeStateRepository,
) {
    fun create(clock: () -> Long = System::currentTimeMillis): SessionStore =
        object : SessionStore, Store<SessionStore.Intent, SessionStore.State, Nothing>
        by storeFactory.create(
            name = "SessionStore",
            initialState = SessionStore.State(
                appliedPolicy = vpnSessionCoordinator.appliedState.value.policy,
                lockdownEnabled = vpnSessionCoordinator.appliedState.value.lockdownEnabled,
                lastStopActor = vpnSessionCoordinator.appliedState.value.lastStopActor,
            ),
            bootstrapper = SessionBootstrapper(
                client = client,
                observeActiveProfile = observeActiveProfile,
                observeAppFilter = observeAppFilter,
                vpnSessionCoordinator = vpnSessionCoordinator,
                runtimeState = runtimeStateRepository.state,
            ),
            executorFactory = {
                SessionExecutor(
                    repository = repository,
                    clock = clock,
                )
            },
            reducer = SessionReducer,
        ) {}
}
