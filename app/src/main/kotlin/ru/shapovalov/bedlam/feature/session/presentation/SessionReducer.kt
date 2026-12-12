package ru.shapovalov.bedlam.feature.session.presentation

import com.arkivanov.mvikotlin.core.store.Reducer
import ru.shapovalov.bedlam.core.appfilter.domain.model.AppFilterMode
import ru.shapovalov.bedlam.feature.session.domain.model.SessionInfo
import ru.shapovalov.hysteria.ConnectionState

internal sealed interface Msg {
    data class LoadingStarted(val invalidatePrevious: Boolean = false) : Msg
    data class LoadingSucceeded(val info: SessionInfo, val checkedAtMillis: Long = 0L) : Msg
    data class LoadingFailed(val message: String?) : Msg
    data class ConnectionStateChanged(val state: ConnectionState) : Msg
    data class ActiveProfileChanged(val name: String?) : Msg
    data class AppFilterChanged(val mode: AppFilterMode, val selectedCount: Int) : Msg
    data object PrivacyMaskToggled : Msg
}

internal object SessionReducer : Reducer<SessionStore.State, Msg> {
    override fun SessionStore.State.reduce(msg: Msg): SessionStore.State = when (msg) {
        is Msg.LoadingStarted -> if (msg.invalidatePrevious) {
            copy(
                info = null,
                lastCheckedAtMillis = null,
                isLoading = true,
                errorMessage = null,
            )
        } else {
            copy(isLoading = true, errorMessage = null)
        }

        is Msg.LoadingSucceeded -> copy(
            info = msg.info,
            lastCheckedAtMillis = msg.checkedAtMillis,
            isLoading = false,
            errorMessage = null,
        )

        is Msg.LoadingFailed -> copy(isLoading = false, errorMessage = msg.message)
        is Msg.ConnectionStateChanged -> copy(connectionState = msg.state)
        is Msg.ActiveProfileChanged -> copy(activeProfileName = msg.name)
        is Msg.AppFilterChanged -> copy(
            appFilterMode = msg.mode,
            appFilterSelectedCount = msg.selectedCount,
        )

        Msg.PrivacyMaskToggled -> copy(privacyMasked = !privacyMasked)
    }
}
