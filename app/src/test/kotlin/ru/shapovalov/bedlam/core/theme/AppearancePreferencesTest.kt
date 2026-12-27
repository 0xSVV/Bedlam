package ru.shapovalov.bedlam.core.theme

import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import ru.shapovalov.bedlam.testing.InMemoryPreferencesDataStore

class AppearancePreferencesTest {
    private val dataStore = InMemoryPreferencesDataStore()
    private val preferences = AppearancePreferences(dataStore)

    @Test
    fun `new installs and existing themes keep both options off`() = runTest {
        assertEquals(
            AppearanceSettings(ThemeMode.System, dynamicColor = false, roseButton = false),
            preferences.settings.first(),
        )
        dataStore.edit { it[stringPreferencesKey("theme_mode")] = "Dark" }
        val saved = AppearanceSettings(ThemeMode.Dark, dynamicColor = false, roseButton = false)
        assertEquals(saved, preferences.settings.first())
        assertEquals(saved, preferences.current)
    }

    @Test
    fun `changing one option preserves the others across recreation and before collection`() = runTest {
        preferences.setDynamicColor(true)
        preferences.setRoseButton(true)
        preferences.setThemeMode(ThemeMode.Light)
        val saved = AppearanceSettings(ThemeMode.Light, dynamicColor = true, roseButton = true)
        assertEquals(saved, preferences.current)

        val restored = AppearancePreferences(dataStore)
        assertEquals(saved, restored.settings.first())
        restored.setDynamicColor(false)
        assertEquals(saved.copy(dynamicColor = false), restored.current)
        restored.setRoseButton(false)
        assertEquals(AppearanceSettings(ThemeMode.Light), restored.settings.first())
    }

    @Test
    fun `unknown theme falls back to system without resetting the optional settings`() = runTest {
        preferences.setDynamicColor(true)
        preferences.setRoseButton(true)
        dataStore.edit { it[stringPreferencesKey("theme_mode")] = "unknown" }
        assertEquals(
            AppearanceSettings(ThemeMode.System, dynamicColor = true, roseButton = true),
            preferences.settings.first(),
        )
    }
}
