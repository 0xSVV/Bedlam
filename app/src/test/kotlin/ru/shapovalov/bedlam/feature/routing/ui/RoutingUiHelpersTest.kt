package ru.shapovalov.bedlam.feature.routing.ui

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import ru.shapovalov.bedlam.core.routing.domain.model.RoutingConfig

class RoutingUiHelpersTest {

    @Test
    fun `parseAsnNumber accepts case-insensitive AS prefix and rejects non-positive inputs`() {
        assertEquals(13335, parseAsnNumber("AS13335"))
        assertEquals(13335, parseAsnNumber("as13335"))
        assertEquals(13335, parseAsnNumber("As 13335"))
        assertEquals(13335, parseAsnNumber("  13335  "))
        assertNull(parseAsnNumber("0"))
        assertNull(parseAsnNumber("AS0"))
        assertNull(parseAsnNumber("-13335"))
        assertNull(parseAsnNumber("AS"))
        assertNull(parseAsnNumber("AS13335x"))
    }

    @Test
    fun `MtuDraftState tracks dirty state across custom edits, sync, and reset`() {
        val draft = MtuDraftState(
            initialCustomSelected = false,
            initialText = "",
            initialPersistedMtu = RoutingConfig.AUTO_MTU,
        )
        assertFalse(draft.isDirty)

        draft.customSelected = true
        draft.text = "1350"
        assertTrue(draft.isDirty)

        // Persisting the submitted custom MTU reconciles cleanly.
        draft.syncPersisted(1350)
        assertFalse(draft.isDirty)
        assertTrue(draft.customSelected)
        assertEquals("1350", draft.text)

        // Editing to a preset value in Custom and applying reconciles to the preset chip.
        draft.text = "1400"
        assertTrue(draft.isDirty)
        draft.syncPersisted(1400)
        assertFalse(draft.isDirty)
        assertFalse(draft.customSelected)
        assertEquals("1400", draft.text)

        // Unrelated persisted changes preserve an in-progress custom edit, and reset restores baseline.
        draft.customSelected = true
        draft.text = "1360"
        assertTrue(draft.isDirty)
        draft.syncPersisted(1280)
        assertTrue(draft.isDirty)
        assertEquals("1360", draft.text)

        draft.reset()
        assertFalse(draft.isDirty)
        assertFalse(draft.customSelected)
        assertEquals("1280", draft.text)
    }

    @Test
    fun `resolveRoutingTabBarLayout fills width with equal or weighted slots before scrolling`() {
        // Fits in equal 1/3 slots: budget = 320 - 8 = 312 -> slot = 104
        assertEquals(
            RoutingTabBarLayout.Equal,
            resolveRoutingTabBarLayout(
                availableWidthPx = 320,
                gapPx = 4,
                neededWidthsPx = listOf(70, 50, 96),
            ),
        )

        // One tab exceeds 1/3 slot (112 > 104), but all tabs still fit total budget (232 <= 312):
        // fill the bar with weighted slots instead of leaving right-side gap in a scroll row.
        val weighted = resolveRoutingTabBarLayout(
            availableWidthPx = 320,
            gapPx = 4,
            neededWidthsPx = listOf(70, 50, 112),
        ) as RoutingTabBarLayout.Weighted
        assertEquals(3, weighted.weights.size)
        assertEquals(312f, weighted.weights.sum(), 0.01f)
        assertTrue(weighted.weights[2] >= 112f)
        assertTrue(weighted.weights[0] >= 70f)
        assertTrue(weighted.weights[1] >= 50f)

        // Total exceeds budget (350 > 312): fall back to horizontal scrolling.
        assertEquals(
            RoutingTabBarLayout.Scrollable,
            resolveRoutingTabBarLayout(
                availableWidthPx = 320,
                gapPx = 4,
                neededWidthsPx = listOf(110, 90, 150),
            ),
        )
    }

    @Test
    fun `opening Custom MTU is clean until its value changes`() {
        val draft = MtuDraftState(false, "1280", 1280)
        draft.customSelected = true
        assertFalse(draft.isDirty)
        draft.text = " 01280 "
        assertFalse(draft.isDirty)
        draft.text = "1281"
        assertTrue(draft.isDirty)
        draft.text = ""
        assertTrue(draft.isDirty)

        val auto = MtuDraftState(true, "", RoutingConfig.AUTO_MTU)
        assertFalse(auto.isDirty)
        auto.text = "0"
        assertTrue(auto.isDirty)
    }
}
