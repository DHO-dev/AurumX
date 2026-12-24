package com.example.data.local

import android.content.Context
import com.example.model.GoldSpotQuote
import com.example.model.KeyMarketLevels
import com.example.model.MacroConfluenceSnapshot
import com.example.model.MacroQuote
import com.example.model.PriceBarPoint
import org.json.JSONArray
import org.json.JSONObject

data class WidgetSnapshot(
    val spotPrice: Double? = null,
    val changePercent: Double? = null,
    val globalBiasShort: String = "—",
    val scalpBiasShort: String = "—",
    val nextEventLabel: String = "Aucune annonce proche",
    val updatedTimeEat: String = "—"
)

/**
 * Lightweight SharedPreferences JSON cache for instant startup offline readiness,
 * HTTP ETag / Last-Modified storage, and zero-data home screen widget reads.
 */
class LocalSnapshotCache(context: Context) {
    private val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun saveGoldQuote(quote: GoldSpotQuote) {
        val obj = JSONObject()
            .put("symbol", quote.symbol)
            .put("price", quote.price)
            .put("changePercent", quote.changePercent)
            .put("updatedAtEpochMs", quote.updatedAtEpochMs)
            .put("sourceName", quote.sourceName)
        quote.bid?.let { obj.put("bid", it) }
        quote.ask?.let { obj.put("ask", it) }
        prefs.edit().putString(KEY_GOLD_QUOTE, obj.toString()).apply()
    }

    fun loadGoldQuote(): GoldSpotQuote? {
        val raw = prefs.getString(KEY_GOLD_QUOTE, null) ?: return null
        return runCatching {
            val obj = JSONObject(raw)
            val price = obj.optDouble("price", Double.NaN)
            if (price.isNaN() || price <= 0.0) return null
            GoldSpotQuote(
                symbol = obj.optString("symbol", "XAUUSD Spot"),
                price = price,
                changePercent = obj.optDouble("changePercent", 0.0),
                updatedAtEpochMs = obj.optLong("updatedAtEpochMs", 0L),
                sourceName = obj.optString("sourceName", "Cache local"),
                bid = obj.optDouble("bid", Double.NaN).takeIf { !it.isNaN() && it > 0.0 },
                ask = obj.optDouble("ask", Double.NaN).takeIf { !it.isNaN() && it > 0.0 }
            )
        }.getOrNull()
    }

    fun saveConfluence(snapshot: MacroConfluenceSnapshot) {
        val root = JSONObject().put("updatedAtEpochMs", snapshot.updatedAtEpochMs)
        snapshot.dxy?.let { root.put("dxy", encodeMacroQuote(it)) }
        snapshot.us10y?.let { root.put("us10y", encodeMacroQuote(it)) }
        snapshot.xagUsd?.let { root.put("xagUsd", encodeMacroQuote(it)) }
        snapshot.vix?.let { root.put("vix", encodeMacroQuote(it)) }
        snapshot.goldSilverRatio?.let { root.put("goldSilverRatio", it) }
        snapshot.keyLevels?.let { lvl ->
            val lvlObj = JSONObject()
                .put("asianSessionComplete", lvl.asianSessionComplete)
                .put("updatedAtEpochMs", lvl.updatedAtEpochMs)
                .put("sourceName", lvl.sourceName)
            lvl.todayOpen?.let { lvlObj.put("todayOpen", it) }
            lvl.previousDayHigh?.let { lvlObj.put("previousDayHigh", it) }
            lvl.previousDayLow?.let { lvlObj.put("previousDayLow", it) }
            lvl.previousDayClose?.let { lvlObj.put("previousDayClose", it) }
            lvl.asianRangeHigh?.let { lvlObj.put("asianRangeHigh", it) }
            lvl.asianRangeLow?.let { lvlObj.put("asianRangeLow", it) }
            lvl.todayHigh?.let { lvlObj.put("todayHigh", it) }
            lvl.todayLow?.let { lvlObj.put("todayLow", it) }
            lvl.adrUsd?.let { lvlObj.put("adrUsd", it) }
            val barsArr = JSONArray()
            lvl.intradayBars.takeLast(36).forEach { bar ->
                barsArr.put(
                    JSONObject()
                        .put("t", bar.timestampMs)
                        .put("c", bar.close)
                        .put("h", bar.high)
                        .put("l", bar.low)
                )
            }
            lvlObj.put("bars", barsArr)
            root.put("keyLevels", lvlObj)
        }
        prefs.edit().putString(KEY_CONFLUENCE, root.toString()).apply()
    }

    fun loadConfluence(): MacroConfluenceSnapshot? {
        val raw = prefs.getString(KEY_CONFLUENCE, null) ?: return null
        return runCatching {
            val root = JSONObject(raw)
            val dxy = root.optJSONObject("dxy")?.let { decodeMacroQuote(it) }
            val us10y = root.optJSONObject("us10y")?.let { decodeMacroQuote(it) }
            val xagUsd = root.optJSONObject("xagUsd")?.let { decodeMacroQuote(it) }
            val vix = root.optJSONObject("vix")?.let { decodeMacroQuote(it) }
            val gsRatio = root.optDouble("goldSilverRatio", Double.NaN).takeIf { !it.isNaN() && it > 0.0 }
            val keyLevels = root.optJSONObject("keyLevels")?.let { lvlObj ->
                val barsArr = lvlObj.optJSONArray("bars") ?: JSONArray()
                val bars = buildList {
                    for (i in 0 until barsArr.length()) {
                        val b = barsArr.optJSONObject(i) ?: continue
                        val c = b.optDouble("c", Double.NaN)
                        val h = b.optDouble("h", Double.NaN)
                        val l = b.optDouble("l", Double.NaN)
                        if (!c.isNaN() && !h.isNaN() && !l.isNaN()) {
                            add(PriceBarPoint(b.optLong("t", 0L), c, h, l))
                        }
                    }
                }
                KeyMarketLevels(
                    todayOpen = lvlObj.optDouble("todayOpen", Double.NaN).takeIf { !it.isNaN() },
                    previousDayHigh = lvlObj.optDouble("previousDayHigh", Double.NaN).takeIf { !it.isNaN() },
                    previousDayLow = lvlObj.optDouble("previousDayLow", Double.NaN).takeIf { !it.isNaN() },
                    previousDayClose = lvlObj.optDouble("previousDayClose", Double.NaN).takeIf { !it.isNaN() },
                    asianRangeHigh = lvlObj.optDouble("asianRangeHigh", Double.NaN).takeIf { !it.isNaN() },
                    asianRangeLow = lvlObj.optDouble("asianRangeLow", Double.NaN).takeIf { !it.isNaN() },
                    todayHigh = lvlObj.optDouble("todayHigh", Double.NaN).takeIf { !it.isNaN() },
                    todayLow = lvlObj.optDouble("todayLow", Double.NaN).takeIf { !it.isNaN() },
                    adrUsd = lvlObj.optDouble("adrUsd", Double.NaN).takeIf { !it.isNaN() },
                    asianSessionComplete = lvlObj.optBoolean("asianSessionComplete", false),
                    updatedAtEpochMs = lvlObj.optLong("updatedAtEpochMs", 0L),
                    sourceName = lvlObj.optString("sourceName", "Cache local"),
                    intradayBars = bars
                )
            }
            MacroConfluenceSnapshot(
                dxy = dxy,
                us10y = us10y,
                xagUsd = xagUsd,
                vix = vix,
                goldSilverRatio = gsRatio,
                keyLevels = keyLevels,
                updatedAtEpochMs = root.optLong("updatedAtEpochMs", 0L)
            )
        }.getOrNull()
    }

    fun getEtag(sourceId: String): String? = prefs.getString("etag_$sourceId", null)
    fun getLastModified(sourceId: String): String? = prefs.getString("lm_$sourceId", null)

    fun saveHttpValidators(sourceId: String, etag: String?, lastModified: String?) {
        val editor = prefs.edit()
        if (!etag.isNullOrBlank()) editor.putString("etag_$sourceId", etag)
        if (!lastModified.isNullOrBlank()) editor.putString("lm_$sourceId", lastModified)
        editor.apply()
    }

    fun saveWidgetSnapshot(snap: WidgetSnapshot) {
        val obj = JSONObject()
            .put("globalBiasShort", snap.globalBiasShort)
            .put("scalpBiasShort", snap.scalpBiasShort)
            .put("nextEventLabel", snap.nextEventLabel)
            .put("updatedTimeEat", snap.updatedTimeEat)
        snap.spotPrice?.let { obj.put("spotPrice", it) }
        snap.changePercent?.let { obj.put("changePercent", it) }
        prefs.edit().putString(KEY_WIDGET, obj.toString()).apply()
    }

    fun loadWidgetSnapshot(): WidgetSnapshot {
        val raw = prefs.getString(KEY_WIDGET, null) ?: return WidgetSnapshot()
        return runCatching {
            val obj = JSONObject(raw)
            WidgetSnapshot(
                spotPrice = obj.optDouble("spotPrice", Double.NaN).takeIf { !it.isNaN() && it > 0.0 },
                changePercent = obj.optDouble("changePercent", Double.NaN).takeIf { !it.isNaN() },
                globalBiasShort = obj.optString("globalBiasShort", "—"),
                scalpBiasShort = obj.optString("scalpBiasShort", "—"),
                nextEventLabel = obj.optString("nextEventLabel", "Aucune annonce proche"),
                updatedTimeEat = obj.optString("updatedTimeEat", "—")
            )
        }.getOrDefault(WidgetSnapshot())
    }

    fun clearSnapshots() {
        val editor = prefs.edit()
            .remove(KEY_GOLD_QUOTE)
            .remove(KEY_CONFLUENCE)
        prefs.all.keys
            .filter { it.startsWith("etag_") || it.startsWith("lm_") }
            .forEach { editor.remove(it) }
        editor.apply()
    }

    private fun encodeMacroQuote(q: MacroQuote): JSONObject = JSONObject()
        .put("symbol", q.symbol)
        .put("labelFr", q.labelFr)
        .put("value", q.value)
        .put("changePercent", q.changePercent)
        .put("unitSuffix", q.unitSuffix)
        .put("updatedAtEpochMs", q.updatedAtEpochMs)
        .put("sourceName", q.sourceName)

    private fun decodeMacroQuote(obj: JSONObject): MacroQuote? {
        val v = obj.optDouble("value", Double.NaN)
        if (v.isNaN()) return null
        return MacroQuote(
            symbol = obj.optString("symbol"),
            labelFr = obj.optString("labelFr"),
            value = v,
            changePercent = obj.optDouble("changePercent", 0.0),
            unitSuffix = obj.optString("unitSuffix", ""),
            updatedAtEpochMs = obj.optLong("updatedAtEpochMs", 0L),
            sourceName = obj.optString("sourceName", "Cache local")
        )
    }

    companion object {
        private const val PREFS_NAME = "xaucore_snapshot_cache"
        private const val KEY_GOLD_QUOTE = "last_gold_quote"
        private const val KEY_CONFLUENCE = "last_confluence"
        private const val KEY_WIDGET = "widget_snapshot"
    }
}
