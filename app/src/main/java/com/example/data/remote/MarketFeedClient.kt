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
                val centralBankKeywords = listOf(
                    "rate", "fomc", "fed", "ecb", "boe", "boj", "snb", "cpi", "pce",
                    "gdp", "pmi", "ism", "payrolls", "employment", "lagarde", "powell", "bailey"
                )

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
                    val titleLower = title.lowercase(Locale.US)
                    val isXauRelevant = country == "USD" ||
                        (impact == EventImpact.HIGH && country in setOf("EUR", "GBP", "JPY", "CHF", "CNY")) ||
                        centralBankKeywords.any { it in titleLower }

                    if (!isXauRelevant || title.isBlank()) continue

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

    suspend fun fetchGoldReferenceQuote(): QuoteFetchResult = withContext(Dispatchers.IO) {
        val source = NewsSourceCatalog.goldQuoteSource
        val now = System.currentTimeMillis()
        try {
            val request = Request.Builder()
                .url(source.feedUrl)
                .header("User-Agent", "Mozilla/5.0 (Linux; Android 14) AurumX/1.0")
                .header("Accept", "application/json")
                .build()

            client.newCall(request).execute().use { response ->
                if (!response.isSuccessful) {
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
                            errorMessage = "HTTP ${response.code}"
                        )
                    )
                }

                val body = response.body?.string().orEmpty()
                val root = JSONObject(body)
                val chart = root.optJSONObject("chart")
                val resultArr = chart?.optJSONArray("result")
                val meta = resultArr?.optJSONObject(0)?.optJSONObject("meta")
                val price = meta?.optDouble("regularMarketPrice", Double.NaN) ?: Double.NaN
                val prevClose = meta?.optDouble("chartPreviousClose", Double.NaN) ?: Double.NaN

                if (price.isNaN() || price <= 0.0) {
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
                            errorMessage = "Cotation absente du flux Yahoo"
                        )
                    )
                }

                val changePct = if (!prevClose.isNaN() && prevClose > 0.0) {
                    ((price - prevClose) / prevClose) * 100.0
                } else {
                    0.0
                }

                QuoteFetchResult(
                    quote = GoldSpotQuote(
                        symbol = "XAU / GC=F",
                        price = price,
                        changePercent = changePct,
                        updatedAtEpochMs = now,
                        sourceName = "Yahoo Finance (GC=F)"
                    ),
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
            }
        } catch (e: Exception) {
            Log.w(TAG, "Failed fetching gold quote", e)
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
                    errorMessage = e.localizedMessage ?: "Flux cotation indisponible"
                )
            )
        }
    }
}
