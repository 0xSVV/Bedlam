package ru.shapovalov.bedlam.feature.appselection.presentation

import com.arkivanov.mvikotlin.main.store.DefaultStoreFactory
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.extension.ExtendWith
import ru.shapovalov.bedlam.core.appfilter.domain.model.AppFilter
import ru.shapovalov.bedlam.core.appfilter.domain.model.AppFilterMode
import ru.shapovalov.bedlam.core.appfilter.domain.usecase.GetInstalledAppsUseCase
import ru.shapovalov.bedlam.core.appfilter.domain.usecase.ObserveAppFilterUseCase
import ru.shapovalov.bedlam.core.appfilter.domain.usecase.SetAppFilterModeUseCase
import ru.shapovalov.bedlam.core.appfilter.domain.usecase.SetAppFilterPackagesUseCase
import ru.shapovalov.bedlam.core.appfilter.domain.usecase.ToggleAppFilterPackageUseCase
import ru.shapovalov.bedlam.testing.FakeAppFilterRepository
import ru.shapovalov.bedlam.testing.FakeInstalledAppsRepository
import ru.shapovalov.bedlam.testing.MainDispatcherExtension
import ru.shapovalov.bedlam.testing.disposeAfter
import ru.shapovalov.bedlam.testing.installedApp

@OptIn(ExperimentalCoroutinesApi::class)
@ExtendWith(MainDispatcherExtension::class)
class AppSelectionExecutorTest {

    private fun store(
        appFilter: FakeAppFilterRepository = FakeAppFilterRepository(),
        installedApps: FakeInstalledAppsRepository = FakeInstalledAppsRepository(
            listOf(installedApp("a.alpha", "Alpha"), installedApp("b.beta", "Beta")),
        ),
    ): AppSelectionStore = AppSelectionStoreFactory(
        DefaultStoreFactory(),
        ObserveAppFilterUseCase(appFilter),
        GetInstalledAppsUseCase(installedApps),
        SetAppFilterModeUseCase(appFilter),
        ToggleAppFilterPackageUseCase(appFilter),
        SetAppFilterPackagesUseCase(appFilter),
    ).create()

    @Test
    fun `clearing selection empties all selected packages without changing mode`() = runTest {
        val appFilter = FakeAppFilterRepository(
            AppFilter(mode = AppFilterMode.Allowlist, packages = setOf("a.alpha", "b.beta")),
        )
        store(appFilter = appFilter).disposeAfter { store ->
            assertEquals(setOf("a.alpha", "b.beta"), store.state.selectedPackages)

            store.accept(AppSelectionStore.Intent.ClearSelection)

            assertEquals(emptySet<String>(), store.state.selectedPackages)
            assertEquals(AppFilterMode.Allowlist, store.state.mode)
        }
    }
}
