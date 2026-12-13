package com.example.data.local

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.dataStore by preferencesDataStore(name = "aurumx_settings")

data class UserSettings(
    val darkTheme: Boolean = true,
    val autoRefreshMinutes: Int = 5,
    val disabledSourceIds: Set<String> = emptySet(),
    val minImpactScore: Int = 1,
    val geminiApiKey: String = ""
)

class SettingsStore(private val context: Context) {
    private object Keys {
        val DARK_THEME = booleanPreferencesKey("dark_theme")
        val AUTO_REFRESH_MINUTES = intPreferencesKey("auto_refresh_minutes")
        val DISABLED_SOURCES = stringSetPreferencesKey("disabled_sources")
        val MIN_IMPACT = intPreferencesKey("min_impact")
        val GEMINI_API_KEY = stringPreferencesKey("gemini_api_key")
    }

    val settings: Flow<UserSettings> = context.dataStore.data.map { prefs ->
        UserSettings(
            darkTheme = prefs[Keys.DARK_THEME] ?: true,
            autoRefreshMinutes = prefs[Keys.AUTO_REFRESH_MINUTES] ?: 5,
            disabledSourceIds = prefs[Keys.DISABLED_SOURCES] ?: emptySet(),
            minImpactScore = prefs[Keys.MIN_IMPACT] ?: 1,
            geminiApiKey = prefs[Keys.GEMINI_API_KEY] ?: ""
        )
    }

    suspend fun setDarkTheme(enabled: Boolean) {
        context.dataStore.edit { it[Keys.DARK_THEME] = enabled }
    }

    suspend fun setAutoRefreshMinutes(minutes: Int) {
        context.dataStore.edit { it[Keys.AUTO_REFRESH_MINUTES] = minutes }
    }

    suspend fun toggleSourceEnabled(sourceId: String, enabled: Boolean) {
        context.dataStore.edit { prefs ->
            val current = prefs[Keys.DISABLED_SOURCES]?.toMutableSet() ?: mutableSetOf()
            if (enabled) current.remove(sourceId) else current.add(sourceId)
            prefs[Keys.DISABLED_SOURCES] = current
        }
    }

    suspend fun setMinImpactScore(score: Int) {
        context.dataStore.edit { it[Keys.MIN_IMPACT] = score.coerceIn(1, 10) }
    }

    suspend fun setGeminiApiKey(apiKey: String) {
        context.dataStore.edit { it[Keys.GEMINI_API_KEY] = apiKey.trim() }
    }
}
