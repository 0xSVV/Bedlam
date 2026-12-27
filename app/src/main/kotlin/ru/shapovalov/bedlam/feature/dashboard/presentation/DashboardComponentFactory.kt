package ru.shapovalov.bedlam.feature.dashboard.presentation

import com.arkivanov.decompose.ComponentContext
import me.tatarka.inject.annotations.Inject
import ru.shapovalov.hysteria.api.HysteriaClient

@Inject
class DashboardComponentFactory(
    private val storeFactory: DashboardStoreFactory,
    private val client: HysteriaClient,
) {
    fun create(
        componentContext: ComponentContext,
        onStartVpn: DashboardComponent.OnStartVpn,
        onStopVpn: DashboardComponent.OnStopVpn,
        onOpenSession: DashboardComponent.OnOpenSession,
        onOpenProfileConfig: DashboardComponent.OnOpenProfileConfig,
    ): DashboardComponent = DashboardComponent(
        componentContext,
        storeFactory,
        onStartVpn,
        onStopVpn,
        onOpenSession,
        onOpenProfileConfig,
        client::validateConfig,
    )
}
