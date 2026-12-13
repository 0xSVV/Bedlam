package ru.shapovalov.bedlam.feature.session.presentation

import com.arkivanov.decompose.ComponentContext
import me.tatarka.inject.annotations.Inject

@Inject
class SessionComponentFactory(
    private val storeFactory: SessionStoreFactory,
) {
    fun create(
        componentContext: ComponentContext,
        onBack: SessionComponent.OnBack,
        onOpenSpeedTest: SessionComponent.OnOpenSpeedTest,
        onOpenAppSelection: SessionComponent.OnOpenAppSelection = SessionComponent.OnOpenAppSelection {},
        onOpenLogs: SessionComponent.OnOpenLogs = SessionComponent.OnOpenLogs {},
    ): SessionComponent = SessionComponent(
        componentContext = componentContext,
        storeFactory = storeFactory,
        onBack = onBack,
        onOpenSpeedTest = onOpenSpeedTest,
        onOpenAppSelection = onOpenAppSelection,
        onOpenLogs = onOpenLogs,
    )
}
