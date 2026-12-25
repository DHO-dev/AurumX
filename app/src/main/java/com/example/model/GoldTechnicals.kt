package com.example.model

import java.util.Locale
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor

data class LevelDistance(
    val label: String,
    val price: Double,
    val deltaUsd: Double, // level - spot (positive = above spot, negative = below)
    val isResistance: Boolean
)

data class RoundNumberTargets(
    val stepUsd: Double,
    val upperMajor: Double,
    val lowerMajor: Double,
    val upperDeltaUsd: Double,
    val lowerDeltaUsd: Double
)

enum class H1TrendLabel(val labelFr: String) {
    HAUSSIER("Tendance haussière"),
    BAISSIER("Tendance baissière"),
    NEUTRE("Neutre / Range")
}

data class GoldH1Technicals(
    val rsi14: Double?,
    val rsiZoneFr: String,
    val ema20: Double?,
    val ema50: Double?,
    val trend: H1TrendLabel,
    val barCount: Int
)

enum class DivergenceSeverity {
    ALIGNED,
    WATCH,
    DIVERGENCE
}

data class MacroDivergenceInsight(
    val severity: DivergenceSeverity,
    val titleFr: String,
    val detailFr: String
)

/**
 * Pure local quantitative calculators (0 extra network bytes, 0 AI quota).
 * Returns null/empty cleanly whenever real underlying market data is insufficient.
 */
object GoldTechnicals {

    fun computeLevelDistances(spot: Double?, levels: KeyMarketLevels?): List<LevelDistance> {
        if (spot == null || spot <= 0.0 || levels == null) return emptyList()
        val list = mutableListOf<LevelDistance>()
        fun addIfPresent(label: String, target: Double?) {
            if (target != null && target > 0.0) {
                val delta = target - spot
                list.add(LevelDistance(label, target, delta, isResistance = delta >= 0.0))
            }
        }
        addIfPresent("PDH", levels.previousDayHigh)
        addIfPresent("PDL", levels.previousDayLow)
        levels.dailyPivots?.let { addIfPresent("Pivot PP", it.pp) }
        addIfPresent("Asie H", levels.asianRangeHigh)
        addIfPresent("Asie L", levels.asianRangeLow)
        return list.sortedBy { abs(it.deltaUsd) }
    }

    fun computeRoundNumbers(spot: Double?, stepUsd: Double = 50.0): RoundNumberTargets? {
        if (spot == null || spot <= 0.0 || stepUsd <= 0.0) return null
        val lower = floor(spot / stepUsd) * stepUsd
        val upper = if (abs(spot - lower) < 0.01) spot + stepUsd else ceil(spot / stepUsd) * stepUsd
        return RoundNumberTargets(
            stepUsd = stepUsd,
            upperMajor = upper,
            lowerMajor = if (abs(spot - lower) < 0.01) spot - stepUsd else lower,
            upperDeltaUsd = upper - spot,
            lowerDeltaUsd = (if (abs(spot - lower) < 0.01) spot - stepUsd else lower) - spot
        )
    }

    fun computeH1Technicals(levels: KeyMarketLevels?, liveSpot: Double? = null): GoldH1Technicals? {
        val rawBars = levels?.intradayBars.orEmpty()
        if (rawBars.size < 15) return null
        val closes = rawBars.map { it.close }.toMutableList()
        if (liveSpot != null && liveSpot > 0.0 && closes.isNotEmpty()) {
            closes[closes.lastIndex] = liveSpot
        }

        val rsi = computeWilderRsi(closes, period = 14)
        val ema20 = if (closes.size >= 20) computeEma(closes, 20) else null
        val ema50 = if (closes.size >= 50) computeEma(closes, 50) else null
        val lastPrice = closes.last()

        val trend = when {
            ema20 != null && ema50 != null && lastPrice > ema20 && ema20 > ema50 -> H1TrendLabel.HAUSSIER
            ema20 != null && ema50 != null && lastPrice < ema20 && ema20 < ema50 -> H1TrendLabel.BAISSIER
            ema20 != null && lastPrice > ema20 * 1.0015 -> H1TrendLabel.HAUSSIER
            ema20 != null && lastPrice < ema20 * 0.9985 -> H1TrendLabel.BAISSIER
            else -> H1TrendLabel.NEUTRE
        }

        val rsiZone = when {
            rsi == null -> "N/D"
            rsi >= 70.0 -> "Surachat"
            rsi <= 30.0 -> "Survendu"
            rsi >= 55.0 -> "Momentum haussier"
            rsi <= 45.0 -> "Momentum baissier"
            else -> "Neutre"
        }

        return GoldH1Technicals(
            rsi14 = rsi,
            rsiZoneFr = rsiZone,
            ema20 = ema20,
            ema50 = ema50,
            trend = trend,
            barCount = closes.size
        )
    }

    fun detectMacroDivergence(
        goldQuote: GoldSpotQuote?,
        confluence: MacroConfluenceSnapshot?
    ): MacroDivergenceInsight? {
        if (goldQuote == null || confluence == null) return null
        val gPct = goldQuote.changePercent
        val dxyPct = confluence.dxy?.changePercent
        val agPct = confluence.xagUsd?.changePercent
        val us10yPct = confluence.us10y?.changePercent

        // Strong positive anomaly: Gold & DXY both rising significantly
        if (dxyPct != null && gPct >= 0.25 && dxyPct >= 0.15) {
            return MacroDivergenceInsight(
                severity = DivergenceSeverity.DIVERGENCE,
                titleFr = "Divergence refuge : Or ↑ et DXY ↑",
                detailFr = "XAUUSD (${fmtPct(gPct)}) monte malgré un dollar fort (${fmtPct(dxyPct)}) : signe de demande refuge ou d'achats institutionnels."
            )
        }
        if (dxyPct != null && gPct <= -0.25 && dxyPct <= -0.15) {
            return MacroDivergenceInsight(
                severity = DivergenceSeverity.DIVERGENCE,
                titleFr = "Divergence faiblesse : Or ↓ et DXY ↓",
                detailFr = "XAUUSD (${fmtPct(gPct)}) recule alors que le dollar faiblit (${fmtPct(dxyPct)}) : prises de bénéfices ou pression vendeuse spécifique."
            )
        }
        // Gold vs Silver divergence
        if (agPct != null && ((gPct >= 0.25 && agPct <= -0.25) || (gPct <= -0.25 && agPct >= 0.25))) {
            val dir = if (gPct > 0) "Or ↑ / Argent ↓" else "Or ↓ / Argent ↑"
            return MacroDivergenceInsight(
                severity = DivergenceSeverity.WATCH,
                titleFr = "Divergence métaux : $dir",
                detailFr = "Or ${fmtPct(gPct)} contre Argent ${fmtPct(agPct)} : mouvement non confirmé par le complexe métaux précieux, prudence."
            )
        }
        // Gold vs US10Y divergence
        if (us10yPct != null && gPct >= 0.30 && us10yPct >= 0.60) {
            return MacroDivergenceInsight(
                severity = DivergenceSeverity.WATCH,
                titleFr = "Divergence taux : Or ↑ et US10Y ↑",
                detailFr = "L'or résiste bien (${fmtPct(gPct)}) face à la hausse des rendements US (${fmtPct(us10yPct)})."
            )
        }

        return MacroDivergenceInsight(
            severity = DivergenceSeverity.ALIGNED,
            titleFr = "Corrélations macro alignées",
            detailFr = "Aucun signal de divergence majeure détecté entre XAUUSD, DXY, US10Y et XAGUSD."
        )
    }

    private fun computeWilderRsi(closes: List<Double>, period: Int): Double? {
        if (closes.size <= period) return null
        var avgGain = 0.0
        var avgLoss = 0.0
        for (i in 1..period) {
            val diff = closes[i] - closes[i - 1]
            if (diff > 0) avgGain += diff else avgLoss -= diff
        }
        avgGain /= period
        avgLoss /= period
        for (i in (period + 1) until closes.size) {
            val diff = closes[i] - closes[i - 1]
            val gain = if (diff > 0) diff else 0.0
            val loss = if (diff < 0) -diff else 0.0
            avgGain = ((avgGain * (period - 1)) + gain) / period
            avgLoss = ((avgLoss * (period - 1)) + loss) / period
        }
        if (avgLoss == 0.0) return 100.0
        val rs = avgGain / avgLoss
        return 100.0 - (100.0 / (1.0 + rs))
    }

    private fun computeEma(values: List<Double>, period: Int): Double? {
        if (values.size < period) return null
        val k = 2.0 / (period + 1.0)
        var ema = values.take(period).average()
        for (i in period until values.size) {
            ema = (values[i] - ema) * k + ema
        }
        return ema
    }

    private fun fmtPct(v: Double): String {
        val sign = if (v >= 0) "+" else ""
        return "$sign${String.format(Locale.US, "%.2f%%", v)}"
    }
}
