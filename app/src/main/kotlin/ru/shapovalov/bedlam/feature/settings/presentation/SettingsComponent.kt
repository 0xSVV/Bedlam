package ru.shapovalov.bedlam.feature.settings.presentation

import com.arkivanov.decompose.ComponentContext
import com.arkivanov.decompose.router.stack.ChildStack
import com.arkivanov.decompose.router.stack.StackNavigation
import com.arkivanov.decompose.router.stack.childStack
import com.arkivanov.decompose.router.stack.pop
import com.arkivanov.decompose.router.stack.pushNew
import com.arkivanov.decompose.value.Value
import com.arkivanov.essenty.lifecycle.Lifecycle
import com.arkivanov.essenty.lifecycle.doOnPause
import com.arkivanov.essenty.lifecycle.doOnResume
import com.arkivanov.mvikotlin.core.instancekeeper.getStore
import com.arkivanov.mvikotlin.extensions.coroutines.labels
import com.arkivanov.mvikotlin.extensions.coroutines.stateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import ru.shapovalov.bedlam.core.util.componentScope
import ru.shapovalov.bedlam.feature.appselection.presentation.AppSelectionComponent
import ru.shapovalov.bedlam.feature.appselection.presentation.AppSelectionComponentFactory
import ru.shapovalov.bedlam.feature.routing.presentation.RoutingComponent
import ru.shapovalov.bedlam.feature.routing.presentation.RoutingComponentFactory
import ru.shapovalov.bedlam.feature.update.domain.model.AppUpdate

class SettingsComponent(
    componentContext: ComponentContext,
    private val appSelectionFactory: AppSelectionComponentFactory,
    private val routingFactory: RoutingComponentFactory,
    storeFactory: SettingsStoreFactory,
    private val onOpenUpdate: OnOpenUpdate,
) : ComponentContext by componentContext {

    private val navigation = StackNavigation<Config>()
    private val store = instanceKeeper.getStore { storeFactory.create() }
    private val scope = componentScope()

    val state: StateFlow<SettingsStore.State> = store.stateFlow(scope)

    val childStack: Value<ChildStack<*, Child>> = childStack(
        source = navigation,
        serializer = Config.serializer(),
        initialConfiguration = Config.Root,
        handleBackButton = false,
        childFactory = { config, ctx ->
            when (config) {
                Config.Root -> Child.Root
                Config.AppSelection -> Child.AppSelection(
                    appSelectionFactory.create(
                        ctx
                    ) { navigation.pop() }
                )

                Config.Routing -> Child.Routing(
                    routingFactory.create(ctx, RoutingComponent.OnBack { navigation.pop() })
                )

                Config.BatteryReliability -> {
                    ctx.lifecycle.doOnResume {
                        store.accept(SettingsStore.Intent.SetReliabilityVisible(true))
                    }
                    ctx.lifecycle.doOnPause {
                        store.accept(SettingsStore.Intent.SetReliabilityVisible(false))
                    }
                    Child.BatteryReliability
                }

                Config.Appearance -> Child.Appearance
                Config.About -> Child.About
            }
        },
    )

    init {
        lifecycle.doOnResume { store.accept(SettingsStore.Intent.SetForeground(true)) }
        lifecycle.doOnPause { store.accept(SettingsStore.Intent.SetForeground(false)) }
        scope.launch {
            store.labels.collect { label ->
                when (label) {
                    is SettingsStore.Label.OpenUpdate ->
                        if (lifecycle.state == Lifecycle.State.RESUMED) onOpenUpdate.invoke(label.update)
                }
            }
        }
    }

    fun onBack() {
        navigation.pop()
    }

    fun onOpenAppSelection() {
        navigation.pushNew(Config.AppSelection)
    }

    fun onOpenRouting() {
        navigation.pushNew(Config.Routing)
    }

    fun onOpenBatteryReliability() {
        navigation.pushNew(Config.BatteryReliability)
    }

    fun onOpenAppearance() {
        navigation.pushNew(Config.Appearance)
    }

    fun onOpenAbout() {
        navigation.pushNew(Config.About)
    }

    fun onSetQuickSettingsTileAdded(added: Boolean) {
        store.accept(SettingsStore.Intent.SetQuickSettingsTileAdded(added))
    }

    fun onMarkReliabilityConfirmed(fingerprint: String) {
        store.accept(SettingsStore.Intent.MarkReliabilityConfirmed(fingerprint))
    }

    fun onNotificationPermissionRequested() {
        store.accept(SettingsStore.Intent.MarkNotificationPermissionRequested)
    }

    fun onCheckForUpdates() {
        store.accept(SettingsStore.Intent.CheckForUpdates)
    }

    fun interface OnOpenUpdate {
        fun invoke(update: AppUpdate)
    }

    sealed interface Child {
        data object Root : Child
        data class AppSelection(val component: AppSelectionComponent) : Child
        data class Routing(val component: RoutingComponent) : Child
        data object BatteryReliability : Child
        data object Appearance : Child
        data object About : Child
    }

    @Serializable
    private sealed interface Config {
        @Serializable
        data object Root : Config

        @Serializable
        data object AppSelection : Config

        @Serializable
        data object Routing : Config

        @Serializable
        data object BatteryReliability : Config

        @Serializable
        data object Appearance : Config

        @Serializable
        data object About : Config
    }
}
