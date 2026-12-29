package com.example.desktop

import com.example.desktop.ai.DesktopGeminiAnalyzer
import com.example.desktop.data.DesktopDataUsageTracker
import com.example.desktop.data.DesktopMarketClient
import com.example.desktop.data.DesktopSettings
import com.example.desktop.data.DesktopSnapshotCache
import com.example.desktop.data.DesktopStorage
import com.example.desktop.tray.DesktopNotifier
import com.example.model.DirectionalBias
import com.example.model.EconomicEvent
import com.example.model.EventImpact
import com.example.model.GoldMarketHours
import com.example.model.GoldMarketStatus
import com.example.model.GoldSpotQuote
import com.example.model.MacroConfluenceSnapshot
import com.example.model.NewsArticle
import com.example.model.NewsSourceCatalog
import com.example.model.SessionSynthesis
import com.example.model.SourceAvailability
import com.example.model.SourceHealth
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.cancel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.util.ArrayDeque
import java.util.Locale
import kotlin.math.abs

data class DesktopUiState(
    val goldQuote: GoldSpotQuote? = null,
    val confluence: MacroConfluenceSnapshot? = null,
    val synthesis: SessionSynthesis? = null,
    val articles: List<NewsArticle> = emptyList(),
    val calendarEvents: List<EconomicEvent> = emptyList(),
    val sourceHealth: List<SourceHealth> = emptyList(),
    val marketStatus: GoldMarketStatus = GoldMarketHours.status(),
    val isRefreshing: Boolean = false,
    val isSniperActive: Boolean = false,
    val statusText: String = "Initialisation...",
    val errorMessage: String? = null,
    val lastRefreshMs: Long? = null,
    val isFromLocalCache: Boolean = false,
    val todayDataBytes: Long = 0L,
    val analyzingEventIds: Set<String> = emptySet(),
    val settings: DesktopSettings = DesktopSettings()
)

class XauDesktopController {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    val storage = DesktopStorage()
    private val client = DesktopMarketClient(storage)
    private val analyzer = DesktopGeminiAnalyzer()

    private val _uiState = MutableStateFlow(DesktopUiState(settings = storage.settings.value))
    val uiState: StateFlow<DesktopUiState> = _uiState.asStateFlow()

    private val priceWindow = ArrayDeque<Pair<Long, Double>>()
    private val notifiedEventIds = mutableSetOf<String>()
    private val notifiedLevelBreaks = mutableSetOf<String>()
    private val notifiedNewsIds = mutableSetOf<String>()
    private val notifiedBriefings = mutableSetOf<String>()
    private var lastClosedNoticeDay: String = ""
    private var lastReopenNoticeMs: Long = 0L
    private var lastSpikeMs: Long = 0L
    private var lastSpreadMs: Long = 0L
    private var customTargetFiredFor: Double? = null

    private var refreshJob: Job? = null
    private var spotLoopJob: Job? = null
    private var autoRefreshJob: Job? = null
    private var sniperJob: Job? = null

    init {
        DesktopDataUsageTracker.init(storage.getUsageFile())
        restoreSnapshot()
        scope.launch {
            storage.settings.collect { s ->
                _uiState.value = _uiState.value.copy(settings = s)
                restartLoops(s)
            }
        }
        scope.launch {
            DesktopDataUsageTracker.todayBytes.collect { bytes ->
                _uiState.value = _uiState.value.copy(todayDataBytes = bytes)
            }
        }
        startSniperLoop()
        refreshAll(forceSynthesis = false)
    }

    private fun restoreSnapshot() {
        val snap = DesktopSnapshotCache.load(storage.getSnapshotFile()) ?: return
        val status = GoldMarketHours.status(System.currentTimeMillis(), snap.calendarEvents)
        _uiState.value = _uiState.value.copy(
            goldQuote = snap.goldQuote,
            confluence = snap.confluence,
            synthesis = snap.synthesis,
            articles = snap.articles,
            calendarEvents = snap.calendarEvents,
            marketStatus = status,
            lastRefreshMs = snap.savedAtMs.takeIf { it > 0L },
            isFromLocalCache = true,
            statusText = if (status.isClosed) {
                "Cache local • Marché fermé (${status.shortReasonFr})"
            } else {
                "Cache local affiché • Synchronisation..."
            }
        )
        updateTrayTooltip()
    }

    private fun persistSnapshot(sync: Boolean = false) {
        val st = _uiState.value
        val write = {
            DesktopSnapshotCache.save(
                file = storage.getSnapshotFile(),
                goldQuote = st.goldQuote,
                confluence = st.confluence,
                synthesis = st.synthesis,
                articles = st.articles,
                calendarEvents = st.calendarEvents
            )
        }
        if (sync) write() else scope.launch(Dispatchers.IO) { write() }
    }

    private fun updateTrayTooltip() {
        val st = _uiState.value
        val tip = when {
            st.marketStatus.isClosed -> "XauCore — Marché fermé (${st.marketStatus.shortReasonFr})"
            st.goldQuote != null -> {
                val sign = if (st.goldQuote.changePercent >= 0) "+" else ""
                String.format(Locale.US, "XauCore — XAUUSD %,.2f $ (%s%.2f%%)", st.goldQuote.price, sign, st.goldQuote.changePercent)
            }
            else -> "XauCore — Terminal XAUUSD"
        }
        DesktopNotifier.updateTrayTooltip(tip)
    }

    private fun restartLoops(s: DesktopSettings) {
        spotLoopJob?.cancel()
        val spotSec = s.effectiveSpotSeconds
        if (spotSec > 0) {
            // H1 levels (Yahoo 7d chart) every 5 min normal, 10 min in Eco 4G to minimize mobile data
            val levelsEveryTicks = maxOf(1, (if (s.ecoMode4G) 600 else 300) / spotSec)
            spotLoopJob = scope.launch {
                var tick = 0
                while (isActive) {
                    delay(spotSec * 1_000L)
                    val closed = GoldMarketHours.isMarketClosed(calendarEvents = _uiState.value.calendarEvents)
                    if (!closed && !_uiState.value.isRefreshing) {
                        refreshSpotAndMacro(includeLevels = (tick % levelsEveryTicks == 0))
                        tick++
                    }
                }
            }
        }

        autoRefreshJob?.cancel()
        val refreshMin = s.effectiveRefreshMinutes
        if (refreshMin > 0) {
            autoRefreshJob = scope.launch {
                while (isActive) {
                    delay(refreshMin * 60_000L)
                    val closed = GoldMarketHours.isMarketClosed(calendarEvents = _uiState.value.calendarEvents)
                    if (!closed && !_uiState.value.isRefreshing) {
                        refreshAll(forceSynthesis = false)
                    }
                }
            }
        }
    }

    private fun startSniperLoop() {
        sniperJob?.cancel()
        sniperJob = scope.launch {
            while (isActive) {
                val now = System.currentTimeMillis()
                val events = _uiState.value.calendarEvents
                val status = GoldMarketHours.status(now, events)
                _uiState.value = _uiState.value.copy(marketStatus = status)

                if (status.isClosed) {
                    _uiState.value = _uiState.value.copy(isSniperActive = false)
                    notifyReopenReminderIfDue(status, now)
                    delay(30_000L)
                    continue
                }

                val pending = events.filter { ev ->
                    ev.actual.isBlank() &&
                        (ev.impact == EventImpact.HIGH || (ev.country == "USD" && ev.impact == EventImpact.MEDIUM)) &&
                        now >= ev.scheduledAtEpochMs - 30_000L &&
                        now <= ev.scheduledAtEpochMs + 2 * 3_600_000L
                }
                val hot = pending.any { now <= it.scheduledAtEpochMs + 4 * 60_000L }
                val ext = pending.any { now <= it.scheduledAtEpochMs + 20 * 60_000L }
                _uiState.value = _uiState.value.copy(isSniperActive = hot || ext)

                if (pending.isNotEmpty()) {
                    val prevById = events.associateBy { it.id }
                    val res = client.fetchEconomicCalendar(sniperMode = true)
                    if (res.events.isNotEmpty()) {
                        mergeCalendar(res.events, prevById)
                    }
                    delay(if (hot) 10_000L else if (ext) 20_000L else 60_000L)
                    continue
                }

                // 15-min pre-news alert check
                if (_uiState.value.settings.macroAlertsEnabled) {
                    events.filter { it.impact == EventImpact.HIGH && it.actual.isBlank() }.forEach { ev ->
                        val delta = ev.scheduledAtEpochMs - now
                        if (delta in 1..15 * 60_000L && notifiedEventIds.add("pre_${ev.id}")) {
                            DesktopNotifier.notify(
                                title = "Annonce majeure (${ev.country}) dans ${delta / 60_000L + 1} min",
                                body = "${ev.title} • Prév: ${ev.forecast.ifBlank { "N/D" }}",
                                soundEnabled = _uiState.value.settings.soundEnabled
                            )
                        }
                    }
                }
                checkSessionBriefings(status, now)
                delay(15_000L)
            }
        }
    }

    private fun checkSessionBriefings(status: GoldMarketStatus, now: Long) {
        if (!_uiState.value.settings.sessionBriefingsEnabled || status.isClosed) return
        val eatCal = java.util.Calendar.getInstance(java.util.TimeZone.getTimeZone("Indian/Antananarivo")).apply {
            timeInMillis = now
        }
        val minOfDay = eatCal.get(java.util.Calendar.HOUR_OF_DAY) * 60 + eatCal.get(java.util.Calendar.MINUTE)
        val dayKey = status.closureDayKeyEat

        val (slotKey, title) = when (minOfDay) {
            in (10 * 60 + 45)..(10 * 60 + 49) -> "${dayKey}_london" to "Briefing Londres (10h45 EAT)"
            in (15 * 60 + 45)..(15 * 60 + 49) -> "${dayKey}_ny" to "Briefing Overlap / NY (15h45 EAT)"
            else -> return
        }
        if (!notifiedBriefings.add(slotKey)) return

        val syn = _uiState.value.synthesis
        val q = _uiState.value.goldQuote
        val body = buildString {
            q?.let { append("XAUUSD ${String.format(Locale.US, "%,.2f $", it.price)}") }
            syn?.let {
                if (isNotEmpty()) append(" • ")
                append("IA ${it.globalBias.shortFr} (${it.globalConviction}%)")
            }
            if (isEmpty()) append("Session active — ouvrez XauCore pour consulter les niveaux et annonces.")
        }
        DesktopNotifier.notify(title = title, body = body, soundEnabled = _uiState.value.settings.soundEnabled)
    }

    private fun mergeCalendar(incoming: List<EconomicEvent>, prevById: Map<String, EconomicEvent>) {
        val merged = incoming.map { ev ->
            val old = prevById[ev.id]
            val withActual = if (ev.actual.isBlank() && old != null && old.actual.isNotBlank()) {
                ev.copy(actual = old.actual)
            } else ev
            val finalEv = if (old != null && old.isAiAnalyzed && !withActual.isAiAnalyzed) {
                withActual.copy(
                    aiBias = old.aiBias,
                    aiConviction = old.aiConviction,
                    aiSummaryFr = old.aiSummaryFr,
                    aiScenarioFr = old.aiScenarioFr,
                    isAiAnalyzed = true
                )
            } else withActual
            if (_uiState.value.settings.macroAlertsEnabled &&
                old != null && old.actual.isBlank() && finalEv.actual.isNotBlank() &&
                notifiedEventIds.add("act_${finalEv.id}")
            ) {
                DesktopNotifier.notify(
                    title = "Actuel publié : ${finalEv.country} ${finalEv.title}",
                    body = "Actuel : ${finalEv.actual} | Prév : ${finalEv.forecast.ifBlank { "N/D" }}",
                    soundEnabled = _uiState.value.settings.soundEnabled
                )
            }
            finalEv
        }
        val combined = (merged + _uiState.value.calendarEvents.filter { old -> merged.none { it.id == old.id } })
            .sortedBy { it.scheduledAtEpochMs }
        _uiState.value = _uiState.value.copy(calendarEvents = combined)
    }

    fun refreshAll(forceSynthesis: Boolean = false) {
        if (refreshJob?.isActive == true) return
        refreshJob = scope.launch {
            _uiState.value = _uiState.value.copy(isRefreshing = true, errorMessage = null, statusText = "Mise à jour des flux...")
            try {
                val now = System.currentTimeMillis()
                val calRes = client.fetchEconomicCalendar(sniperMode = false)
                val status = GoldMarketHours.status(now, calRes.events.ifEmpty { _uiState.value.calendarEvents })
                val prevCal = _uiState.value.calendarEvents.associateBy { it.id }
                if (calRes.events.isNotEmpty()) mergeCalendar(calRes.events, prevCal)

                if (status.isClosed) {
                    val closedHealth = _uiState.value.sourceHealth.filter { it.sourceId != calRes.health.sourceId } + calRes.health
                    _uiState.value = _uiState.value.copy(
                        marketStatus = status,
                        sourceHealth = closedHealth,
                        lastRefreshMs = System.currentTimeMillis(),
                        isFromLocalCache = _uiState.value.goldQuote != null,
                        statusText = "Marché fermé (${status.shortReasonFr}) • IA en pause"
                    )
                    updateTrayTooltip()
                    persistSnapshot()
                    if (lastClosedNoticeDay != status.closureDayKeyEat) {
                        lastClosedNoticeDay = status.closureDayKeyEat
                        DesktopNotifier.notify(
                            title = "Marché de l'or fermé (${status.shortReasonFr})",
                            body = status.detailFr,
                            soundEnabled = _uiState.value.settings.soundEnabled
                        )
                    }
                    notifyReopenReminderIfDue(status, now)
                    return@launch
                }

                // Parallel fetch: Quote + Macro + RSS sources
                val disabled = _uiState.value.settings.disabledSourceIds
                val enabledRss = NewsSourceCatalog.rssNewsSources.filter { it.id !in disabled }

                val (quoteRes, macroRes, feedResults) = coroutineScope {
                    val q = async { client.fetchGoldReferenceQuote() }
                    val m = async { client.fetchMacroConfluence(includeKeyLevels = true, cachedKeyLevels = _uiState.value.confluence?.keyLevels) }
                    val f = enabledRss.map { src -> async { client.fetchNewsSource(src) } }.awaitAll()
                    Triple(q.await(), m.await(), f)
                }

                quoteRes.quote?.let { evaluatePriceAlerts(it, macroRes) }

                val healthList = buildList {
                    add(quoteRes.health)
                    add(calRes.health)
                    addAll(feedResults.map { it.health })
                    NewsSourceCatalog.rssNewsSources.filter { it.id in disabled }.forEach { src ->
                        add(SourceHealth(src.id, src.name, src.domain, src.category, SourceAvailability.DISABLED, 0, now))
                    }
                }

                val existingById = _uiState.value.articles.associateBy { it.id }
                val rawNewItems = feedResults.flatMap { it.items }
                    .distinctBy { it.id }
                    .sortedByDescending { it.publishedAtEpochMs }
                    .take(25)

                var articles = (rawNewItems.map { item ->
                    existingById[item.id] ?: NewsArticle(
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
                        economicReasonFr = "Analyse IA en attente (configurez votre clé Gemini dans Réglages).",
                        horizon = com.example.model.ScalpingHorizon.INTRADAY,
                        macroFactors = emptyList(),
                        impactScore = 5,
                        isAnalyzed = false
                    )
                } + _uiState.value.articles.filter { old -> rawNewItems.none { it.id == old.id } })
                    .sortedByDescending { it.publishedAtEpochMs }
                    .take(40)

                _uiState.value = _uiState.value.copy(
                    goldQuote = quoteRes.quote ?: _uiState.value.goldQuote,
                    confluence = macroRes,
                    articles = articles,
                    sourceHealth = healthList,
                    marketStatus = status,
                    lastRefreshMs = System.currentTimeMillis(),
                    isFromLocalCache = false
                )
                updateTrayTooltip()

                val apiKey = _uiState.value.settings.geminiApiKey.trim()
                var aiError: String? = null
                if (apiKey.isNotEmpty()) {
                    val toAnalyze = rawNewItems.filter { item ->
                        existingById[item.id]?.isAnalyzed != true
                    }.take(8)
                    if (toAnalyze.isNotEmpty()) {
                        _uiState.value = _uiState.value.copy(statusText = "Analyse IA Gemini (${toAnalyze.size} dépêches)...")
                        runCatching { analyzer.analyzeBatch(toAnalyze, apiKey) }
                            .onSuccess { outputs ->
                                val outMap = outputs.associateBy { it.id }
                                articles = articles.map { art ->
                                    val a = outMap[art.id] ?: return@map art
                                    val updated = art.copy(
                                        summaryFr = a.summaryFr.ifBlank { art.summaryFr },
                                        bias = a.bias,
                                        conviction = a.conviction,
                                        economicReasonFr = a.economicReasonFr,
                                        horizon = a.horizon,
                                        macroFactors = a.macroFactors,
                                        impactScore = a.impactScore,
                                        isAnalyzed = true,
                                        analysisError = null
                                    )
                                    if (_uiState.value.settings.highImpactNewsAlertsEnabled &&
                                        updated.impactScore >= 8 &&
                                        notifiedNewsIds.add(updated.id)
                                    ) {
                                        DesktopNotifier.notify(
                                            title = "News majeure ${updated.bias.shortFr} (${updated.impactScore}/10)",
                                            body = updated.summaryFr,
                                            soundEnabled = _uiState.value.settings.soundEnabled
                                        )
                                    }
                                    updated
                                }
                                _uiState.value = _uiState.value.copy(articles = articles)
                            }
                            .onFailure { aiError = it.message }
                    }

                    val shouldSynthesize = forceSynthesis || _uiState.value.synthesis == null ||
                        (System.currentTimeMillis() - (_uiState.value.synthesis?.generatedAtEpochMs ?: 0L)) > 10 * 60_000L
                    if (shouldSynthesize && articles.any { it.isAnalyzed }) {
                        _uiState.value = _uiState.value.copy(statusText = "Synthèse macro XAUUSD...")
                        val upcoming = _uiState.value.calendarEvents.filter { it.scheduledAtEpochMs >= System.currentTimeMillis() - 3_600_000L }
                        runCatching {
                            analyzer.synthesizeSession(articles, upcoming, _uiState.value.goldQuote, macroRes, apiKey)
                        }.onSuccess { syn ->
                            _uiState.value = _uiState.value.copy(synthesis = syn)
                        }.onFailure { if (aiError == null) aiError = it.message }
                    }
                }

                _uiState.value = _uiState.value.copy(
                    errorMessage = aiError,
                    statusText = if (aiError != null) "Flux actualisés (avertissement IA)" else "Données temps réel à jour"
                )
                persistSnapshot()
            } catch (e: Exception) {
                _uiState.value = _uiState.value.copy(
                    errorMessage = e.message ?: "Erreur réseau",
                    statusText = "Erreur de synchronisation"
                )
            } finally {
                _uiState.value = _uiState.value.copy(isRefreshing = false)
            }
        }
    }

    fun refreshCalendarOnly() {
        scope.launch {
            _uiState.value = _uiState.value.copy(statusText = "Actualisation du calendrier...")
            val prev = _uiState.value.calendarEvents.associateBy { it.id }
            val res = client.fetchEconomicCalendar(sniperMode = false)
            if (res.events.isNotEmpty()) mergeCalendar(res.events, prev)
            _uiState.value = _uiState.value.copy(
                sourceHealth = _uiState.value.sourceHealth.filter { it.sourceId != res.health.sourceId } + res.health,
                statusText = res.health.errorMessage ?: "Calendrier mis à jour"
            )
            persistSnapshot()
        }
    }

    fun analyzeCalendarEvent(eventId: String) {
        val ev = _uiState.value.calendarEvents.firstOrNull { it.id == eventId } ?: return
        val apiKey = _uiState.value.settings.geminiApiKey.trim()
        if (apiKey.isEmpty()) {
            _uiState.value = _uiState.value.copy(errorMessage = "Configurez votre clé API Gemini dans Réglages.")
            return
        }
        if (eventId in _uiState.value.analyzingEventIds) return

        scope.launch {
            _uiState.value = _uiState.value.copy(analyzingEventIds = _uiState.value.analyzingEventIds + eventId, errorMessage = null)
            runCatching {
                analyzer.analyzeEventScenario(ev, _uiState.value.goldQuote, _uiState.value.confluence, apiKey)
            }.onSuccess { out ->
                val updated = _uiState.value.calendarEvents.map { cur ->
                    if (cur.id == eventId) {
                        cur.copy(
                            aiBias = out.bias,
                            aiConviction = out.conviction,
                            aiSummaryFr = out.summaryFr,
                            aiScenarioFr = out.scenarioFr,
                            isAiAnalyzed = true
                        )
                    } else cur
                }
                _uiState.value = _uiState.value.copy(calendarEvents = updated)
                persistSnapshot()
            }.onFailure { err ->
                _uiState.value = _uiState.value.copy(errorMessage = err.message ?: "Erreur analyse IA")
            }
            _uiState.value = _uiState.value.copy(analyzingEventIds = _uiState.value.analyzingEventIds - eventId)
        }
    }

    private suspend fun refreshSpotAndMacro(includeLevels: Boolean) {
        val quoteRes = client.fetchGoldReferenceQuote()
        val macro = if (includeLevels || _uiState.value.confluence == null) {
            runCatching {
                client.fetchMacroConfluence(includeKeyLevels = includeLevels, cachedKeyLevels = _uiState.value.confluence?.keyLevels)
            }.getOrNull() ?: _uiState.value.confluence
        } else _uiState.value.confluence

        quoteRes.quote?.let { q ->
            if (macro != null) evaluatePriceAlerts(q, macro)
            _uiState.value = _uiState.value.copy(
                goldQuote = q,
                confluence = macro ?: _uiState.value.confluence,
                lastRefreshMs = System.currentTimeMillis(),
                isFromLocalCache = false
            )
            updateTrayTooltip()
        }
    }

    private fun evaluatePriceAlerts(quote: GoldSpotQuote, macro: MacroConfluenceSnapshot) {
        val s = _uiState.value.settings
        val now = System.currentTimeMillis()
        val price = quote.price

        // Abnormal spread alert (5-min cooldown)
        val spread = quote.spreadUsd
        if (s.spreadAlertsEnabled && spread != null && spread >= s.spreadAlertThresholdUsd && now - lastSpreadMs >= 5 * 60_000L) {
            lastSpreadMs = now
            DesktopNotifier.notify(
                title = "Spread anormal XAUUSD : ${String.format(Locale.US, "%.2f $", spread)}",
                body = "Au-dessus de votre seuil (${String.format(Locale.US, "%.2f $", s.spreadAlertThresholdUsd)}). Prudence sur l'exécution.",
                soundEnabled = s.soundEnabled,
                isWarning = true
            )
        }

        // 2-min volatility spike alert (3-min cooldown)
        priceWindow.addLast(now to price)
        while (priceWindow.isNotEmpty() && now - priceWindow.first().first > 120_000L) {
            priceWindow.removeFirst()
        }
        if (s.spikeAlertsEnabled && priceWindow.size >= 2 && now - lastSpikeMs >= 3 * 60_000L) {
            val minP = priceWindow.minOf { it.second }
            val maxP = priceWindow.maxOf { it.second }
            val move = maxP - minP
            if (move >= s.spikeAlertThresholdUsd) {
                lastSpikeMs = now
                val dir = if (price - priceWindow.first().second >= 0) "Hausse" else "Baisse"
                DesktopNotifier.notify(
                    title = "Spike volatilité Or : ${String.format(Locale.US, "%.2f $", move)}",
                    body = "$dir rapide en < 2 min • Spot ${String.format(Locale.US, "%,.2f $", price)}",
                    soundEnabled = s.soundEnabled,
                    isWarning = true
                )
            }
        }

        // Level break alerts (PDH / PDL / Asian range)
        if (s.levelBreakAlertsEnabled) {
            val lvl = macro.keyLevels
            val dayKey = _uiState.value.marketStatus.closureDayKeyEat
            fun check(tag: String, label: String, cond: Boolean) {
                if (cond && notifiedLevelBreaks.add("${dayKey}_$tag")) {
                    DesktopNotifier.notify(
                        title = "Cassure $label",
                        body = "XAUUSD Spot à ${String.format(Locale.US, "%,.2f $", price)}",
                        soundEnabled = s.soundEnabled
                    )
                }
            }
            lvl?.previousDayHigh?.let { check("PDH", "PDH (${String.format(Locale.US, "%.2f", it)})", price > it) }
            lvl?.previousDayLow?.let { check("PDL", "PDL (${String.format(Locale.US, "%.2f", it)})", price < it) }
            lvl?.asianRangeHigh?.let { if (lvl.asianSessionComplete) check("AH", "Asie High (${String.format(Locale.US, "%.2f", it)})", price > it) }
            lvl?.asianRangeLow?.let { if (lvl.asianSessionComplete) check("AL", "Asie Low (${String.format(Locale.US, "%.2f", it)})", price < it) }
        }

        // Custom price target alert
        val target = s.customAlertPrice
        if (target != null && customTargetFiredFor != target) {
            val hit = if (s.customAlertAbove) price >= target else price <= target
            if (hit) {
                customTargetFiredFor = target
                DesktopNotifier.notify(
                    title = "Prix cible XAUUSD atteint",
                    body = "Spot ${String.format(Locale.US, "%,.2f $", price)} (cible ${String.format(Locale.US, "%.2f $", target)})",
                    soundEnabled = s.soundEnabled
                )
            }
        }
    }

    private fun notifyReopenReminderIfDue(status: GoldMarketStatus, now: Long) {
        if (!_uiState.value.settings.reopenAlertsEnabled) return
        val reopenMs = status.reopenEpochMs ?: return
        val delta = reopenMs - now
        if (delta in 1..15 * 60_000L && now - lastReopenNoticeMs > 60 * 60_000L) {
            lastReopenNoticeMs = now
            DesktopNotifier.notify(
                title = "Réouverture XAUUSD dans ${delta / 60_000L + 1} min",
                body = "Le marché de l'or reprend à ${status.reopenLabelEat}.",
                soundEnabled = _uiState.value.settings.soundEnabled
            )
        }
    }

    fun updateSettings(transform: (DesktopSettings) -> DesktopSettings) {
        storage.updateSettings { prev ->
            val next = transform(prev)
            if (next.customAlertPrice != prev.customAlertPrice) customTargetFiredFor = null
            next
        }
    }

    fun toggleEcoMode4G() {
        updateSettings { it.copy(ecoMode4G = !it.ecoMode4G) }
    }

    fun resetDataUsage() = DesktopDataUsageTracker.reset()

    fun clearCacheAndRefresh() {
        storage.clearHttpValidators()
        storage.clearSnapshot()
        refreshAll(forceSynthesis = true)
    }

    fun dismissError() {
        _uiState.value = _uiState.value.copy(errorMessage = null)
    }

    fun dispose() {
        persistSnapshot(sync = true)
        scope.cancel()
        DesktopNotifier.uninstallTray()
        DesktopNotifier.releaseInstanceLock()
    }
}
