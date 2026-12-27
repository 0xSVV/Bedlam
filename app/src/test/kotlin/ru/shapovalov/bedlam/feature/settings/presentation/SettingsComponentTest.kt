package ru.shapovalov.bedlam.feature.settings.presentation

import com.arkivanov.essenty.lifecycle.pause
import com.arkivanov.essenty.lifecycle.resume
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertInstanceOf
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.extension.ExtendWith
import ru.shapovalov.bedlam.core.power.domain.model.PowerRiskLevel
import ru.shapovalov.bedlam.feature.settings.presentation.SettingsComponent.Child
import ru.shapovalov.bedlam.feature.update.domain.model.AppUpdate
import ru.shapovalov.bedlam.testing.MainDispatcherExtension
import ru.shapovalov.bedlam.testing.TestGraph
import ru.shapovalov.bedlam.testing.appUpdate
import ru.shapovalov.bedlam.testing.powerSnapshot
import ru.shapovalov.bedlam.testing.withComponentContext

@OptIn(ExperimentalCoroutinesApi::class)
@ExtendWith(MainDispatcherExtension::class)
class SettingsComponentTest {

    private fun SettingsComponent.activeChild(): Child =
        childStack.value.active.instance

    @Test
    fun `opening app selection routing and battery pushes each screen`() = runTest {
        val graph = TestGraph()
        withComponentContext { lifecycle, context ->
            val settings = graph.settingsFactory.create(context) {}
            lifecycle.resume()
            assertEquals(Child.Root, settings.activeChild())

            settings.onOpenAppSelection()
            assertInstanceOf(Child.AppSelection::class.java, settings.activeChild())

            settings.onOpenRouting()
            assertInstanceOf(Child.Routing::class.java, settings.activeChild())

            settings.onOpenBatteryReliability()
            assertEquals(Child.BatteryReliability, settings.activeChild())
            assertEquals(4, settings.childStack.value.items.size)
        }
    }

    @Test
    fun `appearance opens as a child and back returns to the settings root`() = runTest {
        val graph = TestGraph()
        withComponentContext { lifecycle, context ->
            val settings = graph.settingsFactory.create(context) {}
            lifecycle.resume()

            settings.onOpenAppearance()
            assertEquals(Child.Appearance, settings.activeChild())
            assertEquals(2, settings.childStack.value.items.size)

            settings.onBack()
            assertEquals(Child.Root, settings.activeChild())
            assertEquals(1, settings.childStack.value.items.size)
        }
    }

    @Test
    fun `opening about pushes the about screen and back returns to the root`() = runTest {
        val graph = TestGraph()
        withComponentContext { lifecycle, context ->
            val settings = graph.settingsFactory.create(context) {}
            lifecycle.resume()

            settings.onOpenAbout()
            assertEquals(Child.About, settings.activeChild())
            assertEquals(2, settings.childStack.value.items.size)

            settings.onBack()
            assertEquals(Child.Root, settings.activeChild())
        }
    }

    @Test
    fun `back returns to the settings root`() = runTest {
        val graph = TestGraph()
        withComponentContext { lifecycle, context ->
            val settings = graph.settingsFactory.create(context) {}
            lifecycle.resume()
            settings.onOpenRouting()

            settings.onBack()

            assertEquals(Child.Root, settings.activeChild())
            assertEquals(1, settings.childStack.value.items.size)
        }
    }

    @Test
    fun `nested screens close through their own back callbacks`() = runTest {
        val graph = TestGraph()
        withComponentContext { lifecycle, context ->
            val settings = graph.settingsFactory.create(context) {}
            lifecycle.resume()

            settings.onOpenAppSelection()
            assertInstanceOf(Child.AppSelection::class.java, settings.activeChild())
                .component
                .onBackPressed()
            assertEquals(Child.Root, settings.activeChild())

            settings.onOpenRouting()
            assertInstanceOf(Child.Routing::class.java, settings.activeChild())
                .component
                .onBackPressed()
            assertEquals(Child.Root, settings.activeChild())
        }
    }

    @Test
    fun `marking reliability confirmed stores the fingerprint`() = runTest {
        val graph = TestGraph()
        withComponentContext { lifecycle, context ->
            val settings = graph.settingsFactory.create(context) {}
            lifecycle.resume()

            settings.onMarkReliabilityConfirmed("fp")

            assertEquals(listOf("fp"), graph.power.confirmedFingerprints)
            assertEquals("fp", settings.state.value.confirmedReliabilityFingerprint)
        }
    }

    @Test
    fun `switching the tile flag writes and reflects it`() = runTest {
        val graph = TestGraph()
        withComponentContext { lifecycle, context ->
            val settings = graph.settingsFactory.create(context) {}
            lifecycle.resume()

            settings.onSetQuickSettingsTileAdded(true)

            assertTrue(graph.tile.added.value)
            assertTrue(settings.state.value.quickSettingsTileAdded)
        }
    }

    @Test
    fun `creating the settings screen does not read power settings`() = runTest {
        val graph = TestGraph()
        withComponentContext { _, context ->
            val settings = graph.settingsFactory.create(context) {}

            advanceTimeBy(5_000)

            assertEquals(0, graph.power.snapshotReads)
            assertNull(settings.state.value.reliabilitySnapshot)
        }
    }

    @Test
    fun `resuming the settings root reads a fresh snapshot without polling`() = runTest {
        val graph = TestGraph()
        graph.power.snapshots.value = powerSnapshot(risk = PowerRiskLevel.High)
        withComponentContext { lifecycle, context ->
            val settings = graph.settingsFactory.create(context) {}

            lifecycle.resume()
            assertEquals(PowerRiskLevel.High, settings.state.value.reliabilitySnapshot?.riskLevel)
            advanceTimeBy(5_000)
            assertEquals(1, graph.power.snapshotReads)

            lifecycle.pause()
            graph.power.snapshots.value = powerSnapshot(risk = PowerRiskLevel.Low)
            lifecycle.resume()
            assertEquals(PowerRiskLevel.Low, settings.state.value.reliabilitySnapshot?.riskLevel)
            assertEquals(2, graph.power.snapshotReads)
        }
    }

    @Test
    fun `pausing before the first read lands still loads one snapshot`() = runTest {
        val graph = TestGraph()
        val gate = CompletableDeferred<Unit>()
        graph.power.snapshotGate = gate
        graph.power.snapshots.value = powerSnapshot(risk = PowerRiskLevel.High)
        withComponentContext { lifecycle, context ->
            val settings = graph.settingsFactory.create(context) {}
            lifecycle.resume()
            lifecycle.pause()

            gate.complete(Unit)
            runCurrent()
            assertEquals(PowerRiskLevel.High, settings.state.value.reliabilitySnapshot?.riskLevel)

            val loaded = graph.power.snapshotReads
            advanceTimeBy(5_000)
            assertEquals(loaded, graph.power.snapshotReads)
        }
    }

    @Test
    fun `the battery screen polls every second while visible`() = runTest {
        val graph = TestGraph()
        withComponentContext { lifecycle, context ->
            val settings = graph.settingsFactory.create(context) {}
            lifecycle.resume()

            settings.onOpenBatteryReliability()
            val opened = graph.power.snapshotReads
            advanceTimeBy(3_000)
            runCurrent()
            assertEquals(opened + 3, graph.power.snapshotReads)

            graph.power.snapshots.value = powerSnapshot(risk = PowerRiskLevel.High)
            advanceTimeBy(1_000)
            runCurrent()
            assertEquals(PowerRiskLevel.High, settings.state.value.reliabilitySnapshot?.riskLevel)
        }
    }

    @Test
    fun `closing the battery screen stops polling`() = runTest {
        val graph = TestGraph()
        withComponentContext { lifecycle, context ->
            val settings = graph.settingsFactory.create(context) {}
            lifecycle.resume()
            settings.onOpenBatteryReliability()

            settings.onBack()
            val closed = graph.power.snapshotReads
            advanceTimeBy(5_000)

            assertEquals(closed, graph.power.snapshotReads)
        }
    }

    @Test
    fun `pausing the settings component stops polling and resuming restarts it`() = runTest {
        val graph = TestGraph()
        withComponentContext { lifecycle, context ->
            val settings = graph.settingsFactory.create(context) {}
            lifecycle.resume()
            settings.onOpenBatteryReliability()

            lifecycle.pause()
            val paused = graph.power.snapshotReads
            advanceTimeBy(5_000)
            assertEquals(paused, graph.power.snapshotReads)

            graph.power.snapshots.value = powerSnapshot(risk = PowerRiskLevel.High)
            lifecycle.resume()
            assertEquals(PowerRiskLevel.High, settings.state.value.reliabilitySnapshot?.riskLevel)
            val resumed = graph.power.snapshotReads
            advanceTimeBy(3_000)
            runCurrent()
            assertEquals(resumed + 3, graph.power.snapshotReads)
        }
    }

    @Test
    fun `an update found by a check is handed to the update screen`() = runTest {
        val graph = TestGraph()
        graph.updates.latest = appUpdate()
        val opened = mutableListOf<AppUpdate>()
        withComponentContext { lifecycle, context ->
            val settings = graph.settingsFactory.create(context) { opened += it }
            lifecycle.resume()

            settings.onCheckForUpdates()

            assertEquals(listOf(appUpdate()), opened)
        }
    }

    @Test
    fun `an update found after settings was left is not opened`() = runTest {
        val graph = TestGraph()
        val gate = CompletableDeferred<Unit>()
        graph.updates.latest = appUpdate()
        graph.updates.fetchGate = gate
        val opened = mutableListOf<AppUpdate>()
        withComponentContext { lifecycle, context ->
            val settings = graph.settingsFactory.create(context) { opened += it }
            lifecycle.resume()
            settings.onCheckForUpdates()

            lifecycle.pause()
            gate.complete(Unit)

            assertEquals(emptyList<AppUpdate>(), opened)
            assertEquals(SettingsStore.State.UpdateCheck.Idle, settings.state.value.updateCheck)
        }
    }
}
