package com.example.model

import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale
import java.util.TimeZone

/**
 * Pure-Kotlin parser & analyzer for real FRED CSV series (Inflation CPI, Core PCE, NFP,
 * Unemployment, FOMC target range, 10Y Real TIPS yield, Breakeven 10Y, 10Y-2Y curve).
 * Shared directly between Android APK and XauCore Windows Desktop.
 */
object MacroIntelligenceParser {

    fun isoDateMonthsAgo(monthsAgo: Int, nowMs: Long = System.currentTimeMillis()): String {
        val cal = Calendar.getInstance(TimeZone.getTimeZone("UTC")).apply {
            timeInMillis = nowMs
            add(Calendar.MONTH, -monthsAgo)
        }
        return SimpleDateFormat("yyyy-MM-dd", Locale.US).apply {
            timeZone = TimeZone.getTimeZone("UTC")
        }.format(cal.time)
    }

    fun isoDateDaysAgo(daysAgo: Int, nowMs: Long = System.currentTimeMillis()): String {
        val cal = Calendar.getInstance(TimeZone.getTimeZone("UTC")).apply {
            timeInMillis = nowMs
            add(Calendar.DAY_OF_YEAR, -daysAgo)
        }
        return SimpleDateFormat("yyyy-MM-dd", Locale.US).apply {
            timeZone = TimeZone.getTimeZone("UTC")
        }.format(cal.time)
    }

    fun parseFredCsv(csvText: String): List<MacroIndicatorPoint> {
        if (csvText.isBlank()) return emptyList()
        val out = ArrayList<MacroIndicatorPoint>(64)
        csvText.lineSequence().forEachIndexed { idx, rawLine ->
            if (idx == 0) return@forEachIndexed
            val line = rawLine.trim()
            if (line.isEmpty()) return@forEachIndexed
            val comma = line.indexOf(',')
            if (comma <= 0 || comma >= line.length - 1) return@forEachIndexed
            val date = line.substring(0, comma).trim()
            val valueStr = line.substring(comma + 1).trim()
            if (valueStr.isEmpty() || valueStr == ".") return@forEachIndexed
            val value = valueStr.toDoubleOrNull() ?: return@forEachIndexed
            if (value.isFinite()) {
                out.add(MacroIndicatorPoint(date = date, value = value))
            }
        }
        return out
    }

    fun formatObsDateFr(isoDate: String, monthly: Boolean = false): String {
        val parts = isoDate.split("-")
        if (parts.size != 3) return isoDate
        val y = parts[0]
        val m = parts[1].toIntOrNull() ?: return isoDate
        val d = parts[2]
        val months = arrayOf("Jan", "Fév", "Mar", "Avr", "Mai", "Jun", "Jul", "Aoû", "Sep", "Oct", "Nov", "Déc")
        val mLabel = if (m in 1..12) months[m - 1] else parts[1]
        return if (monthly) "$mLabel $y" else "$d $mLabel"
    }

    /**
     * Converts raw FRED index series into YoY % change history (needs >= 13 monthly points).
     */
    private fun computeYoYSeries(points: List<MacroIndicatorPoint>): List<MacroIndicatorPoint> {
        if (points.size < 13) return emptyList()
        val out = mutableListOf<MacroIndicatorPoint>()
        for (i in 12 until points.size) {
            val curr = points[i]
            val prevYear = points[i - 12]
            if (prevYear.value > 0.0) {
                val yoy = ((curr.value - prevYear.value) / prevYear.value) * 100.0
                if (yoy.isFinite()) out.add(MacroIndicatorPoint(curr.date, yoy))
            }
        }
        return out
    }

    /**
     * Converts raw payroll level series (PAYEMS, thousands) into monthly net change (k).
     */
    private fun computeMonthlyDiffSeries(points: List<MacroIndicatorPoint>): List<MacroIndicatorPoint> {
        if (points.size < 2) return emptyList()
        val out = mutableListOf<MacroIndicatorPoint>()
        for (i in 1 until points.size) {
            val curr = points[i]
            val prev = points[i - 1]
            val diff = curr.value - prev.value
            if (diff.isFinite()) out.add(MacroIndicatorPoint(curr.date, diff))
        }
        return out
    }

    fun buildIndicators(seriesMap: Map<String, List<MacroIndicatorPoint>>): List<MacroIndicatorItem> {
        val result = mutableListOf<MacroIndicatorItem>()

        // 1. CPI US YoY %
        seriesMap["CPIAUCSL"]?.let { raw ->
            val yoy = computeYoYSeries(raw)
            val latest = yoy.lastOrNull() ?: return@let
            val prev = yoy.getOrNull(yoy.lastIndex - 1)
            val delta = prev?.let { latest.value - it.value }
            val bias = when {
                delta != null && delta <= -0.05 -> DirectionalBias.HAUSSIER
                delta != null && delta >= 0.05 -> DirectionalBias.BAISSIER
                else -> DirectionalBias.NEUTRE
            }
            val note = when {
                delta != null && delta <= -0.05 -> "Désinflation : pression dovish sur la Fed (soutien XAUUSD)."
                delta != null && delta >= 0.05 -> "Réaccélération : risque Fed hawkish (frein XAUUSD)."
                else -> "Inflation stable : impact neutre en attente de la prochaine publication."
            }
            result += MacroIndicatorItem(
                key = MacroIndicatorKey.CPI_YOY,
                currentValue = latest.value,
                previousValue = prev?.value,
                observationDate = formatObsDateFr(latest.date, monthly = true),
                previousDate = prev?.let { formatObsDateFr(it.date, monthly = true) }.orEmpty(),
                goldBias = bias,
                noteFr = note,
                history = yoy.takeLast(12)
            )
        }

        // 2. Core PCE YoY % (Fed preferred inflation gauge)
        seriesMap["PCEPILFE"]?.let { raw ->
            val yoy = computeYoYSeries(raw)
            val latest = yoy.lastOrNull() ?: return@let
            val prev = yoy.getOrNull(yoy.lastIndex - 1)
            val delta = prev?.let { latest.value - it.value }
            val bias = when {
                delta != null && delta <= -0.05 -> DirectionalBias.HAUSSIER
                delta != null && delta >= 0.05 -> DirectionalBias.BAISSIER
                else -> DirectionalBias.NEUTRE
            }
            val note = when {
                latest.value <= 2.2 -> "Proche de la cible 2% de la Fed : favorable à une détente des taux."
                delta != null && delta < 0 -> "Core PCE en repli vers 2% : favorable aux anticipations de baisse."
                delta != null && delta > 0 -> "Core PCE ferme : maintient la prudence de la Fed sur les taux."
                else -> "Jauge d'inflation favorite de la Fed (cible 2.0%)."
            }
            result += MacroIndicatorItem(
                key = MacroIndicatorKey.CORE_PCE_YOY,
                currentValue = latest.value,
                previousValue = prev?.value,
                observationDate = formatObsDateFr(latest.date, monthly = true),
                previousDate = prev?.let { formatObsDateFr(it.date, monthly = true) }.orEmpty(),
                goldBias = bias,
                noteFr = note,
                history = yoy.takeLast(12)
            )
        }

        // 3. Nonfarm Payrolls (NFP) monthly net jobs (thousands)
        seriesMap["PAYEMS"]?.let { raw ->
            val diffs = computeMonthlyDiffSeries(raw)
            val latest = diffs.lastOrNull() ?: return@let
            val prev = diffs.getOrNull(diffs.lastIndex - 1)
            val bias = when {
                latest.value < 100.0 -> DirectionalBias.HAUSSIER
                latest.value > 200.0 -> DirectionalBias.BAISSIER
                else -> DirectionalBias.NEUTRE
            }
            val note = when {
                latest.value < 100.0 -> "Emploi US fragile : soutient les baisses de taux et l'or."
                latest.value > 200.0 -> "Emploi US robuste : soutient le dollar et freine l'or."
                else -> "Rythme d'embauche modéré / équilibré."
            }
            result += MacroIndicatorItem(
                key = MacroIndicatorKey.NFP_CHANGE,
                currentValue = latest.value,
                previousValue = prev?.value,
                observationDate = formatObsDateFr(latest.date, monthly = true),
                previousDate = prev?.let { formatObsDateFr(it.date, monthly = true) }.orEmpty(),
                goldBias = bias,
                noteFr = note,
                history = diffs.takeLast(12)
            )
        }

        // 4. Unemployment Rate (%)
        seriesMap["UNRATE"]?.let { raw ->
            val latest = raw.lastOrNull() ?: return@let
            val prev = raw.getOrNull(raw.lastIndex - 1)
            val delta = prev?.let { latest.value - it.value }
            val bias = when {
                delta != null && delta >= 0.1 -> DirectionalBias.HAUSSIER
                delta != null && delta <= -0.1 -> DirectionalBias.BAISSIER
                else -> DirectionalBias.NEUTRE
            }
            val note = when {
                delta != null && delta >= 0.1 -> "Chômage en hausse : ralentissement économique (soutien XAUUSD)."
                delta != null && delta <= -0.1 -> "Chômage en baisse : marché tendu (soutien USD / frein or)."
                else -> "Taux de chômage stable d'un mois sur l'autre."
            }
            result += MacroIndicatorItem(
                key = MacroIndicatorKey.UNEMPLOYMENT,
                currentValue = latest.value,
                previousValue = prev?.value,
                observationDate = formatObsDateFr(latest.date, monthly = true),
                previousDate = prev?.let { formatObsDateFr(it.date, monthly = true) }.orEmpty(),
                goldBias = bias,
                noteFr = note,
                history = raw.takeLast(12)
            )
        }

        // 5. FOMC Target Rate Range (DFEDTARL - DFEDTARU)
        val upperList = seriesMap["DFEDTARU"]
        val lowerList = seriesMap["DFEDTARL"]
        if (!upperList.isNullOrEmpty()) {
            val latestU = upperList.last()
            val prevU = upperList.lastOrNull { it.value != latestU.value }
            val latestL = lowerList?.lastOrNull()?.value
            val bias = when {
                prevU != null && latestU.value < prevU.value -> DirectionalBias.HAUSSIER
                prevU != null && latestU.value > prevU.value -> DirectionalBias.BAISSIER
                else -> DirectionalBias.NEUTRE
            }
            val note = when {
                prevU != null && latestU.value < prevU.value -> "Dernier mouvement : baisse de taux FOMC (soutien XAUUSD)."
                prevU != null && latestU.value > prevU.value -> "Dernier mouvement : hausse de taux FOMC (frein XAUUSD)."
                else -> "Statu quo FOMC : le marché surveille le prochain dot-plot."
            }
            result += MacroIndicatorItem(
                key = MacroIndicatorKey.FED_RATE,
                currentValue = latestU.value,
                previousValue = prevU?.value,
                secondaryValue = latestL,
                observationDate = formatObsDateFr(latestU.date, monthly = false),
                previousDate = prevU?.let { formatObsDateFr(it.date, monthly = false) }.orEmpty(),
                goldBias = bias,
                noteFr = note,
                history = upperList.takeLast(16)
            )
        }

        // 6. Real Yield 10Y (TIPS - DFII10) — #1 structural gold valuation driver
        seriesMap["DFII10"]?.let { raw ->
            val latest = raw.lastOrNull() ?: return@let
            val prev = raw.getOrNull(raw.lastIndex - 5) ?: raw.getOrNull(raw.lastIndex - 1)
            val delta = prev?.let { latest.value - it.value }
            val bias = when {
                delta != null && delta <= -0.05 -> DirectionalBias.HAUSSIER
                delta != null && delta >= 0.05 -> DirectionalBias.BAISSIER
                else -> DirectionalBias.NEUTRE
            }
            val note = when {
                delta != null && delta <= -0.05 -> "Taux réel en baisse (5j) : réduit le coût d'opportunité de l'or."
                delta != null && delta >= 0.05 -> "Taux réel en hausse (5j) : vent contraire majeur pour l'or."
                else -> "Moteur structurel #1 de l'or (corrélation inverse historique)."
            }
            result += MacroIndicatorItem(
                key = MacroIndicatorKey.REAL_YIELD_10Y,
                currentValue = latest.value,
                previousValue = prev?.value,
                observationDate = formatObsDateFr(latest.date, monthly = false),
                previousDate = prev?.let { formatObsDateFr(it.date, monthly = false) }.orEmpty(),
                goldBias = bias,
                noteFr = note,
                history = raw.takeLast(20)
            )
        }

        // 7. 10-Year Breakeven Inflation Expectation (T10YIE)
        seriesMap["T10YIE"]?.let { raw ->
            val latest = raw.lastOrNull() ?: return@let
            val prev = raw.getOrNull(raw.lastIndex - 5) ?: raw.getOrNull(raw.lastIndex - 1)
            val delta = prev?.let { latest.value - it.value }
            val bias = when {
                delta != null && delta >= 0.05 -> DirectionalBias.HAUSSIER
                delta != null && delta <= -0.05 -> DirectionalBias.BAISSIER
                else -> DirectionalBias.NEUTRE
            }
            val note = "Anticipation d'inflation marché à 10 ans (${if (latest.value > 2.3) "au-dessus" else "proche"} de la cible Fed)."
            result += MacroIndicatorItem(
                key = MacroIndicatorKey.BREAKEVEN_10Y,
                currentValue = latest.value,
                previousValue = prev?.value,
                observationDate = formatObsDateFr(latest.date, monthly = false),
                previousDate = prev?.let { formatObsDateFr(it.date, monthly = false) }.orEmpty(),
                goldBias = bias,
                noteFr = note,
                history = raw.takeLast(20)
            )
        }

        // 8. 10Y-2Y Yield Curve Spread (T10Y2Y)
        seriesMap["T10Y2Y"]?.let { raw ->
            val latest = raw.lastOrNull() ?: return@let
            val prev = raw.getOrNull(raw.lastIndex - 5) ?: raw.getOrNull(raw.lastIndex - 1)
            val note = when {
                latest.value < 0.0 -> "Courbe inversée : signal historique de ralentissement / récession."
                latest.value < 0.25 -> "Courbe quasi plate : prudence croissance US."
                else -> "Courbe pentifiée positivement : normalisation des taux."
            }
            val bias = if (latest.value < 0.0) DirectionalBias.HAUSSIER else DirectionalBias.NEUTRE
            result += MacroIndicatorItem(
                key = MacroIndicatorKey.YIELD_CURVE,
                currentValue = latest.value,
                previousValue = prev?.value,
                observationDate = formatObsDateFr(latest.date, monthly = false),
                previousDate = prev?.let { formatObsDateFr(it.date, monthly = false) }.orEmpty(),
                goldBias = bias,
                noteFr = note,
                history = raw.takeLast(20)
            )
        }

        return result
    }
}
