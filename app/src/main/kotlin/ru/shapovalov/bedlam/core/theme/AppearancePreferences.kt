package ru.shapovalov.bedlam.core.theme

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.retryWhen
import me.tatarka.inject.annotations.Inject
import ru.shapovalov.bedlam.core.datastore.PreferencesCorruption
import ru.shapovalov.bedlam.di.AppScope
import java.io.IOException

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
    val roseButton: Boolean = true,
    val seasonalDetails: Boolean = true,
)

@AppScope
class AppearancePreferences internal constructor(
    private val dataStore: DataStore<Preferences>,
) {
    @Inject
    constructor(context: Context) : this(context.applicationContext.appearanceDataStore)

    // Unknown until the first read. An empty store and a saved winter opt-out have different first frames.
    @Volatile
    var current: AppearanceSettings? = null
        private set

    val settings: Flow<AppearanceSettings> = dataStore.data
        .map { it.toSettings() }
        .retryWhen { failure, attempt ->
            if (failure !is IOException) return@retryWhen false
            // Release startup even on a failed read, then resume observing saved choices after recovery.
            emit(current ?: defaults)
            delay(1_000L shl attempt.coerceAtMost(5).toInt())
            true
        }
        .onEach { current = it }

    suspend fun setThemeMode(mode: ThemeMode) = set(KEY_THEME_MODE, mode.name)

    suspend fun setDynamicColor(enabled: Boolean) = set(KEY_DYNAMIC_COLOR, enabled)

    suspend fun setRoseButton(enabled: Boolean) = set(KEY_ROSE_BUTTON, enabled)

    suspend fun setSeasonalDetails(enabled: Boolean) = set(KEY_SEASONAL_DETAILS, enabled)

    private suspend fun <T> set(key: Preferences.Key<T>, value: T) {
        current = dataStore.edit { it[key] = value }.toSettings()
    }

    private fun Preferences.toSettings(): AppearanceSettings {
        val rawMode = this[KEY_THEME_MODE]
        return AppearanceSettings(
            themeMode = ThemeMode.entries.firstOrNull { it.name == rawMode } ?: defaults.themeMode,
            dynamicColor = this[KEY_DYNAMIC_COLOR] ?: defaults.dynamicColor,
            roseButton = this[KEY_ROSE_BUTTON] ?: defaults.roseButton,
            seasonalDetails = this[KEY_SEASONAL_DETAILS] ?: defaults.seasonalDetails,
        )
    }

    private companion object {
        val defaults = AppearanceSettings()
        val KEY_THEME_MODE = stringPreferencesKey("theme_mode")
        val KEY_DYNAMIC_COLOR = booleanPreferencesKey("dynamic_color")
        val KEY_ROSE_BUTTON = booleanPreferencesKey("rose_button")
        val KEY_SEASONAL_DETAILS = booleanPreferencesKey("seasonal_details")
    }
}
