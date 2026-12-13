package ru.shapovalov.bedlam.feature.routing.presentation

import com.arkivanov.decompose.ComponentContext
import me.tatarka.inject.annotations.Inject
import ru.shapovalov.bedlam.core.routing.engine.RoutePlanner

@Inject
class RoutingComponentFactory(
    private val storeFactory: RoutingStoreFactory,
    private val routePlanner: RoutePlanner,
) {
    fun create(
        componentContext: ComponentContext,
        onBack: RoutingComponent.OnBack,
    ): RoutingComponent = RoutingComponent(componentContext, storeFactory, routePlanner, onBack)
}
