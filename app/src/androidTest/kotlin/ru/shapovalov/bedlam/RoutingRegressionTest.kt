package ru.shapovalov.bedlam

import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import ru.shapovalov.bedlam.core.appfilter.domain.model.AppFilter
import ru.shapovalov.bedlam.core.database.BedlamDatabase
import ru.shapovalov.bedlam.core.profile.data.local.HysteriaConfigConverter
import ru.shapovalov.bedlam.core.routing.data.RoutingRepositoryImpl
import ru.shapovalov.bedlam.core.routing.domain.model.DirectRouteSource
import ru.shapovalov.bedlam.core.routing.domain.model.Ipv6Mode
import ru.shapovalov.bedlam.core.routing.domain.model.RoutingConfig
import ru.shapovalov.bedlam.core.routing.engine.RoutePlanner
import ru.shapovalov.bedlam.feature.routing.ui.RouteCheckerCard
import ru.shapovalov.bedlam.feature.routing.ui.RoutingTab
import ru.shapovalov.bedlam.feature.routing.ui.RoutingTabBar
import ru.shapovalov.bedlam.feature.routing.ui.rememberRouteCheckerState

@RunWith(AndroidJUnit4::class)
class RoutingRegressionTest {
    @get:Rule val compose = createComposeRule()

    @Test
    fun selectedTabAndUnsavedIndicatorScrollFullyIntoView() {
        var tab by mutableStateOf(RoutingTab.Routes)
        var dirty by mutableStateOf(false)
        compose.setContent {
            CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, fontScale = 2f)) {
                MaterialTheme {
                    RoutingTabBar(
                        selectedTab = tab,
                        onSelectTab = { tab = it },
                        modifier = Modifier.width(320.dp),
                        hasUnsavedAdvanced = dirty,
                    )
                }
            }
        }
        compose.runOnIdle { tab = RoutingTab.Advanced }
        compose.waitForIdle()
        compose.runOnIdle { dirty = true }
        compose.waitForIdle()
        val selected = compose.onNodeWithText("Advanced").assertIsSelected().fetchSemanticsNode()
        assertTrue(selected.boundsInRoot.width >= selected.size.width - 1f)
    }

    @Test
    fun checkerRetainsInputAndAppWhenTabIsRecreatedAndUsesNewSavedPolicy() {
        var visible by mutableStateOf(true)
        var config by mutableStateOf(RoutingConfig())
        compose.setContent {
            MaterialTheme {
                val state = rememberRouteCheckerState()
                if (visible) {
                    RouteCheckerCard(state, config, AppFilter(), null, false, RoutePlanner.offlineDefault())
                }
            }
        }
        compose.onNodeWithText("Check a route").performClick()
        compose.onNodeWithText("Bedlam").performClick()
        compose.onNodeWithText("IP address or domain").performTextReplacement("2001:db8::1")
        compose.onNodeWithText("Expected path: VPN tunnel").assertExists()
        compose.runOnIdle { visible = false }
        compose.onNodeWithText("Check a route").assertDoesNotExist()
        compose.runOnIdle {
            config = config.copy(ipv6Mode = Ipv6Mode.Disabled)
            visible = true
        }
        compose.onNodeWithText("2001:db8::1").assertExists()
        compose.onNodeWithText("Bedlam").assertIsSelected()
        compose.onNodeWithText("Expected path: Blocked (IPv6 disabled)").assertExists()
    }

    @Test
    fun concurrentPresetInsertsCommitOneCompleteBatch() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val db = Room.inMemoryDatabaseBuilder(context, BedlamDatabase::class.java)
            .addTypeConverter(HysteriaConfigConverter(Json))
            .build()
        try {
            val repository = RoutingRepositoryImpl(db.routingDao())
            val inserted = List(2) { batch ->
                async {
                    val sources = listOf(15169, 396982, 36492).mapIndexed { index, asn ->
                        DirectRouteSource.Asn("$batch-$index", asn, "", true, index)
                    }
                    repository.insertMissingSources(sources).size
                }
            }.awaitAll()
            assertEquals(listOf(0, 3), inserted.sorted())
            assertEquals(3, repository.get().sources.size)
        } finally {
            db.close()
        }
    }
}
