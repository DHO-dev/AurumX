package com.example.data.local

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.doublePreferencesKey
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
    val geminiApiKey: String = "",
    val spotPollingSeconds: Int = 20,
    val macroAlertsEnabled: Boolean = false,
    val highImpactNewsAlertsEnabled: Boolean = false,
    val sessionBriefingAlertsEnabled: Boolean = false,
    val levelBreakAlertsEnabled: Boolean = false,
    val customAlertPrice: Double? = null,
    val customAlertAbove: Boolean = true,
    val keepScreenOn: Boolean = false,
    val notificationSoundUri: String = "",
    val notificationSoundName: String = "Son par défaut",
    val notificationChannelVersion: Int = 1,
    val notificationVolumePercent: Int = 100,
    val widgetAutoRefreshEnabled: Boolean = true,
    val spikeAlertsEnabled: Boolean = false,
    val spikeAlertThresholdUsd: Double = 5.0,
    val ecoMobileDataEnabled: Boolean = true,
    val spreadAlertsEnabled: Boolean = false,
    val spreadAlertThresholdUsd: Double = 0.80,
    val reopenAlertsEnabled: Boolean = true
)

class SettingsStore(private val context: Context) {
    private object Keys {
        val DARK_THEME = booleanPreferencesKey("dark_theme")
        val AUTO_REFRESH_MINUTES = intPreferencesKey("auto_refresh_minutes")
        val DISABLED_SOURCES = stringSetPreferencesKey("disabled_sources")
        val MIN_IMPACT = intPreferencesKey("min_impact")
        val GEMINI_API_KEY = stringPreferencesKey("gemini_api_key")
        val SPOT_POLLING_SECONDS = intPreferencesKey("spot_polling_seconds")
        val MACRO_ALERTS_ENABLED = booleanPreferencesKey("macro_alerts_enabled")
        val HIGH_IMPACT_NEWS_ALERTS = booleanPreferencesKey("high_impact_news_alerts")
        val SESSION_BRIEFING_ALERTS = booleanPreferencesKey("session_briefing_alerts")
        val LEVEL_BREAK_ALERTS = booleanPreferencesKey("level_break_alerts")
        val CUSTOM_ALERT_PRICE = doublePreferencesKey("custom_alert_price")
        val CUSTOM_ALERT_ABOVE = booleanPreferencesKey("custom_alert_above")
        val KEEP_SCREEN_ON = booleanPreferencesKey("keep_screen_on")
        val NOTIFICATION_SOUND_URI = stringPreferencesKey("notification_sound_uri")
        val NOTIFICATION_SOUND_NAME = stringPreferencesKey("notification_sound_name")
        val NOTIFICATION_CHANNEL_VERSION = intPreferencesKey("notification_channel_version")
        val NOTIFICATION_VOLUME_PERCENT = intPreferencesKey("notification_volume_percent")
        val WIDGET_AUTO_REFRESH_ENABLED = booleanPreferencesKey("widget_auto_refresh_enabled")
        val SPIKE_ALERTS_ENABLED = booleanPreferencesKey("spike_alerts_enabled")
        val SPIKE_ALERT_THRESHOLD_USD = doublePreferencesKey("spike_alert_threshold_usd")
        val ECO_MOBILE_DATA_ENABLED = booleanPreferencesKey("eco_mobile_data_enabled")
        val SPREAD_ALERTS_ENABLED = booleanPreferencesKey("spread_alerts_enabled")
        val SPREAD_ALERT_THRESHOLD_USD = doublePreferencesKey("spread_alert_threshold_usd")
        val REOPEN_ALERTS_ENABLED = booleanPreferencesKey("reopen_alerts_enabled")
    }

    val settings: Flow<UserSettings> = context.dataStore.data.map { prefs ->
        UserSettings(
            darkTheme = prefs[Keys.DARK_THEME] ?: true,
            autoRefreshMinutes = prefs[Keys.AUTO_REFRESH_MINUTES] ?: 5,
            disabledSourceIds = prefs[Keys.DISABLED_SOURCES] ?: emptySet(),
            minImpactScore = prefs[Keys.MIN_IMPACT] ?: 1,
            geminiApiKey = prefs[Keys.GEMINI_API_KEY] ?: "",
            spotPollingSeconds = prefs[Keys.SPOT_POLLING_SECONDS] ?: 20,
            macroAlertsEnabled = prefs[Keys.MACRO_ALERTS_ENABLED] ?: false,
            highImpactNewsAlertsEnabled = prefs[Keys.HIGH_IMPACT_NEWS_ALERTS] ?: false,
            sessionBriefingAlertsEnabled = prefs[Keys.SESSION_BRIEFING_ALERTS] ?: false,
            levelBreakAlertsEnabled = prefs[Keys.LEVEL_BREAK_ALERTS] ?: false,
            customAlertPrice = prefs[Keys.CUSTOM_ALERT_PRICE]?.takeIf { it > 0.0 },
            customAlertAbove = prefs[Keys.CUSTOM_ALERT_ABOVE] ?: true,
            keepScreenOn = prefs[Keys.KEEP_SCREEN_ON] ?: false,
            notificationSoundUri = prefs[Keys.NOTIFICATION_SOUND_URI] ?: "",
            notificationSoundName = prefs[Keys.NOTIFICATION_SOUND_NAME] ?: "Son par défaut",
            notificationChannelVersion = prefs[Keys.NOTIFICATION_CHANNEL_VERSION] ?: 1,
            notificationVolumePercent = (prefs[Keys.NOTIFICATION_VOLUME_PERCENT] ?: 100).coerceIn(0, 100),
            widgetAutoRefreshEnabled = prefs[Keys.WIDGET_AUTO_REFRESH_ENABLED] ?: true,
            spikeAlertsEnabled = prefs[Keys.SPIKE_ALERTS_ENABLED] ?: false,
            spikeAlertThresholdUsd = (prefs[Keys.SPIKE_ALERT_THRESHOLD_USD] ?: 5.0).coerceIn(2.0, 50.0),
            ecoMobileDataEnabled = prefs[Keys.ECO_MOBILE_DATA_ENABLED] ?: true,
            spreadAlertsEnabled = prefs[Keys.SPREAD_ALERTS_ENABLED] ?: false,
            spreadAlertThresholdUsd = (prefs[Keys.SPREAD_ALERT_THRESHOLD_USD] ?: 0.80).coerceIn(0.30, 5.0),
            reopenAlertsEnabled = prefs[Keys.REOPEN_ALERTS_ENABLED] ?: true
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

    suspend fun setSpotPollingSeconds(seconds: Int) {
        context.dataStore.edit { it[Keys.SPOT_POLLING_SECONDS] = seconds.coerceAtLeast(0) }
    }

    suspend fun setMacroAlertsEnabled(enabled: Boolean) {
        context.dataStore.edit { it[Keys.MACRO_ALERTS_ENABLED] = enabled }
    }

    suspend fun setHighImpactNewsAlertsEnabled(enabled: Boolean) {
        context.dataStore.edit { it[Keys.HIGH_IMPACT_NEWS_ALERTS] = enabled }
    }

    suspend fun setSessionBriefingAlertsEnabled(enabled: Boolean) {
        context.dataStore.edit { it[Keys.SESSION_BRIEFING_ALERTS] = enabled }
    }

    suspend fun setLevelBreakAlertsEnabled(enabled: Boolean) {
        context.dataStore.edit { it[Keys.LEVEL_BREAK_ALERTS] = enabled }
    }

    suspend fun setCustomPriceAlert(price: Double?, above: Boolean) {
        context.dataStore.edit { prefs ->
            if (price == null || price <= 0.0) {
                prefs.remove(Keys.CUSTOM_ALERT_PRICE)
            } else {
                prefs[Keys.CUSTOM_ALERT_PRICE] = price
                prefs[Keys.CUSTOM_ALERT_ABOVE] = above
            }
        }
    }

    suspend fun setKeepScreenOn(enabled: Boolean) {
        context.dataStore.edit { it[Keys.KEEP_SCREEN_ON] = enabled }
    }

    suspend fun setNotificationSound(uri: String, name: String): Int {
        var nextVersion = 2
        context.dataStore.edit { prefs ->
            val current = prefs[Keys.NOTIFICATION_CHANNEL_VERSION] ?: 1
            nextVersion = current + 1
            prefs[Keys.NOTIFICATION_SOUND_URI] = uri
            prefs[Keys.NOTIFICATION_SOUND_NAME] = name.ifBlank { "Son par défaut" }
            prefs[Keys.NOTIFICATION_CHANNEL_VERSION] = nextVersion
        }
        return nextVersion
    }

    suspend fun setNotificationVolumePercent(percent: Int) {
        context.dataStore.edit { it[Keys.NOTIFICATION_VOLUME_PERCENT] = percent.coerceIn(0, 100) }
    }

    suspend fun setWidgetAutoRefreshEnabled(enabled: Boolean) {
        context.dataStore.edit { it[Keys.WIDGET_AUTO_REFRESH_ENABLED] = enabled }
    }

    suspend fun setSpikeAlertsEnabled(enabled: Boolean) {
        context.dataStore.edit { it[Keys.SPIKE_ALERTS_ENABLED] = enabled }
    }

    suspend fun setSpikeAlertThresholdUsd(thresholdUsd: Double) {
        context.dataStore.edit { it[Keys.SPIKE_ALERT_THRESHOLD_USD] = thresholdUsd.coerceIn(2.0, 50.0) }
    }

    suspend fun setEcoMobileDataEnabled(enabled: Boolean) {
        context.dataStore.edit { it[Keys.ECO_MOBILE_DATA_ENABLED] = enabled }
    }

    suspend fun setSpreadAlertsEnabled(enabled: Boolean) {
        context.dataStore.edit { it[Keys.SPREAD_ALERTS_ENABLED] = enabled }
    }

    suspend fun setSpreadAlertThresholdUsd(thresholdUsd: Double) {
        context.dataStore.edit { it[Keys.SPREAD_ALERT_THRESHOLD_USD] = thresholdUsd.coerceIn(0.30, 5.0) }
    }

    suspend fun setReopenAlertsEnabled(enabled: Boolean) {
        context.dataStore.edit { it[Keys.REOPEN_ALERTS_ENABLED] = enabled }
    }
}
