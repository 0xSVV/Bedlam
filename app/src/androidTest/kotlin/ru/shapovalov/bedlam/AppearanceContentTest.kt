package ru.shapovalov.bedlam

import android.os.Build
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.isOn
import androidx.compose.ui.test.isSelected
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.unit.dp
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

    private fun showAppearance(modifier: Modifier = Modifier) = compose.setContent {
        BedlamTheme {
            AppearanceContent(
                appearance = appearance,
                onSetThemeMode = { appearance = appearance.copy(themeMode = it) },
                onSetDynamicColor = { appearance = appearance.copy(dynamicColor = it) },
                onSetRoseButton = { appearance = appearance.copy(roseButton = it) },
                onSetSeasonalDetails = { appearance = appearance.copy(seasonalDetails = it) },
                onBack = { backClicks++ },
                modifier = modifier,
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

        compose.onNodeWithText("Rose").performScrollTo().assert(selected)
        compose.onNodeWithText("Classic").performScrollTo().performClick().assert(selected)
        compose.onNodeWithText("Dark").performScrollTo().assert(selected)
        compose.onNodeWithContentDescription("Back").performClick()
        compose.runOnIdle {
            assertEquals(AppearanceSettings(ThemeMode.Dark, dynamicColor = supported, roseButton = false), appearance)
            assertEquals(1, backClicks)
        }
    }

    @Test
    fun rosePreviewRunsThroughConnectionStatesWithoutChangingSettings() {
        showAppearance()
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
        assertStage("Connecting…")
        compose.mainClock.advanceTimeBy(1_200)
        assertStage("Connected")
        compose.mainClock.advanceTimeBy(2_400)
        assertStage("Tap to preview")
        compose.runOnIdle { assertEquals(AppearanceSettings(), appearance) }
    }

    @Test
    fun scrollingThePreviewOutOfViewCancelsTheDemo() {
        showAppearance(Modifier.wrapContentSize().size(width = 320.dp, height = 264.dp))
        val preview = compose.onNodeWithContentDescription("Preview connection button")
            .performScrollTo().assertIsDisplayed()
        compose.mainClock.autoAdvance = false
        preview.performClick()
        compose.mainClock.advanceTimeBy(400)
        compose.onNodeWithText("Connecting…").assertExists()

        // Scroll to the top without letting the demo finish on the test clock.
        compose.onNode(hasScrollAction()).performSemanticsAction(SemanticsActions.ScrollBy) { scroll ->
            check(scroll(0f, -10_000f))
        }
        compose.mainClock.advanceTimeBy(800)
        preview.assertIsNotDisplayed()
        compose.mainClock.advanceTimeByFrame()
        preview.assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, "Tap to preview"))

        compose.mainClock.autoAdvance = true
        preview.performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("Tap to preview").assertExists()
        compose.runOnIdle { assertEquals(AppearanceSettings(), appearance) }
    }

    @Test
    fun seasonalToggleCancelsThePreviewAndAllowsReplayWithoutChangingOtherSettings() {
        showAppearance()
        compose.onNodeWithText("Dark").performScrollTo().performClick()
        compose.onNodeWithText("Classic").performScrollTo().performClick()
        val classic = AppearanceSettings(ThemeMode.Dark, roseButton = false)
        val seasonal = compose.onNodeWithText("Seasonal details")
        seasonal.performScrollTo().assertIsOn()
        val preview = compose.onNodeWithContentDescription("Preview connection button").performScrollTo()
        compose.mainClock.autoAdvance = false
        preview.performClick()
        compose.mainClock.advanceTimeBy(1_600)
        compose.onNodeWithText("Connected").assertExists()

        // The switch can be below the fold on a compact screen while the preview is visible.
        seasonal.performSemanticsAction(SemanticsActions.OnClick) { check(it()) }
        compose.mainClock.advanceTimeBy(100)
        seasonal.assertIsOff()
        compose.onNodeWithText("Tap to preview").assertExists()
        compose.runOnIdle { assertEquals(classic.copy(seasonalDetails = false), appearance) }

        seasonal.performSemanticsAction(SemanticsActions.OnClick) { check(it()) }
        compose.mainClock.advanceTimeBy(100)
        seasonal.assertIsOn()
        preview.performClick()
        compose.mainClock.advanceTimeBy(1_600)
        compose.onNodeWithText("Connected").assertExists()
        compose.mainClock.advanceTimeBy(2_400)
        compose.onNodeWithText("Tap to preview").assertExists()
        compose.runOnIdle { assertEquals(classic, appearance) }
    }
}
