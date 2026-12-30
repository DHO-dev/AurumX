package com.example.model

import java.util.Locale
import kotlin.math.abs

data class MacroSurpriseAssessment(
    val biasForXau: DirectionalBias,
    val deltaText: String,
    val explanationFr: String,
    val verdictShortFr: String
)

object MacroSurpriseEvaluator {

    fun parseNumericMacro(raw: String): Double? {
        val cleaned = raw.trim()
            .replace(",", "")
            .replace("%", "")
            .replace("$", "")
            .replace("€", "")
            .replace("£", "")
            .replace("¥", "")
            .replace("CHF", "", ignoreCase = true)
            .uppercase(Locale.US)
            .trim()
        if (cleaned.isBlank() || cleaned == "—" || cleaned == "-" || cleaned.equals("N/D", ignoreCase = true)) {
            return null
        }
        val multiplier = when {
            cleaned.endsWith("T") -> 1e12
            cleaned.endsWith("B") -> 1e9
            cleaned.endsWith("M") -> 1e6
            cleaned.endsWith("K") -> 1e3
            else -> 1.0
        }
        val numPart = cleaned.trimEnd('T', 'B', 'M', 'K', ' ')
        return numPart.toDoubleOrNull()?.times(multiplier)
    }

    /**
     * Evaluates Actual vs Forecast from the XAUUSD scalper perspective:
     * - Stronger / hawkish USD macro => bearish XAUUSD (Red)
     * - Weaker / dovish USD macro => bullish XAUUSD (Green)
     * - Inverse for unemployment / jobless claims (higher = softer labor market = bullish XAUUSD)
     */
    fun evaluateBias(
        actual: String,
        forecast: String,
        title: String
    ): DirectionalBias? {
        val a = parseNumericMacro(actual) ?: return null
        val f = parseNumericMacro(forecast) ?: return null
        if (abs(a - f) < 1e-9) return DirectionalBias.NEUTRE
        val isInverseMetric = title.contains("unemployment", ignoreCase = true) ||
            title.contains("jobless", ignoreCase = true) ||
            title.contains("claims", ignoreCase = true)
        return if (a > f) {
            if (isInverseMetric) DirectionalBias.HAUSSIER else DirectionalBias.BAISSIER
        } else {
            if (isInverseMetric) DirectionalBias.BAISSIER else DirectionalBias.HAUSSIER
        }
    }

    fun assess(event: EconomicEvent): MacroSurpriseAssessment? {
        if (event.actual.isBlank() || event.forecast.isBlank()) return null
        val a = parseNumericMacro(event.actual) ?: return null
        val f = parseNumericMacro(event.forecast) ?: return null
        val bias = evaluateBias(event.actual, event.forecast, event.title) ?: return null
        val diff = a - f
        val deltaText = formatDelta(diff, event.actual, event.forecast)
        val isInverse = event.title.contains("unemployment", ignoreCase = true) ||
            event.title.contains("jobless", ignoreCase = true) ||
            event.title.contains("claims", ignoreCase = true)

        val explanation = when {
            bias == DirectionalBias.NEUTRE ->
                "Chiffre conforme au consensus (${event.forecast}) : réaction initiale généralement limitée."
            diff > 0 && !isInverse ->
                "Supérieur aux attentes ($deltaText) : soutien USD / taux → pression baissière sur XAUUSD."
            diff < 0 && !isInverse ->
                "Inférieur aux attentes ($deltaText) : détente USD / taux → soutien haussier sur XAUUSD."
            diff > 0 && isInverse ->
                "Chômage/demandes au-dessus des attentes ($deltaText) : marché du travail plus mou → soutien haussier sur XAUUSD."
            else ->
                "Chômage/demandes sous les attentes ($deltaText) : emploi résilient → pression baissière sur XAUUSD."
        }
        val verdictShort = when (bias) {
            DirectionalBias.HAUSSIER -> "HAUSSIER OR ($deltaText)"
            DirectionalBias.BAISSIER -> "BAISSIER OR ($deltaText)"
            DirectionalBias.NEUTRE -> "EN LIGNE (0)"
        }
        return MacroSurpriseAssessment(
            biasForXau = bias,
            deltaText = deltaText,
            explanationFr = explanation,
            verdictShortFr = verdictShort
        )
    }

    private fun formatDelta(diff: Double, actualRaw: String, forecastRaw: String): String {
        if (abs(diff) < 1e-9) return "0"
        val sign = if (diff > 0) "+" else "-"
        val absDiff = abs(diff)
        val ref = "$actualRaw $forecastRaw"
        val unitSuffix = when {
            ref.contains("%") -> "%"
            else -> ""
        }
        val formatted = when {
            absDiff >= 1e12 -> "${trimDecimal(absDiff / 1e12)}T"
            absDiff >= 1e9 -> "${trimDecimal(absDiff / 1e9)}B"
            absDiff >= 1e6 -> "${trimDecimal(absDiff / 1e6)}M"
            absDiff >= 1e3 -> "${trimDecimal(absDiff / 1e3)}K"
            else -> trimDecimal(absDiff)
        }
        return "$sign$formatted$unitSuffix"
    }

    private fun trimDecimal(value: Double): String {
        val rounded = if (value >= 100.0) {
            String.format(Locale.US, "%.0f", value)
        } else if (value >= 10.0) {
            String.format(Locale.US, "%.1f", value)
        } else {
            String.format(Locale.US, "%.2f", value)
        }
        return rounded.trimEnd('0').trimEnd('.').ifBlank { "0" }
    }

    fun formatMacroNumber(
        value: Double,
        unit: String,
        scale: String,
        decimals: Int? = null
    ): String {
        val cleanUnit = unit.trim()
        val cleanScale = scale.trim().uppercase(Locale.US)
        val dec = decimals ?: when {
            cleanScale == "K" && abs(value) >= 100 -> 0
            cleanUnit == "%" -> if (abs(value * 10 - kotlin.math.round(value * 10)) > 0.01) 2 else 1
            abs(value) >= 1000 -> 0
            abs(value) >= 100 -> 1
            abs(value * 100 - kotlin.math.round(value * 100)) > 0.01 -> 3
            abs(value * 10 - kotlin.math.round(value * 10)) > 0.01 -> 2
            else -> 1
        }
        val numStr = if (dec == 0) {
            String.format(Locale.US, "%.0f", value)
        } else {
            val raw = String.format(Locale.US, "%.${dec}f", value)
            if (cleanUnit == "%" && dec == 1) raw else raw.trimEnd('0').trimEnd('.').ifBlank { "0" }
        }
        val safeNum = if (numStr == "-0" || numStr == "-0.0") numStr.removePrefix("-") else numStr
        val prefix = when (cleanUnit) {
            "$", "€", "£", "¥" -> cleanUnit
            else -> ""
        }
        val suffix = when {
            cleanUnit == "%" -> "%"
            cleanUnit.equals("CHF", ignoreCase = true) -> " CHF"
            else -> ""
        }
        val scaleSuffix = if (cleanScale in setOf("K", "M", "B", "T")) cleanScale else ""
        return "$prefix$safeNum$scaleSuffix$suffix"
    }

    fun normalizeMatchKey(title: String): String {
        val raw = title.lowercase(Locale.US)
            .replace("growth rate", "")
            .replace("final", "")
            .replace("flash", "")
            .replace("preliminary", "")
            .replace("prelim", "")
            .replace("ex transp", "core")
            .replace("excl. transp", "core")
            .replace("m/m", "mom")
            .replace("q/q", "qoq")
            .replace("y/y", "yoy")
            .replace(Regex("[^a-z0-9]"), "")
        return when (raw) {
            "mnichicagobusinessbarometer", "chicagobusinessbarometer", "chicagopmi" -> "chicagopmi"
            "nonfarmpayrolls", "nonfarmemploymentchange", "usnonfarmpayrolls", "nfp" -> "nfp"
            "initialjoblessclaims", "joblessclaims" -> "initialjoblessclaims"
            "continuingjoblessclaims", "continuedclaims" -> "continuingjoblessclaims"
            "ismmanufacturingpmi", "ismmanufacturing" -> "ismmanufacturingpmi"
            "ismservicespmi", "ismnonmanufacturingpmi", "ismservices" -> "ismservicespmi"
            "michiganconsumersentiment", "universityofmichiganconsumersentiment", "uomconsumersentiment" -> "michigansentiment"
            "fedinterestratedecision", "fomcinterestratedecision", "interestratedecision" -> "fedratedecision"
            else -> raw
        }
    }
}
