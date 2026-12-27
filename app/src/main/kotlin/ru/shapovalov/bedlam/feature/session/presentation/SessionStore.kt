package ru.shapovalov.bedlam.feature.session.presentation

import com.arkivanov.mvikotlin.core.store.Store
import ru.shapovalov.bedlam.core.appfilter.domain.model.AppFilterMode
import ru.shapovalov.bedlam.core.vpn.AppliedAppPolicy
import ru.shapovalov.bedlam.core.vpn.StopActor
import ru.shapovalov.bedlam.feature.session.domain.model.SessionInfo
import ru.shapovalov.hysteria.ConnectionState

interface SessionStore : Store<SessionStore.Intent, SessionStore.State, Nothing> {

    sealed interface Intent {
        data object Refresh : Intent
        data class SetForeground(val visible: Boolean) : Intent
    }

    data class State(
        val info: SessionInfo? = null,
        val isLoading: Boolean = false,
        val errorMessage: String? = null,
        val lastCheckedAtMillis: Long? = null,
        val connectionState: ConnectionState = ConnectionState.Disconnected(),
        val activeProfileName: String? = null,
        val appFilterMode: AppFilterMode = AppFilterMode.All,
        val appFilterSelectedCount: Int = 0,
        val appliedPolicy: AppliedAppPolicy? = null,
        val lockdownEnabled: Boolean = false,
        val lastStopActor: StopActor? = null,
    ) {
        val isRouteInFlux: Boolean
            get() = connectionState is ConnectionState.Connecting ||
                connectionState is ConnectionState.Reconnecting
    }
}
