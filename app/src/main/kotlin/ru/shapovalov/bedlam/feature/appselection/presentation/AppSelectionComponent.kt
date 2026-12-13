package ru.shapovalov.bedlam.feature.appselection.presentation

import com.arkivanov.decompose.ComponentContext
import com.arkivanov.essenty.instancekeeper.getOrCreate
import com.arkivanov.mvikotlin.core.instancekeeper.getStore
import com.arkivanov.mvikotlin.extensions.coroutines.stateFlow
import kotlinx.coroutines.flow.StateFlow
import ru.shapovalov.bedlam.core.appfilter.data.AppIconLoader
import ru.shapovalov.bedlam.core.appfilter.domain.model.AppFilterMode
import ru.shapovalov.bedlam.core.util.componentScope

class AppSelectionComponent(
    componentContext: ComponentContext,
    storeFactory: AppSelectionStoreFactory,
    iconLoader: AppIconLoader,
    private val onBack: OnBack,
) : ComponentContext by componentContext {

    private val store = instanceKeeper.getStore { storeFactory.create() }
    private val scope = componentScope()

    val state: StateFlow<AppSelectionStore.State> = store.stateFlow(scope)
    val iconCache: AppIconCache = instanceKeeper.getOrCreate("AppIconCache") { AppIconCache(iconLoader) }

    fun onModeSelected(mode: AppFilterMode) =
        store.accept(AppSelectionStore.Intent.ChangeMode(mode))

    fun onTogglePackage(pkg: String) = store.accept(AppSelectionStore.Intent.TogglePackage(pkg))
    fun onClearSelection() = store.accept(AppSelectionStore.Intent.ClearSelection)
    fun onUndoClearSelection() = store.accept(AppSelectionStore.Intent.UndoClearSelection)
    fun onDismissClearedSelection() = store.accept(AppSelectionStore.Intent.DismissClearedSelection)
    fun onQueryChanged(query: String) = store.accept(AppSelectionStore.Intent.UpdateQuery(query))
    fun onToggleSelectedOnly() = store.accept(AppSelectionStore.Intent.ToggleSelectedOnly)
    fun onRemoveUnavailablePackages() = store.accept(AppSelectionStore.Intent.RemoveUnavailablePackages)
    fun onBackPressed() = onBack.invoke()

    fun interface OnBack {
        fun invoke()
    }
}
