package ru.shapovalov.bedlam.navigation

import com.arkivanov.decompose.ComponentContext
import com.arkivanov.decompose.router.stack.ChildStack
import com.arkivanov.decompose.router.stack.StackNavigation
import com.arkivanov.decompose.router.stack.bringToFront
import com.arkivanov.decompose.router.stack.childStack
import com.arkivanov.decompose.router.stack.pop
import com.arkivanov.decompose.router.stack.pushNew
import com.arkivanov.decompose.value.Value
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import ru.shapovalov.bedlam.core.profile.domain.model.Profile
import ru.shapovalov.bedlam.core.util.componentScope
import ru.shapovalov.bedlam.core.util.suspendRunCatching
import ru.shapovalov.bedlam.feature.dashboard.presentation.DashboardContainerComponent
import ru.shapovalov.bedlam.feature.dashboard.presentation.DashboardContainerComponentFactory
import ru.shapovalov.bedlam.feature.logs.presentation.LogsComponent
import ru.shapovalov.bedlam.feature.logs.presentation.LogsComponentFactory
import ru.shapovalov.bedlam.feature.settings.presentation.SettingsComponent
import ru.shapovalov.bedlam.feature.settings.presentation.SettingsComponentFactory
import ru.shapovalov.bedlam.feature.update.domain.model.AppUpdate
import ru.shapovalov.bedlam.feature.update.domain.usecase.CheckForUpdateUseCase
import ru.shapovalov.bedlam.feature.update.presentation.UpdateComponent
import ru.shapovalov.bedlam.feature.update.presentation.UpdateComponentFactory
import ru.shapovalov.bedlam.feature.update.presentation.UpdateTrigger

class RootComponent(
    componentContext: ComponentContext,
    private val dashboardContainerFactory: DashboardContainerComponentFactory,
    private val settingsFactory: SettingsComponentFactory,
    private val logsFactory: LogsComponentFactory,
    private val updateFactory: UpdateComponentFactory,
    private val checkForUpdate: CheckForUpdateUseCase,
    private val onStartVpn: OnStartVpn,
    private val onStopVpn: OnStopVpn,
) : ComponentContext by componentContext {

    private val navigation = StackNavigation<Config>()
    private val scope = componentScope()

    val childStack: Value<ChildStack<*, Child>> = childStack(
        source = navigation,
        serializer = Config.serializer(),
        initialConfiguration = Config.Dashboard,
        handleBackButton = false,
        childFactory = { config, ctx ->
            when (config) {
                Config.Dashboard -> Child.Dashboard(
                    dashboardContainerFactory.create(
                        ctx,
                        { profile -> dispatchStartVpn(profile) },
                        { onStopVpn.invoke() },
                        onOpenAppSelection = { openAppSelection() },
                        onOpenLogs = { onTabSelected(Tab.Logs) },
                    )
                )

                Config.Settings -> Child.Settings(
                    settingsFactory.create(ctx) { update ->
                        navigation.bringToFront(Config.Update(update, UpdateTrigger.ManualCheck))
                    }
                )

                Config.Logs -> Child.Logs(logsFactory.create(ctx))

                is Config.Update -> Child.Update(
                    updateFactory.create(ctx, config.update, config.trigger) { navigation.pop() }
                )
            }
        },
    )

    init {
        scope.launch {
            val update = suspendRunCatching { checkForUpdate() }.getOrNull() ?: return@launch
            val alreadyShown = childStack.value.items.any { it.configuration is Config.Update }
            if (!alreadyShown) {
                navigation.pushNew(Config.Update(update, UpdateTrigger.LaunchCheck))
            }
        }
    }

    fun onTabSelected(tab: Tab) {
        val target = when (tab) {
            Tab.Dashboard -> Config.Dashboard
            Tab.Settings -> Config.Settings
            Tab.Logs -> Config.Logs
        }
        navigation.bringToFront(target)
    }

    fun onImportLink(link: String) {
        navigation.bringToFront(Config.Dashboard)
        (childStack.value.active.instance as? Child.Dashboard)?.component?.onImportLink(link)
    }

    fun openAppSelection() {
        navigation.bringToFront(Config.Settings)
        (childStack.value.active.instance as? Child.Settings)?.component?.onOpenAppSelection()
    }

    private fun dispatchStartVpn(profile: Profile) {
        onStartVpn.invoke(profile)
    }

    sealed interface Child {
        val tab: Tab

        data class Dashboard(val component: DashboardContainerComponent) : Child {
            override val tab: Tab get() = Tab.Dashboard
        }

        data class Settings(val component: SettingsComponent) : Child {
            override val tab: Tab get() = Tab.Settings
        }

        data class Logs(val component: LogsComponent) : Child {
            override val tab: Tab get() = Tab.Logs
        }

        data class Update(val component: UpdateComponent) : Child {
            override val tab: Tab get() = Tab.Dashboard
        }
    }

    enum class Tab { Logs, Dashboard, Settings }

    fun interface OnStartVpn {
        fun invoke(profile: Profile)
    }

    fun interface OnStopVpn {
        fun invoke()
    }

    @Serializable
    private sealed interface Config {
        @Serializable
        data object Dashboard : Config

        @Serializable
        data object Settings : Config

        @Serializable
        data object Logs : Config

        @Serializable
        data class Update(val update: AppUpdate, val trigger: UpdateTrigger) : Config
    }
}
