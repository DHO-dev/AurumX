package com.example.data.repository

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.util.Log
import com.example.BuildConfig
import com.example.ai.AnalyzedArticleOutput
import com.example.ai.GeminiMissingKeyException
import com.example.ai.XauFundamentalAnalyzer
import com.example.data.local.ArticleEntity
import com.example.data.local.AurumDatabase
import com.example.data.local.CalendarEventEntity
import com.example.data.local.DataUsageTracker
import com.example.data.local.LocalSnapshotCache
import com.example.data.local.SessionSynthesisEntity
import com.example.data.local.SettingsStore
import com.example.data.local.SourceHealthEntity
import com.example.data.local.UserSettings
import com.example.data.local.WidgetSnapshot
import com.example.data.remote.MacroConfluenceClient
import com.example.data.remote.MacroIntelligenceClient
import com.example.data.remote.MarketFeedClient
import com.example.data.remote.RssFeedParser
import com.example.data.remote.XauCalendarFilter
import com.example.model.DirectionalBias
import com.example.model.EconomicEvent
import com.example.model.EventImpact
import com.example.model.GoldMarketHours
import com.example.model.GoldSpotQuote
import com.example.model.KeyMarketLevels
import com.example.model.MacroConfluenceSnapshot
import com.example.model.MacroSurpriseEvaluator
import com.example.model.MacroTerminalBundle
import com.example.model.NewsArticle
import com.example.model.NewsSourceCatalog
import com.example.model.RawNewsItem
import com.example.model.ScalpingHorizon
import com.example.model.SessionSynthesis
import com.example.model.SourceAvailability
import com.example.model.SourceHealth
import com.example.notifications.XauNotificationHelper
import com.example.ui.components.TimeFormatters
import com.example.widget.XauCoreWidgetProvider
import java.util.Locale
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

private const val TAG = "XauRepository"
private const val SYNTHESIS_CACHE_TTL_MS = 5 * 60 * 1000L // 5 min cache to limit AI API costs
private const val CALENDAR_CACHE_TTL_MS = 15 * 60 * 1000L // 15 min cache to prevent HTTP 429 on FairEconomy
private const val LEVELS_REFRESH_TTL_MS = 10 * 60 * 1000L // 10 min cache to save mobile data
private const val MAX_NEW_ARTICLES_PER_BATCH = 5
private const val AI_INTER_CALL_SPACING_MS = 650L
private const val ARTICLE_RETENTION_MS = 48 * 60 * 60 * 1000L

sealed interface SyncProgress {
    data object Idle : SyncProgress
    data object FetchingFeeds : SyncProgress
    data class AnalyzingAi(val count: Int) : SyncProgress
    data class AnalyzingCalendar(val count: Int) : SyncProgress
    data object SynthesizingSession : SyncProgress
}

data class RefreshOutcome(
    val newArticlesAnalyzed: Int,
    val aiErrorMessage: String? = null,
    val networkWarning: String? = null
)

private data class ParallelRefreshBundle(
    val newsResults: List<com.example.data.remote.FeedFetchResult>,
    val calendarResult: com.example.data.remote.CalendarFetchResult?,
    val quoteResult: com.example.data.remote.QuoteFetchResult?,
    val confluence: MacroConfluenceSnapshot?
)

class XauRepository(
    private val context: Context,
    private val database: AurumDatabase,
    private val feedClient: MarketFeedClient,
    private val confluenceClient: MacroConfluenceClient = MacroConfluenceClient(),
    private val analyzer: XauFundamentalAnalyzer,
    val settingsStore: SettingsStore,
    private val snapshotCache: LocalSnapshotCache = LocalSnapshotCache(context)
) {
    private val dao = database.aurumDao()

    val articles: Flow<List<NewsArticle>> = dao.observeArticles()
        .map { list -> list.map { it.toDomain() } }

    val calendarEvents: Flow<List<EconomicEvent>> = dao.observeCalendarEvents()
        .map { list ->
            list.map { it.toDomain() }
                .filter { XauCalendarFilter.isImpactfulForXau(it.country, it.title, it.impact) }
        }

    val sourceHealth: Flow<List<SourceHealth>> = dao.observeSourceHealth()
        .map { list -> list.map { it.toDomain() } }

    val sessionSynthesis: Flow<SessionSynthesis?> = dao.observeSessionSynthesis()
        .map { it?.toDomain() }

    val settings: Flow<UserSettings> = settingsStore.settings

    val todayDataBytes: StateFlow<Long> = DataUsageTracker.todayBytes

    private val macroIntelClient = MacroIntelligenceClient(context)

    private val _goldQuote = MutableStateFlow<GoldSpotQuote?>(null)
    val goldQuote: StateFlow<GoldSpotQuote?> = _goldQuote.asStateFlow()

    private val _macroConfluence = MutableStateFlow<MacroConfluenceSnapshot?>(null)
    val macroConfluence: StateFlow<MacroConfluenceSnapshot?> = _macroConfluence.asStateFlow()

    private val _macroBundle = MutableStateFlow(MacroTerminalBundle())
    val macroBundle: StateFlow<MacroTerminalBundle> = _macroBundle.asStateFlow()

    private val _syncProgress = MutableStateFlow<SyncProgress>(SyncProgress.Idle)
    val syncProgress: StateFlow<SyncProgress> = _syncProgress.asStateFlow()

    private val notifiedArticleIds = mutableSetOf<String>()
    private val notifiedActualIds = mutableSetOf<String>()
    private val triggeredLevelAlerts = mutableSetOf<String>()
    private val recentSpotTicks = ArrayDeque<Pair<Long, Double>>()
    private var lastSpikeAlertMs: Long = 0L
    private var lastSpreadAlertMs: Long = 0L
    private var previousSpotPrice: Double? = null

    init {
        DataUsageTracker.init(context)
        _goldQuote.value = snapshotCache.loadGoldQuote()
        _macroConfluence.value = snapshotCache.loadConfluence()
        _macroBundle.value = macroIntelClient.loadCached()
        previousSpotPrice = _goldQuote.value?.price
    }

    suspend fun refreshMacroBundle(forceRefresh: Boolean = false) {
        if (!isNetworkAvailable()) return
        val currentSettings = settingsStore.settings.first()
        val eco = currentSettings.ecoMobileDataEnabled && isMeteredMobileData()
        runCatching {
            macroIntelClient.fetchBundle(
                forceRefresh = forceRefresh,
                ecoMode = eco,
                includeSlowData = true
            )
        }.onSuccess { updated ->
            if (updated.hasAnyData) {
                _macroBundle.value = updated
            }
        }.onFailure {
            Log.w(TAG, "Macro bundle refresh failed", it)
        }
    }

    fun resetDataUsage() {
        DataUsageTracker.resetToday()
    }

    fun observeArticle(id: String): Flow<NewsArticle?> =
        dao.observeArticleById(id).map { it?.toDomain() }

    /**
     * Lightweight polling for Spot XAUUSD, DXY, US10Y, and daily key levels.
     * Never calls Gemini or RSS/calendar feeds so it consumes zero AI quota.
     */
    suspend fun refreshSpotAndConfluenceOnly(includeConfluence: Boolean = true) {
        if (!isNetworkAvailable()) return
        if (GoldMarketHours.isMarketClosed()) return
        val currentSettings = settingsStore.settings.first()
        val now = System.currentTimeMillis()
        val cachedLevels = _macroConfluence.value?.keyLevels
        val shouldFetchLevels = cachedLevels == null ||
            (now - cachedLevels.updatedAtEpochMs) >= LEVELS_REFRESH_TTL_MS
        coroutineScope {
            val quoteDeferred = async {
                if (NewsSourceCatalog.goldQuoteSource.id in currentSettings.disabledSourceIds) null
                else runCatching { feedClient.fetchGoldReferenceQuote(cachedKeyLevels = cachedLevels) }.getOrNull()
            }
            val confluenceDeferred = async {
                if (includeConfluence) {
                    runCatching {
                        confluenceClient.fetchSnapshot(
                            nowMs = now,
                            includeKeyLevels = shouldFetchLevels,
                            cachedKeyLevels = cachedLevels
                        )
                    }.getOrNull()
                } else {
                    null
                }
            }
            val quoteResult = quoteDeferred.await()
            val confluence = confluenceDeferred.await()
            if (confluence != null) {
                _macroConfluence.value = confluence
                snapshotCache.saveConfluence(confluence)
            }
            val activeLevels = _macroConfluence.value?.keyLevels
            if (quoteResult?.quote != null) {
                val freshQuote = reconcileQuoteWithLevels(quoteResult.quote, activeLevels)
                _goldQuote.value = freshQuote
                snapshotCache.saveGoldQuote(freshQuote)
                evaluatePriceAlerts(freshQuote, activeLevels, currentSettings)
            }
            if (quoteResult?.quote != null || confluence != null) {
                syncHomeWidget()
            }
        }
    }

    /**
     * Sniper post-news refresh: fetches only a compact 12h live window + spot BBO
     * around a release while Actual is still blank, upserting without wiping the week.
     */
    suspend fun refreshCalendarSniperOnly() {
        if (!isNetworkAvailable()) return
        if (GoldMarketHours.isMarketClosed()) return
        val currentSettings = settingsStore.settings.first()
        if (NewsSourceCatalog.calendarSource.id in currentSettings.disabledSourceIds) return
        coroutineScope {
            val quoteDeferred = async {
                if (NewsSourceCatalog.goldQuoteSource.id in currentSettings.disabledSourceIds) null
                else runCatching {
                    feedClient.fetchGoldReferenceQuote(cachedKeyLevels = _macroConfluence.value?.keyLevels)
                }.getOrNull()
            }
            val calDeferred = async {
                runCatching { feedClient.fetchEconomicCalendar(sniperMode = true) }.getOrNull()
            }
            quoteDeferred.await()?.quote?.let { rawQuote ->
                val activeLevels = _macroConfluence.value?.keyLevels
                val freshQuote = reconcileQuoteWithLevels(rawQuote, activeLevels)
                _goldQuote.value = freshQuote
                snapshotCache.saveGoldQuote(freshQuote)
                evaluatePriceAlerts(freshQuote, activeLevels, currentSettings)
            }
            val calRes = calDeferred.await()
            if (calRes != null && calRes.health.availability == SourceAvailability.ONLINE && !calRes.notModified) {
                val existingById = dao.getCalendarEventsSnapshot().associateBy { it.id }
                val merged = calRes.events.map { ev -> mergeCalendarEvent(ev, existingById[ev.id]) }
                if (merged.isNotEmpty()) {
                    dao.upsertCalendarEvents(merged.map { CalendarEventEntity.fromDomain(it) })
                    notifyNewlyPublishedActuals(existingById, merged, currentSettings)
                }
                val totalCount = dao.getCalendarEventsSnapshot().size
                dao.upsertSourceHealth(listOf(SourceHealthEntity.fromDomain(calRes.health.copy(itemCount = totalCount))))
            }
            syncHomeWidget()
        }
    }

    /**
     * Fast 1-tap full calendar refresh (no RSS or Gemini batch).
     */
    suspend fun refreshCalendarOnly(): String? {
        if (!isNetworkAvailable()) return "Aucune connexion réseau détectée."
        val currentSettings = settingsStore.settings.first()
        if (NewsSourceCatalog.calendarSource.id in currentSettings.disabledSourceIds) {
            return "Source calendrier désactivée dans l'onglet Sources."
        }
        val calRes = runCatching { feedClient.fetchEconomicCalendar(sniperMode = false) }.getOrNull()
            ?: return "Impossible de contacter le flux calendrier."
        if (calRes.health.availability == SourceAvailability.ONLINE && !calRes.notModified && calRes.events.isNotEmpty()) {
            val existingById = dao.getCalendarEventsSnapshot().associateBy { it.id }
            val merged = calRes.events.map { ev -> mergeCalendarEvent(ev, existingById[ev.id]) }
            dao.clearCalendarEvents()
            dao.upsertCalendarEvents(merged.map { CalendarEventEntity.fromDomain(it) })
            notifyNewlyPublishedActuals(existingById, merged, currentSettings)
            dao.upsertSourceHealth(listOf(SourceHealthEntity.fromDomain(calRes.health.copy(itemCount = merged.size))))
            syncHomeWidget()
            return null
        }
        dao.upsertSourceHealth(listOf(SourceHealthEntity.fromDomain(calRes.health)))
        return calRes.health.errorMessage ?: "Calendrier temporairement indisponible."
    }

    private fun reconcileQuoteWithLevels(
        quote: GoldSpotQuote,
        levels: KeyMarketLevels?
    ): GoldSpotQuote {
        if (kotlin.math.abs(quote.changePercent) > 0.001 || levels == null || quote.price <= 0.0) {
            return quote
        }
        val ref = listOfNotNull(levels.previousDayClose, levels.todayOpen)
            .firstOrNull { it.isFinite() && it > 100.0 && kotlin.math.abs(quote.price - it) > 0.01 }
            ?: return quote
        val pct = ((quote.price - ref) / ref) * 100.0
        return if (pct.isFinite() && kotlin.math.abs(pct) < 25.0) {
            quote.copy(changePercent = pct)
        } else {
            quote
        }
    }

    private fun mergeCalendarEvent(
        incoming: EconomicEvent,
        prev: CalendarEventEntity?
    ): EconomicEvent {
        val preserved = incoming.copy(
            actual = incoming.actual.ifBlank { prev?.actual.orEmpty() },
            forecast = incoming.forecast.ifBlank { prev?.forecast.orEmpty() },
            previous = incoming.previous.ifBlank { prev?.previous.orEmpty() },
            revisedPrevious = incoming.revisedPrevious.ifBlank { prev?.revisedPrevious.orEmpty() },
            period = incoming.period.ifBlank { prev?.period.orEmpty() },
            source = incoming.source.ifBlank { prev?.source.orEmpty() },
            sourceUrl = incoming.sourceUrl.ifBlank { prev?.sourceUrl.orEmpty() },
            description = incoming.description.ifBlank { prev?.description.orEmpty() },
            category = incoming.category.ifBlank { prev?.category.orEmpty() },
            feedProvider = incoming.feedProvider.ifBlank { prev?.feedProvider.orEmpty() }
        )
        val hash = calendarContextHash(preserved)
        return if (prev != null && prev.isAiAnalyzed && prev.aiContextHash == hash) {
            preserved.copy(
                aiBias = prev.aiBias?.let { DirectionalBias.fromRaw(it) },
                aiConviction = prev.aiConviction,
                aiSummaryFr = prev.aiSummaryFr,
                aiScenarioFr = prev.aiScenarioFr,
                isAiAnalyzed = true,
                aiContextHash = hash
            )
        } else {
            preserved.copy(aiContextHash = hash)
        }
    }

    private fun notifyNewlyPublishedActuals(
        existingById: Map<String, CalendarEventEntity>,
        mergedEvents: List<EconomicEvent>,
        settings: UserSettings
    ) {
        if (!settings.macroAlertsEnabled) return
        val now = System.currentTimeMillis()
        mergedEvents.forEach { ev ->
            val prev = existingById[ev.id]
            val wasMissing = prev != null && prev.actual.isBlank()
            val justPublished = wasMissing && ev.actual.isNotBlank()
            val isRecent = ev.scheduledAtEpochMs in (now - 45 * 60_000L)..(now + 5 * 60_000L)
            if (justPublished && isRecent &&
                notifiedActualIds.add(ev.id) &&
                !XauNotificationHelper.hasNotifiedSniperEvent(context, ev.id)
            ) {
                val verdict = MacroSurpriseEvaluator.assess(ev)?.verdictShortFr.orEmpty()
                XauNotificationHelper.notifyMacroReleaseActual(context, ev, verdict)
            }
        }
    }

    suspend fun syncAllAlarms(
        macroEnabled: Boolean,
        briefingEnabled: Boolean,
        reopenEnabled: Boolean = true
    ) {
        val events = dao.getCalendarEventsSnapshot().map { it.toDomain() }
            .filter { XauCalendarFilter.isImpactfulForXau(it.country, it.title, it.impact) }
        XauNotificationHelper.syncMacroEventAlarms(context, events, macroEnabled)
        XauNotificationHelper.syncSessionBriefingAlarms(context, briefingEnabled)
        XauNotificationHelper.syncReopenAlarm(context, reopenEnabled)
    }

    private fun isNetworkAvailable(): Boolean {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
            ?: return false
        val network = cm.activeNetwork ?: return false
        val caps = cm.getNetworkCapabilities(network) ?: return false
        return caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
    }

    fun isMeteredMobileData(): Boolean {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
            ?: return false
        val network = cm.activeNetwork ?: return false
        val caps = cm.getNetworkCapabilities(network) ?: return false
        val onWifi = caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)
        return cm.isActiveNetworkMetered && !onWifi
    }

    suspend fun refreshAll(forceReanalyzeSynthesis: Boolean = false): RefreshOutcome {
        val now = System.currentTimeMillis()
        val cachedCalForHoliday = dao.getCalendarEventsSnapshot().map { it.toDomain() }
        val marketStatus = GoldMarketHours.status(now, cachedCalForHoliday)
        if (marketStatus.isClosed) {
            val currentSettings = settingsStore.settings.first()
            if (currentSettings.sessionBriefingAlertsEnabled || currentSettings.macroAlertsEnabled) {
                XauNotificationHelper.notifyMarketClosedOnce(context, marketStatus)
            }
            XauNotificationHelper.syncReopenAlarm(context, currentSettings.reopenAlertsEnabled)
            syncHomeWidget()
            return RefreshOutcome(
                newArticlesAnalyzed = 0,
                networkWarning = "Marché Or fermé (${marketStatus.shortReasonFr}) — aucune analyse IA ni collecte lancée. Réouverture : ${marketStatus.reopenLabelEat}."
            )
        }

        if (!isNetworkAvailable()) {
            return RefreshOutcome(
                newArticlesAnalyzed = 0,
                networkWarning = "Aucune connexion réseau détectée. Affichage du cache local uniquement."
            )
        }

        val currentSettings = settingsStore.settings.first()
        val effectiveApiKey = resolveEffectiveApiKey(currentSettings.geminiApiKey)
        _syncProgress.value = SyncProgress.FetchingFeeds

        return try {
            val disabledIds = currentSettings.disabledSourceIds
            val enabledNewsSources = NewsSourceCatalog.rssNewsSources.filterNot { it.id in disabledIds }
            val disabledHealth = NewsSourceCatalog.rssNewsSources
                .filter { it.id in disabledIds }
                .map {
                    SourceHealth(
                        sourceId = it.id,
                        sourceName = it.name,
                        domain = it.domain,
                        category = it.category,
                        availability = SourceAvailability.DISABLED,
                        itemCount = 0,
                        lastCheckedEpochMs = now,
                        errorMessage = "Désactivée par l'utilisateur"
                    )
                }

            val calSrc = NewsSourceCatalog.calendarSource
            val cachedCalendarSnapshot = dao.getCalendarEventsSnapshot()
            val cachedCalHealth = dao.getSourceHealthById(calSrc.id)?.toDomain()
            val cachedEventsValid = cachedCalendarSnapshot.all {
                XauCalendarFilter.isImpactfulForXau(it.country, it.title, EventImpact.fromRaw(it.impact))
            }
            val hasMissingRecentActual = cachedCalendarSnapshot.any { ev ->
                ev.actual.isBlank() &&
                    ev.scheduledAtEpochMs <= now &&
                    ev.scheduledAtEpochMs >= now - 24 * 3_600_000L
            }
            val isLegacyForexFactoryCache = cachedCalendarSnapshot.any {
                it.feedProvider.isBlank() || it.feedProvider == "ForexFactory"
            }
            val calendarCacheFresh = cachedCalHealth != null &&
                cachedCalHealth.availability == SourceAvailability.ONLINE &&
                cachedCalendarSnapshot.isNotEmpty() &&
                cachedEventsValid &&
                !hasMissingRecentActual &&
                !isLegacyForexFactoryCache &&
                (now - cachedCalHealth.lastCheckedEpochMs) < CALENDAR_CACHE_TTL_MS

            val bundle = coroutineScope {
                val newsDeferred = enabledNewsSources.map { src ->
                    async { feedClient.fetchNewsSource(src) }
                }
                val calDeferred = async {
                    if (calSrc.id in disabledIds) null
                    else if (calendarCacheFresh) {
                        com.example.data.remote.CalendarFetchResult(
                            events = cachedCalendarSnapshot.map { it.toDomain() },
                            health = cachedCalHealth
                        )
                    } else {
                        feedClient.fetchEconomicCalendar()
                    }
                }
                val quoteDeferred = async {
                    if (NewsSourceCatalog.goldQuoteSource.id in disabledIds) null
                    else feedClient.fetchGoldReferenceQuote(cachedKeyLevels = _macroConfluence.value?.keyLevels)
                }
                val confluenceDeferred = async {
                    runCatching { confluenceClient.fetchSnapshot(now) }.getOrNull()
                }
                val macroIntelDeferred = async {
                    val eco = currentSettings.ecoMobileDataEnabled && isMeteredMobileData()
                    runCatching {
                        macroIntelClient.fetchBundle(forceRefresh = false, ecoMode = eco, includeSlowData = true)
                    }.getOrNull()
                }
                val res = ParallelRefreshBundle(
                    newsResults = newsDeferred.awaitAll(),
                    calendarResult = calDeferred.await(),
                    quoteResult = quoteDeferred.await(),
                    confluence = confluenceDeferred.await()
                )
                macroIntelDeferred.await()?.takeIf { it.hasAnyData }?.let { _macroBundle.value = it }
                res
            }
            val typedNewsResults = bundle.newsResults
            val typedCalendarResult = bundle.calendarResult
            val typedQuoteResult = bundle.quoteResult
            val typedConfluence = bundle.confluence

            // Update live gold quote & macro confluence (never invented if null)
            if (typedConfluence != null) {
                _macroConfluence.value = typedConfluence
                snapshotCache.saveConfluence(typedConfluence)
            }
            val activeLevels = _macroConfluence.value?.keyLevels
            typedQuoteResult?.quote?.let { rawQuote ->
                val freshQuote = reconcileQuoteWithLevels(rawQuote, activeLevels)
                _goldQuote.value = freshQuote
                snapshotCache.saveGoldQuote(freshQuote)
                evaluatePriceAlerts(freshQuote, activeLevels, currentSettings)
            }

            // Preserve item count display on HTTP 304 Not Modified responses
            val existingHealthById = dao.getSourceHealthSnapshot().associateBy { it.sourceId }

            // Persist transparent source health
            val allHealth = buildList {
                addAll(
                    typedNewsResults.map { res ->
                        if (res.notModified) {
                            val prevCount = existingHealthById[res.health.sourceId]?.itemCount ?: 0
                            res.health.copy(itemCount = prevCount)
                        } else {
                            res.health
                        }
                    }
                )
                addAll(disabledHealth)
                if (typedCalendarResult != null) {
                    val calHealth = if (typedCalendarResult.notModified) {
                        typedCalendarResult.health.copy(itemCount = cachedCalendarSnapshot.size)
                    } else {
                        typedCalendarResult.health
                    }
                    add(calHealth)
                } else {
                    val calSrc = NewsSourceCatalog.calendarSource
                    add(
                        SourceHealth(
                            sourceId = calSrc.id,
                            sourceName = calSrc.name,
                            domain = calSrc.domain,
                            category = calSrc.category,
                            availability = SourceAvailability.DISABLED,
                            itemCount = 0,
                            lastCheckedEpochMs = now
                        )
                    )
                }
                if (typedQuoteResult != null) {
                    add(typedQuoteResult.health)
                } else {
                    val qSrc = NewsSourceCatalog.goldQuoteSource
                    add(
                        SourceHealth(
                            sourceId = qSrc.id,
                            sourceName = qSrc.name,
                            domain = qSrc.domain,
                            category = qSrc.category,
                            availability = SourceAvailability.DISABLED,
                            itemCount = 0,
                            lastCheckedEpochMs = now
                        )
                    )
                }
            }
            dao.upsertSourceHealth(allHealth.map { SourceHealthEntity.fromDomain(it) })

            if (typedCalendarResult != null &&
                typedCalendarResult.health.availability == SourceAvailability.ONLINE &&
                !typedCalendarResult.notModified
            ) {
                val existingCalById = cachedCalendarSnapshot.associateBy { it.id }
                val mergedEvents = typedCalendarResult.events.map { ev -> mergeCalendarEvent(ev, existingCalById[ev.id]) }
                if (!calendarCacheFresh && mergedEvents.isNotEmpty()) {
                    dao.clearCalendarEvents()
                    dao.upsertCalendarEvents(mergedEvents.map { CalendarEventEntity.fromDomain(it) })
                    notifyNewlyPublishedActuals(existingCalById, mergedEvents, currentSettings)
                }
            }

            // Deduplicate exact IDs AND cluster near-identical headlines across feeds to save quota & data
            val rawDistinct = typedNewsResults
                .flatMap { it.items }
                .distinctBy { it.id }
            val rawItems = NewsDeduplicator.deduplicate(rawDistinct)
                .sortedByDescending { it.publishedAtEpochMs }
                .take(40)

            val existingMap = if (rawItems.isNotEmpty()) {
                dao.getArticlesByIds(rawItems.map { it.id }).associateBy { it.id }
            } else {
                emptyMap()
            }

            val unanalyzedItems = rawItems.filter { item ->
                val cached = existingMap[item.id]
                cached == null || !cached.isAnalyzed
            }.take(MAX_NEW_ARTICLES_PER_BATCH)

            var batchError: String? = null
            var calendarError: String? = null
            var synthesisError: String? = null
            var analyzedCount = 0

            // Persist newly discovered raw items immediately so nothing is lost even if AI fails
            val initialToPersist = rawItems.mapNotNull { item ->
                if (existingMap.containsKey(item.id)) null
                else ArticleEntity.fromDomain(
                    NewsArticle(
                        id = item.id,
                        title = item.title,
                        rawSnippet = item.snippet,
                        sourceId = item.sourceId,
                        sourceName = item.sourceName,
                        url = item.url,
                        publishedAtEpochMs = item.publishedAtEpochMs,
                        fetchedAtEpochMs = now,
                        summaryFr = item.snippet.ifBlank { item.title },
                        bias = DirectionalBias.NEUTRE,
                        conviction = 0,
                        economicReasonFr = "En attente d'analyse fondamentale IA.",
                        horizon = ScalpingHorizon.INTRADAY,
                        macroFactors = emptyList(),
                        impactScore = 3,
                        isAnalyzed = false
                    )
                )
            }
            if (initialToPersist.isNotEmpty()) {
                dao.upsertArticles(initialToPersist)
            }

            // Analyze only new/unanalyzed articles to save API costs
            if (unanalyzedItems.isNotEmpty()) {
                _syncProgress.value = SyncProgress.AnalyzingAi(unanalyzedItems.size)
                try {
                    val aiResults = analyzer.analyzeBatch(unanalyzedItems, effectiveApiKey)
                    val resultById = aiResults.associateBy { it.id }
                    val analyzedEntities = unanalyzedItems.map { raw ->
                        val analysis = resultById[raw.id]
                        if (analysis != null) {
                            analyzedCount++
                            toAnalyzedEntity(raw, analysis, now)
                        } else {
                            ArticleEntity.fromDomain(
                                NewsArticle(
                                    id = raw.id,
                                    title = raw.title,
                                    rawSnippet = raw.snippet,
                                    sourceId = raw.sourceId,
                                    sourceName = raw.sourceName,
                                    url = raw.url,
                                    publishedAtEpochMs = raw.publishedAtEpochMs,
                                    fetchedAtEpochMs = now,
                                    summaryFr = raw.snippet.ifBlank { raw.title },
                                    bias = DirectionalBias.NEUTRE,
                                    conviction = 0,
                                    economicReasonFr = "Réponse IA absente pour cet article.",
                                    horizon = ScalpingHorizon.INTRADAY,
                                    macroFactors = emptyList(),
                                    impactScore = 3,
                                    isAnalyzed = false,
                                    analysisError = "Non retourné par le modèle"
                                )
                            )
                        }
                    }
                    dao.upsertArticles(analyzedEntities)
                    if (currentSettings.highImpactNewsAlertsEnabled) {
                        analyzedEntities
                            .map { it.toDomain() }
                            .filter { it.isAnalyzed && it.impactScore >= 8 && notifiedArticleIds.add(it.id) }
                            .sortedByDescending { it.impactScore }
                            .take(2)
                            .forEach { article ->
                                XauNotificationHelper.notifyHighImpactArticle(context, article)
                            }
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    Log.e(TAG, "AI batch analysis failed", e)
                    batchError = "Analyse IA indisponible : ${e.localizedMessage ?: "Erreur inconnue"}"
                    val failedEntities = unanalyzedItems.map { raw ->
                        ArticleEntity.fromDomain(
                            NewsArticle(
                                id = raw.id,
                                title = raw.title,
                                rawSnippet = raw.snippet,
                                sourceId = raw.sourceId,
                                sourceName = raw.sourceName,
                                url = raw.url,
                                publishedAtEpochMs = raw.publishedAtEpochMs,
                                fetchedAtEpochMs = now,
                                summaryFr = raw.snippet.ifBlank { raw.title },
                                bias = DirectionalBias.NEUTRE,
                                conviction = 0,
                                economicReasonFr = "Analyse IA en échec — relancez pour réessayer.",
                                horizon = ScalpingHorizon.INTRADAY,
                                macroFactors = emptyList(),
                                impactScore = 3,
                                isAnalyzed = false,
                                analysisError = if (e is GeminiMissingKeyException) {
                                    "Clé API Gemini requise (onglet Sources)"
                                } else {
                                    e.localizedMessage ?: "Erreur IA"
                                }
                            )
                        )
                    }
                    dao.upsertArticles(failedEntities)
                }
            }

            // Analyze major economic calendar announcements (NFP, CPI, FOMC, etc.)
            val currentCalendarEvents = dao.getCalendarEventsSnapshot().map { it.toDomain() }
                .filter { XauCalendarFilter.isImpactfulForXau(it.country, it.title, it.impact) }
            val eventsNeedingAi = currentCalendarEvents
                .filter { ev ->
                    val expectedHash = calendarContextHash(ev)
                    val isMajor = ev.impact == EventImpact.HIGH || isMajorCalendarEvent(ev.title)
                    isMajor && (!ev.isAiAnalyzed || ev.aiContextHash != expectedHash)
                }
                .take(10)

            var ranAiCallInThisSync = unanalyzedItems.isNotEmpty()

            if (eventsNeedingAi.isNotEmpty() && batchError == null) {
                if (ranAiCallInThisSync) delay(AI_INTER_CALL_SPACING_MS)
                ranAiCallInThisSync = true
                _syncProgress.value = SyncProgress.AnalyzingCalendar(eventsNeedingAi.size)
                try {
                    val calAnalyses = analyzer.analyzeCalendarEvents(eventsNeedingAi, effectiveApiKey)
                        .associateBy { it.id }
                    val updatedCalendarEntities = eventsNeedingAi.mapNotNull { ev ->
                        val analysis = calAnalyses[ev.id] ?: return@mapNotNull null
                        CalendarEventEntity.fromDomain(
                            ev.copy(
                                aiBias = analysis.bias,
                                aiConviction = analysis.conviction,
                                aiSummaryFr = analysis.summaryFr,
                                aiScenarioFr = analysis.scenarioFr,
                                isAiAnalyzed = true,
                                aiContextHash = calendarContextHash(ev)
                            )
                        )
                    }
                    if (updatedCalendarEntities.isNotEmpty()) {
                        dao.upsertCalendarEvents(updatedCalendarEntities)
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    Log.e(TAG, "Calendar AI analysis failed", e)
                    calendarError = "Analyse calendrier IA indisponible : ${e.localizedMessage ?: "Erreur inconnue"}"
                }
            }

            // Recompute global synthesis only if cache expired, sourceHash changed, or forced
            val recentArticles = dao.getRecentArticlesSnapshot().map { it.toDomain() }
            val analyzedArticles = recentArticles.filter { it.isAnalyzed }
            val cachedEvents = dao.getCalendarEventsSnapshot().map { it.toDomain() }
                .filter { XauCalendarFilter.isImpactfulForXau(it.country, it.title, it.impact) }

            if (analyzedArticles.isNotEmpty() && batchError == null) {
                val sourceHash = RssFeedParser.stableId(
                    analyzedArticles.take(12).joinToString("|") { it.id } +
                        "#" +
                        cachedEvents.take(5).joinToString("|") { it.id }
                )
                val cachedSynthesis = dao.getSessionSynthesisSnapshot()
                val cacheValid = cachedSynthesis != null &&
                    cachedSynthesis.sourceHash == sourceHash &&
                    (now - cachedSynthesis.generatedAtEpochMs) < SYNTHESIS_CACHE_TTL_MS

                if (forceReanalyzeSynthesis || !cacheValid) {
                    if (ranAiCallInThisSync) delay(AI_INTER_CALL_SPACING_MS)
                    _syncProgress.value = SyncProgress.SynthesizingSession
                    try {
                        val synthesis = analyzer.synthesizeSession(
                            articles = analyzedArticles,
                            upcomingEvents = cachedEvents,
                            sourceHash = sourceHash,
                            apiKey = effectiveApiKey,
                            goldQuote = _goldQuote.value,
                            confluence = _macroConfluence.value
                        )
                        dao.upsertSessionSynthesis(SessionSynthesisEntity.fromDomain(synthesis))
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        Log.e(TAG, "Session synthesis failed", e)
                        synthesisError = "Synthèse IA indisponible : ${e.localizedMessage ?: "Erreur inconnue"}"
                    }
                }
            }

            // Refresh scheduled macro event notifications & weekday briefings
            XauNotificationHelper.syncMacroEventAlarms(
                context = context,
                events = cachedEvents,
                enabled = currentSettings.macroAlertsEnabled
            )
            XauNotificationHelper.syncSessionBriefingAlarms(
                context = context,
                enabled = currentSettings.sessionBriefingAlertsEnabled
            )

            syncHomeWidget()
            dao.pruneOldArticles(now - ARTICLE_RETENTION_MS)
            val combinedAiError = batchError ?: synthesisError ?: calendarError
            RefreshOutcome(newArticlesAnalyzed = analyzedCount, aiErrorMessage = combinedAiError)
        } finally {
            _syncProgress.value = SyncProgress.Idle
        }
    }

    suspend fun analyzeSingleArticle(article: NewsArticle): String? {
        val now = System.currentTimeMillis()
        val cachedCal = dao.getCalendarEventsSnapshot().map { it.toDomain() }
        val marketStatus = GoldMarketHours.status(now, cachedCal)
        if (marketStatus.isClosed) {
            return "Marché Or fermé (${marketStatus.shortReasonFr}) — analyse IA en pause jusqu'à la réouverture (${marketStatus.reopenLabelEat})."
        }
        if (!isNetworkAvailable()) return "Connexion réseau requise pour l'analyse IA."
        val currentSettings = settingsStore.settings.first()
        val effectiveApiKey = resolveEffectiveApiKey(currentSettings.geminiApiKey)
        _syncProgress.value = SyncProgress.AnalyzingAi(1)
        return try {
            val raw = RawNewsItem(
                id = article.id,
                title = article.title,
                snippet = article.rawSnippet,
                sourceId = article.sourceId,
                sourceName = article.sourceName,
                url = article.url,
                publishedAtEpochMs = article.publishedAtEpochMs
            )
            val result = analyzer.analyzeBatch(listOf(raw), effectiveApiKey).firstOrNull()
                ?: return "Aucune analyse retournée par le modèle."
            dao.upsertArticles(listOf(toAnalyzedEntity(raw, result, System.currentTimeMillis())))
            null
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Single article analysis failed", e)
            e.localizedMessage ?: "Erreur d'analyse IA"
        } finally {
            _syncProgress.value = SyncProgress.Idle
        }
    }

    suspend fun clearLocalCache() {
        dao.clearArticles()
        dao.clearCalendarEvents()
        dao.clearSynthesis()
        snapshotCache.clearSnapshots()
        macroIntelClient.clearCache()
        _macroBundle.value = MacroTerminalBundle()
        triggeredLevelAlerts.clear()
        recentSpotTicks.clear()
        lastSpikeAlertMs = 0L
        lastSpreadAlertMs = 0L
        previousSpotPrice = null
        syncHomeWidget()
    }

    private fun evaluatePriceAlerts(
        quote: GoldSpotQuote,
        levels: KeyMarketLevels?,
        settings: UserSettings
    ) {
        val prev = previousSpotPrice
        val curr = quote.price
        previousSpotPrice = curr

        val dayKey = TimeFormatters.madagascarDayKey(quote.updatedAtEpochMs)

        if (settings.levelBreakAlertsEnabled && levels != null && prev != null) {
            levels.previousDayHigh?.let { pdh ->
                val id = "${dayKey}_PDH"
                if (prev <= pdh && curr > pdh && triggeredLevelAlerts.add(id)) {
                    XauNotificationHelper.notifyPriceLevelAlert(
                        context = context,
                        alertId = id,
                        title = "Cassure PDH XAUUSD (${String.format(Locale.US, "%.2f", pdh)} $)",
                        body = "Le Spot est passé au-dessus du plus haut veille à ${String.format(Locale.US, "%.2f", curr)} $ (${TimeFormatters.formatClockTimeEat(quote.updatedAtEpochMs)})."
                    )
                }
            }
            levels.previousDayLow?.let { pdl ->
                val id = "${dayKey}_PDL"
                if (prev >= pdl && curr < pdl && triggeredLevelAlerts.add(id)) {
                    XauNotificationHelper.notifyPriceLevelAlert(
                        context = context,
                        alertId = id,
                        title = "Cassure PDL XAUUSD (${String.format(Locale.US, "%.2f", pdl)} $)",
                        body = "Le Spot est passé sous le plus bas veille à ${String.format(Locale.US, "%.2f", curr)} $ (${TimeFormatters.formatClockTimeEat(quote.updatedAtEpochMs)})."
                    )
                }
            }
            if (levels.asianSessionComplete) {
                levels.asianRangeHigh?.let { ah ->
                    val id = "${dayKey}_ASIA_HIGH"
                    if (prev <= ah && curr > ah && triggeredLevelAlerts.add(id)) {
                        XauNotificationHelper.notifyPriceLevelAlert(
                            context = context,
                            alertId = id,
                            title = "Cassure High Asie (${String.format(Locale.US, "%.2f", ah)} $)",
                            body = "Breakout haussier du range asiatique à ${String.format(Locale.US, "%.2f", curr)} $ (${TimeFormatters.formatClockTimeEat(quote.updatedAtEpochMs)})."
                        )
                    }
                }
                levels.asianRangeLow?.let { al ->
                    val id = "${dayKey}_ASIA_LOW"
                    if (prev >= al && curr < al && triggeredLevelAlerts.add(id)) {
                        XauNotificationHelper.notifyPriceLevelAlert(
                            context = context,
                            alertId = id,
                            title = "Cassure Low Asie (${String.format(Locale.US, "%.2f", al)} $)",
                            body = "Breakout baissier du range asiatique à ${String.format(Locale.US, "%.2f", curr)} $ (${TimeFormatters.formatClockTimeEat(quote.updatedAtEpochMs)})."
                        )
                    }
                }
            }
        }

        val target = settings.customAlertPrice
        if (target != null && target > 0.0) {
            val isAbove = settings.customAlertAbove
            val hit = if (isAbove) curr >= target else curr <= target
            val key = "CUSTOM_${String.format(Locale.US, "%.2f", target)}_$isAbove"
            if (hit && triggeredLevelAlerts.add(key)) {
                val dirLabel = if (isAbove) "≥" else "≤"
                XauNotificationHelper.notifyPriceLevelAlert(
                    context = context,
                    alertId = key,
                    title = "Cible XAUUSD atteinte ($dirLabel ${String.format(Locale.US, "%.2f", target)} $)",
                    body = "Prix actuel : ${String.format(Locale.US, "%.2f", curr)} $ (${TimeFormatters.formatClockTimeEat(quote.updatedAtEpochMs)})."
                )
            }
        }

        // 2-minute volatility spike detector (0 extra bytes — reuses incoming spot ticks)
        val nowMs = quote.updatedAtEpochMs.takeIf { it > 0L } ?: System.currentTimeMillis()
        recentSpotTicks.addLast(nowMs to curr)
        while (recentSpotTicks.isNotEmpty() && nowMs - recentSpotTicks.first().first > SPIKE_WINDOW_MS) {
            recentSpotTicks.removeFirst()
        }
        if (settings.spikeAlertsEnabled &&
            recentSpotTicks.size >= 2 &&
            (nowMs - lastSpikeAlertMs) >= SPIKE_COOLDOWN_MS
        ) {
            val threshold = settings.spikeAlertThresholdUsd.coerceAtLeast(1.0)
            var maxDelta = 0.0
            var refPrice = curr
            for ((_, samplePrice) in recentSpotTicks) {
                val d = curr - samplePrice
                if (kotlin.math.abs(d) > kotlin.math.abs(maxDelta)) {
                    maxDelta = d
                    refPrice = samplePrice
                }
            }
            if (kotlin.math.abs(maxDelta) >= threshold) {
                lastSpikeAlertMs = nowMs
                val isUp = maxDelta > 0.0
                val sign = if (isUp) "+" else ""
                val dirLabel = if (isUp) "Hausse brutale" else "Baisse brutale"
                XauNotificationHelper.notifyPriceLevelAlert(
                    context = context,
                    alertId = "SPIKE_$nowMs",
                    title = "Spike XAUUSD $sign${String.format(Locale.US, "%.2f", maxDelta)} $ (< 2 min)",
                    body = "$dirLabel : ${String.format(Locale.US, "%.2f", refPrice)} $ → ${String.format(Locale.US, "%.2f", curr)} $ (${TimeFormatters.formatClockTimeEat(nowMs)})."
                )
            }
        }

        // Abnormal live spread alert (0 extra bytes — reuses Swissquote Bid/Ask)
        val bid = quote.bid
        val ask = quote.ask
        if (settings.spreadAlertsEnabled && bid != null && ask != null && ask >= bid &&
            (nowMs - lastSpreadAlertMs) >= SPREAD_COOLDOWN_MS
        ) {
            val spreadUsd = ask - bid
            if (spreadUsd >= settings.spreadAlertThresholdUsd) {
                lastSpreadAlertMs = nowMs
                XauNotificationHelper.notifyPriceLevelAlert(
                    context = context,
                    alertId = "SPREAD_$nowMs",
                    title = "Spread XAUUSD élargi : $${String.format(Locale.US, "%.2f", spreadUsd)}",
                    body = "Spread supérieur à votre seuil ($${String.format(Locale.US, "%.2f", settings.spreadAlertThresholdUsd)}). Bid ${String.format(Locale.US, "%.2f", bid)} / Ask ${String.format(Locale.US, "%.2f", ask)} (${TimeFormatters.formatClockTimeEat(nowMs)})."
                )
            }
        }
    }

    private suspend fun syncHomeWidget() {
        runCatching {
            val quote = _goldQuote.value
            val synthesis = dao.getSessionSynthesisSnapshot()?.toDomain()
            val now = System.currentTimeMillis()
            val events = dao.getCalendarEventsSnapshot().map { it.toDomain() }
                .filter { XauCalendarFilter.isImpactfulForXau(it.country, it.title, it.impact) }
                .sortedBy { it.scheduledAtEpochMs }

            val nextHigh = events.firstOrNull {
                it.impact == EventImpact.HIGH && it.actual.isBlank() && it.scheduledAtEpochMs >= now - 5 * 60_000L
            } ?: events.firstOrNull {
                it.actual.isBlank() && it.scheduledAtEpochMs >= now - 5 * 60_000L
            }

            val nextLabel = nextHigh?.let { ev ->
                "${TimeFormatters.formatClockTime(ev.scheduledAtEpochMs)} EAT • ${ev.country} ${ev.title}"
            } ?: "Aucune annonce majeure proche"

            val updatedLabel = quote?.updatedAtEpochMs?.takeIf { it > 0L }?.let {
                "${TimeFormatters.formatClockTimeWithSeconds(it)} EAT"
            } ?: "—"

            snapshotCache.saveWidgetSnapshot(
                WidgetSnapshot(
                    spotPrice = quote?.price,
                    changePercent = quote?.changePercent,
                    globalBiasShort = synthesis?.globalBias?.shortFr ?: "—",
                    scalpBiasShort = synthesis?.scalpingBias?.shortFr ?: "—",
                    nextEventLabel = nextLabel,
                    updatedTimeEat = updatedLabel
                )
            )
            XauCoreWidgetProvider.updateAllWidgets(context)
        }
    }

    private fun toAnalyzedEntity(
        raw: RawNewsItem,
        output: AnalyzedArticleOutput,
        fetchedAtEpochMs: Long
    ): ArticleEntity {
        return ArticleEntity.fromDomain(
            NewsArticle(
                id = raw.id,
                title = raw.title,
                rawSnippet = raw.snippet,
                sourceId = raw.sourceId,
                sourceName = raw.sourceName,
                url = raw.url,
                publishedAtEpochMs = raw.publishedAtEpochMs,
                fetchedAtEpochMs = fetchedAtEpochMs,
                summaryFr = output.summaryFr.ifBlank { raw.title },
                bias = output.bias,
                conviction = output.conviction,
                economicReasonFr = output.economicReasonFr,
                horizon = output.horizon,
                macroFactors = output.macroFactors,
                impactScore = output.impactScore,
                isAnalyzed = true,
                analysisError = null
            )
        )
    }

    private fun resolveEffectiveApiKey(userKey: String): String {
        val appKey = userKey.trim()
        if (appKey.isNotEmpty()) return appKey
        val buildKey = BuildConfig.GEMINI_API_KEY.trim()
        return if (buildKey.equals("UNCONFIGURED", ignoreCase = true) || buildKey == "\"\"") "" else buildKey
    }

    private fun calendarContextHash(event: EconomicEvent): String =
        RssFeedParser.stableId("${event.id}|${event.title}|${event.forecast}|${event.previous}|${event.actual}")

    private fun isMajorCalendarEvent(title: String): Boolean =
        MAJOR_CALENDAR_REGEX.containsMatchIn(title)

    private companion object {
        const val SPIKE_WINDOW_MS = 2 * 60 * 1000L
        const val SPIKE_COOLDOWN_MS = 3 * 60 * 1000L
        const val SPREAD_COOLDOWN_MS = 5 * 60 * 1000L
        val MAJOR_CALENDAR_REGEX = Regex(
            pattern = "\\b(nfp|non-farm|payroll|cpi|pce|fomc|fed|powell|rate|ppi|gdp|ism|retail sales|unemployment|ecb|lagarde|boe|bailey|boj|ueda)\\b",
            options = setOf(RegexOption.IGNORE_CASE)
        )
    }
}
