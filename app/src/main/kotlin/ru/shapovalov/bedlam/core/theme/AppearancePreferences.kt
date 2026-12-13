package ru.shapovalov.bedlam.core.theme

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import me.tatarka.inject.annotations.Inject
import ru.shapovalov.bedlam.core.datastore.PreferencesCorruption
import ru.shapovalov.bedlam.di.AppScope

private val Context.appearanceDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "appearance_preferences",
    corruptionHandler = PreferencesCorruption.handler("appearance_preferences"),
)

enum class ThemeMode {
    System,
    Light,
    Dark,
}

data class AppearanceSettings(
    val themeMode: ThemeMode = ThemeMode.System,
)

@AppScope
class AppearancePreferences internal constructor(
    private val dataStore: DataStore<Preferences>,
) {
    @Inject
    constructor(context: Context) : this(context.applicationContext.appearanceDataStore)

    @Volatile
    var current: AppearanceSettings = AppearanceSettings()
        private set

    val settings: Flow<AppearanceSettings> = dataStore.data.map { prefs ->
        val rawMode = prefs[KEY_THEME_MODE]
        val mode = ThemeMode.entries.firstOrNull { it.name == rawMode } ?: ThemeMode.System
        AppearanceSettings(themeMode = mode).also { current = it }
    }

    suspend fun setThemeMode(mode: ThemeMode) {
        current = AppearanceSettings(themeMode = mode)
        dataStore.edit { prefs -> prefs[KEY_THEME_MODE] = mode.name }
    }

    private companion object {
        val KEY_THEME_MODE = stringPreferencesKey("theme_mode")
    }
}
