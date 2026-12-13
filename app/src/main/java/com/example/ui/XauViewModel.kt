package com.example.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.BuildConfig
import com.example.ai.XauFundamentalAnalyzer
import com.example.data.local.AurumDatabase
import com.example.data.local.SettingsStore
import com.example.data.local.UserSettings
import com.example.data.remote.MarketFeedClient
import com.example.data.repository.SyncProgress
import com.example.data.repository.XauRepository
import com.example.model.DirectionalBias
import com.example.model.EconomicEvent
import com.example.model.GoldSpotQuote
import com.example.model.MacroFactor
import com.example.model.NewsArticle
import com.example.model.SessionSynthesis
import com.example.model.SourceHealth
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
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
    val syncProgress: SyncProgress = SyncProgress.Idle,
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

    private val repository: XauRepository = XauRepository(
        context = application.applicationContext,
        database = AurumDatabase.getInstance(application.applicationContext),
        feedClient = MarketFeedClient(),
        analyzer = XauFundamentalAnalyzer(),
        settingsStore = SettingsStore(application.applicationContext)
    )

    private val _filter = MutableStateFlow(NewsFilterState())
    private val _lastError = MutableStateFlow<String?>(null)
    private val _lastRefreshEpochMs = MutableStateFlow<Long?>(null)

    private var refreshJob: Job? = null
    private var autoRefreshLoopJob: Job? = null

    private val baseDataFlow = combine(
        repository.sessionSynthesis,
        repository.articles,
        repository.calendarEvents,
        repository.sourceHealth,
        repository.goldQuote
    ) { synthesis, articles, events, health, quote ->
        BaseMarketSnapshot(synthesis, articles, events, health, quote)
    }

    val uiState: StateFlow<AurumUiState> = combine(
        baseDataFlow,
        repository.syncProgress,
        repository.settings,
        _filter,
        combine(_lastError, _lastRefreshEpochMs) { err, ts -> err to ts }
    ) { base, progress, settings, filter, (error, refreshTs) ->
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

        AurumUiState(
            synthesis = base.synthesis,
            articles = base.articles,
            filteredArticles = filtered,
            calendarEvents = base.events,
            sourceHealth = base.health,
            goldQuote = base.quote,
            syncProgress = progress,
            settings = settings,
            filter = filter,
            lastErrorMessage = error,
            lastRefreshEpochMs = refreshTs,
            isGeminiKeyConfigured = hasAppKey || hasBuildKey,
            isUsingBuildConfigKey = !hasAppKey && hasBuildKey
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = AurumUiState()
    )

    init {
        refresh(forceSynthesis = false)
        observeAutoRefreshSettings()
    }

    private fun observeAutoRefreshSettings() {
        viewModelScope.launch {
            repository.settings
                .map { it.autoRefreshMinutes }
                .distinctUntilChanged()
                .collect { minutes ->
                    autoRefreshLoopJob?.cancel()
                    if (minutes > 0) {
                        autoRefreshLoopJob = viewModelScope.launch {
                            while (isActive) {
                                delay(minutes * 60_000L)
                                if (repository.syncProgress.value == SyncProgress.Idle) {
                                    performRefresh(forceSynthesis = false)
                                }
                            }
                        }
                    }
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

    private data class BaseMarketSnapshot(
        val synthesis: SessionSynthesis?,
        val articles: List<NewsArticle>,
        val events: List<EconomicEvent>,
        val health: List<SourceHealth>,
        val quote: GoldSpotQuote?
    )
}
