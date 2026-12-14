package com.example.data.remote

import android.util.Log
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
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.util.Locale
import java.util.concurrent.TimeUnit

private const val TAG = "MarketFeedClient"

data class FeedFetchResult(
    val items: List<RawNewsItem>,
    val health: SourceHealth
)

data class CalendarFetchResult(
    val events: List<EconomicEvent>,
    val health: SourceHealth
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
    private val usdNoiseRegex = Regex(
        pattern = "\\b(crude oil inventories|natural gas storage|rig count|beef|pork)\\b",
        options = setOf(RegexOption.IGNORE_CASE)
    )

    private val usdKeyDriversRegex = Regex(
        pattern = "\\b(fomc|fed|powell|cpi|pce|ppi|nfp|non-farm|payroll|unemployment|jobless|gdp|ism|pmi|retail sales|adp|jolts|treasury|rate|inflation|beige book|michigan)\\b",
        options = setOf(RegexOption.IGNORE_CASE)
    )

    private val dxyCentralBankRegex = Regex(
        pattern = "\\b(interest rate|monetary policy|ecb|lagarde|boe|bailey|boj|ueda|press conference|refinancing rate|bank rate|policy rate)\\b",
        options = setOf(RegexOption.IGNORE_CASE)
    )

    fun isImpactfulForXau(country: String, title: String, impact: EventImpact): Boolean {
        val code = country.trim().uppercase(Locale.US)
        val cleanTitle = title.trim()
        if (cleanTitle.isBlank()) return false

        if (code == "USD") {
            if (usdNoiseRegex.containsMatchIn(cleanTitle)) return false
            return impact == EventImpact.HIGH ||
                impact == EventImpact.MEDIUM ||
                usdKeyDriversRegex.containsMatchIn(cleanTitle)
        }

        if (code in setOf("EUR", "GBP", "JPY") && impact == EventImpact.HIGH) {
            return dxyCentralBankRegex.containsMatchIn(cleanTitle)
        }

        return false
    }
}

class MarketFeedClient {

    private val client: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(12, TimeUnit.SECONDS)
        .followRedirects(true)
        .build()

    suspend fun fetchNewsSource(source: NewsSourceDefinition): FeedFetchResult =
        withContext(Dispatchers.IO) {
            val now = System.currentTimeMillis()
            try {
                val request = Request.Builder()
                    .url(source.feedUrl)
                    .header("User-Agent", "Mozilla/5.0 (Linux; Android 14) AurumX/1.0")
                    .header("Accept", "application/rss+xml, application/atom+xml, application/xml, text/xml, */*")
                    .build()

                client.newCall(request).execute().use { response ->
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
            val request = Request.Builder()
                .url(source.feedUrl)
                .header("User-Agent", "Mozilla/5.0 (Linux; Android 14) AurumX/1.0")
                .header("Accept", "application/json")
                .build()

            client.newCall(request).execute().use { response ->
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
        val changePct: Double
    )

    private fun fetchSwissquoteSpotMid(url: String): Double? {
        val request = Request.Builder()
            .url(url)
            .header("User-Agent", "Mozilla/5.0 (Linux; Android 14) AurumX/1.0")
            .header("Accept", "application/json")
            .build()

        client.newCall(request).execute().use { response ->
            if (!response.isSuccessful) return null
            val body = response.body?.string().orEmpty()
            val arr = JSONArray(body)
            for (i in 0 until arr.length()) {
                val entry = arr.optJSONObject(i) ?: continue
                val profiles = entry.optJSONArray("spreadProfilePrices") ?: continue
                var fallbackMid: Double? = null
                for (j in 0 until profiles.length()) {
                    val tier = profiles.optJSONObject(j) ?: continue
                    val bid = tier.optDouble("bid", Double.NaN)
                    val ask = tier.optDouble("ask", Double.NaN)
                    if (!bid.isNaN() && !ask.isNaN() && bid > 0.0 && ask > 0.0) {
                        val mid = (bid + ask) / 2.0
                        val profileName = tier.optString("spreadProfile").lowercase(Locale.US)
                        if (profileName == "standard" || profileName == "prime") {
                            return mid
                        }
                        if (fallbackMid == null) fallbackMid = mid
                    }
                }
                if (fallbackMid != null) return fallbackMid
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

    private fun fetchYahooChartQuote(symbol: String): YahooQuoteSnapshot? {
        val url = "https://query1.finance.yahoo.com/v8/finance/chart/$symbol?interval=5m&range=1d"
        val request = Request.Builder()
            .url(url)
            .header("User-Agent", "Mozilla/5.0 (Linux; Android 14) AurumX/1.0")
            .header("Accept", "application/json")
            .build()

        client.newCall(request).execute().use { response ->
            if (!response.isSuccessful) return null
            val body = response.body?.string().orEmpty()
            val meta = JSONObject(body)
                .optJSONObject("chart")
                ?.optJSONArray("result")
                ?.optJSONObject(0)
                ?.optJSONObject("meta")
                ?: return null
            val price = meta.optDouble("regularMarketPrice", Double.NaN)
            if (price.isNaN() || price <= 0.0) return null
            val prevClose = meta.optDouble("previousClose", Double.NaN)
                .let { if (it.isNaN() || it <= 0.0) meta.optDouble("chartPreviousClose", Double.NaN) else it }
            val changePct = if (!prevClose.isNaN() && prevClose > 0.0) {
                ((price - prevClose) / prevClose) * 100.0
            } else {
                Double.NaN
            }
            return YahooQuoteSnapshot(price = price, prevClose = prevClose, changePct = changePct)
        }
    }

    private fun fetchStooqSpotOpen(): Double? {
        val request = Request.Builder()
            .url("https://stooq.com/q/l/?s=xauusd&f=sd2t2ohlcv&h&e=csv")
            .header("User-Agent", "Mozilla/5.0 (Linux; Android 14) AurumX/1.0")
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
            .header("User-Agent", "Mozilla/5.0 (Linux; Android 14) AurumX/1.0")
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
            val (swissSpot, goldPriceOrg, yahooXauSpot) = coroutineScope {
                val swissDeferred = async {
                    runCatching { fetchSwissquoteSpotMid(source.feedUrl) }
                        .onFailure { Log.w(TAG, "Swissquote XAUUSD spot fetch failed", it) }
                        .getOrNull()
                }
                val gpDeferred = async {
                    runCatching { fetchGoldPriceOrgSpot() }
                        .onFailure { Log.w(TAG, "GoldPrice.org XAUUSD spot fetch failed", it) }
                        .getOrNull()
                }
                val yahooSpotDeferred = async {
                    runCatching { fetchYahooChartQuote("XAUUSD=X") }
                        .onFailure { Log.w(TAG, "Yahoo XAUUSD=X fetch failed", it) }
                        .getOrNull()
                }
                Triple(swissDeferred.await(), gpDeferred.await(), yahooSpotDeferred.await())
            }

            // Compute reliable reference close / daily % change if GoldPrice.org and Yahoo XAUUSD=X lacked prevClose
            val stooqOpen = if (goldPriceOrg?.prevClose?.takeIf { !it.isNaN() && it > 0.0 } == null &&
                yahooXauSpot?.prevClose?.takeIf { !it.isNaN() && it > 0.0 } == null
            ) {
                runCatching { fetchStooqSpotOpen() }.getOrNull()
            } else {
                null
            }

            fun resolveChangePct(liveSpot: Double): Double {
                val gpPrev = goldPriceOrg?.prevClose?.takeIf { !it.isNaN() && it > 0.0 }
                if (gpPrev != null) return ((liveSpot - gpPrev) / gpPrev) * 100.0
                if (goldPriceOrg != null && !goldPriceOrg.changePct.isNaN() && goldPriceOrg.changePct != 0.0) {
                    return goldPriceOrg.changePct
                }
                val yhPrev = yahooXauSpot?.prevClose?.takeIf { !it.isNaN() && it > 0.0 }
                if (yhPrev != null) return ((liveSpot - yhPrev) / yhPrev) * 100.0
                if (stooqOpen != null && stooqOpen > 0.0) return ((liveSpot - stooqOpen) / stooqOpen) * 100.0
                val gcPct = runCatching { fetchYahooChartQuote("GC=F")?.changePct }
                    .getOrNull()
                    ?.takeIf { !it.isNaN() }
                return gcPct ?: 0.0
            }

            val quote = when {
                swissSpot != null -> {
                    GoldSpotQuote(
                        symbol = "XAUUSD Spot",
                        price = swissSpot,
                        changePercent = resolveChangePct(swissSpot),
                        updatedAtEpochMs = now,
                        sourceName = "Swissquote Spot XAU/USD"
                    )
                }
                goldPriceOrg != null -> {
                    GoldSpotQuote(
                        symbol = "XAUUSD Spot",
                        price = goldPriceOrg.price,
                        changePercent = resolveChangePct(goldPriceOrg.price),
                        updatedAtEpochMs = now,
                        sourceName = "GoldPrice.org Spot"
                    )
                }
                yahooXauSpot != null -> {
                    GoldSpotQuote(
                        symbol = "XAUUSD Spot",
                        price = yahooXauSpot.price,
                        changePercent = resolveChangePct(yahooXauSpot.price),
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
