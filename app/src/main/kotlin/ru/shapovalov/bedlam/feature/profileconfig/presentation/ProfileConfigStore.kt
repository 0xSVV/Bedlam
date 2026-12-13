package ru.shapovalov.bedlam.feature.profileconfig.presentation

import com.arkivanov.mvikotlin.core.store.Store
import ru.shapovalov.bedlam.core.profile.domain.model.Profile
import ru.shapovalov.hysteria.config.HysteriaConfig

interface ProfileConfigStore : Store<ProfileConfigStore.Intent, ProfileConfigStore.State, Nothing> {

    sealed interface Intent {
        data object EnterEditMode : Intent
        data object LeaveEditMode : Intent
        data object CancelDiscard : Intent
        data object DiscardChanges : Intent
        data object ResetChanges : Intent
        data class UpdateDraft(val config: HysteriaConfig) : Intent
        data class UpdateDraftName(val name: String) : Intent
        data class SetNumericFieldValidity(val field: String, val valid: Boolean) : Intent
        data object Save : Intent
        data object RequestDelete : Intent
        data object CancelDelete : Intent
        data object ConfirmDelete : Intent
        data object DismissError : Intent
        data object DismissReconnectOffer : Intent
        data object Reconnect : Intent
    }

    data class State(
        val profileId: String,
        val original: Profile? = null,
        val draft: HysteriaConfig? = null,
        val draftName: String? = null,
        val editMode: Boolean = false,
        val isLoading: Boolean = true,
        val isSaving: Boolean = false,
        val isDeleting: Boolean = false,
        val notFound: Boolean = false,
        val pendingDeleteConfirmation: Boolean = false,
        val pendingDiscardConfirmation: Boolean = false,
        val offerReconnect: Boolean = false,
        val saveError: String? = null,
        val invalidNumericFields: Set<String> = emptySet(),
        val resetGeneration: Long = 0L,
    ) {
        val isDirty: Boolean
            get() = draft != null && original != null &&
                    (draft != original.config ||
                        (draftName != null && draftName != original.name) ||
                        invalidNumericFields.isNotEmpty())

        val canSave: Boolean
            get() = isDirty && !draftName.isNullOrBlank() && invalidNumericFields.isEmpty()
    }
}
