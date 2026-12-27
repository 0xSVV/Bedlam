package ru.shapovalov.bedlam.core.theme

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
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
    val dynamicColor: Boolean = false,
    val roseButton: Boolean = false,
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
        prefs.toSettings().also { current = it }
    }

    suspend fun setThemeMode(mode: ThemeMode) = set(KEY_THEME_MODE, mode.name)

    suspend fun setDynamicColor(enabled: Boolean) = set(KEY_DYNAMIC_COLOR, enabled)

    suspend fun setRoseButton(enabled: Boolean) = set(KEY_ROSE_BUTTON, enabled)

    private suspend fun <T> set(key: Preferences.Key<T>, value: T) {
        current = dataStore.edit { it[key] = value }.toSettings()
    }

    private fun Preferences.toSettings(): AppearanceSettings {
        val rawMode = this[KEY_THEME_MODE]
        return AppearanceSettings(
            themeMode = ThemeMode.entries.firstOrNull { it.name == rawMode } ?: ThemeMode.System,
            dynamicColor = this[KEY_DYNAMIC_COLOR] ?: false,
            roseButton = this[KEY_ROSE_BUTTON] ?: false,
        )
    }

    private companion object {
        val KEY_THEME_MODE = stringPreferencesKey("theme_mode")
        val KEY_DYNAMIC_COLOR = booleanPreferencesKey("dynamic_color")
        val KEY_ROSE_BUTTON = booleanPreferencesKey("rose_button")
    }
}
