package ru.shapovalov.bedlam.feature.profileconfig.presentation

import com.arkivanov.mvikotlin.extensions.coroutines.CoroutineExecutor
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.launch
import ru.shapovalov.bedlam.core.profile.domain.usecase.DeleteProfileUseCase
import ru.shapovalov.bedlam.core.profile.domain.usecase.SaveProfileUseCase
import ru.shapovalov.bedlam.core.util.suspendRunCatching
import ru.shapovalov.hysteria.api.HysteriaClient

internal class ProfileConfigExecutor(
    private val saveProfile: SaveProfileUseCase,
    private val deleteProfile: DeleteProfileUseCase,
    private val client: HysteriaClient,
    private val tunnelUsesProfile: suspend (String) -> Boolean,
    private val reconnectProfile: suspend (String) -> Unit,
    private val stopIfUsingProfile: suspend (String) -> Unit = {},
) : CoroutineExecutor<ProfileConfigStore.Intent, Action, ProfileConfigStore.State, Msg, Nothing>() {

    override fun executeAction(action: Action) {
        when (action) {
            is Action.ProfileLoaded -> dispatch(Msg.ProfileLoaded(action.profile))
            Action.ProfileMissing -> dispatch(Msg.ProfileMissing)
        }
    }

    override fun executeIntent(intent: ProfileConfigStore.Intent) {
        when (intent) {
            ProfileConfigStore.Intent.EnterEditMode -> dispatch(Msg.EditModeEntered)
            ProfileConfigStore.Intent.LeaveEditMode -> leaveEditMode()
            ProfileConfigStore.Intent.CancelDiscard -> dispatch(Msg.DiscardCancelled)
            ProfileConfigStore.Intent.DiscardChanges -> dispatch(Msg.ChangesDiscarded)
            ProfileConfigStore.Intent.ResetChanges -> dispatch(Msg.ChangesReset)
            is ProfileConfigStore.Intent.UpdateDraft -> dispatch(Msg.DraftUpdated(intent.config))
            is ProfileConfigStore.Intent.UpdateDraftName -> dispatch(Msg.DraftNameUpdated(intent.name))
            is ProfileConfigStore.Intent.SetNumericFieldValidity ->
                dispatch(Msg.NumericFieldValidityChanged(intent.field, intent.valid))
            ProfileConfigStore.Intent.Save -> save()
            ProfileConfigStore.Intent.RequestDelete -> dispatch(Msg.DeleteRequested)
            ProfileConfigStore.Intent.CancelDelete -> dispatch(Msg.DeleteCancelled)
            ProfileConfigStore.Intent.ConfirmDelete -> delete()
            ProfileConfigStore.Intent.DismissError -> dispatch(Msg.ErrorDismissed)
            ProfileConfigStore.Intent.DismissReconnectOffer -> dispatch(Msg.ReconnectOfferDismissed)
            ProfileConfigStore.Intent.Reconnect -> reconnect()
        }
    }

    private fun leaveEditMode() {
        val s = state()
        if (!s.editMode || s.isSaving) return
        dispatch(if (s.isDirty) Msg.DiscardRequested else Msg.ChangesDiscarded)
    }

    private fun save() {
        val s = state()
        val draft = s.draft ?: return
        val original = s.original ?: return
        if (s.isSaving || s.invalidNumericFields.isNotEmpty()) return
        val name = s.draftName?.trim()
        if (name.isNullOrEmpty()) {
            dispatch(Msg.SaveFailed("name must not be empty"))
            return
        }

        val validation = client.validateConfig(draft)
        if (validation.isFailure) {
            dispatch(Msg.SaveFailed(validation.exceptionOrNull()?.message ?: "invalid configuration"))
            return
        }
        dispatch(Msg.SaveStarted)
        scope.launch {
            suspendRunCatching { saveProfile(original.copy(name = name, config = draft)) }
                .onSuccess { saved ->
                    val offerReconnect = draft != original.config &&
                        suspendRunCatching { tunnelUsesProfile(saved.id) }.getOrDefault(false)
                    dispatch(Msg.SaveSucceeded(saved, offerReconnect))
                }
                .onFailure { dispatch(Msg.SaveFailed(it.message ?: "unknown error")) }
        }
    }

    private fun reconnect() {
        val id = state().original?.id ?: return
        scope.launch(start = CoroutineStart.UNDISPATCHED) {
            suspendRunCatching { reconnectProfile(id) }
                .onFailure { /* reconnect failure is surfaced by VPN runtime state */ }
        }
    }

    private fun delete() {
        val s = state()
        val original = s.original ?: return
        if (s.isDeleting) return
        dispatch(Msg.DeleteStarted)
        scope.launch {
            suspendRunCatching {
                val usingTunnel = suspendRunCatching { tunnelUsesProfile(original.id) }.getOrDefault(false)
                deleteProfile(original.id)
                if (usingTunnel) {
                    suspendRunCatching { stopIfUsingProfile(original.id) }
                        .onFailure { /* best-effort stop after delete */ }
                }
            }.onFailure { dispatch(Msg.DeleteFailed(it.message ?: "delete failed")) }
        }
    }
}
