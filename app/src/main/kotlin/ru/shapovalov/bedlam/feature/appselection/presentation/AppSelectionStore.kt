package ru.shapovalov.bedlam.feature.appselection.presentation

import com.arkivanov.mvikotlin.core.store.Store
import ru.shapovalov.bedlam.core.appfilter.domain.model.AppFilterMode
import ru.shapovalov.bedlam.core.appfilter.domain.model.InstalledApp

interface AppSelectionStore : Store<AppSelectionStore.Intent, AppSelectionStore.State, Nothing> {

    sealed interface Intent {
        data class ChangeMode(val mode: AppFilterMode) : Intent
        data class TogglePackage(val pkg: String) : Intent
        data object ClearSelection : Intent
        data object UndoClearSelection : Intent
        data object DismissClearedSelection : Intent
        data class UpdateQuery(val query: String) : Intent
        data object ToggleSelectedOnly : Intent
        data object RemoveUnavailablePackages : Intent
    }

    data class State(
        val mode: AppFilterMode = AppFilterMode.All,
        val selectedPackages: Set<String> = emptySet(),
        val apps: List<InstalledApp> = emptyList(),
        val filteredApps: List<InstalledApp> = emptyList(),
        val query: String = "",
        val selectedOnly: Boolean = false,
        val clearedPackages: Set<String>? = null,
        val isFilterLoaded: Boolean = false,
        val isAppsLoaded: Boolean = false,
    ) {
        val isLoading: Boolean get() = !isFilterLoaded || !isAppsLoaded

        val unavailableSelectedPackages: Set<String>
            get() {
                if (isLoading || selectedPackages.isEmpty()) return emptySet()
                val installed = apps.mapTo(HashSet(apps.size)) { it.packageName }
                return selectedPackages.filterTo(LinkedHashSet()) { it !in installed }
            }

        val appliedSelectedCount: Int
            get() = (selectedPackages.size - unavailableSelectedPackages.size).coerceAtLeast(0)
    }
}
