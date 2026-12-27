package ru.shapovalov.bedlam.feature.session.presentation

import com.arkivanov.decompose.ComponentContext
import com.arkivanov.essenty.lifecycle.doOnPause
import com.arkivanov.essenty.lifecycle.doOnResume
import com.arkivanov.mvikotlin.core.instancekeeper.getStore
import com.arkivanov.mvikotlin.extensions.coroutines.stateFlow
import kotlinx.coroutines.flow.StateFlow
import ru.shapovalov.bedlam.core.util.componentScope

class SessionComponent(
    componentContext: ComponentContext,
    storeFactory: SessionStoreFactory,
    private val onBack: OnBack,
    private val onOpenSpeedTest: OnOpenSpeedTest,
    private val onOpenAppSelection: OnOpenAppSelection = OnOpenAppSelection {},
    private val onOpenLogs: OnOpenLogs = OnOpenLogs {},
) : ComponentContext by componentContext {

    private val store = instanceKeeper.getStore { storeFactory.create() }
    private val scope = componentScope()

    val state: StateFlow<SessionStore.State> = store.stateFlow(scope)

    init {
        lifecycle.doOnResume { store.accept(SessionStore.Intent.SetForeground(true)) }
        lifecycle.doOnPause { store.accept(SessionStore.Intent.SetForeground(false)) }
    }

    fun onRefresh() = store.accept(SessionStore.Intent.Refresh)
    fun onBackPressed() = onBack.invoke()
    fun onOpenSpeedTest() = onOpenSpeedTest.invoke()
    fun onOpenAppSelection() = onOpenAppSelection.invoke()
    fun onOpenLogs() = onOpenLogs.invoke()

    fun interface OnBack {
        fun invoke()
    }

    fun interface OnOpenSpeedTest {
        fun invoke()
    }

    fun interface OnOpenAppSelection {
        fun invoke()
    }

    fun interface OnOpenLogs {
        fun invoke()
    }
}
