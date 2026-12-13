package ru.shapovalov.bedlam.feature.profileconfig.presentation

import com.arkivanov.decompose.ComponentContext
import com.arkivanov.mvikotlin.core.instancekeeper.getStore
import com.arkivanov.mvikotlin.extensions.coroutines.stateFlow
import kotlinx.coroutines.flow.StateFlow
import ru.shapovalov.bedlam.core.util.componentScope
import ru.shapovalov.hysteria.config.HysteriaConfig

class ProfileConfigComponent(
    componentContext: ComponentContext,
    profileId: String,
    storeFactory: ProfileConfigStoreFactory,
    private val onBack: OnBack,
) : ComponentContext by componentContext {

    private val store = instanceKeeper.getStore { storeFactory.create(profileId) }
    private val scope = componentScope()

    val state: StateFlow<ProfileConfigStore.State> = store.stateFlow(scope)

    fun onEnterEditMode() = store.accept(ProfileConfigStore.Intent.EnterEditMode)
    fun onCancelEdit() = store.accept(ProfileConfigStore.Intent.LeaveEditMode)
    fun onKeepEditing() = store.accept(ProfileConfigStore.Intent.CancelDiscard)
    fun onDiscardChanges() = store.accept(ProfileConfigStore.Intent.DiscardChanges)
    fun onResetChanges() = store.accept(ProfileConfigStore.Intent.ResetChanges)
    fun onDraftChanged(config: HysteriaConfig) =
        store.accept(ProfileConfigStore.Intent.UpdateDraft(config))

    fun onDraftNameChanged(name: String) =
        store.accept(ProfileConfigStore.Intent.UpdateDraftName(name))

    fun onNumericFieldValidityChanged(field: String, valid: Boolean) =
        store.accept(ProfileConfigStore.Intent.SetNumericFieldValidity(field, valid))

    fun onSave() = store.accept(ProfileConfigStore.Intent.Save)
    fun onRequestDelete() = store.accept(ProfileConfigStore.Intent.RequestDelete)
    fun onCancelDelete() = store.accept(ProfileConfigStore.Intent.CancelDelete)
    fun onConfirmDelete() = store.accept(ProfileConfigStore.Intent.ConfirmDelete)
    fun onDismissError() = store.accept(ProfileConfigStore.Intent.DismissError)
    fun onReconnectOfferShown() = store.accept(ProfileConfigStore.Intent.DismissReconnectOffer)
    fun onReconnect() = store.accept(ProfileConfigStore.Intent.Reconnect)
    fun onClose() = onBack.invoke()

    fun onBackPressed() {
        if (store.state.editMode) {
            store.accept(ProfileConfigStore.Intent.LeaveEditMode)
        } else {
            onBack.invoke()
        }
    }

    fun interface OnBack {
        fun invoke()
    }
}
