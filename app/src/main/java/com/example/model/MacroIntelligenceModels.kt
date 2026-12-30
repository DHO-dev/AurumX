package com.example.model

import kotlin.math.abs
import kotlin.math.sqrt

enum class MarketRegime(val labelFr: String, val shortFr: String) {
    RISK_ON("Risk-On (Appétit risque)", "RISK-ON"),
    RISK_OFF("Risk-Off (Refuge)", "RISK-OFF"),
    MIXED("Régime Mixte / Transition", "MIXTE")
}

data class MarketRegimeAssessment(
    val regime: MarketRegime,
    val score: Int, // -100 (Risk-Off fort) à +100 (Risk-On fort)
    val summaryFr: String,
    val goldImplicationFr: String,
    val signals: List<String>
)

data class MacroIndicatorPoint(
    val date: String,
    val value: Double
)

enum class MacroIndicatorKey(
    val seriesId: String,
    val titleFr: String,
    val shortLabel: String,
    val unit: String,
    val categoryFr: String
) {
    CPI_YOY("CPIAUCSL", "Inflation CPI US (a/a)", "CPI US", "%", "Inflation"),
    CORE_PCE_YOY("PCEPILFE", "Core PCE Fed (a/a)", "Core PCE", "%", "Inflation"),
    NFP_CHANGE("PAYEMS", "Créations NFP (m/m)", "NFP", "k", "Emploi"),
    UNEMPLOYMENT("UNRATE", "Taux de Chômage US", "Chômage", "%", "Emploi"),
    FED_RATE("DFEDTARU", "Taux Directeur FOMC", "FOMC", "%", "Banque Centrale"),
    REAL_YIELD_10Y("DFII10", "Taux Réel US10Y (TIPS)", "TIPS 10Y", "%", "Taux & Inflation"),
    BREAKEVEN_10Y("T10YIE", "Inflation Attendue 10 ans", "BEI 10Y", "%", "Taux & Inflation"),
    YIELD_CURVE("T10Y2Y", "Spread Taux 10Y - 2Y", "10Y-2Y", "%", "Taux & Inflation")
}

data class MacroIndicatorItem(
    val key: MacroIndicatorKey,
    val currentValue: Double,
    val previousValue: Double?,
    val secondaryValue: Double? = null, // e.g., DFEDTARL lower bound for Fed target range
    val observationDate: String,
    val previousDate: String = "",
    val goldBias: DirectionalBias,
    val noteFr: String,
    val history: List<MacroIndicatorPoint> = emptyList()
) {
    val delta: Double?
        get() = previousValue?.let { currentValue - it }
}

data class CotWeekPoint(
    val reportDate: String,
    val nonCommLong: Long,
    val nonCommShort: Long,
    val commLong: Long,
    val commShort: Long,
    val nonReptLong: Long,
    val nonReptShort: Long,
    val openInterest: Long
) {
    val nonCommNet: Long get() = nonCommLong - nonCommShort
    val commNet: Long get() = commLong - commShort
    val nonReptNet: Long get() = nonReptLong - nonReptShort
    val nonCommNetPctOi: Double
        get() = if (openInterest > 0L) (nonCommNet.toDouble() / openInterest.toDouble()) * 100.0 else 0.0
    val nonCommLongRatioPct: Double
        get() {
            val total = nonCommLong + nonCommShort
            return if (total > 0L) (nonCommLong.toDouble() / total.toDouble()) * 100.0 else 50.0
        }
}

data class CotGoldReport(
    val latest: CotWeekPoint,
    val previous: CotWeekPoint?,
    val history: List<CotWeekPoint>,
    val updatedAtEpochMs: Long,
    val sourceName: String = "CFTC COMEX (088691)"
) {
    val weeklyNetChange: Long?
        get() = previous?.let { latest.nonCommNet - it.nonCommNet }
    val weeklyOiChange: Long?
        get() = previous?.let { latest.openInterest - it.openInterest }
    val sentimentLabelFr: String
        get() = when {
            latest.nonCommNetPctOi >= 40.0 -> "Positionnement très long (risque excès)"
            latest.nonCommNetPctOi >= 20.0 -> "Fonds acheteurs nets solides"
            latest.nonCommNetPctOi >= 0.0 -> "Positionnement légèrement acheteur"
            else -> "Fonds vendeurs nets"
        }
}

data class CurrencyStrengthItem(
    val code: String,
    val nameFr: String,
    val score: Double, // Normalized -100 to +100
    val rawChangePct: Double
)

data class CurrencyStrengthSnapshot(
    val currencies: List<CurrencyStrengthItem>,
    val pairsCount: Int,
    val updatedAtEpochMs: Long,
    val sourceName: String = "TradingView FX"
) {
    val strongest: CurrencyStrengthItem? get() = currencies.firstOrNull()
    val weakest: CurrencyStrengthItem? get() = currencies.lastOrNull()
    val usdStrength: CurrencyStrengthItem? get() = currencies.firstOrNull { it.code == "USD" }
}

data class CrossAssetQuote(
    val symbol: String,
    val label: String,
    val group: String, // "Métaux", "Devises & Taux", "Actions & Vol.", "Énergie"
    val price: Double,
    val changePercent: Double,
    val unit: String = ""
)

data class CrossAssetSnapshot(
    val assets: List<CrossAssetQuote>,
    val updatedAtEpochMs: Long,
    val sourceName: String = "TradingView"
)

data class CorrelationRow(
    val symbol: String,
    val label: String,
    val coefficient: Double, // Pearson r in [-1.0, +1.0]
    val sampleDays: Int,
    val interpretationFr: String
)

data class CorrelationSnapshot(
    val rows: List<CorrelationRow>,
    val updatedAtEpochMs: Long,
    val sourceName: String = "Yahoo Finance (30j)"
)

data class MacroTerminalBundle(
    val indicators: List<MacroIndicatorItem> = emptyList(),
    val indicatorsUpdatedAtMs: Long = 0L,
    val cotGold: CotGoldReport? = null,
    val currencyStrength: CurrencyStrengthSnapshot? = null,
    val crossAssets: CrossAssetSnapshot? = null,
    val correlations: CorrelationSnapshot? = null
) {
    val hasAnyData: Boolean
        get() = indicators.isNotEmpty() || cotGold != null || currencyStrength != null ||
            crossAssets != null || correlations != null
}

object MarketRegimeCalculator {
    fun evaluate(
        confluence: MacroConfluenceSnapshot?,
        crossAssets: CrossAssetSnapshot?
    ): MarketRegimeAssessment? {
        val signals = mutableListOf<String>()
        var score = 0
        var contributors = 0

        val vix = crossAssets?.assets?.firstOrNull { it.symbol == "VIX" }
            ?: confluence?.vix?.let {
                CrossAssetQuote("VIX", "VIX", "Actions & Vol.", it.value, it.changePercent)
            }
        val spx = crossAssets?.assets?.firstOrNull { it.symbol == "SPX" }
        val dxy = crossAssets?.assets?.firstOrNull { it.symbol == "DXY" }
            ?: confluence?.dxy?.let {
                CrossAssetQuote("DXY", "DXY", "Devises & Taux", it.value, it.changePercent)
            }
        val us10y = crossAssets?.assets?.firstOrNull { it.symbol == "US10Y" }
            ?: confluence?.us10y?.let {
                CrossAssetQuote("US10Y", "US10Y", "Devises & Taux", it.value, it.changePercent, "%")
            }
        val xau = crossAssets?.assets?.firstOrNull { it.symbol == "XAUUSD" }
        val oil = crossAssets?.assets?.firstOrNull { it.symbol == "WTI" }

        if (vix != null) {
            contributors++
            when {
                vix.price >= 22.0 || vix.changePercent >= 6.0 -> {
                    score -= 35
                    signals += "VIX élevé (${"%.1f".format(vix.price)}, ${"%+.1f%%".format(vix.changePercent)}) → stress"
                }
                vix.price <= 15.0 && vix.changePercent <= 0.0 -> {
                    score += 30
                    signals += "VIX bas (${"%.1f".format(vix.price)}) → calme"
                }
                else -> {
                    score += if (vix.changePercent < 0) 10 else -10
                    signals += "VIX modéré (${"%.1f".format(vix.price)}, ${"%+.1f%%".format(vix.changePercent)})"
                }
            }
        }

        if (spx != null) {
            contributors++
            when {
                spx.changePercent >= 0.4 -> {
                    score += 30
                    signals += "S&P 500 en hausse (${"%+.2f%%".format(spx.changePercent)})"
                }
                spx.changePercent <= -0.4 -> {
                    score -= 30
                    signals += "S&P 500 en baisse (${"%+.2f%%".format(spx.changePercent)})"
                }
                else -> signals += "S&P 500 stable (${"%+.2f%%".format(spx.changePercent)})"
            }
        }

        if (dxy != null) {
            contributors++
            when {
                dxy.changePercent >= 0.25 -> {
                    score -= 20
                    signals += "Dollar refuge fort (${"%+.2f%%".format(dxy.changePercent)})"
                }
                dxy.changePercent <= -0.25 -> {
                    score += 20
                    signals += "Dollar en repli (${"%+.2f%%".format(dxy.changePercent)})"
                }
                else -> signals += "DXY neutre (${"%+.2f%%".format(dxy.changePercent)})"
            }
        }

        if (us10y != null) {
            contributors++
            if (us10y.changePercent <= -1.0) {
                score -= 15
                signals += "Flux vers obligations US10Y (${"%+.2f%%".format(us10y.changePercent)})"
            } else if (us10y.changePercent >= 1.0) {
                score += 15
                signals += "Taux US10Y en hausse (${"%+.2f%%".format(us10y.changePercent)})"
            }
        }

        if (xau != null && abs(xau.changePercent) >= 0.4) {
            signals += if (xau.changePercent > 0) "Or demandé (${"%+.2f%%".format(xau.changePercent)})"
            else "Or sous pression (${"%+.2f%%".format(xau.changePercent)})"
        }

        if (oil != null && abs(oil.changePercent) >= 1.0) {
            signals += "Pétrole WTI ${"%+.2f%%".format(oil.changePercent)}"
        }

        if (contributors == 0) return null

        val clamped = score.coerceIn(-100, 100)
        return when {
            clamped <= -20 -> MarketRegimeAssessment(
                regime = MarketRegime.RISK_OFF,
                score = clamped,
                summaryFr = "Aversion au risque active : les investisseurs privilégient les valeurs refuges.",
                goldImplicationFr = "Soutien structurel pour XAUUSD si le DXY ne s'envole pas trop.",
                signals = signals
            )
            clamped >= 20 -> MarketRegimeAssessment(
                regime = MarketRegime.RISK_ON,
                score = clamped,
                summaryFr = "Appétit au risque dominant : capitaux orientés actions et actifs cycliques.",
                goldImplicationFr = "Vent contraire possible pour l'or à court terme (surveiller DXY/US10Y).",
                signals = signals
            )
            else -> MarketRegimeAssessment(
                regime = MarketRegime.MIXED,
                score = clamped,
                summaryFr = "Signaux inter-marchés partagés : marché en rotation ou en attente de catalyseur.",
                goldImplicationFr = "Privilégier la réaction autour des niveaux clés (PDH/PDL, Open) et annonces US.",
                signals = signals
            )
        }
    }
}

object CurrencyStrengthCalculator {
    private val currencyNames = mapOf(
        "USD" to "Dollar US",
        "EUR" to "Euro",
        "GBP" to "Livre Sterling",
        "JPY" to "Yen Japonais",
        "CHF" to "Franc Suisse",
        "CAD" to "Dollar Canadien",
        "AUD" to "Dollar Australien",
        "NZD" to "Dollar Néo-Zélandais"
    )

    /**
     * Computes G8 relative currency strength from the 7 USD major pair daily % changes.
     * Pair key format: "EURUSD", "GBPUSD", "USDJPY", "USDCHF", "USDCAD", "AUDUSD", "NZDUSD".
     */
    fun compute(pairChangePct: Map<String, Double>, nowMs: Long): CurrencyStrengthSnapshot? {
        if (pairChangePct.size < 4) return null
        val sums = mutableMapOf<String, Double>()
        val counts = mutableMapOf<String, Int>()

        fun add(code: String, delta: Double) {
            sums[code] = (sums[code] ?: 0.0) + delta
            counts[code] = (counts[code] ?: 0) + 1
        }

        pairChangePct.forEach { (pair, pct) ->
            if (!pct.isFinite() || pair.length != 6) return@forEach
            val base = pair.substring(0, 3).uppercase()
            val quote = pair.substring(3, 6).uppercase()
            if (base in currencyNames && quote in currencyNames) {
                add(base, pct)
                add(quote, -pct)
            }
        }

        val rawAvgs = sums.mapNotNull { (code, total) ->
            val cnt = counts[code] ?: return@mapNotNull null
            if (cnt == 0) null else code to (total / cnt)
        }
        if (rawAvgs.isEmpty()) return null

        val maxAbs = rawAvgs.maxOf { abs(it.second) }.coerceAtLeast(0.05)
        val items = rawAvgs.map { (code, avg) ->
            val normalized = ((avg / maxAbs) * 100.0).coerceIn(-100.0, 100.0)
            CurrencyStrengthItem(
                code = code,
                nameFr = currencyNames[code] ?: code,
                score = normalized,
                rawChangePct = avg
            )
        }.sortedByDescending { it.score }

        return CurrencyStrengthSnapshot(
            currencies = items,
            pairsCount = pairChangePct.size,
            updatedAtEpochMs = nowMs
        )
    }
}

object CorrelationCalculator {
    /**
     * Computes Pearson correlation between aligned daily % returns of two timestamp->close maps.
     */
    fun pearsonOnReturns(
        goldCloses: Map<String, Double>,
        otherCloses: Map<String, Double>
    ): Pair<Double, Int>? {
        val commonDates = goldCloses.keys.intersect(otherCloses.keys).sorted()
        if (commonDates.size < 10) return null

        val rx = mutableListOf<Double>()
        val ry = mutableListOf<Double>()
        for (i in 1 until commonDates.size) {
            val prevDate = commonDates[i - 1]
            val currDate = commonDates[i]
            val gx0 = goldCloses[prevDate] ?: continue
            val gx1 = goldCloses[currDate] ?: continue
            val oy0 = otherCloses[prevDate] ?: continue
            val oy1 = otherCloses[currDate] ?: continue
            if (gx0 <= 0.0 || oy0 <= 0.0) continue
            rx += (gx1 - gx0) / gx0
            ry += (oy1 - oy0) / oy0
        }
        val n = rx.size
        if (n < 8) return null

        val mx = rx.average()
        val my = ry.average()
        var num = 0.0
        var dx = 0.0
        var dy = 0.0
        for (i in 0 until n) {
            val a = rx[i] - mx
            val b = ry[i] - my
            num += a * b
            dx += a * a
            dy += b * b
        }
        val denom = sqrt(dx * dy)
        if (denom <= 1e-12) return null
        return ((num / denom).coerceIn(-1.0, 1.0)) to n
    }

    fun interpretForGold(symbol: String, r: Double): String = when {
        r <= -0.60 -> "Inverse forte (${symbol} ↑ tend à faire baisser l'or)"
        r <= -0.30 -> "Inverse modérée (${symbol} freine l'or)"
        r >= 0.60 -> "Positive forte (évoluent dans le même sens)"
        r >= 0.30 -> "Positive modérée (même direction)"
        else -> "Corrélation faible / découplage temporaire"
    }
}

object BankResearchFilter {
    private val institutionalKeywords = listOf(
        "goldman", "jpmorgan", "jp morgan", "bank of america", "bofa", "citibank", "citi ",
        "ubs", "morgan stanley", "wells fargo", "hsbc", "deutsche bank", "commerzbank",
        "ing ", "anz", "socgen", "societe generale", "bnp", "barclays", "standard chartered",
        "world gold council", "wgc", "imf", "fmi", "bis ", "federal reserve", "fomc", "ecb", "bce",
        "powell", "lagarde", "central bank", "banque centrale", "outlook", "forecast", "target"
    )

    fun isInstitutionalOrBankReport(article: NewsArticle): Boolean {
        val haystack = "${article.title} ${article.rawSnippet} ${article.summaryFr}".lowercase()
        return institutionalKeywords.any { haystack.contains(it) }
    }

    fun detectInstitutionTag(article: NewsArticle): String? {
        val haystack = "${article.title} ${article.rawSnippet} ${article.summaryFr}".lowercase()
        return when {
            "goldman" in haystack -> "Goldman Sachs"
            "jpmorgan" in haystack || "jp morgan" in haystack -> "JPMorgan"
            "bank of america" in haystack || "bofa" in haystack -> "BofA"
            "morgan stanley" in haystack -> "Morgan Stanley"
            "wells fargo" in haystack -> "Wells Fargo"
            "commerzbank" in haystack -> "Commerzbank"
            "deutsche bank" in haystack -> "Deutsche Bank"
            "standard chartered" in haystack -> "Std Chartered"
            "world gold council" in haystack || "wgc" in haystack -> "World Gold Council"
            "ubs" in haystack -> "UBS"
            "hsbc" in haystack -> "HSBC"
            "citi" in haystack -> "Citi"
            "barclays" in haystack -> "Barclays"
            "fomc" in haystack || "federal reserve" in haystack || "powell" in haystack -> "Fed / FOMC"
            "ecb" in haystack || "bce" in haystack || "lagarde" in haystack -> "BCE"
            "anz" in haystack -> "ANZ"
            "ing " in haystack -> "ING"
            else -> null
        }
    }
}
