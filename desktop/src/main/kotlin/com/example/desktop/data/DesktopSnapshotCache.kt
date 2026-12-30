package com.example.desktop.data

import com.example.model.DirectionalBias
import com.example.model.EconomicEvent
import com.example.model.EventImpact
import com.example.model.GoldSpotQuote
import com.example.model.KeyMarketLevels
import com.example.model.MacroConfluenceSnapshot
import com.example.model.MacroDriverStatus
import com.example.model.MacroFactor
import com.example.model.MacroQuote
import com.example.model.NewsArticle
import com.example.model.PriceBarPoint
import com.example.model.ScalpingHorizon
import com.example.model.SessionSynthesis
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

data class CachedDesktopSnapshot(
    val goldQuote: GoldSpotQuote? = null,
    val quoteMeta: DesktopQuoteMeta = DesktopQuoteMeta(),
    val confluence: MacroConfluenceSnapshot? = null,
    val synthesis: SessionSynthesis? = null,
    val articles: List<NewsArticle> = emptyList(),
    val calendarEvents: List<EconomicEvent> = emptyList(),
    val savedAtMs: Long = 0L
)

/**
 * Persists the latest real market snapshot to %USERPROFILE%/.xaucore/snapshot.json
 * so XauCore Desktop opens instantaneously and avoids re-downloading unchanged data.
 */
object DesktopSnapshotCache {

    fun save(
        file: File,
        goldQuote: GoldSpotQuote?,
        quoteMeta: DesktopQuoteMeta = DesktopQuoteMeta(),
        confluence: MacroConfluenceSnapshot?,
        synthesis: SessionSynthesis?,
        articles: List<NewsArticle>,
        calendarEvents: List<EconomicEvent>
    ) {
        runCatching {
            val root = JSONObject()
            root.put("savedAtMs", System.currentTimeMillis())

            goldQuote?.let { root.put("goldQuote", encodeGoldQuote(it)) }
            root.put("quoteMeta", encodeQuoteMeta(quoteMeta))
            confluence?.let { root.put("confluence", encodeConfluence(it)) }
            synthesis?.let { root.put("synthesis", encodeSynthesis(it)) }

            val artArr = JSONArray()
            articles.take(40).forEach { artArr.put(encodeArticle(it)) }
            root.put("articles", artArr)

            val calArr = JSONArray()
            calendarEvents.take(120).forEach { calArr.put(encodeEvent(it)) }
            root.put("calendarEvents", calArr)

            file.parentFile?.mkdirs()
            val tmp = File(file.parentFile, "${file.name}.tmp")
            tmp.writeText(root.toString(), Charsets.UTF_8)
            if (!tmp.renameTo(file)) {
                file.writeText(root.toString(), Charsets.UTF_8)
                tmp.delete()
            }
        }
    }

    fun load(file: File): CachedDesktopSnapshot? {
        if (!file.exists()) return null
        return runCatching {
            val root = JSONObject(file.readText(Charsets.UTF_8))
            val savedAt = root.optLong("savedAtMs", 0L)
            val gold = root.optJSONObject("goldQuote")?.let(::decodeGoldQuote)
            val meta = root.optJSONObject("quoteMeta")?.let(::decodeQuoteMeta) ?: DesktopQuoteMeta()
            val conf = root.optJSONObject("confluence")?.let(::decodeConfluence)
            val syn = root.optJSONObject("synthesis")?.let(::decodeSynthesis)

            val articles = buildList {
                val arr = root.optJSONArray("articles") ?: return@buildList
                for (i in 0 until arr.length()) {
                    arr.optJSONObject(i)?.let { decodeArticle(it) }?.let(::add)
                }
            }
            val events = buildList {
                val arr = root.optJSONArray("calendarEvents") ?: return@buildList
                for (i in 0 until arr.length()) {
                    arr.optJSONObject(i)?.let(::decodeEvent)?.let(::add)
                }
            }
            CachedDesktopSnapshot(
                goldQuote = gold,
                quoteMeta = meta,
                confluence = conf,
                synthesis = syn,
                articles = articles,
                calendarEvents = events,
                savedAtMs = savedAt
            )
        }.getOrNull()
    }

    private fun encodeQuoteMeta(m: DesktopQuoteMeta): JSONObject = JSONObject().apply {
        m.refClose?.let { put("refClose", it) }
        put("refSessionDayKey", m.refSessionDayKey)
        put("refLabelFr", m.refLabelFr)
        put("hasRealChange", m.hasRealChange)
    }

    private fun decodeQuoteMeta(o: JSONObject): DesktopQuoteMeta = DesktopQuoteMeta(
        refClose = o.optDouble("refClose", Double.NaN).takeIf { !it.isNaN() && it > 0.0 },
        refSessionDayKey = o.optString("refSessionDayKey", ""),
        refLabelFr = o.optString("refLabelFr", ""),
        hasRealChange = o.optBoolean("hasRealChange", false)
    )

    private fun encodeGoldQuote(q: GoldSpotQuote): JSONObject = JSONObject().apply {
        put("symbol", q.symbol)
        put("price", q.price)
        put("changePercent", q.changePercent)
        put("updatedAtEpochMs", q.updatedAtEpochMs)
        put("sourceName", q.sourceName)
        q.bid?.let { put("bid", it) }
        q.ask?.let { put("ask", it) }
    }

    private fun decodeGoldQuote(o: JSONObject): GoldSpotQuote? {
        val price = o.optDouble("price", Double.NaN)
        if (price.isNaN() || price <= 0.0) return null
        return GoldSpotQuote(
            symbol = o.optString("symbol", "XAUUSD Spot"),
            price = price,
            changePercent = o.optDouble("changePercent", 0.0).takeIf { !it.isNaN() } ?: 0.0,
            updatedAtEpochMs = o.optLong("updatedAtEpochMs", 0L),
            sourceName = o.optString("sourceName", "Cache"),
            bid = o.optDouble("bid", Double.NaN).takeIf { !it.isNaN() && it > 0.0 },
            ask = o.optDouble("ask", Double.NaN).takeIf { !it.isNaN() && it > 0.0 }
        )
    }

    private fun encodeMacroQuote(q: MacroQuote): JSONObject = JSONObject().apply {
        put("symbol", q.symbol)
        put("labelFr", q.labelFr)
        put("value", q.value)
        put("changePercent", q.changePercent)
        put("unitSuffix", q.unitSuffix)
        put("updatedAtEpochMs", q.updatedAtEpochMs)
        put("sourceName", q.sourceName)
    }

    private fun decodeMacroQuote(o: JSONObject): MacroQuote? {
        val v = o.optDouble("value", Double.NaN)
        if (v.isNaN()) return null
        return MacroQuote(
            symbol = o.optString("symbol"),
            labelFr = o.optString("labelFr"),
            value = v,
            changePercent = o.optDouble("changePercent", 0.0).takeIf { !it.isNaN() } ?: 0.0,
            unitSuffix = o.optString("unitSuffix", ""),
            updatedAtEpochMs = o.optLong("updatedAtEpochMs", 0L),
            sourceName = o.optString("sourceName", "")
        )
    }

    private fun encodeConfluence(c: MacroConfluenceSnapshot): JSONObject = JSONObject().apply {
        c.dxy?.let { put("dxy", encodeMacroQuote(it)) }
        c.us10y?.let { put("us10y", encodeMacroQuote(it)) }
        c.xagUsd?.let { put("xagUsd", encodeMacroQuote(it)) }
        c.vix?.let { put("vix", encodeMacroQuote(it)) }
        c.goldSilverRatio?.let { put("goldSilverRatio", it) }
        put("updatedAtEpochMs", c.updatedAtEpochMs)
        c.keyLevels?.let { put("keyLevels", encodeLevels(it)) }
    }

    private fun decodeConfluence(o: JSONObject): MacroConfluenceSnapshot = MacroConfluenceSnapshot(
        dxy = o.optJSONObject("dxy")?.let(::decodeMacroQuote),
        us10y = o.optJSONObject("us10y")?.let(::decodeMacroQuote),
        xagUsd = o.optJSONObject("xagUsd")?.let(::decodeMacroQuote),
        vix = o.optJSONObject("vix")?.let(::decodeMacroQuote),
        goldSilverRatio = o.optDouble("goldSilverRatio", Double.NaN).takeIf { !it.isNaN() && it > 0.0 },
        keyLevels = o.optJSONObject("keyLevels")?.let(::decodeLevels),
        updatedAtEpochMs = o.optLong("updatedAtEpochMs", 0L)
    )

    private fun encodeLevels(l: KeyMarketLevels): JSONObject = JSONObject().apply {
        l.todayOpen?.let { put("todayOpen", it) }
        l.previousDayHigh?.let { put("previousDayHigh", it) }
        l.previousDayLow?.let { put("previousDayLow", it) }
        l.previousDayClose?.let { put("previousDayClose", it) }
        l.asianRangeHigh?.let { put("asianRangeHigh", it) }
        l.asianRangeLow?.let { put("asianRangeLow", it) }
        put("asianSessionComplete", l.asianSessionComplete)
        put("updatedAtEpochMs", l.updatedAtEpochMs)
        put("sourceName", l.sourceName)
        l.todayHigh?.let { put("todayHigh", it) }
        l.todayLow?.let { put("todayLow", it) }
        l.adrUsd?.let { put("adrUsd", it) }
        val bars = JSONArray()
        l.intradayBars.takeLast(64).forEach { b ->
            bars.put(
                JSONObject()
                    .put("t", b.timestampMs)
                    .put("c", b.close)
                    .put("h", b.high)
                    .put("l", b.low)
            )
        }
        put("bars", bars)
    }

    private fun decodeLevels(o: JSONObject): KeyMarketLevels {
        fun dOrNull(k: String): Double? = if (o.isNull(k)) null else o.optDouble(k, Double.NaN).takeIf { !it.isNaN() && it > 0.0 }
        val bars = buildList {
            val arr = o.optJSONArray("bars") ?: return@buildList
            for (i in 0 until arr.length()) {
                val b = arr.optJSONObject(i) ?: continue
                val c = b.optDouble("c", Double.NaN)
                val h = b.optDouble("h", Double.NaN)
                val l = b.optDouble("l", Double.NaN)
                if (!c.isNaN() && !h.isNaN() && !l.isNaN()) {
                    add(PriceBarPoint(b.optLong("t", 0L), c, h, l))
                }
            }
        }
        return KeyMarketLevels(
            todayOpen = dOrNull("todayOpen"),
            previousDayHigh = dOrNull("previousDayHigh"),
            previousDayLow = dOrNull("previousDayLow"),
            previousDayClose = dOrNull("previousDayClose"),
            asianRangeHigh = dOrNull("asianRangeHigh"),
            asianRangeLow = dOrNull("asianRangeLow"),
            asianSessionComplete = o.optBoolean("asianSessionComplete", false),
            updatedAtEpochMs = o.optLong("updatedAtEpochMs", 0L),
            sourceName = o.optString("sourceName", ""),
            intradayBars = bars,
            todayHigh = dOrNull("todayHigh"),
            todayLow = dOrNull("todayLow"),
            adrUsd = dOrNull("adrUsd")
        )
    }

    private fun encodeSynthesis(s: SessionSynthesis): JSONObject = JSONObject().apply {
        put("globalBias", s.globalBias.name)
        put("globalConviction", s.globalConviction)
        put("sessionHeadlineFr", s.sessionHeadlineFr)
        put("sessionBriefFr", s.sessionBriefFr)
        put("scalpingRiskAlertFr", s.scalpingRiskAlertFr)
        put("generatedAtEpochMs", s.generatedAtEpochMs)
        put("analyzedArticleCount", s.analyzedArticleCount)
        put("sourceHash", s.sourceHash)
        put("scalpingBias", s.scalpingBias.name)
        put("scalpingConviction", s.scalpingConviction)
        put("scalpingBriefFr", s.scalpingBriefFr)
        put("intradayBias", s.intradayBias.name)
        put("intradayConviction", s.intradayConviction)
        put("intradayBriefFr", s.intradayBriefFr)
        val drivers = JSONArray()
        s.drivers.forEach { d ->
            drivers.put(
                JSONObject()
                    .put("factor", d.factor.name)
                    .put("bias", d.bias.name)
                    .put("noteFr", d.noteFr)
            )
        }
        put("drivers", drivers)
    }

    private fun decodeSynthesis(o: JSONObject): SessionSynthesis? {
        val headline = o.optString("sessionHeadlineFr", "")
        if (headline.isBlank()) return null
        val drivers = buildList {
            val arr = o.optJSONArray("drivers") ?: return@buildList
            for (i in 0 until arr.length()) {
                val d = arr.optJSONObject(i) ?: continue
                val f = MacroFactor.fromRaw(d.optString("factor")) ?: continue
                add(MacroDriverStatus(f, DirectionalBias.fromRaw(d.optString("bias")), d.optString("noteFr", "")))
            }
        }
        val gBias = DirectionalBias.fromRaw(o.optString("globalBias"))
        val gConv = o.optInt("globalConviction", 50).coerceIn(0, 100)
        return SessionSynthesis(
            globalBias = gBias,
            globalConviction = gConv,
            sessionHeadlineFr = headline,
            sessionBriefFr = o.optString("sessionBriefFr", ""),
            drivers = drivers,
            scalpingRiskAlertFr = o.optString("scalpingRiskAlertFr", ""),
            generatedAtEpochMs = o.optLong("generatedAtEpochMs", 0L),
            analyzedArticleCount = o.optInt("analyzedArticleCount", 0),
            sourceHash = o.optString("sourceHash", ""),
            scalpingBias = DirectionalBias.fromRaw(o.optString("scalpingBias", gBias.name)),
            scalpingConviction = o.optInt("scalpingConviction", gConv).coerceIn(0, 100),
            scalpingBriefFr = o.optString("scalpingBriefFr", ""),
            intradayBias = DirectionalBias.fromRaw(o.optString("intradayBias", gBias.name)),
            intradayConviction = o.optInt("intradayConviction", gConv).coerceIn(0, 100),
            intradayBriefFr = o.optString("intradayBriefFr", "")
        )
    }

    private fun encodeArticle(a: NewsArticle): JSONObject = JSONObject().apply {
        put("id", a.id)
        put("title", a.title)
        put("rawSnippet", a.rawSnippet)
        put("sourceId", a.sourceId)
        put("sourceName", a.sourceName)
        put("url", a.url)
        put("publishedAtEpochMs", a.publishedAtEpochMs)
        put("fetchedAtEpochMs", a.fetchedAtEpochMs)
        put("summaryFr", a.summaryFr)
        put("bias", a.bias.name)
        put("conviction", a.conviction)
        put("economicReasonFr", a.economicReasonFr)
        put("horizon", a.horizon.name)
        put("impactScore", a.impactScore)
        put("isAnalyzed", a.isAnalyzed)
        val fArr = JSONArray()
        a.macroFactors.forEach { fArr.put(it.name) }
        put("macroFactors", fArr)
    }

    private fun decodeArticle(o: JSONObject): NewsArticle? {
        val id = o.optString("id", "")
        val title = o.optString("title", "")
        if (id.isBlank() || title.isBlank()) return null
        val factors = buildList {
            val arr = o.optJSONArray("macroFactors") ?: return@buildList
            for (i in 0 until arr.length()) {
                MacroFactor.fromRaw(arr.optString(i))?.let(::add)
            }
        }
        return NewsArticle(
            id = id,
            title = title,
            rawSnippet = o.optString("rawSnippet", ""),
            sourceId = o.optString("sourceId", ""),
            sourceName = o.optString("sourceName", ""),
            url = o.optString("url", ""),
            publishedAtEpochMs = o.optLong("publishedAtEpochMs", 0L),
            fetchedAtEpochMs = o.optLong("fetchedAtEpochMs", 0L),
            summaryFr = o.optString("summaryFr", ""),
            bias = DirectionalBias.fromRaw(o.optString("bias")),
            conviction = o.optInt("conviction", 0).coerceIn(0, 100),
            economicReasonFr = o.optString("economicReasonFr", ""),
            horizon = ScalpingHorizon.fromRaw(o.optString("horizon")),
            macroFactors = factors,
            impactScore = o.optInt("impactScore", 5).coerceIn(1, 10),
            isAnalyzed = o.optBoolean("isAnalyzed", false)
        )
    }

    private fun encodeEvent(e: EconomicEvent): JSONObject = JSONObject().apply {
        put("id", e.id)
        put("title", e.title)
        put("country", e.country)
        put("impact", e.impact.name)
        put("scheduledAtEpochMs", e.scheduledAtEpochMs)
        put("forecast", e.forecast)
        put("previous", e.previous)
        put("actual", e.actual)
        put("revisedPrevious", e.revisedPrevious)
        put("period", e.period)
        put("source", e.source)
        put("sourceUrl", e.sourceUrl)
        put("description", e.description)
        put("category", e.category)
        put("feedProvider", e.feedProvider)
        put("updatedAtEpochMs", e.updatedAtEpochMs)
        e.aiBias?.let { put("aiBias", it.name) }
        put("aiConviction", e.aiConviction)
        put("aiSummaryFr", e.aiSummaryFr)
        put("aiScenarioFr", e.aiScenarioFr)
        put("isAiAnalyzed", e.isAiAnalyzed)
    }

    private fun decodeEvent(o: JSONObject): EconomicEvent? {
        val id = o.optString("id", "")
        val title = o.optString("title", "")
        if (id.isBlank() || title.isBlank()) return null
        return EconomicEvent(
            id = id,
            title = title,
            country = o.optString("country", ""),
            impact = EventImpact.entries.firstOrNull { it.name == o.optString("impact") } ?: EventImpact.LOW,
            scheduledAtEpochMs = o.optLong("scheduledAtEpochMs", 0L),
            forecast = o.optString("forecast", ""),
            previous = o.optString("previous", ""),
            actual = o.optString("actual", ""),
            aiBias = o.optString("aiBias", "").takeIf { it.isNotBlank() }?.let { DirectionalBias.fromRaw(it) },
            aiConviction = o.optInt("aiConviction", 0).coerceIn(0, 100),
            aiSummaryFr = o.optString("aiSummaryFr", ""),
            aiScenarioFr = o.optString("aiScenarioFr", ""),
            isAiAnalyzed = o.optBoolean("isAiAnalyzed", false),
            revisedPrevious = o.optString("revisedPrevious", ""),
            period = o.optString("period", ""),
            source = o.optString("source", ""),
            sourceUrl = o.optString("sourceUrl", ""),
            description = o.optString("description", ""),
            category = o.optString("category", ""),
            feedProvider = o.optString("feedProvider", ""),
            updatedAtEpochMs = o.optLong("updatedAtEpochMs", 0L)
        )
    }
}
