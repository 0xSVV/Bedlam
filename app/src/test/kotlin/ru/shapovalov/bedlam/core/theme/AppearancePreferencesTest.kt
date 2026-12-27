package ru.shapovalov.bedlam.core.theme

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.take
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test
import ru.shapovalov.bedlam.testing.InMemoryPreferencesDataStore
import java.io.IOException

class AppearancePreferencesTest {
    private val dataStore = InMemoryPreferencesDataStore()
    private val preferences = AppearancePreferences(dataStore)

    @Test
    fun `missing keys default to Rose with seasonal details after the first read`() = runTest {
        val defaults = AppearanceSettings(
            themeMode = ThemeMode.System,
            dynamicColor = false,
            roseButton = true,
            seasonalDetails = true,
        )
        assertNull(preferences.current)
        assertEquals(defaults, preferences.settings.first())
        assertEquals(defaults, preferences.current)
        dataStore.edit { it[stringPreferencesKey("theme_mode")] = "Dark" }
        val saved = defaults.copy(themeMode = ThemeMode.Dark)
        assertEquals(saved, preferences.settings.first())
        assertEquals(saved, preferences.current)
    }

    @Test
    fun `a failed read resolves startup and preserves the last explicit opt out`() = runTest {
        val failing = object : DataStore<Preferences> by dataStore {
            override val data = flow<Preferences> { throw IOException("unavailable") }
        }
        val settings = AppearancePreferences(failing)
        assertEquals(AppearanceSettings(), settings.settings.first())
        assertEquals(AppearanceSettings(), settings.current)
        settings.setSeasonalDetails(false)
        assertEquals(AppearanceSettings(seasonalDetails = false), settings.settings.first())
    }

    @Test
    fun `a temporary read error does not end observation of the saved settings`() = runTest {
        preferences.setRoseButton(false)
        preferences.setSeasonalDetails(false)
        var firstRead = true
        val recovering = object : DataStore<Preferences> by dataStore {
            override val data = flow {
                if (firstRead) {
                    firstRead = false
                    throw IOException("temporary read failure")
                }
                emit(dataStore.data.first())
            }
        }
        val settings = AppearancePreferences(recovering)
        val saved = AppearanceSettings(roseButton = false, seasonalDetails = false)
        assertEquals(listOf(AppearanceSettings(), saved), settings.settings.take(2).toList())
        assertEquals(saved, settings.current)
    }

    @Test
    fun `an existing Classic selection is preserved when seasonal details is missing`() = runTest {
        preferences.setRoseButton(false)
        assertEquals(
            AppearanceSettings(roseButton = false, seasonalDetails = true),
            AppearancePreferences(dataStore).settings.first(),
        )
    }

    @Test
    fun `changing one option preserves the others across recreation and before collection`() = runTest {
        preferences.setDynamicColor(true)
        preferences.setRoseButton(false)
        preferences.setSeasonalDetails(false)
        preferences.setThemeMode(ThemeMode.Light)
        val saved = AppearanceSettings(ThemeMode.Light, dynamicColor = true, roseButton = false, seasonalDetails = false)
        assertEquals(saved, preferences.current)

        val restored = AppearancePreferences(dataStore)
        assertEquals(saved, restored.settings.first())
        restored.setDynamicColor(false)
        assertEquals(saved.copy(dynamicColor = false), restored.current)
        restored.setRoseButton(true)
        assertEquals(AppearanceSettings(ThemeMode.Light, seasonalDetails = false), restored.settings.first())
        restored.setSeasonalDetails(true)
        assertEquals(AppearanceSettings(ThemeMode.Light), restored.settings.first())
    }

    @Test
    fun `unknown theme falls back to system without resetting the optional settings`() = runTest {
        preferences.setDynamicColor(true)
        preferences.setRoseButton(false)
        preferences.setSeasonalDetails(false)
        dataStore.edit { it[stringPreferencesKey("theme_mode")] = "unknown" }
        assertEquals(
            AppearanceSettings(ThemeMode.System, dynamicColor = true, roseButton = false, seasonalDetails = false),
            preferences.settings.first(),
        )
    }
}
