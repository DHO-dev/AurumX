package com.example.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.BuildConfig
import com.example.ai.XauFundamentalAnalyzer
import com.example.data.local.AurumDatabase
import com.example.data.local.LocalSnapshotCache
import com.example.data.local.SettingsStore
import com.example.data.local.UserSettings
import com.example.data.remote.MarketFeedClient
import com.example.data.repository.SyncProgress
import com.example.data.repository.XauRepository
import com.example.model.DirectionalBias
import com.example.model.EconomicEvent
import com.example.model.EventImpact
import com.example.model.ForexSessionType
import com.example.model.GoldMarketHours
import com.example.model.GoldMarketStatus
import com.example.model.GoldSpotQuote
import com.example.model.MacroConfluenceSnapshot
import com.example.model.MacroFactor
import com.example.model.NewsArticle
import com.example.model.SessionSynthesis
import com.example.model.SourceHealth
import com.example.model.TradingSessionHelper
import com.example.notifications.XauNotificationHelper
import com.example.widget.XauCoreWidgetProvider
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

data class NewsFilterState(
    val selectedBias: DirectionalBias? = null,
    val selectedFactor: MacroFactor? = null,
    val searchQuery: String = "",
    val onlyHighImpact: Boolean = false
)

data class AurumUiState(
    val synthesis: SessionSynthesis? = null,
    val articles: List<NewsArticle> = emptyList(),
    val filteredArticles: List<NewsArticle> = emptyList(),
    val calendarEvents: List<EconomicEvent> = emptyList(),
    val sourceHealth: List<SourceHealth> = emptyList(),
    val goldQuote: GoldSpotQuote? = null,
    val macroConfluence: MacroConfluenceSnapshot? = null,
    val macroBundle: com.example.model.MacroTerminalBundle = com.example.model.MacroTerminalBundle(),
    val isMacroRefreshing: Boolean = false,
    val syncProgress: SyncProgress = SyncProgress.Idle,
    val isSpotPollingActive: Boolean = false,
    val isEcoWeekendPaused: Boolean = false,
    val marketStatus: GoldMarketStatus = GoldMarketHours.status(),
    val isEcoMobileActive: Boolean = false,
    val isSniperActive: Boolean = false,
    val isCalendarRefreshing: Boolean = false,
    val todayDataBytes: Long = 0L,
    val settings: UserSettings = UserSettings(),
    val filter: NewsFilterState = NewsFilterState(),
    val lastErrorMessage: String? = null,
    val lastRefreshEpochMs: Long? = null,
    val isGeminiKeyConfigured: Boolean = hasConfiguredBuildKey(),
    val isUsingBuildConfigKey: Boolean = hasConfiguredBuildKey()
)

private fun hasConfiguredBuildKey(): Boolean {
    val raw = BuildConfig.GEMINI_API_KEY.trim()
    return raw.isNotEmpty() && !raw.equals("UNCONFIGURED", ignoreCase = true) && raw != "\"\""
}

class XauViewModel(application: Application) : AndroidViewModel(application) {

    private val snapshotCache = LocalSnapshotCache(application.applicationContext)

    private val repository: XauRepository = XauRepository(
        context = application.applicationContext,
        database = AurumDatabase.getInstance(application.applicationContext),
        feedClient = MarketFeedClient(snapshotCache),
        analyzer = XauFundamentalAnalyzer(),
        settingsStore = SettingsStore(application.applicationContext),
        snapshotCache = snapshotCache
    )

    private val _filter = MutableStateFlow(NewsFilterState())
    private val _lastError = MutableStateFlow<String?>(null)
    private val _lastRefreshEpochMs = MutableStateFlow<Long?>(null)
    private val _isForeground = MutableStateFlow(true)
    private val _isSpotPollingActive = MutableStateFlow(false)
    private val _isSniperActive = MutableStateFlow(false)
    private val _isCalendarRefreshing = MutableStateFlow(false)
    private val _isMacroRefreshing = MutableStateFlow(false)

    private var refreshJob: Job? = null
    private var autoRefreshLoopJob: Job? = null
    private var spotPollingLoopJob: Job? = null
    private var sniperLoopJob: Job? = null

    private val baseDataFlow = combine(
        repository.sessionSynthesis,
        repository.articles,
        repository.calendarEvents,
        repository.sourceHealth,
        combine(
            repository.goldQuote,
            repository.macroConfluence,
            repository.macroBundle
        ) { q, c, b -> Triple(q, c, b) }
    ) { synthesis, articles, events, health, (quote, confluence, bundle) ->
        BaseMarketSnapshot(synthesis, articles, events, health, quote, confluence, bundle)
    }

    val uiState: StateFlow<AurumUiState> = combine(
        baseDataFlow,
        repository.syncProgress,
        combine(repository.settings, repository.todayDataBytes) { s, bytes -> s to bytes },
        _filter,
        combine(
            _lastError,
            _lastRefreshEpochMs,
            _isSpotPollingActive,
            combine(_isSniperActive, _isCalendarRefreshing, _isMacroRefreshing) { s, c, m -> Triple(s, c, m) }
        ) { err, ts, polling, (sniper, calRefreshing, macroRefreshing) ->
            StatusFlags(err, ts, polling, sniper, calRefreshing, macroRefreshing)
        }
    ) { base, progress, (settings, dataBytes), filter, flags ->
        val filtered = base.articles.filter { article ->
            val matchesBias = filter.selectedBias == null || article.bias == filter.selectedBias
            val matchesFactor = filter.selectedFactor == null || filter.selectedFactor in article.macroFactors
            val matchesImpact = !filter.onlyHighImpact || article.impactScore >= 7
            val q = filter.searchQuery.trim()
            val matchesQuery = q.isEmpty() ||
                article.title.contains(q, ignoreCase = true) ||
                article.summaryFr.contains(q, ignoreCase = true) ||
                article.sourceName.contains(q, ignoreCase = true)
            matchesBias && matchesFactor && matchesImpact && matchesQuery
        }

        val hasAppKey = settings.geminiApiKey.trim().isNotEmpty()
        val hasBuildKey = hasConfiguredBuildKey()
        val marketStatus = GoldMarketHours.status(calendarEvents = base.events)
        val marketClosed = marketStatus.isClosed
        val ecoMobileActive = settings.ecoMobileDataEnabled && repository.isMeteredMobileData()

        AurumUiState(
            synthesis = base.synthesis,
            articles = base.articles,
            filteredArticles = filtered,
            calendarEvents = base.events,
            sourceHealth = base.health,
            goldQuote = base.quote,
            macroConfluence = base.confluence,
            macroBundle = base.macroBundle,
            isMacroRefreshing = flags.macroRefreshing,
            syncProgress = progress,
            isSpotPollingActive = flags.polling && !marketClosed,
            isEcoWeekendPaused = marketClosed,
            marketStatus = marketStatus,
            isEcoMobileActive = ecoMobileActive,
            isSniperActive = flags.sniper,
            isCalendarRefreshing = flags.calendarRefreshing,
            todayDataBytes = dataBytes,
            settings = settings,
            filter = filter,
            lastErrorMessage = flags.error,
            lastRefreshEpochMs = flags.refreshTs,
            isGeminiKeyConfigured = hasAppKey || hasBuildKey,
            isUsingBuildConfigKey = !hasAppKey && hasBuildKey
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = AurumUiState()
    )

    init {
        viewModelScope.launch {
            val saved = repository.settings.first()
            XauNotificationHelper.applySoundConfig(
                context = getApplication(),
                soundUri = saved.notificationSoundUri,
                channelVersion = saved.notificationChannelVersion
            )
            XauNotificationHelper.applyVolumeConfig(
                context = getApplication(),
                volumePercent = saved.notificationVolumePercent,
                syncSystemStream = false
            )
            XauCoreWidgetProvider.setEcoMobileDataEnabled(
                context = getApplication(),
                enabled = saved.ecoMobileDataEnabled
            )
            XauCoreWidgetProvider.setAutoRefreshEnabled(
                context = getApplication(),
                enabled = saved.widgetAutoRefreshEnabled
            )
            XauNotificationHelper.syncReopenAlarm(
                context = getApplication(),
                enabled = saved.reopenAlertsEnabled
            )
        }
        refresh(forceSynthesis = false)
        observeAutoRefreshSettings()
        observeSpotPollingSettings()
        observeNewsSniperMode()
    }

    fun setAppForeground(inForeground: Boolean) {
        _isForeground.value = inForeground
    }

    private fun observeAutoRefreshSettings() {
        viewModelScope.launch {
            repository.settings
                .map { it.autoRefreshMinutes to it.ecoMobileDataEnabled }
                .distinctUntilChanged()
                .collect { (minutes, ecoEnabled) ->
                    autoRefreshLoopJob?.cancel()
                    if (minutes > 0) {
                        autoRefreshLoopJob = viewModelScope.launch {
                            while (isActive) {
                                val effectiveMinutes = if (ecoEnabled && repository.isMeteredMobileData()) {
                                    maxOf(minutes, 30)
                                } else {
                                    minutes
                                }
                                delay(effectiveMinutes * 60_000L)
                                if (_isForeground.value &&
                                    !GoldMarketHours.isMarketClosed(calendarEvents = uiState.value.calendarEvents) &&
                                    repository.syncProgress.value == SyncProgress.Idle
                                ) {
                                    performRefresh(forceSynthesis = false)
                                }
                            }
                        }
                    }
                }
        }
    }

    private fun observeSpotPollingSettings() {
        viewModelScope.launch {
            combine(
                repository.settings
                    .map { it.spotPollingSeconds to it.ecoMobileDataEnabled }
                    .distinctUntilChanged(),
                _isForeground
            ) { (seconds, ecoEnabled), foreground -> Triple(seconds, ecoEnabled, foreground) }
                .collect { (seconds, ecoEnabled, foreground) ->
                    spotPollingLoopJob?.cancel()
                    _isSpotPollingActive.value = seconds > 0 && foreground
                    if (seconds > 0 && foreground) {
                        spotPollingLoopJob = viewModelScope.launch {
                            var tick = 0
                            while (isActive) {
                                val effectiveSeconds = if (ecoEnabled && repository.isMeteredMobileData()) {
                                    maxOf(seconds, 60)
                                } else {
                                    seconds
                                }
                                delay(effectiveSeconds * 1_000L)
                                val isClosed = GoldMarketHours.isMarketClosed(calendarEvents = uiState.value.calendarEvents)
                                if (!isClosed && repository.syncProgress.value == SyncProgress.Idle) {
                                    // Refresh DXY/US10Y/XAG/VIX every 3rd tick (~45-180s); key levels cached 10 min
                                    val includeConfluence = (tick % 3 == 0)
                                    repository.refreshSpotAndConfluenceOnly(includeConfluence)
                                    tick++
                                }
                            }
                        }
                    }
                }
        }
    }

    /**
     * Adaptive Sniper Post-News Mode:
     * - [T-30s .. T+4m]: polls compact 12h calendar JSON every 10s (HOT sniper)
     * - [T+4m .. T+20m]: polls every 20s until Actual prints
     * - [T+20m .. T+2h]: polls every 60s for late revisions/releases
     * Stops immediately once Actual is populated (0 bytes consumed the rest of the day).
     */
    private fun observeNewsSniperMode() {
        sniperLoopJob?.cancel()
        sniperLoopJob = viewModelScope.launch {
            while (isActive) {
                val isClosed = GoldMarketHours.isMarketClosed(calendarEvents = uiState.value.calendarEvents)
                if (_isForeground.value && !isClosed && repository.syncProgress.value == SyncProgress.Idle) {
                    val now = System.currentTimeMillis()
                    val pendingEvents = uiState.value.calendarEvents.filter { ev ->
                        ev.actual.isBlank() &&
                            (ev.impact == EventImpact.HIGH || (ev.country == "USD" && ev.impact == EventImpact.MEDIUM)) &&
                            now >= (ev.scheduledAtEpochMs - 30_000L) &&
                            now <= (ev.scheduledAtEpochMs + 2 * 3_600_000L)
                    }

                    val inHotWindow = pendingEvents.any {
                        now <= it.scheduledAtEpochMs + 4 * 60_000L
                    }
                    val inExtendedWindow = pendingEvents.any {
                        now <= it.scheduledAtEpochMs + 20 * 60_000L
                    }

                    _isSniperActive.value = inHotWindow || inExtendedWindow

                    if (pendingEvents.isNotEmpty()) {
                        repository.refreshCalendarSniperOnly()
                        val waitMs = when {
                            inHotWindow -> 10_000L
                            inExtendedWindow -> 20_000L
                            else -> 60_000L
                        }
                        delay(waitMs)
                        continue
                    }
                } else {
                    _isSniperActive.value = false
                }
                delay(15_000L)
            }
        }
    }

    fun refreshCalendarOnly() {
        if (_isCalendarRefreshing.value) return
        viewModelScope.launch {
            _isCalendarRefreshing.value = true
            try {
                val err = repository.refreshCalendarOnly()
                if (err != null) {
                    _lastError.value = err
                }
            } finally {
                _isCalendarRefreshing.value = false
            }
        }
    }

    fun refresh(forceSynthesis: Boolean = false) {
        if (refreshJob?.isActive == true) return
        refreshJob = viewModelScope.launch {
            performRefresh(forceSynthesis)
        }
    }

    private suspend fun performRefresh(forceSynthesis: Boolean) {
        _lastError.value = null
        val outcome = repository.refreshAll(forceReanalyzeSynthesis = forceSynthesis)
        _lastRefreshEpochMs.value = System.currentTimeMillis()
        _lastError.value = outcome.networkWarning ?: outcome.aiErrorMessage
    }

    fun observeArticle(id: String): Flow<NewsArticle?> = repository.observeArticle(id)

    fun retryArticleAnalysis(article: NewsArticle) {
        viewModelScope.launch {
            _lastError.value = null
            val err = repository.analyzeSingleArticle(article)
            if (err != null) {
                _lastError.value = err
            }
        }
    }

    fun updateBiasFilter(bias: DirectionalBias?) {
        _filter.value = _filter.value.copy(selectedBias = bias)
    }

    fun updateFactorFilter(factor: MacroFactor?) {
        _filter.value = _filter.value.copy(selectedFactor = factor)
    }

    fun updateSearchQuery(query: String) {
        _filter.value = _filter.value.copy(searchQuery = query)
    }

    fun toggleHighImpactOnly() {
        _filter.value = _filter.value.copy(onlyHighImpact = !_filter.value.onlyHighImpact)
    }

    fun dismissError() {
        _lastError.value = null
    }

    fun setDarkTheme(enabled: Boolean) {
        viewModelScope.launch { repository.settingsStore.setDarkTheme(enabled) }
    }

    fun setAutoRefreshMinutes(minutes: Int) {
        viewModelScope.launch { repository.settingsStore.setAutoRefreshMinutes(minutes) }
    }

    fun setSpotPollingSeconds(seconds: Int) {
        viewModelScope.launch { repository.settingsStore.setSpotPollingSeconds(seconds) }
    }

    fun setMacroAlertsEnabled(enabled: Boolean) {
        viewModelScope.launch {
            repository.settingsStore.setMacroAlertsEnabled(enabled)
            repository.syncAllAlarms(
                macroEnabled = enabled,
                briefingEnabled = uiState.value.settings.sessionBriefingAlertsEnabled,
                reopenEnabled = uiState.value.settings.reopenAlertsEnabled
            )
        }
    }

    fun setHighImpactNewsAlertsEnabled(enabled: Boolean) {
        viewModelScope.launch { repository.settingsStore.setHighImpactNewsAlertsEnabled(enabled) }
    }

    fun setSessionBriefingAlertsEnabled(enabled: Boolean) {
        viewModelScope.launch {
            repository.settingsStore.setSessionBriefingAlertsEnabled(enabled)
            repository.syncAllAlarms(
                macroEnabled = uiState.value.settings.macroAlertsEnabled,
                briefingEnabled = enabled,
                reopenEnabled = uiState.value.settings.reopenAlertsEnabled
            )
        }
    }

    fun setLevelBreakAlertsEnabled(enabled: Boolean) {
        viewModelScope.launch { repository.settingsStore.setLevelBreakAlertsEnabled(enabled) }
    }

    fun setSpikeAlertsEnabled(enabled: Boolean) {
        viewModelScope.launch { repository.settingsStore.setSpikeAlertsEnabled(enabled) }
    }

    fun setSpikeAlertThresholdUsd(thresholdUsd: Double) {
        viewModelScope.launch { repository.settingsStore.setSpikeAlertThresholdUsd(thresholdUsd) }
    }

    fun setEcoMobileDataEnabled(enabled: Boolean) {
        viewModelScope.launch {
            repository.settingsStore.setEcoMobileDataEnabled(enabled)
            XauCoreWidgetProvider.setEcoMobileDataEnabled(
                context = getApplication(),
                enabled = enabled
            )
        }
    }

    fun setSpreadAlertsEnabled(enabled: Boolean) {
        viewModelScope.launch { repository.settingsStore.setSpreadAlertsEnabled(enabled) }
    }

    fun setSpreadAlertThresholdUsd(thresholdUsd: Double) {
        viewModelScope.launch { repository.settingsStore.setSpreadAlertThresholdUsd(thresholdUsd) }
    }

    fun setReopenAlertsEnabled(enabled: Boolean) {
        viewModelScope.launch {
            repository.settingsStore.setReopenAlertsEnabled(enabled)
            XauNotificationHelper.syncReopenAlarm(getApplication(), enabled)
        }
    }

    fun setCustomPriceAlert(price: Double?, above: Boolean) {
        viewModelScope.launch { repository.settingsStore.setCustomPriceAlert(price, above) }
    }

    fun setKeepScreenOn(enabled: Boolean) {
        viewModelScope.launch { repository.settingsStore.setKeepScreenOn(enabled) }
    }

    fun setNotificationSound(uri: String, name: String) {
        viewModelScope.launch {
            val newVersion = repository.settingsStore.setNotificationSound(uri, name)
            XauNotificationHelper.applySoundConfig(
                context = getApplication(),
                soundUri = uri,
                channelVersion = newVersion
            )
            repository.syncAllAlarms(
                macroEnabled = uiState.value.settings.macroAlertsEnabled,
                briefingEnabled = uiState.value.settings.sessionBriefingAlertsEnabled,
                reopenEnabled = uiState.value.settings.reopenAlertsEnabled
            )
        }
    }

    fun setNotificationVolumePercent(percent: Int) {
        viewModelScope.launch {
            val clamped = percent.coerceIn(0, 100)
            repository.settingsStore.setNotificationVolumePercent(clamped)
            XauNotificationHelper.applyVolumeConfig(
                context = getApplication(),
                volumePercent = clamped,
                syncSystemStream = true
            )
        }
    }

    fun setWidgetAutoRefreshEnabled(enabled: Boolean) {
        viewModelScope.launch {
            repository.settingsStore.setWidgetAutoRefreshEnabled(enabled)
            XauCoreWidgetProvider.setAutoRefreshEnabled(
                context = getApplication(),
                enabled = enabled
            )
        }
    }

    fun resetDataUsage() {
        repository.resetDataUsage()
    }

    fun toggleSourceEnabled(sourceId: String, enabled: Boolean) {
        viewModelScope.launch { repository.settingsStore.toggleSourceEnabled(sourceId, enabled) }
    }

    fun saveGeminiApiKey(apiKey: String) {
        viewModelScope.launch {
            val cleaned = apiKey.trim()
            repository.settingsStore.setGeminiApiKey(cleaned)
            _lastError.value = null
            if (cleaned.isNotEmpty() || hasConfiguredBuildKey()) {
                refreshJob?.cancel()
                refreshJob = viewModelScope.launch {
                    performRefresh(forceSynthesis = true)
                }
            }
        }
    }

    fun clearCache() {
        viewModelScope.launch {
            repository.clearLocalCache()
            refresh(forceSynthesis = true)
        }
    }

    fun refreshMacroBundle(forceRefresh: Boolean = true) {
        if (_isMacroRefreshing.value) return
        viewModelScope.launch {
            _isMacroRefreshing.value = true
            try {
                repository.refreshMacroBundle(forceRefresh = forceRefresh)
            } finally {
                _isMacroRefreshing.value = false
            }
        }
    }

    private data class BaseMarketSnapshot(
        val synthesis: SessionSynthesis?,
        val articles: List<NewsArticle>,
        val events: List<EconomicEvent>,
        val health: List<SourceHealth>,
        val quote: GoldSpotQuote?,
        val confluence: MacroConfluenceSnapshot?,
        val macroBundle: com.example.model.MacroTerminalBundle
    )

    private data class StatusFlags(
        val error: String?,
        val refreshTs: Long?,
        val polling: Boolean,
        val sniper: Boolean,
        val calendarRefreshing: Boolean,
        val macroRefreshing: Boolean
    )
}
