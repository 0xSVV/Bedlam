package ru.shapovalov.bedlam.feature.dashboard.presentation

import com.arkivanov.decompose.ComponentContext
import com.arkivanov.essenty.lifecycle.subscribe
import com.arkivanov.mvikotlin.core.instancekeeper.getStore
import com.arkivanov.mvikotlin.extensions.coroutines.labels
import com.arkivanov.mvikotlin.extensions.coroutines.stateFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import ru.shapovalov.bedlam.core.profile.domain.model.Profile
import ru.shapovalov.bedlam.core.profile.domain.model.ProfileImportFormat
import ru.shapovalov.bedlam.core.util.componentScope
import ru.shapovalov.hysteria.config.HysteriaConfig

class DashboardComponent(
    componentContext: ComponentContext,
    storeFactory: DashboardStoreFactory,
    private val onStartVpn: OnStartVpn,
    private val onStopVpn: OnStopVpn,
    private val onOpenSession: OnOpenSession,
    private val onOpenProfileConfig: OnOpenProfileConfig,
    internal val validateImportConfig: (HysteriaConfig) -> Result<Unit>,
) : ComponentContext by componentContext {

    private val store = instanceKeeper.getStore { storeFactory.create() }
    private val scope = componentScope()

    val state: StateFlow<DashboardStore.State> = store.stateFlow(scope)

    private val resumed = MutableStateFlow(false)
    val isResumed: StateFlow<Boolean> = resumed.asStateFlow()

    init {
        lifecycle.subscribe(
            onResume = { resumed.value = true },
            onPause = { resumed.value = false },
        )
        scope.launch {
            store.labels.collect { label ->
                when (label) {
                    is DashboardStore.Label.RequestStartVpn -> onStartVpn.invoke(label.profile)
                    DashboardStore.Label.RequestStopVpn -> onStopVpn.invoke()
                }
            }
        }
    }

    fun onToggleConnection() = store.accept(DashboardStore.Intent.ToggleConnection)
    fun onSelectProfile(id: String) = store.accept(DashboardStore.Intent.SelectProfile(id))
    fun onConfirmSwitch() = store.accept(DashboardStore.Intent.ConfirmSwitch)
    fun onCancelSwitch() = store.accept(DashboardStore.Intent.CancelSwitch)
    fun onRetrySwitch(id: String) = store.accept(DashboardStore.Intent.RetrySwitch(id))
    fun onOpenImport(prefill: String, overEditor: Boolean = false) =
        store.accept(DashboardStore.Intent.OpenImport(prefill, overEditor))
    fun onCloseImport() = store.accept(DashboardStore.Intent.CloseImport)
    fun onImportProfile(format: ProfileImportFormat, text: String, name: String) =
        store.accept(DashboardStore.Intent.ImportProfile(format, text, name))

    fun onDismissError() = store.accept(DashboardStore.Intent.DismissError)
    fun onOpenSession() = onOpenSession.invoke()
    fun onOpenProfileConfig(id: String) = onOpenProfileConfig.invoke(id)
    fun onPingProfile(id: String) = store.accept(DashboardStore.Intent.PingProfile(id))
    fun onPingAllProfiles() = store.accept(DashboardStore.Intent.PingAllProfiles)

    fun interface OnStartVpn {
        fun invoke(profile: Profile)
    }

    fun interface OnStopVpn {
        fun invoke()
    }

    fun interface OnOpenSession {
        fun invoke()
    }

    fun interface OnOpenProfileConfig {
        fun invoke(profileId: String)
    }
}
