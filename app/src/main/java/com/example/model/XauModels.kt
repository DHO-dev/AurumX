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
        name = "Calendrier Économique (ForexFactory / FairEconomy)",
        domain = "nfs.faireconomy.media",
        feedUrl = "https://nfs.faireconomy.media/ff_calendar_thisweek.json",
        category = SourceCategory.MACRO_CALENDAR,
        descriptionFr = "Événements macro hebdomadaires filtrés USD et banques centrales majeures.",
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
    val aiContextHash: String = ""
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
    val sourceHash: String
)

data class GoldSpotQuote(
    val symbol: String,
    val price: Double,
    val changePercent: Double,
    val updatedAtEpochMs: Long,
    val sourceName: String
)
