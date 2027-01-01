package io.github.kusl.freetv.data

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

enum class ThemeMode { System, Light, Dark }

data class Settings(
    val theme: ThemeMode = ThemeMode.System,
    val alwaysRelay: Boolean = false,
    val backgroundPlayback: Boolean = false,
)

class SettingsRepository(private val store: DataStore<Preferences>) {
    val settings: Flow<Settings> = store.data.map { values ->
        Settings(
            theme = ThemeMode.entries.firstOrNull { it.name == values[THEME] } ?: ThemeMode.System,
            alwaysRelay = values[ALWAYS_RELAY] ?: false,
            backgroundPlayback = values[BACKGROUND_PLAYBACK] ?: false,
        )
    }

    suspend fun update(settings: Settings) {
        store.edit { values ->
            values[THEME] = settings.theme.name
            values[ALWAYS_RELAY] = settings.alwaysRelay
            values[BACKGROUND_PLAYBACK] = settings.backgroundPlayback
        }
    }

    private companion object {
        val THEME = stringPreferencesKey("theme")
        val ALWAYS_RELAY = booleanPreferencesKey("always_relay")
        val BACKGROUND_PLAYBACK = booleanPreferencesKey("background_playback")
    }
}
