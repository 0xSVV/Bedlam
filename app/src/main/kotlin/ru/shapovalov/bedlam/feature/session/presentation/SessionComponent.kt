package ru.shapovalov.bedlam.feature.session.presentation

import com.arkivanov.decompose.ComponentContext
import com.arkivanov.mvikotlin.core.instancekeeper.getStore
import com.arkivanov.mvikotlin.extensions.coroutines.stateFlow
import kotlinx.coroutines.flow.StateFlow
import ru.shapovalov.bedlam.core.util.componentScope

class SessionComponent(
    componentContext: ComponentContext,
    storeFactory: SessionStoreFactory,
    private val onBack: OnBack,
    private val onOpenSpeedTest: OnOpenSpeedTest,
) : ComponentContext by componentContext {

    private val store = instanceKeeper.getStore { storeFactory.create() }
    private val scope = componentScope()

    val state: StateFlow<SessionStore.State> = store.stateFlow(scope)

    fun onRefresh() = store.accept(SessionStore.Intent.Refresh)
    fun onTogglePrivacyMask() = store.accept(SessionStore.Intent.TogglePrivacyMask)
    fun onBackPressed() = onBack.invoke()
    fun onOpenSpeedTest() = onOpenSpeedTest.invoke()

    fun interface OnBack {
        fun invoke()
    }

    fun interface OnOpenSpeedTest {
        fun invoke()
    }
}
