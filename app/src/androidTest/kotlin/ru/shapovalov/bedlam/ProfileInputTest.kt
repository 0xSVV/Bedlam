package ru.shapovalov.bedlam

import android.text.format.DateFormat
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.UiDevice
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import ru.shapovalov.bedlam.core.latency.LatencyResult
import ru.shapovalov.bedlam.core.profile.domain.model.Profile
import ru.shapovalov.bedlam.core.profile.domain.usecase.SaveProfileUseCase
import ru.shapovalov.bedlam.di.appComponent
import ru.shapovalov.bedlam.feature.appselection.ui.AppSelectionTopBar
import ru.shapovalov.bedlam.feature.dashboard.ui.ProfilesCard
import ru.shapovalov.bedlam.feature.profileconfig.ui.LocalInlineProfileLabels
import ru.shapovalov.bedlam.feature.profileconfig.ui.LocalProfileEditorResetGeneration
import ru.shapovalov.bedlam.feature.profileconfig.ui.ServerSection
import ru.shapovalov.bedlam.feature.profileconfig.ui.TextFieldRow
import ru.shapovalov.bedlam.ui.theme.BedlamTheme
import ru.shapovalov.hysteria.config.HysteriaConfig
import ru.shapovalov.hysteria.config.ServerCredentials
import ru.shapovalov.hysteria.config.TlsOptions
import java.util.Date

@RunWith(AndroidJUnit4::class)
class ProfileInputTest {
    @get:Rule val compose = createComposeRule()

    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context = instrumentation.targetContext
    private val device = UiDevice.getInstance(instrumentation)
    private val realm = "realm://demo-token@127.0.0.1:19801/alpha"

    @Test
    fun revealedAuthRetainsRapidInputDespiteDelayedDraftEchoAndResetsExplicitly() {
        val original = ServerCredentials("127.0.0.1:18443", "original")
        var draft = original
        var echo by mutableStateOf(original)
        var generation by mutableLongStateOf(0L)
        compose.setContent {
            BedlamTheme {
                CompositionLocalProvider(LocalProfileEditorResetGeneration provides generation) {
                    ServerSection(echo, editMode = true, onServerChanged = { draft = it })
                }
            }
        }
        compose.onNodeWithContentDescription("Show auth").performClick()
        val field = compose.onNode(hasSetTextAction() and hasText("auth"))
        field.performClick().performTextClearance()
        val burst = "fixture201234567890123456789"
        device.executeShellCommand("input text $burst")
        compose.runOnIdle {
            assertEquals(burst, draft.auth)
            echo = original.copy(auth = "fixture")
        }
        field.performTextInputSelection(TextRange(7))
        field.performTextInput("paste")
        val expected = "fixturepaste201234567890123456789"
        compose.runOnIdle { assertEquals(expected, draft.auth) }

        val repository = context.appComponent.profileRepository
        val profile = Profile.new("Auth fixture", HysteriaConfig(draft, TlsOptions()), 0)
        runBlocking {
            try {
                SaveProfileUseCase(repository)(profile)
                assertEquals(expected, repository.get(profile.id)?.config?.server?.auth)
            } finally {
                repository.delete(profile.id)
            }
        }
        compose.runOnIdle {
            echo = original
            generation++
        }
        compose.onNodeWithContentDescription("Show auth").performClick()
        field.performTextInputSelection(TextRange(original.auth.length))
        field.performTextInput("!")
        compose.runOnIdle { assertEquals("original!", draft.auth) }
    }

    @Test
    fun compactNameLabelRemainsVisibleBesideTheValueWhenTheKeyboardOpens() {
        var compact by mutableStateOf(false)
        var name by mutableStateOf("Toronto")
        compose.setContent {
            BedlamTheme {
                CompositionLocalProvider(
                    LocalDensity provides Density(LocalDensity.current.density, 2f),
                    LocalInlineProfileLabels provides compact,
                ) {
                    Box(Modifier.height(92.dp)) {
                        TextFieldRow(label = "name", value = name, editMode = true, onChange = { name = it })
                    }
                }
            }
        }
        val field = compose.onNode(hasSetTextAction())
        field.performClick()
        compose.runOnIdle { compact = true }
        field.assertIsFocused()
        field.performTextInputSelection(TextRange(name.length))
        field.performTextInput("Extra")
        compose.runOnIdle { assertEquals("TorontoExtra", name) }
        val label = compose.onNodeWithText("name", useUnmergedTree = true).fetchSemanticsNode()
        assertEquals(label.size.height.toFloat(), label.boundsInRoot.height, 1f)
        val fieldBounds = field.fetchSemanticsNode().boundsInRoot
        assertEquals(fieldBounds.center.y, label.boundsInRoot.center.y, fieldBounds.height / 4)
    }

    @Test
    fun rapidSearchSupportsBackspaceAndClear() {
        var query by mutableStateOf("")
        val requester = FocusRequester()
        compose.setContent {
            BedlamTheme {
                AppSelectionTopBar(
                    searchVisible = true, query = query, onQueryChange = { query = it },
                    onToggleSearch = {}, onCloseSearch = {}, onBack = {},
                    showSearchButton = true, focusRequester = requester,
                )
            }
        }
        compose.onNode(hasSetTextAction()).performClick()
        device.executeShellCommand("input text bluetooth")
        compose.runOnIdle { assertEquals("bluetooth", query) }
        device.pressDelete()
        compose.runOnIdle { assertEquals("bluetoot", query) }
        compose.onNodeWithContentDescription("Clear search").performClick()
        compose.runOnIdle { assertEquals("", query) }
    }

    @Test
    fun realmDetailsRequireExplicitReveal() {
        compose.setContent {
            BedlamTheme { ServerSection(ServerCredentials(realm, "fixture"), false) {} }
        }
        compose.onNodeWithText("demo-token", substring = true, useUnmergedTree = true).assertDoesNotExist()
        compose.onNodeWithText("alpha", substring = true, useUnmergedTree = true).assertDoesNotExist()
        compose.onNodeWithContentDescription("Show address").performClick()
        compose.onNodeWithText(realm).assertExists()
        compose.onNodeWithContentDescription("Hide address").performClick()
        compose.onNodeWithText(realm).assertDoesNotExist()
    }

    @Test
    fun homeMasksRealmAndAnnouncesFullLatencyTimeAtLargeFont() {
        val config = HysteriaConfig(ServerCredentials(realm, "fixture"), TlsOptions())
        val profile = Profile.new("Realm fixture", config, 0)
        val timestamp = 1_700_000_000_000L
        val displayedTime = DateFormat.getTimeFormat(context).format(Date(timestamp))
        compose.setContent {
            BedlamTheme {
                CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, 2f)) {
                    ProfilesCard(
                        profiles = listOf(profile),
                        activeProfileId = profile.id,
                        latencies = mapOf(profile.id to LatencyResult.ConnectionFailed),
                        latencyMeasuredAt = mapOf(profile.id to timestamp),
                        onSelect = {}, onOpenConfig = {}, onPingAll = {},
                        modifier = Modifier.width(320.dp),
                    )
                }
            }
        }
        compose.onNodeWithText("realm://127.0.0.1:19801", useUnmergedTree = true).assertExists()
        compose.onNodeWithText("demo-token", substring = true, useUnmergedTree = true).assertDoesNotExist()
        compose.onNodeWithText("alpha", substring = true, useUnmergedTree = true).assertDoesNotExist()
        compose.onNodeWithContentDescription("Connection failed · $displayedTime").assertExists()
        compose.onNodeWithText("Failed\n$displayedTime", useUnmergedTree = true).assertExists()
    }
}
