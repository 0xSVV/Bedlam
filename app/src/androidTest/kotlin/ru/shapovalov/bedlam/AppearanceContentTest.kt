package ru.shapovalov.bedlam

import android.os.Build
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.isOn
import androidx.compose.ui.test.isSelected
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import ru.shapovalov.bedlam.core.theme.AppearanceSettings
import ru.shapovalov.bedlam.core.theme.ThemeMode
import ru.shapovalov.bedlam.feature.settings.ui.AppearanceContent
import ru.shapovalov.bedlam.ui.theme.BedlamTheme

@RunWith(AndroidJUnit4::class)
class AppearanceContentTest {
    @get:Rule val compose = createComposeRule()

    private var appearance by mutableStateOf(AppearanceSettings())
    private var backClicks = 0

    private fun showAppearance() = compose.setContent {
        BedlamTheme {
            AppearanceContent(
                appearance = appearance,
                onSetThemeMode = { appearance = appearance.copy(themeMode = it) },
                onSetDynamicColor = { appearance = appearance.copy(dynamicColor = it) },
                onSetRoseButton = { appearance = appearance.copy(roseButton = it) },
                onBack = { backClicks++ },
            )
        }
    }

    @Test
    fun defaultsAndSelectionsSurviveScrollingToTheButtonAndBack() {
        showAppearance()
        // AdaptiveRadioGroup uses toggle buttons or radio rows depending on available width.
        val selected = isOn() or isSelected()
        compose.onNodeWithText("System").performScrollTo().assert(selected)
        compose.onNodeWithText("Light").performScrollTo().performClick().assert(selected)
        compose.onNodeWithText("Dark").performScrollTo().performClick().assert(selected)

        val dynamicColors = compose.onNodeWithText("Dynamic colors").performScrollTo().assertIsOff()
        val supported = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
        if (supported) {
            dynamicColors.assertIsEnabled().performClick().assertIsOn()
        } else {
            dynamicColors.assertIsNotEnabled()
        }

        compose.onNodeWithText("Classic").performScrollTo().assert(selected)
        compose.onNodeWithText("Rose").performScrollTo().performClick().assert(selected)
        compose.onNodeWithText("Dark").performScrollTo().assert(selected)
        compose.onNodeWithContentDescription("Back").performClick()
        compose.runOnIdle {
            assertEquals(AppearanceSettings(ThemeMode.Dark, dynamicColor = supported, roseButton = true), appearance)
            assertEquals(1, backClicks)
        }
    }

    @Test
    fun rosePreviewRunsThroughConnectionStatesWithoutChangingSettings() {
        showAppearance()
        compose.onNodeWithText("Rose").performScrollTo().performClick()
        val preview = compose.onNodeWithContentDescription("Preview connection button")
            .performScrollTo().assertIsDisplayed()

        fun assertStage(caption: String) {
            preview.assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, caption))
            compose.onNodeWithText(caption).assertExists()
        }

        assertStage("Tap to preview")
        compose.mainClock.autoAdvance = false
        preview.performClick()
        compose.mainClock.advanceTimeBy(400)
        assertStage("Connecting…")
        compose.mainClock.advanceTimeBy(1_400)
        assertStage("Connected")
        compose.mainClock.advanceTimeBy(1_800)
        assertStage("Tap to preview")
        compose.runOnIdle { assertEquals(AppearanceSettings(roseButton = true), appearance) }
    }
}
