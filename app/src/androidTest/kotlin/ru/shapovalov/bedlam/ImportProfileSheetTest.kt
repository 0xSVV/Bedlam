package ru.shapovalov.bedlam

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import ru.shapovalov.bedlam.core.profile.domain.model.ProfileImportFailure
import ru.shapovalov.bedlam.core.profile.domain.model.ProfileImportFormat
import ru.shapovalov.bedlam.di.appComponent
import ru.shapovalov.bedlam.feature.dashboard.presentation.DashboardStore
import ru.shapovalov.bedlam.feature.dashboard.ui.ImportProfileSheet

@RunWith(AndroidJUnit4::class)
class ImportProfileSheetTest {
    @get:Rule val compose = createComposeRule()

    @Test
    fun tabsKeepSeparateDraftsAndOnlyShowTheirOwnError() {
        val error = mutableStateOf<String?>(null)
        compose.setContent {
            MaterialTheme {
                ImportProfileSheet(
                    DashboardStore.ImportSheetSeed("invalid-link", ProfileImportFormat.Link),
                    isImporting = false, error = error.value, failures = emptyList(), closing = false,
                    onDismiss = {},
                    validateConfig = { Result.success(Unit) },
                ) { _, _, _ -> error.value = "Invalid link fixture" }
            }
        }
        compose.onNodeWithText("Import", useUnmergedTree = true).performScrollTo().performClick()
        compose.onNodeWithText("Invalid link fixture").assertExists()
        compose.onNodeWithText("JSON").performSemanticsAction(SemanticsActions.OnClick) { check(it()) }
        compose.onNodeWithText("JSON").assertIsOn()
        compose.onNodeWithText("Invalid link fixture").assertDoesNotExist()
        val jsonField = compose.onNode(hasSetTextAction() and hasText("Profile JSON"))
        assertEquals("", jsonField.fetchSemanticsNode().config[SemanticsProperties.EditableText].text)
        jsonField.performTextInput("{}")
        // Exercise the tab action without racing the IME animation after text input.
        compose.onNodeWithText("Link").performSemanticsAction(SemanticsActions.OnClick) { check(it()) }
        compose.onNodeWithText("Link").assertIsOn()
        val linkField = compose.onNode(hasSetTextAction() and hasText("hysteria2:// link"))
        assertEquals("invalid-link", linkField.fetchSemanticsNode().config[SemanticsProperties.EditableText].text)
        compose.onNodeWithText("Invalid link fixture").assertExists()
        compose.onNodeWithText("JSON").performSemanticsAction(SemanticsActions.OnClick) { check(it()) }
        compose.onNodeWithText("JSON").assertIsOn()
        assertEquals("{}", jsonField.fetchSemanticsNode().config[SemanticsProperties.EditableText].text)
    }

    @Test
    fun duplicateAboveEditorShowsInlineFeedbackUntilSourceChanges() {
        val failures = mutableStateOf<List<ProfileImportFailure>>(emptyList())
        val seed = DashboardStore.ImportSheetSeed(
            "hy2://pw@test.example:443/",
            ProfileImportFormat.Link,
            overEditor = true,
        )
        compose.setContent {
            MaterialTheme {
                ImportProfileSheet(
                    seed, isImporting = false, error = null, failures = failures.value, closing = false,
                    onDismiss = {}, validateConfig = { Result.success(Unit) },
                ) { _, _, _ -> failures.value = listOf(ProfileImportFailure.Duplicate(1, "Home")) }
            }
        }
        compose.onNodeWithText("Import", useUnmergedTree = true).performScrollTo().performClick()
        compose.onNodeWithText("Already saved as \"Home\"").performScrollTo().assertIsDisplayed()
        compose.onNode(hasSetTextAction() and hasText("hysteria2:// link")).performTextClearance()
        compose.onNodeWithText("Already saved as \"Home\"").assertDoesNotExist()
    }

    @Test
    fun automaticFormatDetectionKeepsPastedJson() {
        compose.setContent {
            MaterialTheme {
                ImportProfileSheet(
                    DashboardStore.ImportSheetSeed("", ProfileImportFormat.Link),
                    isImporting = false, error = null, failures = emptyList(), closing = false,
                    onDismiss = {},
                    validateConfig = { Result.success(Unit) },
                ) { _, _, _ -> }
            }
        }
        compose.onNode(hasSetTextAction() and hasText("hysteria2:// link")).performTextInput("{}")
        compose.onNodeWithText("JSON").assertIsOn()
        assertEquals(
            "{}",
            compose.onNode(hasSetTextAction() and hasText("Profile JSON"))
                .fetchSemanticsNode().config[SemanticsProperties.EditableText].text,
        )
    }

    @Test
    fun autofillsNameFromLinkAndPreservesManualOverride() {
        compose.setContent {
            MaterialTheme {
                ImportProfileSheet(
                    DashboardStore.ImportSheetSeed(
                        "hysteria2://pw@example.com:443/#SWAGA-NL",
                        ProfileImportFormat.Link,
                    ),
                    isImporting = false, error = null, failures = emptyList(), closing = false,
                    onDismiss = {},
                    validateConfig = { Result.success(Unit) },
                ) { _, _, _ -> }
            }
        }
        val nameField = compose.onNode(hasSetTextAction() and hasText("Name (optional)"))
        assertEquals(
            "SWAGA-NL",
            nameField.fetchSemanticsNode().config[SemanticsProperties.EditableText].text,
        )
        nameField.performTextReplacement("Custom")
        compose.onNode(hasSetTextAction() and hasText("hysteria2:// link"))
            .performTextReplacement("hysteria2://pw@other.example.com:443/#Other")
        assertEquals(
            "Custom",
            nameField.fetchSemanticsNode().config[SemanticsProperties.EditableText].text,
        )
    }

    @Test
    fun batchLinksHideNameFieldAndUpdateImportButtonLabel() {
        val links = "hysteria2://pw@a.example.com:443/#A\nhysteria2://pw@b.example.com:443/#B"
        compose.setContent {
            MaterialTheme {
                ImportProfileSheet(
                    DashboardStore.ImportSheetSeed(links, ProfileImportFormat.Link),
                    isImporting = false, error = null, failures = emptyList(), closing = false,
                    onDismiss = {},
                    validateConfig = { Result.success(Unit) },
                ) { _, _, _ -> }
            }
        }
        compose.onNodeWithText("2 links detected").assertExists()
        compose.waitUntil(timeoutMillis = 5_000) {
            compose.onAllNodesWithText("Import 2 profiles").fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithText("Import 2 profiles").assertIsEnabled()
        compose.onNodeWithText("Name (optional)").assertDoesNotExist()
        compose.onNodeWithContentDescription("Clear").performClick()
        compose.onNodeWithText("Name (optional)").assertExists()
        compose.onNodeWithContentDescription("Paste").assertExists()
    }

    @Test
    fun nativeValidationRejectsInvalidPinAndMissingObfuscationPasswordBeforeImport() {
        val client = InstrumentationRegistry.getInstrumentation().targetContext.appComponent.hysteriaClient
        val links = "hy2://pw@a.example:443/?pinSHA256=aa\nhy2://pw@b.example:443/?obfs=salamander"
        compose.setContent {
            MaterialTheme {
                ImportProfileSheet(
                    DashboardStore.ImportSheetSeed(links, ProfileImportFormat.Link),
                    isImporting = false, error = null, failures = emptyList(), closing = false,
                    onDismiss = {},
                    validateConfig = client::validateConfig,
                ) { _, _, _ -> error("Invalid profiles must not be submitted") }
            }
        }
        compose.waitUntil(timeoutMillis = 5_000) {
            compose.onAllNodesWithText("0 ready · 2 need attention").fetchSemanticsNodes().isNotEmpty()
        }
        compose.onAllNodesWithText("Invalid").assertCountEquals(2)
        compose.onNodeWithText("Ready").assertDoesNotExist()
        compose.onNodeWithText("Import").assertIsNotEnabled()
    }
}
