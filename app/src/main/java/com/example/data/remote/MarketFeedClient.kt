package com.example.data.remote

import android.util.Log
import com.example.data.local.DataUsageTracker
import com.example.data.local.LocalSnapshotCache
import com.example.model.EconomicEvent
import com.example.model.EventImpact
import com.example.model.GoldSpotQuote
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
        pattern = "\\b(crude oil|natural gas|gasoline|distillate|rig count|baker hughes|api weekly|beef|pork|corn|wheat|soybean|cotton|sugar|dairy|auction|redbook|nahb|nfib|mba mortgage|mortgage|pending home|existing home|new home|building permits|housing starts|wholesale inventories|business inventories|consumer credit|tic long-term|import prices|export prices|factory orders|vehicle sales|ward's|challenger|ibd/tipp|rcmd)\\b",
        options = setOf(RegexOption.IGNORE_CASE)
    )

    private val usdKeyDriversRegex = Regex(
        pattern = "\\b(fomc|fed|federal reserve|powell|waller|williams|bowman|barkin|kashkari|goolsbee|bostic|daly|cpi|pce|ppi|nfp|non-farm|nonfarm|payroll|unemployment|jobless|average hourly|jolts|adp|gdp|ism|pmi|retail sales|durable goods|consumer confidence|michigan|treasury|yield|rate|inflation|beige book|jackson hole|minutes|trade balance|empire state|philly fed|industrial production|core)\\b",
        options = setOf(RegexOption.IGNORE_CASE)
    )

    private val majorCentralBankGoldRegex = Regex(
        pattern = "\\b(interest rate|monetary policy|rate decision|policy rate|bank rate|refinancing rate|press conference|ecb|lagarde|boe|bailey|boj|ueda|snb|pboc|cpi|inflation|gdp|gold)\\b",
        options = setOf(RegexOption.IGNORE_CASE)
    )

    fun isImpactfulForXau(country: String, title: String, impact: EventImpact): Boolean {
        val code = country.trim().uppercase(Locale.US)
        val cleanTitle = title.trim()
        if (cleanTitle.isBlank()) return false

        // Filter out non-gold commodity/local housing/minor survey noise
        if (noiseRegex.containsMatchIn(cleanTitle) && impact != EventImpact.HIGH) return false
        if (cleanTitle.contains("crude oil", ignoreCase = true) ||
            cleanTitle.contains("natural gas", ignoreCase = true) ||
            cleanTitle.contains("rig count", ignoreCase = true)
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

    suspend fun fetchEconomicCalendar(): CalendarFetchResult = withContext(Dispatchers.IO) {
        val source = NewsSourceCatalog.calendarSource
        val now = System.currentTimeMillis()
        try {
            val reqBuilder = Request.Builder()
                .url(source.feedUrl)
                .header("User-Agent", "Mozilla/5.0 (Linux; Android 14) XauCore/1.0")
                .header("Accept", "application/json")
            snapshotCache?.getEtag(source.id)?.let { reqBuilder.header("If-None-Match", it) }
            snapshotCache?.getLastModified(source.id)?.let { reqBuilder.header("If-Modified-Since", it) }
            val request = reqBuilder.build()

            client.newCall(request).execute().use { response ->
                if (response.code == 304) {
                    return@withContext CalendarFetchResult(
                        events = emptyList(),
                        health = SourceHealth(
                            sourceId = source.id,
                            sourceName = source.name,
                            domain = source.domain,
                            category = source.category,
                            availability = SourceAvailability.ONLINE,
                            itemCount = 0,
                            lastCheckedEpochMs = now,
                            errorMessage = "Cache HTTP 304"
                        ),
                        notModified = true
                    )
                }
                if (!response.isSuccessful) {
                    val errMsg = if (response.code == 429) {
                        "HTTP 429 (limite de requêtes atteinte — réessayez dans quelques minutes)"
                    } else {
                        "HTTP ${response.code}"
                    }
                    return@withContext CalendarFetchResult(
                        events = emptyList(),
                        health = SourceHealth(
                            sourceId = source.id,
                            sourceName = source.name,
                            domain = source.domain,
                            category = source.category,
                            availability = SourceAvailability.UNAVAILABLE,
                            itemCount = 0,
                            lastCheckedEpochMs = now,
                            errorMessage = errMsg
                        )
                    )
                }

                val body = response.body?.string().orEmpty()
                if (body.isBlank()) {
                    return@withContext CalendarFetchResult(
                        events = emptyList(),
                        health = SourceHealth(
                            sourceId = source.id,
                            sourceName = source.name,
                            domain = source.domain,
                            category = source.category,
                            availability = SourceAvailability.UNAVAILABLE,
                            itemCount = 0,
                            lastCheckedEpochMs = now,
                            errorMessage = "Calendrier JSON vide"
                        )
                    )
                }

                snapshotCache?.saveHttpValidators(
                    sourceId = source.id,
                    etag = response.header("ETag"),
                    lastModified = response.header("Last-Modified")
                )

                val arr = JSONArray(body)
                val relevantEvents = mutableListOf<EconomicEvent>()

                for (i in 0 until arr.length()) {
                    val obj = arr.optJSONObject(i) ?: continue
                    val title = obj.optString("title", "").trim()
                    val country = obj.optString("country", "").trim().uppercase(Locale.US)
                    val dateStr = obj.optString("date", "")
                    val impactRaw = obj.optString("impact", "Low")
                    val forecast = obj.optString("forecast", "")
                    val previous = obj.optString("previous", "")
                    val actual = obj.optString("actual", "")

                    val impact = EventImpact.fromRaw(impactRaw)
                    if (!XauCalendarFilter.isImpactfulForXau(country, title, impact)) continue

                    val epochMs = RssFeedParser.parseDateToEpoch(dateStr) ?: continue
                    relevantEvents.add(
                        EconomicEvent(
                            id = RssFeedParser.stableId("cal|$country|$title|$dateStr"),
                            title = title,
                            country = country,
                            impact = impact,
                            scheduledAtEpochMs = epochMs,
                            forecast = forecast,
                            previous = previous,
                            actual = actual
                        )
                    )
                }

                val sorted = relevantEvents.sortedBy { it.scheduledAtEpochMs }
                CalendarFetchResult(
                    events = sorted,
                    health = SourceHealth(
                        sourceId = source.id,
                        sourceName = source.name,
                        domain = source.domain,
                        category = source.category,
                        availability = SourceAvailability.ONLINE,
                        itemCount = sorted.size,
                        lastCheckedEpochMs = now
                    )
                )
            }
        } catch (e: Exception) {
            Log.w(TAG, "Failed fetching economic calendar", e)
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
                    errorMessage = e.localizedMessage ?: "Calendrier indisponible"
                )
            )
        }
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
        val tickers = listOf("OANDA:XAUUSD", "FX_IDC:XAUUSD", "FOREXCOM:XAUUSD")
        val payload = JSONObject()
            .put(
                "symbols",
                JSONObject()
                    .put("tickers", JSONArray(tickers))
                    .put("query", JSONObject().put("types", JSONArray()))
            )
            .put("columns", JSONArray(listOf("name", "close", "change", "open")))
            .toString()

        val request = Request.Builder()
            .url("https://scanner.tradingview.com/forex/scan")
            .header("User-Agent", "Mozilla/5.0 (Linux; Android 14; Mobile) AppleWebKit/537.36 Chrome/124.0.0.0 Safari/537.36")
            .header("Accept", "application/json")
            .header("Origin", "https://www.tradingview.com")
            .header("Referer", "https://www.tradingview.com/")
            .post(payload.toRequestBody("application/json; charset=utf-8".toMediaType()))
            .build()

        client.newCall(request).execute().use { response ->
            if (!response.isSuccessful) return null
            val body = response.body?.string().orEmpty()
            val data = JSONObject(body).optJSONArray("data") ?: return null
            val bySymbol = mutableMapOf<String, TradingViewSpotSnapshot>()
            for (i in 0 until data.length()) {
                val entry = data.optJSONObject(i) ?: continue
                val sym = entry.optString("s")
                val cols = entry.optJSONArray("d") ?: continue
                val close = cols.optDouble(1, Double.NaN)
                val change = cols.optDouble(2, Double.NaN)
                if (close.isNaN() || close <= 0.0 || change.isNaN()) continue
                val factor = 1.0 + (change / 100.0)
                val prevClose = if (factor > 0.0) close / factor else Double.NaN
                bySymbol[sym] = TradingViewSpotSnapshot(
                    symbol = sym,
                    price = close,
                    prevClose = prevClose,
                    changePct = change
                )
            }
            return tickers.firstNotNullOfOrNull { bySymbol[it] } ?: bySymbol.values.firstOrNull()
        }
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
            dow == Calendar.SUNDAY && hour >= 17 -> 2 // Active Mon session -> prev close was Fri 17:00 NY
            dow == Calendar.MONDAY && hour < 17 -> 3  // Active Mon session -> prev close was Fri 17:00 NY
            dow == Calendar.SUNDAY -> 3               // Weekend -> Thu 17:00 NY (prev close of Fri)
            dow == Calendar.SATURDAY -> 2             // Weekend -> Thu 17:00 NY
            dow == Calendar.FRIDAY && hour >= 17 -> 1 // Weekend just started -> Thu 17:00 NY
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
            val prevClose = meta.optDouble("previousClose", Double.NaN)
                .let { if (it.isNaN() || it <= 0.0) meta.optDouble("chartPreviousClose", Double.NaN) else it }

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

    suspend fun fetchGoldReferenceQuote(): QuoteFetchResult = withContext(Dispatchers.IO) {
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

            // Compute reliable NY-session reference close when TradingView and Yahoo lack it
            val needsStooqFallback = tvData == null &&
                yahooData?.nySessionClose?.takeIf { !it.isNaN() && it > 0.0 } == null &&
                yahooData?.prevClose?.takeIf { !it.isNaN() && it > 0.0 } == null
            val stooqOpen = if (needsStooqFallback) {
                runCatching { fetchStooqSpotOpen() }.getOrNull()
            } else {
                null
            }

            fun resolveChangePct(liveSpot: Double): Double {
                // 1. TradingView (OANDA / FX_IDC / FOREXCOM) uses the standard 17:00 NY Forex daily close
                val tvPrev = tvData?.prevClose?.takeIf { !it.isNaN() && it > 0.0 }
                if (tvPrev != null) {
                    return ((liveSpot - tvPrev) / tvPrev) * 100.0
                }
                if (tvData != null && !tvData.changePct.isNaN()) {
                    return tvData.changePct
                }
                // 2. Yahoo XAUUSD=X bar close at 17:00 NY session rollover
                val yhNyClose = yahooData?.nySessionClose?.takeIf { !it.isNaN() && it > 0.0 }
                if (yhNyClose != null) {
                    return ((liveSpot - yhNyClose) / yhNyClose) * 100.0
                }
                // 3. Yahoo XAUUSD=X metadata previousClose
                val yhPrev = yahooData?.prevClose?.takeIf { !it.isNaN() && it > 0.0 }
                if (yhPrev != null) {
                    return ((liveSpot - yhPrev) / yhPrev) * 100.0
                }
                // 4. Stooq daily open
                if (stooqOpen != null && stooqOpen > 0.0) {
                    return ((liveSpot - stooqOpen) / stooqOpen) * 100.0
                }
                // 5. Gold Futures GC=F % change
                val gcPct = runCatching { fetchYahooChartQuote("GC=F", now)?.changePct }
                    .getOrNull()
                    ?.takeIf { !it.isNaN() }
                if (gcPct != null) return gcPct
                // 6. GoldPrice.org last resort (can reflect delayed LBMA/NY midnight close)
                val gpPrev = gpData?.prevClose?.takeIf { !it.isNaN() && it > 0.0 }
                if (gpPrev != null) return ((liveSpot - gpPrev) / gpPrev) * 100.0
                return gpData?.changePct?.takeIf { !it.isNaN() } ?: 0.0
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
                        changePercent = tvData.changePct,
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
