package ru.shapovalov.bedlam.feature.appselection.presentation

import com.arkivanov.mvikotlin.extensions.coroutines.CoroutineExecutor
import kotlinx.coroutines.launch
import ru.shapovalov.bedlam.core.appfilter.domain.usecase.SetAppFilterModeUseCase
import ru.shapovalov.bedlam.core.appfilter.domain.usecase.SetAppFilterPackagesUseCase
import ru.shapovalov.bedlam.core.appfilter.domain.usecase.ToggleAppFilterPackageUseCase

internal class AppSelectionExecutor(
    private val setMode: SetAppFilterModeUseCase,
    private val togglePackage: ToggleAppFilterPackageUseCase,
    private val setPackages: SetAppFilterPackagesUseCase,
) : CoroutineExecutor<AppSelectionStore.Intent, Action, AppSelectionStore.State, Msg, Nothing>() {

    override fun executeAction(action: Action) {
        when (action) {
            is Action.FilterLoaded -> dispatch(Msg.FilterLoaded(action.mode, action.packages))
            is Action.AppsLoaded -> dispatch(Msg.AppsLoaded(action.apps))
        }
    }

    override fun executeIntent(intent: AppSelectionStore.Intent) {
        when (intent) {
            is AppSelectionStore.Intent.ChangeMode -> {
                if (state().clearedPackages != null) dispatch(Msg.ClearDismissed)
                scope.launch { setMode(intent.mode) }
            }

            is AppSelectionStore.Intent.TogglePackage -> {
                if (state().clearedPackages != null) dispatch(Msg.ClearDismissed)
                scope.launch { togglePackage(intent.pkg) }
            }

            AppSelectionStore.Intent.ClearSelection -> {
                val previous = state().selectedPackages
                if (previous.isEmpty()) return
                scope.launch {
                    setPackages(emptySet())
                    dispatch(Msg.SelectionCleared(previous))
                }
            }

            AppSelectionStore.Intent.UndoClearSelection -> {
                val previous = state().clearedPackages ?: return
                dispatch(Msg.ClearDismissed)
                scope.launch { setPackages(previous) }
            }

            AppSelectionStore.Intent.DismissClearedSelection -> dispatch(Msg.ClearDismissed)
            is AppSelectionStore.Intent.UpdateQuery -> dispatch(Msg.QueryChanged(intent.query))
            AppSelectionStore.Intent.ToggleSelectedOnly -> dispatch(Msg.SelectedOnlyToggled)
            AppSelectionStore.Intent.RemoveUnavailablePackages -> {
                val current = state()
                val unavailable = current.unavailableSelectedPackages
                if (unavailable.isEmpty()) return
                val remaining = current.selectedPackages - unavailable
                scope.launch { setPackages(remaining) }
            }
        }
    }
}
