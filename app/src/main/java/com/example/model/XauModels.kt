package com.example.model

enum class DirectionalBias(val labelFr: String, val shortFr: String) {
    HAUSSIER("Haussier XAU", "HAUSSIER"),
    BAISSIER("Baissier XAU", "BAISSIER"),
    NEUTRE("Neutre / Range", "NEUTRE");

    companion object {
        fun fromRaw(raw: String?): DirectionalBias {
            return when (raw?.trim()?.uppercase()) {
                "HAUSSIER", "BULLISH" -> HAUSSIER
                "BAISSIER", "BEARISH" -> BAISSIER
                else -> NEUTRE
            }
        }
    }
}

enum class ScalpingHorizon(val labelFr: String) {
    TRES_COURT_TERME("Scalp 5–30 min"),
    INTRADAY("Intraday 1–4 h"),
    COURT_TERME("Court terme 24–48 h");

    companion object {
        fun fromRaw(raw: String?): ScalpingHorizon {
            return when (raw?.trim()?.uppercase()) {
                "TRES_COURT_TERME", "SCALP", "IMMEDIATE" -> TRES_COURT_TERME
                "INTRADAY", "SESSION" -> INTRADAY
                "COURT_TERME", "SHORT_TERM" -> COURT_TERME
                else -> INTRADAY
            }
        }
    }
}

enum class MacroFactor(val labelFr: String, val shortTag: String) {
    TAUX_DIRECTEURS("Taux directeurs", "Taux"),
    INFLATION("Inflation (CPI/PCE)", "Inflation"),
    USD_DXY("Dollar US (DXY)", "USD / DXY"),
    RENDEMENTS_REELS("Rendements réels US10Y", "Rendements"),
    GEOPOLITIQUE("Tensions géopolitiques", "Géopolitique"),
    BANQUES_CENTRALES("Banques centrales", "Banques Cent."),
    DONNEES_ECO("Données économiques", "Macro Éco");

    companion object {
        fun fromRaw(raw: String?): MacroFactor? {
            return when (raw?.trim()?.uppercase()) {
                "TAUX_DIRECTEURS", "RATES", "INTEREST_RATES" -> TAUX_DIRECTEURS
                "INFLATION", "CPI", "PCE" -> INFLATION
                "USD_DXY", "USD", "DXY" -> USD_DXY
                "RENDEMENTS_REELS", "REAL_YIELDS", "YIELDS" -> RENDEMENTS_REELS
                "GEOPOLITIQUE", "GEOPOLITICS" -> GEOPOLITIQUE
                "BANQUES_CENTRALES", "CENTRAL_BANKS" -> BANQUES_CENTRALES
                "DONNEES_ECO", "ECONOMIC_DATA", "MACRO" -> DONNEES_ECO
                else -> null
            }
        }
    }
}

enum class SourceCategory(val labelFr: String) {
    MARKET_WIRE("Flux marchés & matières premières"),
    CENTRAL_BANK("Institution / Banque centrale"),
    MACRO_CALENDAR("Calendrier économique"),
    PRICE_FEED("Cotation référence Or")
}

data class NewsSourceDefinition(
    val id: String,
    val name: String,
    val domain: String,
    val feedUrl: String,
    val category: SourceCategory,
    val descriptionFr: String,
    val isRssNews: Boolean = true
)

object NewsSourceCatalog {
    val rssNewsSources: List<NewsSourceDefinition> = listOf(
        NewsSourceDefinition(
            id = "yahoo_gold",
            name = "Yahoo Finance (GC=F, DXY, US10Y)",
            domain = "feeds.finance.yahoo.com",
            feedUrl = "https://feeds.finance.yahoo.com/rss/2.0/headline?s=GC=F,DX-Y.NYB,%5ETNX&region=US&lang=en-US",
            category = SourceCategory.MARKET_WIRE,
            descriptionFr = "Dépêches liées directement aux futures Or (GC=F), Dollar Index (DXY) et taux US 10 ans."
        ),
        NewsSourceDefinition(
            id = "fed_press",
            name = "Réserve Fédérale (Fed)",
            domain = "federalreserve.gov",
            feedUrl = "https://www.federalreserve.gov/feeds/press_all.xml",
            category = SourceCategory.CENTRAL_BANK,
            descriptionFr = "Communiqués officiels du FOMC et décisions monétaires américaines."
        ),
        NewsSourceDefinition(
            id = "cnbc_economy",
            name = "CNBC Économie US",
            domain = "cnbc.com",
            feedUrl = "https://search.cnbc.com/rs/search/combinedcms/view.xml?partnerId=wrss01&id=20910258",
            category = SourceCategory.MARKET_WIRE,
            descriptionFr = "Actualités macroéconomiques US : inflation, emploi, PIB, politique monétaire."
        ),
        NewsSourceDefinition(
            id = "cnbc_markets",
            name = "CNBC Marchés & Matières Premières",
            domain = "cnbc.com",
            feedUrl = "https://search.cnbc.com/rs/search/combinedcms/view.xml?partnerId=wrss01&id=10000664",
            category = SourceCategory.MARKET_WIRE,
            descriptionFr = "Flux marchés financiers, rendements obligataires et métaux précieux."
        ),
        NewsSourceDefinition(
            id = "fxstreet",
            name = "FXStreet (Forex & XAUUSD)",
            domain = "fxstreet.com",
            feedUrl = "https://www.fxstreet.com/rss/news",
            category = SourceCategory.MARKET_WIRE,
            descriptionFr = "Flux temps réel Forex, XAUUSD, banques centrales et réactions de marché."
        ),
        NewsSourceDefinition(
            id = "investing_commodities",
            name = "Investing.com Matières Premières",
            domain = "investing.com",
            feedUrl = "https://www.investing.com/rss/news_14.rss",
            category = SourceCategory.MARKET_WIRE,
            descriptionFr = "Dépêches or spot, métaux précieux et demande physique / ETF."
        )
    )

    val calendarSource = NewsSourceDefinition(
        id = "ff_calendar",
        name = "Calendrier Économique (Trading Economics / BiQuote)",
        domain = "economic-calendar.tradingview.com",
        feedUrl = "https://economic-calendar.tradingview.com/events",
        category = SourceCategory.MACRO_CALENDAR,
        descriptionFr = "Actuel, Prévision, Précédent, Révisions et source officielle temps réel (repli BiQuote & ForexFactory).",
        isRssNews = false
    )

    val goldQuoteSource = NewsSourceDefinition(
        id = "yahoo_quote",
        name = "Cotation Spot XAUUSD (Swissquote / GoldPrice)",
        domain = "forex-data-feed.swissquote.com",
        feedUrl = "https://forex-data-feed.swissquote.com/public-quotes/bboquotes/instrument/XAU/USD",
        category = SourceCategory.PRICE_FEED,
        descriptionFr = "Cotation Spot XAUUSD en temps réel (flux broker Swissquote avec repli GoldPrice.org / Gold-API).",
        isRssNews = false
    )

    val allSources: List<NewsSourceDefinition> = rssNewsSources + calendarSource + goldQuoteSource
}

enum class SourceAvailability(val labelFr: String) {
    ONLINE("Opérationnelle"),
    UNAVAILABLE("Indisponible"),
    DISABLED("Désactivée")
}

data class SourceHealth(
    val sourceId: String,
    val sourceName: String,
    val domain: String,
    val category: SourceCategory,
    val availability: SourceAvailability,
    val itemCount: Int,
    val lastCheckedEpochMs: Long,
    val errorMessage: String? = null
)

data class RawNewsItem(
    val id: String,
    val title: String,
    val snippet: String,
    val sourceId: String,
    val sourceName: String,
    val url: String,
    val publishedAtEpochMs: Long
)

data class NewsArticle(
    val id: String,
    val title: String,
    val rawSnippet: String,
    val sourceId: String,
    val sourceName: String,
    val url: String,
    val publishedAtEpochMs: Long,
    val fetchedAtEpochMs: Long,
    val summaryFr: String,
    val bias: DirectionalBias,
    val conviction: Int,
    val economicReasonFr: String,
    val horizon: ScalpingHorizon,
    val macroFactors: List<MacroFactor>,
    val impactScore: Int,
    val isAnalyzed: Boolean,
    val analysisError: String? = null
)

enum class EventImpact(val labelFr: String, val rank: Int) {
    HIGH("Fort", 3),
    MEDIUM("Moyen", 2),
    LOW("Faible", 1);

    companion object {
        fun fromRaw(raw: String?): EventImpact {
            return when (raw?.trim()?.lowercase()) {
                "high", "fort" -> HIGH
                "medium", "moyen" -> MEDIUM
                else -> LOW
            }
        }
    }
}

data class EconomicEvent(
    val id: String,
    val title: String,
    val country: String,
    val impact: EventImpact,
    val scheduledAtEpochMs: Long,
    val forecast: String,
    val previous: String,
    val actual: String,
    val aiBias: DirectionalBias? = null,
    val aiConviction: Int = 0,
    val aiSummaryFr: String = "",
    val aiScenarioFr: String = "",
    val isAiAnalyzed: Boolean = false,
    val aiContextHash: String = "",
    val revisedPrevious: String = "",
    val period: String = "",
    val source: String = "",
    val sourceUrl: String = "",
    val description: String = "",
    val category: String = "",
    val feedProvider: String = "",
    val updatedAtEpochMs: Long = 0L
)

data class MacroDriverStatus(
    val factor: MacroFactor,
    val bias: DirectionalBias,
    val noteFr: String
)

data class SessionSynthesis(
    val globalBias: DirectionalBias,
    val globalConviction: Int,
    val sessionHeadlineFr: String,
    val sessionBriefFr: String,
    val drivers: List<MacroDriverStatus>,
    val scalpingRiskAlertFr: String,
    val generatedAtEpochMs: Long,
    val analyzedArticleCount: Int,
    val sourceHash: String,
    val scalpingBias: DirectionalBias = globalBias,
    val scalpingConviction: Int = globalConviction,
    val scalpingBriefFr: String = "",
    val intradayBias: DirectionalBias = globalBias,
    val intradayConviction: Int = globalConviction,
    val intradayBriefFr: String = ""
)

data class GoldSpotQuote(
    val symbol: String,
    val price: Double,
    val changePercent: Double,
    val updatedAtEpochMs: Long,
    val sourceName: String,
    val bid: Double? = null,
    val ask: Double? = null
) {
    val spreadUsd: Double?
        get() = if (bid != null && ask != null && ask >= bid) ask - bid else null

    /** Points for XAUUSD 2-decimal quotation (0.10 USD = 10 points). */
    val spreadPoints: Int?
        get() = spreadUsd?.let { kotlin.math.round(it * 100.0).toInt() }
}

data class MacroQuote(
    val symbol: String,
    val labelFr: String,
    val value: Double,
    val changePercent: Double,
    val unitSuffix: String = "",
    val updatedAtEpochMs: Long,
    val sourceName: String
)

data class PriceBarPoint(
    val timestampMs: Long,
    val close: Double,
    val high: Double,
    val low: Double
)

data class DailyPivotLevels(
    val pp: Double,
    val r1: Double,
    val r2: Double,
    val s1: Double,
    val s2: Double
)

data class KeyMarketLevels(
    val todayOpen: Double? = null,
    val previousDayHigh: Double? = null,
    val previousDayLow: Double? = null,
    val asianRangeHigh: Double? = null,
    val asianRangeLow: Double? = null,
    val asianSessionComplete: Boolean = false,
    val updatedAtEpochMs: Long = 0L,
    val sourceName: String = "",
    val intradayBars: List<PriceBarPoint> = emptyList(),
    val previousDayClose: Double? = null,
    val todayHigh: Double? = null,
    val todayLow: Double? = null,
    val adrUsd: Double? = null
) {
    val hasAnyLevel: Boolean
        get() = todayOpen != null || previousDayHigh != null || previousDayLow != null ||
            asianRangeHigh != null || asianRangeLow != null

    val dailyPivots: DailyPivotLevels?
        get() {
            val h = previousDayHigh ?: return null
            val l = previousDayLow ?: return null
            val c = previousDayClose ?: ((h + l) / 2.0)
            val pp = (h + l + c) / 3.0
            val r1 = (2.0 * pp) - l
            val s1 = (2.0 * pp) - h
            val range = h - l
            return DailyPivotLevels(
                pp = pp,
                r1 = r1,
                r2 = pp + range,
                s1 = s1,
                s2 = pp - range
            )
        }

    val todayRangeUsd: Double?
        get() {
            val h = todayHigh ?: return null
            val l = todayLow ?: return null
            return if (h >= l) h - l else null
        }

    val adrConsumedPercent: Int?
        get() {
            val adr = adrUsd?.takeIf { it > 0.0 } ?: return null
            val cur = todayRangeUsd ?: return null
            return kotlin.math.round((cur / adr) * 100.0).toInt().coerceAtLeast(0)
        }
}

data class MacroConfluenceSnapshot(
    val dxy: MacroQuote? = null,
    val us10y: MacroQuote? = null,
    val xagUsd: MacroQuote? = null,
    val vix: MacroQuote? = null,
    val goldSilverRatio: Double? = null,
    val keyLevels: KeyMarketLevels? = null,
    val updatedAtEpochMs: Long = System.currentTimeMillis()
)

data class ConfluenceSignal(
    val label: String,
    val valueLabel: String,
    val bias: DirectionalBias
)

data class ConfluenceScore(
    val dominantBias: DirectionalBias,
    val scorePercent: Int,
    val alignedCount: Int,
    val totalCount: Int,
    val verdictFr: String,
    val signals: List<ConfluenceSignal>
)

object XauConfluenceCalculator {
    fun evaluate(
        synthesis: SessionSynthesis?,
        goldQuote: GoldSpotQuote?,
        confluence: MacroConfluenceSnapshot?
    ): ConfluenceScore? {
        val signals = mutableListOf<ConfluenceSignal>()

        if (synthesis != null) {
            signals.add(
                ConfluenceSignal(
                    label = "IA Global",
                    valueLabel = synthesis.globalBias.shortFr,
                    bias = synthesis.globalBias
                )
            )
            signals.add(
                ConfluenceSignal(
                    label = "IA Scalp",
                    valueLabel = synthesis.scalpingBias.shortFr,
                    bias = synthesis.scalpingBias
                )
            )
        }

        confluence?.dxy?.let { dxy ->
            val bias = when {
                dxy.changePercent <= -0.05 -> DirectionalBias.HAUSSIER
                dxy.changePercent >= 0.05 -> DirectionalBias.BAISSIER
                else -> DirectionalBias.NEUTRE
            }
            val sign = if (dxy.changePercent >= 0) "+" else ""
            signals.add(
                ConfluenceSignal(
                    label = "DXY",
                    valueLabel = "$sign${String.format(java.util.Locale.US, "%.2f%%", dxy.changePercent)}",
                    bias = bias
                )
            )
        }

        confluence?.us10y?.let { y ->
            val bias = when {
                y.changePercent <= -0.25 -> DirectionalBias.HAUSSIER
                y.changePercent >= 0.25 -> DirectionalBias.BAISSIER
                else -> DirectionalBias.NEUTRE
            }
            val sign = if (y.changePercent >= 0) "+" else ""
            signals.add(
                ConfluenceSignal(
                    label = "US10Y",
                    valueLabel = "$sign${String.format(java.util.Locale.US, "%.2f%%", y.changePercent)}",
                    bias = bias
                )
            )
        }

        // XAGUSD (Silver) moves positively with XAUUSD in precious-metals flows
        confluence?.xagUsd?.let { ag ->
            val bias = when {
                ag.changePercent >= 0.35 -> DirectionalBias.HAUSSIER
                ag.changePercent <= -0.35 -> DirectionalBias.BAISSIER
                else -> DirectionalBias.NEUTRE
            }
            val sign = if (ag.changePercent >= 0) "+" else ""
            signals.add(
                ConfluenceSignal(
                    label = "XAG",
                    valueLabel = "$sign${String.format(java.util.Locale.US, "%.2f%%", ag.changePercent)}",
                    bias = bias
                )
            )
        }

        // Elevated/spiking VIX supports safe-haven Gold demand
        confluence?.vix?.let { vix ->
            val bias = when {
                vix.changePercent >= 3.0 -> DirectionalBias.HAUSSIER
                vix.changePercent <= -3.0 -> DirectionalBias.BAISSIER
                else -> DirectionalBias.NEUTRE
            }
            val sign = if (vix.changePercent >= 0) "+" else ""
            signals.add(
                ConfluenceSignal(
                    label = "VIX",
                    valueLabel = "$sign${String.format(java.util.Locale.US, "%.1f%%", vix.changePercent)}",
                    bias = bias
                )
            )
        }

        val spot = goldQuote?.price
        val lvl = confluence?.keyLevels
        if (spot != null && lvl != null) {
            val (levelBias, levelLabel) = when {
                lvl.previousDayHigh != null && spot > lvl.previousDayHigh ->
                    DirectionalBias.HAUSSIER to "> PDH"
                lvl.previousDayLow != null && spot < lvl.previousDayLow ->
                    DirectionalBias.BAISSIER to "< PDL"
                lvl.todayOpen != null && spot > lvl.todayOpen * 1.0005 ->
                    DirectionalBias.HAUSSIER to "> Open"
                lvl.todayOpen != null && spot < lvl.todayOpen * 0.9995 ->
                    DirectionalBias.BAISSIER to "< Open"
                else -> DirectionalBias.NEUTRE to "Range"
            }
            signals.add(
                ConfluenceSignal(
                    label = "Structure",
                    valueLabel = levelLabel,
                    bias = levelBias
                )
            )
        }

        if (signals.size < 2) return null

        val bullCount = signals.count { it.bias == DirectionalBias.HAUSSIER }
        val bearCount = signals.count { it.bias == DirectionalBias.BAISSIER }
        val total = signals.size

        val (dominant, aligned) = when {
            bullCount > bearCount -> DirectionalBias.HAUSSIER to bullCount
            bearCount > bullCount -> DirectionalBias.BAISSIER to bearCount
            else -> DirectionalBias.NEUTRE to maxOf(bullCount, bearCount)
        }

        val pct = kotlin.math.round((aligned.toFloat() / total.toFloat()) * 100f).toInt().coerceIn(0, 100)
        val verdict = when {
            dominant == DirectionalBias.NEUTRE -> "Signaux partagés — attendre confirmation"
            pct >= 80 -> "Confluence forte ${dominant.shortFr.lowercase()}"
            pct >= 60 -> "Alignement modéré ${dominant.shortFr.lowercase()}"
            else -> "Confluence faible — prudence scalping"
        }

        return ConfluenceScore(
            dominantBias = dominant,
            scorePercent = pct,
            alignedCount = aligned,
            totalCount = total,
            verdictFr = verdict,
            signals = signals
        )
    }
}

enum class ForexSessionType(
    val labelFr: String,
    val shortLabelFr: String,
    val hoursLabelFr: String,
    val volatilityLabelFr: String,
    val isHighLiquidity: Boolean
) {
    ASIE("Session Asie", "Asie", "03h–10h EAT", "Liquidité modérée", false),
    LONDRES("Session Londres", "Londres", "10h–16h EAT", "Volatilité élevée", true),
    LONDRES_NY("Londres + New York", "Overlap", "16h–20h EAT", "Volatilité max", true),
    NEW_YORK("Session New York", "New York", "20h–01h EAT", "Volatilité élevée", true),
    ROLLOVER("Rollover", "Rollover", "01h–03h EAT", "Spread élargi", false),
    FERME("Marché fermé", "Fermé", "Week-end", "Réouv. lun. 01h EAT", false)
}

data class MadagascarClock(
    val hour: Int,
    val minute: Int,
    val second: Int,
    val isWeekendClosed: Boolean
) {
    val fractionalHour: Float
        get() = hour + minute / 60f + second / 3600f

    val formattedHm: String
        get() = String.format(java.util.Locale.US, "%02d:%02d", hour, minute)

    val formattedSec: String
        get() = String.format(java.util.Locale.US, "%02d", second)
}

data class ActiveSessionStatus(
    val type: ForexSessionType,
    val nextChangeInMs: Long,
    val nextSessionLabelFr: String
)

object TradingSessionHelper {
    val MADAGASCAR_TZ: java.util.TimeZone = java.util.TimeZone.getTimeZone("Indian/Antananarivo")

    fun madagascarClock(nowMs: Long = System.currentTimeMillis()): MadagascarClock {
        val mgaCal = java.util.Calendar.getInstance(MADAGASCAR_TZ).apply { timeInMillis = nowMs }
        val utcCal = java.util.Calendar.getInstance(java.util.TimeZone.getTimeZone("UTC")).apply { timeInMillis = nowMs }
        val dowUtc = utcCal.get(java.util.Calendar.DAY_OF_WEEK)
        val hourUtc = utcCal.get(java.util.Calendar.HOUR_OF_DAY)
        val isWeekend = (dowUtc == java.util.Calendar.FRIDAY && hourUtc >= 22) ||
            dowUtc == java.util.Calendar.SATURDAY ||
            (dowUtc == java.util.Calendar.SUNDAY && hourUtc < 22)
        return MadagascarClock(
            hour = mgaCal.get(java.util.Calendar.HOUR_OF_DAY),
            minute = mgaCal.get(java.util.Calendar.MINUTE),
            second = mgaCal.get(java.util.Calendar.SECOND),
            isWeekendClosed = isWeekend
        )
    }

    fun currentStatus(nowMs: Long = System.currentTimeMillis()): ActiveSessionStatus {
        val utc = java.util.TimeZone.getTimeZone("UTC")
        val cal = java.util.Calendar.getInstance(utc).apply { timeInMillis = nowMs }
        val dow = cal.get(java.util.Calendar.DAY_OF_WEEK)
        val hour = cal.get(java.util.Calendar.HOUR_OF_DAY)
        val minute = cal.get(java.util.Calendar.MINUTE)
        val second = cal.get(java.util.Calendar.SECOND)
        val minutesOfDay = hour * 60 + minute

        val isWeekend = (dow == java.util.Calendar.FRIDAY && hour >= 22) ||
            dow == java.util.Calendar.SATURDAY ||
            (dow == java.util.Calendar.SUNDAY && hour < 22)

        if (isWeekend) {
            val target = java.util.Calendar.getInstance(utc).apply {
                timeInMillis = nowMs
                while (get(java.util.Calendar.DAY_OF_WEEK) != java.util.Calendar.SUNDAY) {
                    add(java.util.Calendar.DAY_OF_YEAR, 1)
                }
                set(java.util.Calendar.HOUR_OF_DAY, 22)
                set(java.util.Calendar.MINUTE, 0)
                set(java.util.Calendar.SECOND, 0)
                set(java.util.Calendar.MILLISECOND, 0)
            }
            return ActiveSessionStatus(
                type = ForexSessionType.FERME,
                nextChangeInMs = (target.timeInMillis - nowMs).coerceAtLeast(0L),
                nextSessionLabelFr = "Asie"
            )
        }

        val (type, endHour, nextLabel) = when {
            hour in 0..6 -> Triple(ForexSessionType.ASIE, 7, "Londres")
            hour in 7..12 -> Triple(ForexSessionType.LONDRES, 13, "Londres + NY")
            hour in 13..16 -> Triple(ForexSessionType.LONDRES_NY, 17, "New York")
            hour in 17..21 -> Triple(ForexSessionType.NEW_YORK, 22, "Rollover")
            else -> Triple(ForexSessionType.ROLLOVER, 24, "Asie")
        }

        val remainingSec = ((endHour * 60) - minutesOfDay) * 60L - second
        return ActiveSessionStatus(
            type = type,
            nextChangeInMs = (remainingSec * 1000L).coerceAtLeast(0L),
            nextSessionLabelFr = nextLabel
        )
    }

    fun formatCountdown(durationMs: Long): String {
        val totalMinutes = (durationMs / 60_000L).coerceAtLeast(0L)
        val days = totalMinutes / (60L * 24L)
        val hours = (totalMinutes % (60L * 24L)) / 60L
        val minutes = totalMinutes % 60L
        return when {
            days > 0 -> "${days}j ${hours}h"
            hours > 0 -> "${hours}h ${String.format(java.util.Locale.US, "%02d", minutes)}m"
            totalMinutes > 0 -> "${minutes} min"
            durationMs > 0 -> "< 1 min"
            else -> "En cours"
        }
    }

    fun formatCountdownWithSeconds(durationMs: Long): String {
        val totalSeconds = (durationMs / 1_000L).coerceAtLeast(0L)
        val days = totalSeconds / 86_400L
        val hours = (totalSeconds % 86_400L) / 3_600L
        val minutes = (totalSeconds % 3_600L) / 60L
        val seconds = totalSeconds % 60L
        return when {
            days > 0 -> "${days}j ${hours}h ${String.format(java.util.Locale.US, "%02d", minutes)}m"
            hours > 0 -> String.format(java.util.Locale.US, "%dh %02dm %02ds", hours, minutes, seconds)
            else -> String.format(java.util.Locale.US, "%02dm %02ds", minutes, seconds)
        }
    }
}
