package com.example.data.remote

import android.util.Log
import com.example.data.local.DataUsageTracker
import com.example.data.local.LocalSnapshotCache
import com.example.model.EconomicEvent
import com.example.model.EventImpact
import com.example.model.GoldSpotQuote
import com.example.model.MacroSurpriseEvaluator
import com.example.model.NewsSourceCatalog
import com.example.model.NewsSourceDefinition
import com.example.model.RawNewsItem
import com.example.model.SourceAvailability
import com.example.model.SourceHealth
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.util.Calendar
import java.util.Locale
import java.util.TimeZone
import java.util.concurrent.TimeUnit

private const val TAG = "MarketFeedClient"

data class FeedFetchResult(
    val items: List<RawNewsItem>,
    val health: SourceHealth,
    val notModified: Boolean = false
)

data class CalendarFetchResult(
    val events: List<EconomicEvent>,
    val health: SourceHealth,
    val notModified: Boolean = false
)

data class QuoteFetchResult(
    val quote: GoldSpotQuote?,
    val health: SourceHealth
)

object XauRelevanceFilter {
    private val highSignalRegex = Regex(
        pattern = "\\b(" + listOf(
            "gold", "xau", "xauusd", "bullion", "precious metals?", "spot gold", "comex",
            "fed", "fomc", "federal reserve", "powell", "interest rates?", "rate cuts?", "rate hikes?",
            "inflation", "cpi", "pce", "ppi", "core inflation", "deflation",
            "payrolls?", "nfp", "unemployment", "jobless", "labor market", "employment",
            "treasury", "treasuries", "yields?", "real yields?", "10-year", "us10y", "bonds?",
            "dollar", "dxy", "greenback", "usd",
            "central banks?", "ecb", "lagarde", "boj", "bank of england", "boe", "pboc", "snb",
            "geopolitic(?:s|al)?", "tariffs?", "sanctions?", "middle east", "conflicts?", "wars?",
            "safe havens?", "safe-havens?", "gdp", "ism", "pmi", "recession", "stagflation",
            "retail sales", "fed minutes", "l'or", "réserve fédérale", "taux directeurs?"
        ).joinToString("|") + ")\\b",
        options = setOf(RegexOption.IGNORE_CASE)
    )

    fun isRelevantToXauUsd(sourceId: String, title: String, snippet: String): Boolean {
        if (sourceId == "yahoo_gold" || sourceId == "fed_press") {
            // Directly subscribed to GC=F/DXY/TNX and Fed press releases.
            return true
        }
        val haystack = "$title $snippet"
        return highSignalRegex.containsMatchIn(haystack)
    }
}

object XauCalendarFilter {
    private val noiseRegex = Regex(
        pattern = "\\b(crude oil|natural gas|gasoline|distillate|rig count|baker hughes|api weekly|ethanol|beef|pork|corn|wheat|soybean|cotton|sugar|dairy|usda|auction|bill auction|bond auction|note auction|tips auction|frn auction|redbook|nahb|nfib|mba|mortgage|pending home|existing home|new home|building permits|housing starts|wholesale inventories|business inventories|consumer credit|tic long-term|import prices|export prices|factory orders|vehicle sales|ward's|challenger|ibd/tipp|rcmd|car registration|business investment|new car)\\b",
        options = setOf(RegexOption.IGNORE_CASE)
    )

    private val usdKeyDriversRegex = Regex(
        pattern = "\\b(fomc|fed|federal reserve|powell|waller|williams|bowman|barkin|kashkari|goolsbee|bostic|daly|cpi|pce|ppi|nfp|non-farm|nonfarm|payroll|unemployment|jobless|average hourly|jolts|adp|gdp|ism|pmi|retail sales|durable goods|consumer confidence|michigan|personal spending|personal income|treasury|yield|rate|inflation|beige book|jackson hole|minutes|trade balance|empire state|philly fed|industrial production|core)\\b",
        options = setOf(RegexOption.IGNORE_CASE)
    )

    private val majorCentralBankGoldRegex = Regex(
        pattern = "\\b(interest rate|monetary policy|rate decision|policy rate|bank rate|refinancing rate|press conference|ecb|lagarde|boe|bailey|boj|ueda|snb|pboc|cpi|inflation|gdp|gold|pmi)\\b",
        options = setOf(RegexOption.IGNORE_CASE)
    )

    fun isImpactfulForXau(country: String, title: String, impact: EventImpact): Boolean {
        val code = country.trim().uppercase(Locale.US)
        val cleanTitle = title.trim()
        if (cleanTitle.isBlank()) return false

        // Always drop non-gold commodity/ag/mortgage/bond-auction noise regardless of importance
        if (noiseRegex.containsMatchIn(cleanTitle)) return false
        if (cleanTitle.contains("ex energy & housing", ignoreCase = true) ||
            cleanTitle.contains("ex food, energy & housing", ignoreCase = true)
        ) return false

        return when (code) {
            "USD" -> when (impact) {
                EventImpact.HIGH -> true
                EventImpact.MEDIUM -> usdKeyDriversRegex.containsMatchIn(cleanTitle)
                EventImpact.LOW -> usdKeyDriversRegex.containsMatchIn(cleanTitle) &&
                    (cleanTitle.contains("fomc", ignoreCase = true) ||
                        cleanTitle.contains("powell", ignoreCase = true) ||
                        cleanTitle.contains("fed ", ignoreCase = true))
            }
            "EUR", "GBP", "JPY", "CHF", "CNY" ->
                impact == EventImpact.HIGH && majorCentralBankGoldRegex.containsMatchIn(cleanTitle)
            else -> false
        }
    }
}

class MarketFeedClient(
    private val snapshotCache: LocalSnapshotCache? = null
) {

    private val client: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(12, TimeUnit.SECONDS)
        .followRedirects(true)
        .addNetworkInterceptor(DataUsageTracker.networkInterceptor())
        .build()

    suspend fun fetchNewsSource(source: NewsSourceDefinition): FeedFetchResult =
        withContext(Dispatchers.IO) {
            val now = System.currentTimeMillis()
            try {
                val reqBuilder = Request.Builder()
                    .url(source.feedUrl)
                    .header("User-Agent", "Mozilla/5.0 (Linux; Android 14) XauCore/1.0")
                    .header("Accept", "application/rss+xml, application/atom+xml, application/xml, text/xml, */*")
                snapshotCache?.getEtag(source.id)?.let { reqBuilder.header("If-None-Match", it) }
                snapshotCache?.getLastModified(source.id)?.let { reqBuilder.header("If-Modified-Since", it) }
                val request = reqBuilder.build()

                client.newCall(request).execute().use { response ->
                    if (response.code == 304) {
                        return@withContext FeedFetchResult(
                            items = emptyList(),
                            health = SourceHealth(
                                sourceId = source.id,
                                sourceName = source.name,
                                domain = source.domain,
                                category = source.category,
                                availability = SourceAvailability.ONLINE,
                                itemCount = 0,
                                lastCheckedEpochMs = now,
                                errorMessage = "Cache HTTP 304 (aucun octet retéléchargé)"
                            ),
                            notModified = true
                        )
                    }
                    if (!response.isSuccessful) {
                        val err = "HTTP ${response.code} (${response.message.ifBlank { "Erreur serveur" }})"
                        return@withContext FeedFetchResult(
                            items = emptyList(),
                            health = SourceHealth(
                                sourceId = source.id,
                                sourceName = source.name,
                                domain = source.domain,
                                category = source.category,
                                availability = SourceAvailability.UNAVAILABLE,
                                itemCount = 0,
                                lastCheckedEpochMs = now,
                                errorMessage = err
                            )
                        )
                    }

                    val body = response.body?.string().orEmpty()
                    if (body.isBlank()) {
                        return@withContext FeedFetchResult(
                            items = emptyList(),
                            health = SourceHealth(
                                sourceId = source.id,
                                sourceName = source.name,
                                domain = source.domain,
                                category = source.category,
                                availability = SourceAvailability.UNAVAILABLE,
                                itemCount = 0,
                                lastCheckedEpochMs = now,
                                errorMessage = "Flux vide retourné par ${source.domain}"
                            )
                        )
                    }

                    snapshotCache?.saveHttpValidators(
                        sourceId = source.id,
                        etag = response.header("ETag"),
                        lastModified = response.header("Last-Modified")
                    )

                    val parsed = RssFeedParser.parse(
                        xmlContent = body,
                        sourceId = source.id,
                        sourceName = source.name,
                        nowEpochMs = now
                    )
                    val filtered = parsed.filter {
                        XauRelevanceFilter.isRelevantToXauUsd(source.id, it.title, it.snippet)
                    }.take(15)

                    FeedFetchResult(
                        items = filtered,
                        health = SourceHealth(
                            sourceId = source.id,
                            sourceName = source.name,
                            domain = source.domain,
                            category = source.category,
                            availability = SourceAvailability.ONLINE,
                            itemCount = filtered.size,
                            lastCheckedEpochMs = now
                        )
                    )
                }
            } catch (e: Exception) {
                Log.w(TAG, "Failed fetching ${source.id}", e)
                FeedFetchResult(
                    items = emptyList(),
                    health = SourceHealth(
                        sourceId = source.id,
                        sourceName = source.name,
                        domain = source.domain,
                        category = source.category,
                        availability = SourceAvailability.UNAVAILABLE,
                        itemCount = 0,
                        lastCheckedEpochMs = now,
                        errorMessage = e.localizedMessage ?: "Erreur réseau"
                    )
                )
            }
        }

    private fun formatIsoUtc(epochMs: Long): String {
        val sdf = java.text.SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss.SSS'Z'", Locale.US)
        sdf.timeZone = TimeZone.getTimeZone("UTC")
        return sdf.format(java.util.Date(epochMs))
    }

    private fun formatDateUtc(epochMs: Long): String {
        val sdf = java.text.SimpleDateFormat("yyyy-MM-dd", Locale.US)
        sdf.timeZone = TimeZone.getTimeZone("UTC")
        return sdf.format(java.util.Date(epochMs))
    }

    private fun mapCountryToCurrency(countryCode: String, rawCurrency: String): String {
        val cc = countryCode.trim().uppercase(Locale.US)
        val cur = rawCurrency.trim().uppercase(Locale.US)
        if (cur in setOf("USD", "EUR", "GBP", "JPY", "CHF", "CNY")) return cur
        return when (cc) {
            "US" -> "USD"
            "EU", "DE", "FR", "IT", "ES", "NL" -> "EUR"
            "GB", "UK" -> "GBP"
            "JP" -> "JPY"
            "CH" -> "CHF"
            "CN" -> "CNY"
            else -> cur.ifBlank { cc }
        }
    }

    private fun stableCalendarEventId(currency: String, title: String, epochMs: Long): String {
        val minuteBucket = epochMs / 60_000L
        return RssFeedParser.stableId("cal|$currency|${MacroSurpriseEvaluator.normalizeMatchKey(title)}|$minuteBucket")
    }

    private fun fetchTradingViewCalendarEvents(
        fromMs: Long,
        toMs: Long,
        now: Long
    ): List<EconomicEvent> {
        val fromIso = formatIsoUtc(fromMs)
        val toIso = formatIsoUtc(toMs)
        val url = "https://economic-calendar.tradingview.com/events" +
            "?from=$fromIso&to=$toIso&countries=US,EU,DE,FR,GB,JP,CH,CN&minImportance=0"

        val request = Request.Builder()
            .url(url)
            .header("User-Agent", "Mozilla/5.0 (Linux; Android 14; Mobile) AppleWebKit/537.36 Chrome/124.0.0.0 Safari/537.36")
            .header("Accept", "application/json")
            .header("Origin", "https://www.tradingview.com")
            .header("Referer", "https://www.tradingview.com/")
            .build()

        client.newCall(request).execute().use { response ->
            if (!response.isSuccessful) {
                throw IllegalStateException("Trading Economics HTTP ${response.code}")
            }
            val body = response.body?.string().orEmpty()
            if (body.isBlank()) return emptyList()

            val arr = JSONObject(body).optJSONArray("result") ?: return emptyList()
            val results = mutableListOf<EconomicEvent>()
            val seenIds = mutableSetOf<String>()

            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val title = obj.optString("title", "").trim()
                if (title.isBlank()) continue

                val countryRaw = obj.optString("country", "").trim()
                val currencyRaw = obj.optString("currency", "").trim()
                val currency = mapCountryToCurrency(countryRaw, currencyRaw)
                val dateStr = obj.optString("date", "")
                val epochMs = RssFeedParser.parseDateToEpoch(dateStr) ?: continue

                val importanceInt = obj.optInt("importance", -1)
                val impact = when {
                    importanceInt >= 1 -> EventImpact.HIGH
                    importanceInt == 0 -> EventImpact.MEDIUM
                    else -> EventImpact.LOW
                }
                if (!XauCalendarFilter.isImpactfulForXau(currency, title, impact)) continue

                val unit = if (obj.isNull("unit")) "" else obj.optString("unit", "")
                val scale = if (obj.isNull("scale")) "" else obj.optString("scale", "")

                val actual = if (obj.isNull("actual")) "" else {
                    val v = obj.optDouble("actual", Double.NaN)
                    if (v.isNaN()) "" else MacroSurpriseEvaluator.formatMacroNumber(v, unit, scale)
                }
                val forecast = if (obj.isNull("forecast")) "" else {
                    val v = obj.optDouble("forecast", Double.NaN)
                    if (v.isNaN()) "" else MacroSurpriseEvaluator.formatMacroNumber(v, unit, scale)
                }
                val previous = if (obj.isNull("previous")) "" else {
                    val v = obj.optDouble("previous", Double.NaN)
                    if (v.isNaN()) "" else MacroSurpriseEvaluator.formatMacroNumber(v, unit, scale)
                }

                val period = listOf(
                    if (obj.isNull("period")) "" else obj.optString("period", "").trim(),
                    if (obj.isNull("referencePeriod")) "" else obj.optString("referencePeriod", "").trim()
                ).firstOrNull { it.isNotBlank() }.orEmpty()

                val sourceName = if (obj.isNull("source")) "" else obj.optString("source", "").trim()
                val sourceUrl = if (obj.isNull("source_url")) "" else obj.optString("source_url", "").trim()
                    .let { if (it.startsWith("http://") || it.startsWith("https://")) it else "" }
                val comment = if (obj.isNull("comment")) "" else obj.optString("comment", "").trim()
                val category = if (obj.isNull("category")) "" else obj.optString("category", "").trim()

                val id = stableCalendarEventId(currency, title, epochMs)
                if (!seenIds.add(id)) continue

                results.add(
                    EconomicEvent(
                        id = id,
                        title = title,
                        country = currency,
                        impact = impact,
                        scheduledAtEpochMs = epochMs,
                        forecast = forecast,
                        previous = previous,
                        actual = actual,
                        period = period,
                        source = sourceName,
                        sourceUrl = sourceUrl,
                        description = comment,
                        category = category,
                        feedProvider = "Trading Economics",
                        updatedAtEpochMs = now
                    )
                )
            }
            return results.sortedBy { it.scheduledAtEpochMs }
        }
    }

    private fun fetchBiQuoteCalendarEvents(
        fromMs: Long,
        toMs: Long,
        now: Long
    ): List<EconomicEvent> {
        val fromDate = formatDateUtc(fromMs)
        val toDate = formatDateUtc(toMs)
        val url = "https://biquote.io/api/calendar?countries=US,EU,GB,JP,CH,CN&from=$fromDate&to=$toDate"

        val request = Request.Builder()
            .url(url)
            .header("User-Agent", "Mozilla/5.0 (Linux; Android 14) XauCore/1.0")
            .header("Accept", "application/json")
            .build()

        client.newCall(request).execute().use { response ->
            if (!response.isSuccessful) {
                throw IllegalStateException("BiQuote HTTP ${response.code}")
            }
            val body = response.body?.string().orEmpty()
            if (body.isBlank()) return emptyList()

            val arr = JSONArray(body)
            val results = mutableListOf<EconomicEvent>()
            val seenIds = mutableSetOf<String>()

            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val title = obj.optString("name", "").trim()
                if (title.isBlank()) continue

                val countryRaw = obj.optString("countryCode", "")
                val currency = mapCountryToCurrency(countryRaw, obj.optString("currency", ""))
                val timeStr = obj.optString("time", "")
                val epochMs = RssFeedParser.parseDateToEpoch(timeStr) ?: continue

                val impact = EventImpact.fromRaw(obj.optString("importance", "low"))
                if (!XauCalendarFilter.isImpactfulForXau(currency, title, impact)) continue

                val unitRaw = obj.optString("unit", "").lowercase(Locale.US)
                val unit = when (unitRaw) {
                    "percent" -> "%"
                    "currency" -> "$"
                    else -> ""
                }
                val multRaw = obj.optString("multiplier", "").lowercase(Locale.US)
                val scale = when (multRaw) {
                    "thousands" -> "K"
                    "millions" -> "M"
                    "billions" -> "B"
                    "trillions" -> "T"
                    else -> ""
                }
                val digits = if (obj.isNull("digits")) null else obj.optInt("digits", 1).coerceIn(0, 3)

                fun fmt(key: String): String {
                    if (obj.isNull(key)) return ""
                    val v = obj.optDouble(key, Double.NaN)
                    return if (v.isNaN()) "" else MacroSurpriseEvaluator.formatMacroNumber(v, unit, scale, digits)
                }

                val actual = fmt("actual")
                val forecast = fmt("forecast")
                val previous = fmt("previous")
                val revisedPrev = fmt("revisedPrevious")
                val periodRaw = if (obj.isNull("period")) "" else obj.optString("period", "").take(7)
                val sourceUrl = if (obj.isNull("sourceUrl")) "" else obj.optString("sourceUrl", "").trim()
                    .let { if (it.startsWith("http://") || it.startsWith("https://")) it else "" }
                val sector = if (obj.isNull("sector")) "" else obj.optString("sector", "").trim()

                val id = stableCalendarEventId(currency, title, epochMs)
                if (!seenIds.add(id)) continue

                results.add(
                    EconomicEvent(
                        id = id,
                        title = title,
                        country = currency,
                        impact = impact,
                        scheduledAtEpochMs = epochMs,
                        forecast = forecast,
                        previous = previous,
                        actual = actual,
                        revisedPrevious = revisedPrev,
                        period = periodRaw,
                        source = sourceUrl.removePrefix("https://").removePrefix("http://").trimEnd('/'),
                        sourceUrl = sourceUrl,
                        category = sector,
                        feedProvider = "BiQuote",
                        updatedAtEpochMs = now
                    )
                )
            }
            return results.sortedBy { it.scheduledAtEpochMs }
        }
    }

    private fun fetchForexFactoryFallback(now: Long): List<EconomicEvent> {
        val request = Request.Builder()
            .url("https://nfs.faireconomy.media/ff_calendar_thisweek.json")
            .header("User-Agent", "Mozilla/5.0 (Linux; Android 14) XauCore/1.0")
            .header("Accept", "application/json")
            .build()

        client.newCall(request).execute().use { response ->
            if (!response.isSuccessful) {
                throw IllegalStateException("ForexFactory HTTP ${response.code}")
            }
            val body = response.body?.string().orEmpty()
            if (body.isBlank()) return emptyList()
            val arr = JSONArray(body)
            val results = mutableListOf<EconomicEvent>()
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val title = obj.optString("title", "").trim()
                val country = obj.optString("country", "").trim().uppercase(Locale.US)
                val dateStr = obj.optString("date", "")
                val impact = EventImpact.fromRaw(obj.optString("impact", "Low"))
                if (!XauCalendarFilter.isImpactfulForXau(country, title, impact)) continue
                val epochMs = RssFeedParser.parseDateToEpoch(dateStr) ?: continue
                results.add(
                    EconomicEvent(
                        id = stableCalendarEventId(country, title, epochMs),
                        title = title,
                        country = country,
                        impact = impact,
                        scheduledAtEpochMs = epochMs,
                        forecast = obj.optString("forecast", ""),
                        previous = obj.optString("previous", ""),
                        actual = obj.optString("actual", ""),
                        feedProvider = "ForexFactory",
                        updatedAtEpochMs = now
                    )
                )
            }
            return results.sortedBy { it.scheduledAtEpochMs }
        }
    }

    private fun enrichWithBiQuote(
        primary: List<EconomicEvent>,
        biQuoteEvents: List<EconomicEvent>
    ): List<EconomicEvent> {
        if (biQuoteEvents.isEmpty()) return primary
        val bqBySlotAndKey = biQuoteEvents.associateBy {
            "${it.country}|${it.scheduledAtEpochMs / 60_000L}|${MacroSurpriseEvaluator.normalizeMatchKey(it.title)}"
        }
        val bqBySlot = biQuoteEvents.groupBy { "${it.country}|${it.scheduledAtEpochMs / 60_000L}" }

        return primary.map { ev ->
            val slot = "${ev.country}|${ev.scheduledAtEpochMs / 60_000L}"
            val normKey = MacroSurpriseEvaluator.normalizeMatchKey(ev.title)
            val exactMatch = bqBySlotAndKey["$slot|$normKey"]
            val fuzzyMatch = exactMatch ?: bqBySlot[slot]?.firstOrNull { candidate ->
                val ck = MacroSurpriseEvaluator.normalizeMatchKey(candidate.title)
                (normKey.contains("corepce") && ck.contains("corepce")) ||
                    (normKey.contains("durablegoods") && !normKey.contains("core") && ck.contains("durablegoods") && !ck.contains("core")) ||
                    (normKey.contains("joblessclaims") && ck.contains("joblessclaims")) ||
                    (normKey.contains("gdp") && normKey.contains("qoq") && ck.contains("gdp") && ck.contains("qoq") && !ck.contains("price")) ||
                    (normKey.contains("cpi") && normKey.contains("mom") && !normKey.contains("core") && ck.contains("cpi") && ck.contains("mom") && !ck.contains("core")) ||
                    (normKey.contains("corecpi") && normKey.contains("mom") && ck.contains("corecpi") && ck.contains("mom")) ||
                    (normKey.contains("nonfarm") && ck.contains("nonfarm")) ||
                    (normKey.contains("unemploymentrate") && ck.contains("unemploymentrate")) ||
                    (normKey.contains("retailsales") && !normKey.contains("core") && ck.contains("retailsales") && !ck.contains("core")) ||
                    (normKey.contains("consumerconfidence") && ck.contains("consumerconfidence"))
            }
            if (fuzzyMatch == null) ev else ev.copy(
                actual = ev.actual.ifBlank { fuzzyMatch.actual },
                forecast = ev.forecast.ifBlank { fuzzyMatch.forecast },
                previous = ev.previous.ifBlank { fuzzyMatch.previous },
                revisedPrevious = ev.revisedPrevious.ifBlank { fuzzyMatch.revisedPrevious },
                sourceUrl = ev.sourceUrl.ifBlank { fuzzyMatch.sourceUrl }
            )
        }
    }

    suspend fun fetchEconomicCalendar(sniperMode: Boolean = false): CalendarFetchResult =
        withContext(Dispatchers.IO) {
            val source = NewsSourceCatalog.calendarSource
            val now = System.currentTimeMillis()
            val fromMs = if (sniperMode) now - 6 * 3_600_000L else now - 2 * 24 * 3_600_000L
            val toMs = if (sniperMode) now + 6 * 3_600_000L else now + 7 * 24 * 3_600_000L

            var tvEvents: List<EconomicEvent>? = null
            var tvError: String? = null
            var bqEvents: List<EconomicEvent>? = null
            var bqError: String? = null

            // Primary: TradingView / Trading Economics (live actual + official source + period + definition)
            try {
                tvEvents = fetchTradingViewCalendarEvents(fromMs, toMs, now)
            } catch (e: Exception) {
                tvError = e.localizedMessage ?: "Trading Economics indisponible"
                Log.w(TAG, "TradingView calendar failed", e)
            }

            // Determine whether BiQuote is needed:
            // - Always in full mode (adds revisedPrevious + backfills any missing actuals, only ~5 KB)
            // - In sniper mode only if TradingView failed OR has a released event still missing Actual
            val hasMissingDueActual = tvEvents.orEmpty().any {
                it.actual.isBlank() && it.scheduledAtEpochMs <= now + 15_000L && it.scheduledAtEpochMs >= now - 2 * 3_600_000L
            }
            val shouldQueryBiQuote = tvEvents.isNullOrEmpty() || !sniperMode || hasMissingDueActual
            if (shouldQueryBiQuote) {
                try {
                    bqEvents = fetchBiQuoteCalendarEvents(fromMs, toMs, now)
                } catch (e: Exception) {
                    bqError = e.localizedMessage ?: "BiQuote indisponible"
                    Log.w(TAG, "BiQuote calendar failed", e)
                }
            }

            if (!tvEvents.isNullOrEmpty()) {
                val merged = if (!bqEvents.isNullOrEmpty()) enrichWithBiQuote(tvEvents, bqEvents) else tvEvents
                val providerLabel = if (!bqEvents.isNullOrEmpty()) {
                    "Trading Economics + BiQuote"
                } else {
                    "Trading Economics"
                }
                return@withContext CalendarFetchResult(
                    events = merged,
                    health = SourceHealth(
                        sourceId = source.id,
                        sourceName = source.name,
                        domain = source.domain,
                        category = source.category,
                        availability = SourceAvailability.ONLINE,
                        itemCount = merged.size,
                        lastCheckedEpochMs = now,
                        errorMessage = "Flux live : $providerLabel"
                    )
                )
            }

            if (!bqEvents.isNullOrEmpty()) {
                return@withContext CalendarFetchResult(
                    events = bqEvents,
                    health = SourceHealth(
                        sourceId = source.id,
                        sourceName = source.name,
                        domain = "biquote.io",
                        category = source.category,
                        availability = SourceAvailability.ONLINE,
                        itemCount = bqEvents.size,
                        lastCheckedEpochMs = now,
                        errorMessage = "Secours live : BiQuote"
                    )
                )
            }

            // Tertiary fallback: ForexFactory weekly JSON
            try {
                val ffEvents = fetchForexFactoryFallback(now)
                if (ffEvents.isNotEmpty()) {
                    return@withContext CalendarFetchResult(
                        events = ffEvents,
                        health = SourceHealth(
                            sourceId = source.id,
                            sourceName = source.name,
                            domain = "nfs.faireconomy.media",
                            category = source.category,
                            availability = SourceAvailability.ONLINE,
                            itemCount = ffEvents.size,
                            lastCheckedEpochMs = now,
                            errorMessage = "Secours : ForexFactory (chiffres réels différés)"
                        )
                    )
                }
            } catch (e: Exception) {
                Log.w(TAG, "ForexFactory fallback failed", e)
            }

            CalendarFetchResult(
                events = emptyList(),
                health = SourceHealth(
                    sourceId = source.id,
                    sourceName = source.name,
                    domain = source.domain,
                    category = source.category,
                    availability = SourceAvailability.UNAVAILABLE,
                    itemCount = 0,
                    lastCheckedEpochMs = now,
                    errorMessage = tvError ?: bqError ?: "Calendrier indisponible"
                )
            )
        }

    private data class GoldPriceOrgSnapshot(
        val price: Double,
        val prevClose: Double,
        val changePct: Double
    )

    private data class YahooQuoteSnapshot(
        val price: Double,
        val prevClose: Double,
        val nySessionClose: Double,
        val changePct: Double
    )

    private data class TradingViewSpotSnapshot(
        val symbol: String,
        val price: Double,
        val prevClose: Double,
        val changePct: Double
    )

    private data class SwissquoteBbo(
        val bid: Double,
        val ask: Double,
        val mid: Double
    )

    private data class ParallelQuoteFetch(
        val swissBbo: SwissquoteBbo?,
        val tvSpot: TradingViewSpotSnapshot?,
        val goldPriceOrg: GoldPriceOrgSnapshot?,
        val yahooXauSpot: YahooQuoteSnapshot?
    )

    private fun fetchSwissquoteBbo(url: String): SwissquoteBbo? {
        val request = Request.Builder()
            .url(url)
            .header("User-Agent", "Mozilla/5.0 (Linux; Android 14) XauCore/1.0")
            .header("Accept", "application/json")
            .build()

        client.newCall(request).execute().use { response ->
            if (!response.isSuccessful) return null
            val body = response.body?.string().orEmpty()
            val arr = JSONArray(body)
            for (i in 0 until arr.length()) {
                val entry = arr.optJSONObject(i) ?: continue
                val profiles = entry.optJSONArray("spreadProfilePrices") ?: continue
                var fallbackBbo: SwissquoteBbo? = null
                for (j in 0 until profiles.length()) {
                    val tier = profiles.optJSONObject(j) ?: continue
                    val bid = tier.optDouble("bid", Double.NaN)
                    val ask = tier.optDouble("ask", Double.NaN)
                    if (!bid.isNaN() && !ask.isNaN() && bid > 0.0 && ask > 0.0 && ask >= bid) {
                        val bbo = SwissquoteBbo(bid = bid, ask = ask, mid = (bid + ask) / 2.0)
                        val profileName = tier.optString("spreadProfile").lowercase(Locale.US)
                        if (profileName == "standard" || profileName == "prime") {
                            return bbo
                        }
                        if (fallbackBbo == null) fallbackBbo = bbo
                    }
                }
                if (fallbackBbo != null) return fallbackBbo
            }
            return null
        }
    }

    private fun fetchGoldPriceOrgSpot(): GoldPriceOrgSnapshot? {
        val request = Request.Builder()
            .url("https://data-asg.goldprice.org/dbXRates/USD")
            .header("User-Agent", "Mozilla/5.0 (Linux; Android 14; Mobile) AppleWebKit/537.36 Chrome/124.0.0.0 Safari/537.36")
            .header("Accept", "application/json, text/plain, */*")
            .header("Referer", "https://goldprice.org/")
            .header("Origin", "https://goldprice.org")
            .build()

        client.newCall(request).execute().use { response ->
            if (!response.isSuccessful) return null
            val body = response.body?.string().orEmpty()
            val root = JSONObject(body)
            val item = root.optJSONArray("items")?.optJSONObject(0) ?: return null
            val price = item.optDouble("xauPrice", Double.NaN)
            if (price.isNaN() || price <= 0.0) return null
            val prevClose = item.optDouble("xauClose", Double.NaN)
            val pcXau = item.optDouble("pcXau", Double.NaN)
            val changePct = when {
                !pcXau.isNaN() -> pcXau
                !prevClose.isNaN() && prevClose > 0.0 -> ((price - prevClose) / prevClose) * 100.0
                else -> 0.0
            }
            return GoldPriceOrgSnapshot(price = price, prevClose = prevClose, changePct = changePct)
        }
    }

    private fun fetchTradingViewXauSpot(): TradingViewSpotSnapshot? {
        val tickers = listOf("OANDA:XAUUSD", "FX_IDC:XAUUSD", "FOREXCOM:XAUUSD", "CAPITALCOM:GOLD", "TVC:GOLD")
        val payload = JSONObject()
            .put(
                "symbols",
                JSONObject()
                    .put("tickers", JSONArray(tickers))
                    .put("query", JSONObject().put("types", JSONArray()))
            )
            .put("columns", JSONArray(listOf("name", "close", "change", "change_abs", "open")))
            .toString()

        val bySymbol = mutableMapOf<String, TradingViewSpotSnapshot>()
        val endpoints = listOf(
            "https://scanner.tradingview.com/cfd/scan",
            "https://scanner.tradingview.com/forex/scan",
            "https://scanner.tradingview.com/global/scan"
        )
        for (url in endpoints) {
            val request = Request.Builder()
                .url(url)
                .header("User-Agent", "Mozilla/5.0 (Linux; Android 14; Mobile) AppleWebKit/537.36 Chrome/126.0.0.0 Safari/537.36")
                .header("Accept", "application/json")
                .header("Origin", "https://www.tradingview.com")
                .header("Referer", "https://www.tradingview.com/")
                .post(payload.toRequestBody("application/json; charset=utf-8".toMediaType()))
                .build()

            runCatching {
                client.newCall(request).execute().use { response ->
                    if (!response.isSuccessful) return@use
                    val body = response.body?.string().orEmpty()
                    val data = JSONObject(body).optJSONArray("data") ?: return@use
                    for (i in 0 until data.length()) {
                        val entry = data.optJSONObject(i) ?: continue
                        val sym = entry.optString("s")
                        val cols = entry.optJSONArray("d") ?: continue
                        val close = cols.optDouble(1, Double.NaN)
                        if (close.isNaN() || close <= 0.0) continue
                        val change = cols.optDouble(2, Double.NaN)
                        val changeAbs = cols.optDouble(3, Double.NaN)
                        val open = cols.optDouble(4, Double.NaN)
                        val prevClose = when {
                            !changeAbs.isNaN() && (close - changeAbs) > 0.0 -> close - changeAbs
                            !change.isNaN() && (1.0 + (change / 100.0)) > 0.0 -> close / (1.0 + (change / 100.0))
                            !open.isNaN() && open > 0.0 -> open
                            else -> Double.NaN
                        }
                        val resolvedPct = when {
                            !change.isNaN() -> change
                            !prevClose.isNaN() && prevClose > 0.0 -> ((close - prevClose) / prevClose) * 100.0
                            else -> Double.NaN
                        }
                        if (!resolvedPct.isNaN() || !prevClose.isNaN()) {
                            bySymbol[sym] = TradingViewSpotSnapshot(
                                symbol = sym,
                                price = close,
                                prevClose = prevClose,
                                changePct = resolvedPct
                            )
                        }
                    }
                }
            }
            if (bySymbol.containsKey("OANDA:XAUUSD") || bySymbol.containsKey("FX_IDC:XAUUSD")) break
        }
        return tickers.firstNotNullOfOrNull { bySymbol[it] } ?: bySymbol.values.firstOrNull()
    }

    /**
     * Returns the epoch ms of the reference close used by Forex/XAUUSD brokers (17:00 America/New_York).
     */
    private fun computeLastForexSessionCloseMs(nowMs: Long): Long {
        val nyTz = TimeZone.getTimeZone("America/New_York")
        val cal = Calendar.getInstance(nyTz).apply { timeInMillis = nowMs }
        val dow = cal.get(Calendar.DAY_OF_WEEK)
        val hour = cal.get(Calendar.HOUR_OF_DAY)

        val daysBack = when {
            dow == Calendar.SUNDAY -> 2               // Friday 17:00 NY
            dow == Calendar.MONDAY && hour < 17 -> 3  // Friday 17:00 NY
            dow == Calendar.SATURDAY -> 1             // Friday 17:00 NY
            dow == Calendar.FRIDAY && hour >= 17 -> 0 // Friday 17:00 NY (just closed)
            hour >= 17 -> 0                           // New daily session opened today at 17:00 NY
            else -> 1                                 // Yesterday 17:00 NY
        }

        cal.add(Calendar.DAY_OF_YEAR, -daysBack)
        cal.set(Calendar.HOUR_OF_DAY, 17)
        cal.set(Calendar.MINUTE, 0)
        cal.set(Calendar.SECOND, 0)
        cal.set(Calendar.MILLISECOND, 0)
        return cal.timeInMillis
    }

    private fun fetchYahooChartQuote(symbol: String, nowMs: Long = System.currentTimeMillis()): YahooQuoteSnapshot? {
        val url = "https://query1.finance.yahoo.com/v8/finance/chart/$symbol?interval=1h&range=5d"
        val request = Request.Builder()
            .url(url)
            .header("User-Agent", "Mozilla/5.0 (Linux; Android 14) XauCore/1.0")
            .header("Accept", "application/json")
            .build()

        client.newCall(request).execute().use { response ->
            if (!response.isSuccessful) return null
            val body = response.body?.string().orEmpty()
            val result = JSONObject(body)
                .optJSONObject("chart")
                ?.optJSONArray("result")
                ?.optJSONObject(0)
                ?: return null
            val meta = result.optJSONObject("meta") ?: return null
            val price = meta.optDouble("regularMarketPrice", Double.NaN)
            if (price.isNaN() || price <= 0.0) return null
            val prevClose = meta.optDouble("regularMarketPreviousClose", Double.NaN)
                .let { if (it.isNaN() || it <= 0.0) meta.optDouble("previousClose", Double.NaN) else it }

            var nySessionClose = Double.NaN
            val timestamps = result.optJSONArray("timestamp")
            val closes = result.optJSONObject("indicators")
                ?.optJSONArray("quote")
                ?.optJSONObject(0)
                ?.optJSONArray("close")
            if (timestamps != null && closes != null) {
                val targetCloseMs = computeLastForexSessionCloseMs(nowMs)
                for (i in 0 until minOf(timestamps.length(), closes.length())) {
                    val barStartMs = timestamps.optLong(i, 0L) * 1000L
                    val barClose = closes.optDouble(i, Double.NaN)
                    if (barStartMs in (targetCloseMs - 8 * 3_600_000L)..(targetCloseMs - 1L) &&
                        !barClose.isNaN() && barClose > 0.0
                    ) {
                        nySessionClose = barClose
                    }
                }
            }

            val refClose = when {
                !nySessionClose.isNaN() && nySessionClose > 0.0 -> nySessionClose
                !prevClose.isNaN() && prevClose > 0.0 -> prevClose
                else -> Double.NaN
            }
            val changePct = if (!refClose.isNaN() && refClose > 0.0) {
                ((price - refClose) / refClose) * 100.0
            } else {
                Double.NaN
            }
            return YahooQuoteSnapshot(
                price = price,
                prevClose = prevClose,
                nySessionClose = nySessionClose,
                changePct = changePct
            )
        }
    }

    private fun fetchStooqSpotOpen(): Double? {
        val request = Request.Builder()
            .url("https://stooq.com/q/l/?s=xauusd&f=sd2t2ohlcv&h&e=csv")
            .header("User-Agent", "Mozilla/5.0 (Linux; Android 14) XauCore/1.0")
            .header("Accept", "text/csv,text/plain,*/*")
            .build()

        client.newCall(request).execute().use { response ->
            if (!response.isSuccessful) return null
            val lines = response.body?.string().orEmpty().lines().filter { it.isNotBlank() }
            if (lines.size < 2) return null
            val cols = lines[1].split(",")
            // Symbol,Date,Time,Open,High,Low,Close,Volume -> index 3 is Open
            val open = cols.getOrNull(3)?.trim()?.toDoubleOrNull() ?: return null
            return if (open > 0.0) open else null
        }
    }

    private fun fetchGoldApiSpot(): Double? {
        val request = Request.Builder()
            .url("https://api.gold-api.com/price/XAU")
            .header("User-Agent", "Mozilla/5.0 (Linux; Android 14) XauCore/1.0")
            .header("Accept", "application/json")
            .build()

        client.newCall(request).execute().use { response ->
            if (!response.isSuccessful) return null
            val body = response.body?.string().orEmpty()
            val price = JSONObject(body).optDouble("price", Double.NaN)
            return if (!price.isNaN() && price > 0.0) price else null
        }
    }

    suspend fun fetchGoldReferenceQuote(
        cachedKeyLevels: com.example.model.KeyMarketLevels? = null
    ): QuoteFetchResult = withContext(Dispatchers.IO) {
        val source = NewsSourceCatalog.goldQuoteSource
        val now = System.currentTimeMillis()
        try {
            val fetched = coroutineScope {
                val swissDeferred = async {
                    runCatching { fetchSwissquoteBbo(source.feedUrl) }
                        .onFailure { Log.w(TAG, "Swissquote XAUUSD spot fetch failed", it) }
                        .getOrNull()
                }
                val tvDeferred = async {
                    runCatching { fetchTradingViewXauSpot() }
                        .onFailure { Log.w(TAG, "TradingView XAUUSD spot fetch failed", it) }
                        .getOrNull()
                }
                val gpDeferred = async {
                    runCatching { fetchGoldPriceOrgSpot() }
                        .onFailure { Log.w(TAG, "GoldPrice.org XAUUSD spot fetch failed", it) }
                        .getOrNull()
                }
                val yahooSpotDeferred = async {
                    runCatching { fetchYahooChartQuote("XAUUSD=X", now) }
                        .onFailure { Log.w(TAG, "Yahoo XAUUSD=X fetch failed", it) }
                        .getOrNull()
                }
                ParallelQuoteFetch(
                    swissBbo = swissDeferred.await(),
                    tvSpot = tvDeferred.await(),
                    goldPriceOrg = gpDeferred.await(),
                    yahooXauSpot = yahooSpotDeferred.await()
                )
            }

            val swissBbo = fetched.swissBbo
            val swissPrice = swissBbo?.mid
            val tvData = fetched.tvSpot
            val gpData = fetched.goldPriceOrg
            val yahooData = fetched.yahooXauSpot

            val refPriceProbe = swissPrice ?: tvData?.price ?: gpData?.price ?: yahooData?.price
            fun isNonFlat(prev: Double?): Boolean = prev != null && !prev.isNaN() && prev > 0.0 &&
                (refPriceProbe == null || kotlin.math.abs(refPriceProbe - prev) / prev > 0.00001)

            val hasPrimaryClose = isNonFlat(tvData?.prevClose) || isNonFlat(yahooData?.nySessionClose)
            val gcSpot = if (!hasPrimaryClose) {
                runCatching { fetchYahooChartQuote("GC=F", now) }.getOrNull()
            } else null
            val stooqOpen = if (!hasPrimaryClose && gcSpot == null && cachedKeyLevels?.previousDayClose == null) {
                runCatching { fetchStooqSpotOpen() }.getOrNull()
            } else null

            fun resolveChangePct(liveSpot: Double): Double {
                val candidates = mutableListOf<Double>()
                // 1. TradingView (OANDA / FX_IDC / FOREXCOM / TVC) aligned with 17:00 NY Forex daily close
                tvData?.prevClose?.takeIf { !it.isNaN() && it > 0.0 }?.let { prev ->
                    candidates.add(((liveSpot - prev) / prev) * 100.0)
                }
                tvData?.changePct?.takeIf { !it.isNaN() }?.let { pct ->
                    candidates.add(pct)
                }
                // 2. Yahoo XAUUSD=X exact 17:00 NY session rollover H1 bar close
                yahooData?.nySessionClose?.takeIf { !it.isNaN() && it > 0.0 }?.let { yhNyClose ->
                    candidates.add(((liveSpot - yhNyClose) / yhNyClose) * 100.0)
                }
                // 3. Yahoo XAUUSD=X metadata regularMarketPreviousClose / previousClose
                yahooData?.prevClose?.takeIf { !it.isNaN() && it > 0.0 }?.let { yhPrev ->
                    candidates.add(((liveSpot - yhPrev) / yhPrev) * 100.0)
                }
                // 4. Cached/live real H1 previousDayClose (0 extra bytes!)
                cachedKeyLevels?.previousDayClose?.takeIf { it > 0.0 }?.let { pdc ->
                    candidates.add(((liveSpot - pdc) / pdc) * 100.0)
                }
                // 5. Gold Futures GC=F % change
                gcSpot?.changePct?.takeIf { !it.isNaN() }?.let { pct ->
                    candidates.add(pct)
                }
                // 6. GoldPrice.org xauClose / pcXau
                gpData?.prevClose?.takeIf { !it.isNaN() && it > 0.0 }?.let { gpPrev ->
                    candidates.add(((liveSpot - gpPrev) / gpPrev) * 100.0)
                }
                gpData?.changePct?.takeIf { !it.isNaN() }?.let { pct ->
                    candidates.add(pct)
                }
                // 7. Stooq daily open
                stooqOpen?.takeIf { it > 0.0 }?.let { open ->
                    candidates.add(((liveSpot - open) / open) * 100.0)
                }
                // 8. Real intraday todayOpen (0 extra bytes!)
                cachedKeyLevels?.todayOpen?.takeIf { it > 0.0 }?.let { open ->
                    candidates.add(((liveSpot - open) / open) * 100.0)
                }
                return candidates.firstOrNull { kotlin.math.abs(it) > 0.001 }
                    ?: candidates.firstOrNull()
                    ?: 0.0
            }

            val quote = when {
                swissPrice != null -> {
                    GoldSpotQuote(
                        symbol = "XAUUSD Spot",
                        price = swissPrice,
                        changePercent = resolveChangePct(swissPrice),
                        updatedAtEpochMs = now,
                        sourceName = "Swissquote Spot XAU/USD",
                        bid = swissBbo.bid,
                        ask = swissBbo.ask
                    )
                }
                tvData != null -> {
                    GoldSpotQuote(
                        symbol = "XAUUSD Spot",
                        price = tvData.price,
                        changePercent = resolveChangePct(tvData.price),
                        updatedAtEpochMs = now,
                        sourceName = tvData.symbol
                    )
                }
                gpData != null -> {
                    GoldSpotQuote(
                        symbol = "XAUUSD Spot",
                        price = gpData.price,
                        changePercent = resolveChangePct(gpData.price),
                        updatedAtEpochMs = now,
                        sourceName = "GoldPrice.org Spot"
                    )
                }
                yahooData != null -> {
                    GoldSpotQuote(
                        symbol = "XAUUSD Spot",
                        price = yahooData.price,
                        changePercent = resolveChangePct(yahooData.price),
                        updatedAtEpochMs = now,
                        sourceName = "Yahoo Spot XAUUSD=X"
                    )
                }
                else -> {
                    val fallbackPrice = runCatching { fetchGoldApiSpot() }.getOrNull()
                    if (fallbackPrice != null) {
                        GoldSpotQuote(
                            symbol = "XAUUSD Spot",
                            price = fallbackPrice,
                            changePercent = resolveChangePct(fallbackPrice),
                            updatedAtEpochMs = now,
                            sourceName = "Gold-API Spot"
                        )
                    } else {
                        null
                    }
                }
            }

            if (quote == null) {
                return@withContext QuoteFetchResult(
                    quote = null,
                    health = SourceHealth(
                        sourceId = source.id,
                        sourceName = source.name,
                        domain = source.domain,
                        category = source.category,
                        availability = SourceAvailability.UNAVAILABLE,
                        itemCount = 0,
                        lastCheckedEpochMs = now,
                        errorMessage = "Cotation Spot XAUUSD indisponible"
                    )
                )
            }

            QuoteFetchResult(
                quote = quote,
                health = SourceHealth(
                    sourceId = source.id,
                    sourceName = source.name,
                    domain = source.domain,
                    category = source.category,
                    availability = SourceAvailability.ONLINE,
                    itemCount = 1,
                    lastCheckedEpochMs = now
                )
            )
        } catch (e: Exception) {
            Log.w(TAG, "Failed fetching gold spot quote", e)
            QuoteFetchResult(
                quote = null,
                health = SourceHealth(
                    sourceId = source.id,
                    sourceName = source.name,
                    domain = source.domain,
                    category = source.category,
                    availability = SourceAvailability.UNAVAILABLE,
                    itemCount = 0,
                    lastCheckedEpochMs = now,
                    errorMessage = e.localizedMessage ?: "Flux cotation Spot indisponible"
                )
            )
        }
    }
}
