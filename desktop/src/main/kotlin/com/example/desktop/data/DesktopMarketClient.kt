package com.example.desktop.data

import com.example.model.EconomicEvent
import com.example.model.EventImpact
import com.example.model.GoldSpotQuote
import com.example.model.KeyMarketLevels
import com.example.model.MacroConfluenceSnapshot
import com.example.model.MacroQuote
import com.example.model.MacroSurpriseEvaluator
import com.example.model.NewsSourceCatalog
import com.example.model.NewsSourceDefinition
import com.example.model.PriceBarPoint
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
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import java.util.concurrent.TimeUnit

data class DesktopFeedResult(
    val items: List<RawNewsItem>,
    val health: SourceHealth,
    val notModified: Boolean = false
)

data class DesktopCalendarResult(
    val events: List<EconomicEvent>,
    val health: SourceHealth
)

data class DesktopQuoteMeta(
    val refClose: Double? = null,
    val refSessionDayKey: String = "",
    val refLabelFr: String = "",
    val hasRealChange: Boolean = false
)

data class DesktopQuoteResult(
    val quote: GoldSpotQuote?,
    val meta: DesktopQuoteMeta = DesktopQuoteMeta(),
    val health: SourceHealth
)

object DesktopXauFilters {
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

    fun isNewsRelevant(sourceId: String, title: String, snippet: String): Boolean {
        if (sourceId == "yahoo_gold" || sourceId == "fed_press") return true
        return highSignalRegex.containsMatchIn("$title $snippet")
    }

    fun isEventImpactful(country: String, title: String, impact: EventImpact): Boolean {
        val code = country.trim().uppercase(Locale.US)
        val cleanTitle = title.trim()
        if (cleanTitle.isBlank()) return false
        if (noiseRegex.containsMatchIn(cleanTitle)) return false
        return when (code) {
            "USD" -> when (impact) {
                EventImpact.HIGH -> true
                EventImpact.MEDIUM -> usdKeyDriversRegex.containsMatchIn(cleanTitle)
                EventImpact.LOW -> usdKeyDriversRegex.containsMatchIn(cleanTitle) &&
                    (cleanTitle.contains("fomc", true) || cleanTitle.contains("powell", true) || cleanTitle.contains("fed ", true))
            }
            "EUR", "GBP", "JPY", "CHF", "CNY" ->
                impact == EventImpact.HIGH && majorCentralBankGoldRegex.containsMatchIn(cleanTitle)
            else -> false
        }
    }
}

class DesktopMarketClient(private val storage: DesktopStorage) {

    private val client: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(12, TimeUnit.SECONDS)
        .followRedirects(true)
        .addNetworkInterceptor(DesktopDataUsageTracker.networkInterceptor())
        .build()

    private val desktopUa = "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Safari/537.36"

    suspend fun fetchNewsSource(source: NewsSourceDefinition): DesktopFeedResult = withContext(Dispatchers.IO) {
        val now = System.currentTimeMillis()
        try {
            val reqBuilder = Request.Builder()
                .url(source.feedUrl)
                .header("User-Agent", desktopUa)
                .header("Accept", "application/rss+xml, application/atom+xml, application/xml, text/xml, */*")
            storage.getEtag(source.id)?.let { reqBuilder.header("If-None-Match", it) }
            storage.getLastModified(source.id)?.let { reqBuilder.header("If-Modified-Since", it) }

            client.newCall(reqBuilder.build()).execute().use { response ->
                if (response.code == 304) {
                    return@withContext DesktopFeedResult(
                        items = emptyList(),
                        health = SourceHealth(
                            sourceId = source.id,
                            sourceName = source.name,
                            domain = source.domain,
                            category = source.category,
                            availability = SourceAvailability.ONLINE,
                            itemCount = 0,
                            lastCheckedEpochMs = now,
                            errorMessage = "Cache HTTP 304 (0 octet)"
                        ),
                        notModified = true
                    )
                }
                if (!response.isSuccessful) {
                    return@withContext DesktopFeedResult(
                        items = emptyList(),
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
                storage.saveHttpValidators(source.id, response.header("ETag"), response.header("Last-Modified"))
                val parsed = DesktopRssParser.parse(body, source.id, source.name, now)
                val filtered = parsed.filter {
                    DesktopXauFilters.isNewsRelevant(source.id, it.title, it.snippet)
                }.take(15)

                DesktopFeedResult(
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
            DesktopFeedResult(
                items = emptyList(),
                health = SourceHealth(
                    sourceId = source.id,
                    sourceName = source.name,
                    domain = source.domain,
                    category = source.category,
                    availability = SourceAvailability.UNAVAILABLE,
                    itemCount = 0,
                    lastCheckedEpochMs = now,
                    errorMessage = e.message ?: "Erreur réseau"
                )
            )
        }
    }

    suspend fun fetchGoldReferenceQuote(
        cachedKeyLevels: KeyMarketLevels? = null,
        cachedRefClose: Double? = null,
        cachedRefSessionDayKey: String = ""
    ): DesktopQuoteResult = withContext(Dispatchers.IO) {
        val source = NewsSourceCatalog.goldQuoteSource
        val now = System.currentTimeMillis()
        val nyTz = TimeZone.getTimeZone("America/New_York")
        val currentSessionDay = forexSessionDayKey(now, nyTz).toString()
        try {
            val (swiss, tvSpot, gpSpot, yhSpot) = coroutineScope {
                val s = async { runCatching { fetchSwissquoteBbo(source.feedUrl) }.getOrNull() }
                val t = async { runCatching { fetchTradingViewXauSpot() }.getOrNull() }
                val g = async { runCatching { fetchGoldPriceOrgSpot() }.getOrNull() }
                val y = async { runCatching { fetchYahooChartQuote("XAUUSD=X", now) }.getOrNull() }
                QuadQuote(s.await(), t.await(), g.await(), y.await())
            }

            // Additional fallback sources only queried when primary reference closes are missing or flat (~0.00%)
            val refPriceProbe = swiss?.mid ?: tvSpot?.price ?: gpSpot?.price ?: yhSpot?.price
            fun isNonFlat(prev: Double?): Boolean = prev != null && !prev.isNaN() && prev > 0.0 &&
                (refPriceProbe == null || kotlin.math.abs(refPriceProbe - prev) / prev > 0.00001)
            val hasPrimaryClose = isNonFlat(tvSpot?.prevClose) || isNonFlat(yhSpot?.nySessionClose)
            val gcSpot = if (!hasPrimaryClose) {
                runCatching { fetchYahooChartQuote("GC=F", now) }.getOrNull()
            } else null
            val stooqOpen = if (!hasPrimaryClose && gcSpot == null && cachedKeyLevels?.previousDayClose == null) {
                runCatching { fetchStooqSpotOpen() }.getOrNull()
            } else null

            fun resolveChange(spot: Double): ChangeCandidate {
                val candidates = mutableListOf<ChangeCandidate>()

                // 1. TradingView (OANDA / FX_IDC / FOREXCOM / TVC) aligned with 17:00 NY session close
                tvSpot?.prevClose?.takeIf { !it.isNaN() && it > 0.0 }?.let { prev ->
                    candidates.add(ChangeCandidate(((spot - prev) / prev) * 100.0, prev, "vs clôture NY (TV)"))
                }
                tvSpot?.changePct?.takeIf { !it.isNaN() }?.let { pct ->
                    val derived = if (1.0 + pct / 100.0 > 0.0) spot / (1.0 + pct / 100.0) else null
                    candidates.add(ChangeCandidate(pct, derived, "vs clôture NY (TV)"))
                }

                // 2. Yahoo XAUUSD=X exact 17:00 NY session rollover H1 bar close
                yhSpot?.nySessionClose?.takeIf { !it.isNaN() && it > 0.0 }?.let { nyClose ->
                    candidates.add(ChangeCandidate(((spot - nyClose) / nyClose) * 100.0, nyClose, "vs clôture NY 17h"))
                }
                // 3. Yahoo XAUUSD=X metadata previousClose
                yhSpot?.prevClose?.takeIf { !it.isNaN() && it > 0.0 }?.let { prev ->
                    candidates.add(ChangeCandidate(((spot - prev) / prev) * 100.0, prev, "vs clôture préc. (Yahoo)"))
                }
                // 4. Cached/live real H1 previousDayClose (0 extra bytes!)
                cachedKeyLevels?.previousDayClose?.takeIf { it > 0.0 }?.let { pdc ->
                    candidates.add(ChangeCandidate(((spot - pdc) / pdc) * 100.0, pdc, "vs clôture H1 (PDC)"))
                }
                // 5. Same-session cached reference close (keeps 20s Swissquote polls rock-solid)
                if (cachedRefClose != null && cachedRefClose > 0.0 && cachedRefSessionDayKey == currentSessionDay) {
                    candidates.add(ChangeCandidate(((spot - cachedRefClose) / cachedRefClose) * 100.0, cachedRefClose, "vs clôture session"))
                }
                // 6. Gold Futures GC=F % change / implied ref close
                gcSpot?.changePct?.takeIf { !it.isNaN() }?.let { pct ->
                    val impliedPrev = if (1.0 + pct / 100.0 > 0.0) spot / (1.0 + pct / 100.0) else null
                    candidates.add(ChangeCandidate(pct, impliedPrev, "vs futures GC=F"))
                }
                // 7. GoldPrice.org xauClose / pcXau
                gpSpot?.prevClose?.takeIf { !it.isNaN() && it > 0.0 }?.let { prev ->
                    candidates.add(ChangeCandidate(((spot - prev) / prev) * 100.0, prev, "vs clôture GoldPrice"))
                }
                gpSpot?.changePct?.takeIf { !it.isNaN() }?.let { pct ->
                    val impliedPrev = if (1.0 + pct / 100.0 > 0.0) spot / (1.0 + pct / 100.0) else null
                    candidates.add(ChangeCandidate(pct, impliedPrev, "vs GoldPrice.org"))
                }
                // 8. Stooq daily open
                stooqOpen?.takeIf { it > 0.0 }?.let { open ->
                    candidates.add(ChangeCandidate(((spot - open) / open) * 100.0, open, "vs open jour (Stooq)"))
                }
                // 9. Real intraday todayOpen (0 extra bytes!)
                cachedKeyLevels?.todayOpen?.takeIf { it > 0.0 }?.let { open ->
                    candidates.add(ChangeCandidate(((spot - open) / open) * 100.0, open, "vs open session"))
                }

                // Prefer the first genuinely valid candidate that isn't a stale 0.00% artifact
                // (if ALL candidates are ~0.00%, we still return the highest-priority real one).
                val nonZero = candidates.firstOrNull { kotlin.math.abs(it.pct) > 0.001 }
                if (nonZero != null) return nonZero
                return candidates.firstOrNull() ?: ChangeCandidate(Double.NaN, null, "")
            }

            fun buildQuote(
                price: Double,
                sourceName: String,
                bid: Double? = null,
                ask: Double? = null
            ): Pair<GoldSpotQuote, DesktopQuoteMeta> {
                val cand = resolveChange(price)
                val hasReal = !cand.pct.isNaN()
                val quote = GoldSpotQuote(
                    symbol = "XAUUSD Spot",
                    price = price,
                    changePercent = if (hasReal) cand.pct else 0.0,
                    updatedAtEpochMs = now,
                    sourceName = sourceName,
                    bid = bid,
                    ask = ask
                )
                val meta = DesktopQuoteMeta(
                    refClose = cand.refClose,
                    refSessionDayKey = currentSessionDay,
                    refLabelFr = cand.label,
                    hasRealChange = hasReal
                )
                return quote to meta
            }

            val resultPair = when {
                swiss != null -> buildQuote(swiss.mid, "Swissquote Spot XAU/USD", swiss.bid, swiss.ask)
                tvSpot != null -> buildQuote(tvSpot.price, tvSpot.symbol)
                gpSpot != null -> buildQuote(gpSpot.price, "GoldPrice.org Spot")
                yhSpot != null -> buildQuote(yhSpot.price, "Yahoo Spot XAUUSD=X")
                else -> runCatching { fetchGoldApiSpot() }.getOrNull()?.let { p ->
                    buildQuote(p, "Gold-API Spot")
                }
            }

            if (resultPair == null) {
                DesktopQuoteResult(
                    quote = null,
                    meta = DesktopQuoteMeta(),
                    health = SourceHealth(source.id, source.name, source.domain, source.category, SourceAvailability.UNAVAILABLE, 0, now, "Cotation Spot indisponible")
                )
            } else {
                val (quote, meta) = resultPair
                val note = if (meta.hasRealChange && meta.refLabelFr.isNotBlank()) "Δ ${meta.refLabelFr}" else null
                DesktopQuoteResult(
                    quote = quote,
                    meta = meta,
                    health = SourceHealth(source.id, source.name, source.domain, source.category, SourceAvailability.ONLINE, 1, now, note)
                )
            }
        } catch (e: Exception) {
            DesktopQuoteResult(
                quote = null,
                meta = DesktopQuoteMeta(),
                health = SourceHealth(source.id, source.name, source.domain, source.category, SourceAvailability.UNAVAILABLE, 0, now, e.message ?: "Erreur réseau")
            )
        }
    }

    suspend fun fetchMacroConfluence(
        includeKeyLevels: Boolean = true,
        cachedKeyLevels: KeyMarketLevels? = null
    ): MacroConfluenceSnapshot = withContext(Dispatchers.IO) {
        val nowMs = System.currentTimeMillis()
        coroutineScope {
            val tvDeferred = async { runCatching { fetchTradingViewMacroQuotes() }.getOrDefault(emptyMap()) }
            val levelsDeferred = async {
                if (!includeKeyLevels && cachedKeyLevels != null) cachedKeyLevels
                else runCatching { fetchKeyLevels("XAUUSD=X", "Yahoo Spot XAUUSD=X", nowMs) }.getOrNull()
                    ?: runCatching { fetchKeyLevels("GC=F", "Yahoo Futures GC=F", nowMs) }.getOrNull()
                    ?: cachedKeyLevels
            }

            val tv = tvDeferred.await()
            val dxy = listOf("TVC:DXY", "CAPITALCOM:DXY", "ICE:DXY").firstNotNullOfOrNull { tv[it] }?.let {
                MacroQuote("DXY", "Dollar Index", it.price, it.changePct, "", nowMs, it.symbol)
            } ?: runCatching { fetchYahooMacroQuote("DX-Y.NYB", "DXY", "Dollar Index", "", nowMs) }.getOrNull()

            val us10y = listOf("TVC:US10Y", "FRED:DGS10").firstNotNullOfOrNull { tv[it] }?.let {
                MacroQuote("US10Y", "Taux US 10 ans", it.price, it.changePct, "%", nowMs, it.symbol)
            } ?: runCatching { fetchYahooMacroQuote("^TNX", "US10Y", "Taux US 10 ans", "%", nowMs) }.getOrNull()

            val xag = listOf("OANDA:XAGUSD", "FX_IDC:XAGUSD", "TVC:SILVER").firstNotNullOfOrNull { tv[it] }?.let {
                MacroQuote("XAGUSD", "Argent Spot", it.price, it.changePct, " $", nowMs, it.symbol)
            } ?: runCatching { fetchYahooMacroQuote("SI=F", "XAGUSD", "Argent Futures", " $", nowMs) }.getOrNull()

            val vix = listOf("TVC:VIX", "CBOE:VIX").firstNotNullOfOrNull { tv[it] }?.let {
                MacroQuote("VIX", "Indice Volatilité", it.price, it.changePct, "", nowMs, it.symbol)
            } ?: runCatching { fetchYahooMacroQuote("^VIX", "VIX", "Indice Volatilité", "", nowMs) }.getOrNull()

            val levels = levelsDeferred.await()
            val refGold = listOf("OANDA:XAUUSD", "FX_IDC:XAUUSD", "TVC:GOLD").firstNotNullOfOrNull { tv[it] }?.price
                ?: levels?.intradayBars?.lastOrNull()?.close
            val gsRatio = if (refGold != null && xag != null && xag.value > 0.0) refGold / xag.value else null

            MacroConfluenceSnapshot(
                dxy = dxy,
                us10y = us10y,
                xagUsd = xag,
                vix = vix,
                goldSilverRatio = gsRatio,
                keyLevels = levels,
                updatedAtEpochMs = nowMs
            )
        }
    }

    suspend fun fetchEconomicCalendar(sniperMode: Boolean = false): DesktopCalendarResult = withContext(Dispatchers.IO) {
        val source = NewsSourceCatalog.calendarSource
        val now = System.currentTimeMillis()
        val fromMs = if (sniperMode) now - 6 * 3_600_000L else now - 2 * 24 * 3_600_000L
        val toMs = if (sniperMode) now + 6 * 3_600_000L else now + 7 * 24 * 3_600_000L

        var tvError: String? = null
        val tvEvents = runCatching { fetchTradingViewCalendar(fromMs, toMs, now) }
            .onFailure { tvError = it.message }
            .getOrNull()

        val hasMissingDueActual = tvEvents.orEmpty().any {
            it.actual.isBlank() && it.scheduledAtEpochMs <= now + 15_000L && it.scheduledAtEpochMs >= now - 2 * 3_600_000L
        }
        val bqEvents = if (tvEvents.isNullOrEmpty() || !sniperMode || hasMissingDueActual) {
            runCatching { fetchBiQuoteCalendar(fromMs, toMs, now) }.getOrNull()
        } else null

        if (!tvEvents.isNullOrEmpty()) {
            val merged = if (!bqEvents.isNullOrEmpty()) enrichWithBiQuote(tvEvents, bqEvents) else tvEvents
            val label = if (!bqEvents.isNullOrEmpty()) "Trading Economics + BiQuote" else "Trading Economics"
            return@withContext DesktopCalendarResult(
                events = merged,
                health = SourceHealth(source.id, source.name, source.domain, source.category, SourceAvailability.ONLINE, merged.size, now, "Flux live : $label")
            )
        }
        if (!bqEvents.isNullOrEmpty()) {
            return@withContext DesktopCalendarResult(
                events = bqEvents,
                health = SourceHealth(source.id, source.name, "biquote.io", source.category, SourceAvailability.ONLINE, bqEvents.size, now, "Secours live : BiQuote")
            )
        }
        val ffEvents = runCatching { fetchForexFactoryFallback(now) }.getOrNull()
        if (!ffEvents.isNullOrEmpty()) {
            return@withContext DesktopCalendarResult(
                events = ffEvents,
                health = SourceHealth(source.id, source.name, "nfs.faireconomy.media", source.category, SourceAvailability.ONLINE, ffEvents.size, now, "Secours : ForexFactory")
            )
        }
        DesktopCalendarResult(
            events = emptyList(),
            health = SourceHealth(source.id, source.name, source.domain, source.category, SourceAvailability.UNAVAILABLE, 0, now, tvError ?: "Calendrier indisponible")
        )
    }

    private fun fetchSwissquoteBbo(url: String): SwissBbo? {
        val req = Request.Builder().url(url).header("User-Agent", desktopUa).header("Accept", "application/json").build()
        client.newCall(req).execute().use { res ->
            if (!res.isSuccessful) return null
            val arr = JSONArray(res.body?.string().orEmpty())
            for (i in 0 until arr.length()) {
                val profiles = arr.optJSONObject(i)?.optJSONArray("spreadProfilePrices") ?: continue
                var fallback: SwissBbo? = null
                for (j in 0 until profiles.length()) {
                    val t = profiles.optJSONObject(j) ?: continue
                    val bid = t.optDouble("bid", Double.NaN)
                    val ask = t.optDouble("ask", Double.NaN)
                    if (!bid.isNaN() && !ask.isNaN() && bid > 0.0 && ask >= bid) {
                        val bbo = SwissBbo(bid, ask, (bid + ask) / 2.0)
                        val name = t.optString("spreadProfile").lowercase(Locale.US)
                        if (name == "standard" || name == "prime") return bbo
                        if (fallback == null) fallback = bbo
                    }
                }
                if (fallback != null) return fallback
            }
            return null
        }
    }

    private fun fetchTradingViewXauSpot(): TvSpot? {
        val tickers = listOf("OANDA:XAUUSD", "FX_IDC:XAUUSD", "FOREXCOM:XAUUSD", "CAPITALCOM:GOLD", "TVC:GOLD")
        val payload = JSONObject()
            .put("symbols", JSONObject().put("tickers", JSONArray(tickers)).put("query", JSONObject().put("types", JSONArray())))
            .put("columns", JSONArray(listOf("name", "close", "change", "change_abs", "open")))
            .toString()
        val map = mutableMapOf<String, TvSpot>()
        for (url in listOf(
            "https://scanner.tradingview.com/cfd/scan",
            "https://scanner.tradingview.com/forex/scan",
            "https://scanner.tradingview.com/global/scan"
        )) {
            val req = Request.Builder()
                .url(url)
                .header("User-Agent", desktopUa)
                .header("Accept", "application/json")
                .header("Origin", "https://www.tradingview.com")
                .header("Referer", "https://www.tradingview.com/")
                .post(payload.toRequestBody("application/json; charset=utf-8".toMediaType()))
                .build()
            runCatching {
                client.newCall(req).execute().use { res ->
                    if (!res.isSuccessful) return@use
                    val data = JSONObject(res.body?.string().orEmpty()).optJSONArray("data") ?: return@use
                    for (i in 0 until data.length()) {
                        val e = data.optJSONObject(i) ?: continue
                        val s = e.optString("s")
                        val d = e.optJSONArray("d") ?: continue
                        val close = d.optDouble(1, Double.NaN)
                        if (close.isNaN() || close <= 0.0) continue
                        val change = d.optDouble(2, Double.NaN)
                        val changeAbs = d.optDouble(3, Double.NaN)
                        val open = d.optDouble(4, Double.NaN)
                        val prev = when {
                            !changeAbs.isNaN() && (close - changeAbs) > 0.0 -> close - changeAbs
                            !change.isNaN() && (1.0 + change / 100.0) > 0.0 -> close / (1.0 + change / 100.0)
                            !open.isNaN() && open > 0.0 -> open
                            else -> Double.NaN
                        }
                        val resolvedPct = when {
                            !change.isNaN() -> change
                            !prev.isNaN() && prev > 0.0 -> ((close - prev) / prev) * 100.0
                            else -> Double.NaN
                        }
                        if (!resolvedPct.isNaN() || !prev.isNaN()) {
                            map[s] = TvSpot(s, close, prev, resolvedPct)
                        }
                    }
                }
            }
            if (map.containsKey("OANDA:XAUUSD") || map.containsKey("FX_IDC:XAUUSD")) break
        }
        return tickers.firstNotNullOfOrNull { map[it] } ?: map.values.firstOrNull()
    }

    private fun fetchGoldPriceOrgSpot(): GpSpot? {
        val req = Request.Builder()
            .url("https://data-asg.goldprice.org/dbXRates/USD")
            .header("User-Agent", desktopUa)
            .header("Accept", "application/json, text/plain, */*")
            .header("Referer", "https://goldprice.org/")
            .header("Origin", "https://goldprice.org")
            .build()
        client.newCall(req).execute().use { res ->
            if (!res.isSuccessful) return null
            val item = JSONObject(res.body?.string().orEmpty()).optJSONArray("items")?.optJSONObject(0) ?: return null
            val price = item.optDouble("xauPrice", Double.NaN)
            if (price.isNaN() || price <= 0.0) return null
            val prev = item.optDouble("xauClose", Double.NaN)
            val pct = item.optDouble("pcXau", Double.NaN).let {
                if (!it.isNaN()) it else if (!prev.isNaN() && prev > 0.0) ((price - prev) / prev) * 100.0 else Double.NaN
            }
            return GpSpot(price, prev, pct)
        }
    }

    private fun fetchStooqSpotOpen(): Double? {
        val req = Request.Builder()
            .url("https://stooq.com/q/l/?s=xauusd&f=sd2t2ohlcv&h&e=csv")
            .header("User-Agent", desktopUa)
            .header("Accept", "text/csv,text/plain,*/*")
            .build()
        client.newCall(req).execute().use { res ->
            if (!res.isSuccessful) return null
            val lines = res.body?.string().orEmpty().lines().filter { it.isNotBlank() }
            if (lines.size < 2) return null
            val open = lines[1].split(",").getOrNull(3)?.trim()?.toDoubleOrNull() ?: return null
            return open.takeIf { it > 0.0 }
        }
    }

    private fun fetchGoldApiSpot(): Double? {
        val req = Request.Builder().url("https://api.gold-api.com/price/XAU").header("User-Agent", desktopUa).header("Accept", "application/json").build()
        client.newCall(req).execute().use { res ->
            if (!res.isSuccessful) return null
            return JSONObject(res.body?.string().orEmpty()).optDouble("price", Double.NaN).takeIf { !it.isNaN() && it > 0.0 }
        }
    }

    private fun fetchTradingViewMacroQuotes(): Map<String, TvTicker> {
        val tickers = listOf(
            "TVC:DXY", "CAPITALCOM:DXY", "ICE:DXY",
            "TVC:US10Y",
            "OANDA:XAGUSD", "FX_IDC:XAGUSD", "TVC:SILVER",
            "TVC:VIX", "CBOE:VIX",
            "OANDA:XAUUSD", "FX_IDC:XAUUSD", "TVC:GOLD"
        )
        val payload = JSONObject()
            .put("symbols", JSONObject().put("tickers", JSONArray(tickers)).put("query", JSONObject().put("types", JSONArray())))
            .put("columns", JSONArray(listOf("name", "close", "change", "change_abs")))
            .toString()
        val result = mutableMapOf<String, TvTicker>()
        for (url in listOf(
            "https://scanner.tradingview.com/cfd/scan",
            "https://scanner.tradingview.com/forex/scan",
            "https://scanner.tradingview.com/global/scan"
        )) {
            val req = Request.Builder()
                .url(url)
                .header("User-Agent", desktopUa)
                .header("Accept", "application/json")
                .header("Origin", "https://www.tradingview.com")
                .header("Referer", "https://www.tradingview.com/")
                .post(payload.toRequestBody("application/json; charset=utf-8".toMediaType()))
                .build()
            runCatching {
                client.newCall(req).execute().use { res ->
                    if (!res.isSuccessful) return@use
                    val data = JSONObject(res.body?.string().orEmpty()).optJSONArray("data") ?: return@use
                    for (i in 0 until data.length()) {
                        val e = data.optJSONObject(i) ?: continue
                        val s = e.optString("s")
                        val d = e.optJSONArray("d") ?: continue
                        val close = d.optDouble(1, Double.NaN)
                        if (close.isNaN() || close <= 0.0) continue
                        val change = d.optDouble(2, Double.NaN)
                        val changeAbs = d.optDouble(3, Double.NaN)
                        val pct = when {
                            !change.isNaN() -> change
                            !changeAbs.isNaN() && (close - changeAbs) > 0.0 -> (changeAbs / (close - changeAbs)) * 100.0
                            else -> continue
                        }
                        result[s] = TvTicker(s, close, pct)
                    }
                }
            }
            val hasCore = result.containsKey("TVC:DXY") && result.containsKey("TVC:US10Y") &&
                (result.containsKey("OANDA:XAGUSD") || result.containsKey("TVC:SILVER")) &&
                (result.containsKey("TVC:VIX") || result.containsKey("CBOE:VIX"))
            if (hasCore) break
        }
        return result
    }

    private fun fetchYahooMacroQuote(symbol: String, display: String, label: String, suffix: String, nowMs: Long): MacroQuote? {
        val req = Request.Builder()
            .url("https://query1.finance.yahoo.com/v8/finance/chart/$symbol?interval=15m&range=1d")
            .header("User-Agent", desktopUa)
            .header("Accept", "application/json")
            .build()
        client.newCall(req).execute().use { res ->
            if (!res.isSuccessful) return null
            val meta = JSONObject(res.body?.string().orEmpty()).optJSONObject("chart")?.optJSONArray("result")?.optJSONObject(0)?.optJSONObject("meta") ?: return null
            val price = meta.optDouble("regularMarketPrice", Double.NaN)
            if (price.isNaN() || price <= 0.0) return null
            val prev = meta.optDouble("regularMarketPreviousClose", Double.NaN)
                .let { if (it.isNaN() || it <= 0.0) meta.optDouble("previousClose", Double.NaN) else it }
                .let { if (it.isNaN() || it <= 0.0) meta.optDouble("chartPreviousClose", Double.NaN) else it }
            val pct = if (!prev.isNaN() && prev > 0.0) ((price - prev) / prev) * 100.0 else 0.0
            return MacroQuote(display, label, price, pct, suffix, nowMs, "Yahoo $symbol")
        }
    }

    private fun computeLastForexSessionCloseMs(nowMs: Long): Long {
        val nyTz = TimeZone.getTimeZone("America/New_York")
        val cal = Calendar.getInstance(nyTz).apply { timeInMillis = nowMs }
        val dow = cal.get(Calendar.DAY_OF_WEEK)
        val hour = cal.get(Calendar.HOUR_OF_DAY)
        val daysBack = when {
            dow == Calendar.SUNDAY -> 2      // Friday 17:00 NY
            dow == Calendar.MONDAY && hour < 17 -> 3 // Friday 17:00 NY
            dow == Calendar.SATURDAY -> 1    // Friday 17:00 NY
            dow == Calendar.FRIDAY && hour >= 17 -> 0 // Friday 17:00 NY (just closed)
            hour >= 17 -> 0
            else -> 1
        }
        cal.add(Calendar.DAY_OF_YEAR, -daysBack)
        cal.set(Calendar.HOUR_OF_DAY, 17); cal.set(Calendar.MINUTE, 0); cal.set(Calendar.SECOND, 0); cal.set(Calendar.MILLISECOND, 0)
        return cal.timeInMillis
    }

    private fun fetchYahooChartQuote(symbol: String, nowMs: Long): YhSpot? {
        val req = Request.Builder()
            .url("https://query1.finance.yahoo.com/v8/finance/chart/$symbol?interval=1h&range=5d")
            .header("User-Agent", desktopUa)
            .header("Accept", "application/json")
            .build()
        client.newCall(req).execute().use { res ->
            if (!res.isSuccessful) return null
            val result = JSONObject(res.body?.string().orEmpty()).optJSONObject("chart")?.optJSONArray("result")?.optJSONObject(0) ?: return null
            val meta = result.optJSONObject("meta") ?: return null
            val price = meta.optDouble("regularMarketPrice", Double.NaN)
            if (price.isNaN() || price <= 0.0) return null
            val prev = meta.optDouble("regularMarketPreviousClose", Double.NaN)
                .let { if (it.isNaN() || it <= 0.0) meta.optDouble("previousClose", Double.NaN) else it }
                .let { if (it.isNaN() || it <= 0.0) meta.optDouble("chartPreviousClose", Double.NaN) else it }
            val timestamps = result.optJSONArray("timestamp")
            val closes = result.optJSONObject("indicators")?.optJSONArray("quote")?.optJSONObject(0)?.optJSONArray("close")
            var nyClose = Double.NaN
            if (timestamps != null && closes != null) {
                val targetCloseMs = computeLastForexSessionCloseMs(nowMs)
                for (i in 0 until minOf(timestamps.length(), closes.length())) {
                    val ms = timestamps.optLong(i, 0L) * 1000L
                    val c = closes.optDouble(i, Double.NaN)
                    if (ms in (targetCloseMs - 8 * 3_600_000L)..(targetCloseMs - 1L) && !c.isNaN() && c > 0.0) nyClose = c
                }
            }
            val ref = when {
                !nyClose.isNaN() && nyClose > 0.0 -> nyClose
                !prev.isNaN() && prev > 0.0 -> prev
                else -> Double.NaN
            }
            val pct = if (!ref.isNaN() && ref > 0.0) ((price - ref) / ref) * 100.0 else Double.NaN
            return YhSpot(price, prev, nyClose, pct)
        }
    }

    private fun fetchKeyLevels(symbol: String, sourceLabel: String, nowMs: Long): KeyMarketLevels? {
        val req = Request.Builder()
            .url("https://query1.finance.yahoo.com/v8/finance/chart/$symbol?interval=1h&range=7d")
            .header("User-Agent", desktopUa)
            .header("Accept", "application/json")
            .build()
        client.newCall(req).execute().use { res ->
            if (!res.isSuccessful) return null
            val result = JSONObject(res.body?.string().orEmpty()).optJSONObject("chart")?.optJSONArray("result")?.optJSONObject(0) ?: return null
            val timestamps = result.optJSONArray("timestamp") ?: return null
            val q = result.optJSONObject("indicators")?.optJSONArray("quote")?.optJSONObject(0) ?: return null
            val opens = q.optJSONArray("open") ?: return null
            val highs = q.optJSONArray("high") ?: return null
            val lows = q.optJSONArray("low") ?: return null
            val closes = q.optJSONArray("close")

            val (currentStartMs, prevStartMs, prevEndMs) = computeSessionBounds(nowMs)
            val (asiaStartMs, asiaEndMs) = computeAsianBoundsUtc(nowMs)
            val nyTz = TimeZone.getTimeZone("America/New_York")
            val currentSessionDay = forexSessionDayKey(currentStartMs, nyTz)

            var todayOpen: Double? = null
            var todayHigh: Double? = null
            var todayLow: Double? = null
            var pdh: Double? = null
            var pdl: Double? = null
            var pdc: Double? = null
            var asiaH: Double? = null
            var asiaL: Double? = null
            val bars = mutableListOf<PriceBarPoint>()
            val dailyH = mutableMapOf<Int, Double>()
            val dailyL = mutableMapOf<Int, Double>()

            val count = minOf(timestamps.length(), opens.length(), highs.length(), lows.length())
            for (i in 0 until count) {
                val ms = timestamps.optLong(i, 0L) * 1000L
                val o = opens.optDouble(i, Double.NaN)
                val h = highs.optDouble(i, Double.NaN)
                val l = lows.optDouble(i, Double.NaN)
                val c = closes?.optDouble(i, Double.NaN) ?: Double.NaN
                if (h.isNaN() || l.isNaN() || h <= 0.0 || l <= 0.0) continue

                if (ms >= currentStartMs) {
                    if (todayOpen == null && !o.isNaN() && o > 0.0) todayOpen = o
                    todayHigh = if (todayHigh == null || h > todayHigh) h else todayHigh
                    todayLow = if (todayLow == null || l < todayLow) l else todayLow
                }
                if (ms in prevStartMs until prevEndMs) {
                    pdh = if (pdh == null || h > pdh) h else pdh
                    pdl = if (pdl == null || l < pdl) l else pdl
                    if (!c.isNaN() && c > 0.0) pdc = c
                }
                if (ms in asiaStartMs until asiaEndMs) {
                    asiaH = if (asiaH == null || h > asiaH) h else asiaH
                    asiaL = if (asiaL == null || l < asiaL) l else asiaL
                }
                val dk = forexSessionDayKey(ms, nyTz)
                if (dk != currentSessionDay) {
                    dailyH[dk] = maxOf(dailyH[dk] ?: h, h)
                    dailyL[dk] = minOf(dailyL[dk] ?: l, l)
                }
                bars.add(PriceBarPoint(ms, if (!c.isNaN() && c > 0.0) c else (h + l) / 2.0, h, l))
            }

            val adrRanges = dailyH.keys.sortedDescending().mapNotNull { dk ->
                val range = (dailyH[dk] ?: return@mapNotNull null) - (dailyL[dk] ?: return@mapNotNull null)
                if (range > 0.5) range else null
            }.take(5)

            return KeyMarketLevels(
                todayOpen = todayOpen,
                previousDayHigh = pdh,
                previousDayLow = pdl,
                previousDayClose = pdc,
                asianRangeHigh = asiaH,
                asianRangeLow = asiaL,
                asianSessionComplete = nowMs >= asiaEndMs,
                updatedAtEpochMs = nowMs,
                sourceName = sourceLabel,
                intradayBars = bars.takeLast(64),
                todayHigh = todayHigh,
                todayLow = todayLow,
                adrUsd = if (adrRanges.isNotEmpty()) adrRanges.average() else null
            ).takeIf { it.hasAnyLevel || it.intradayBars.isNotEmpty() }
        }
    }

    private fun fetchTradingViewCalendar(fromMs: Long, toMs: Long, now: Long): List<EconomicEvent> {
        val fromIso = formatIsoUtc(fromMs)
        val toIso = formatIsoUtc(toMs)
        val url = "https://economic-calendar.tradingview.com/events?from=$fromIso&to=$toIso&countries=US,EU,DE,FR,GB,JP,CH,CN&minImportance=0"
        val req = Request.Builder()
            .url(url)
            .header("User-Agent", desktopUa)
            .header("Accept", "application/json")
            .header("Origin", "https://www.tradingview.com")
            .header("Referer", "https://www.tradingview.com/")
            .build()
        client.newCall(req).execute().use { res ->
            if (!res.isSuccessful) throw IllegalStateException("Trading Economics HTTP ${res.code}")
            val arr = JSONObject(res.body?.string().orEmpty()).optJSONArray("result") ?: return emptyList()
            val out = mutableListOf<EconomicEvent>()
            val seen = mutableSetOf<String>()
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val title = obj.optString("title", "").trim()
                if (title.isBlank()) continue
                val currency = mapCurrency(obj.optString("country", ""), obj.optString("currency", ""))
                val ms = DesktopRssParser.parseDateToEpoch(obj.optString("date", "")) ?: continue
                val impInt = obj.optInt("importance", -1)
                val impact = when {
                    impInt >= 1 -> EventImpact.HIGH
                    impInt == 0 -> EventImpact.MEDIUM
                    else -> EventImpact.LOW
                }
                if (!DesktopXauFilters.isEventImpactful(currency, title, impact)) continue
                val unit = if (obj.isNull("unit")) "" else obj.optString("unit", "")
                val scale = if (obj.isNull("scale")) "" else obj.optString("scale", "")
                fun fmt(k: String): String {
                    if (obj.isNull(k)) return ""
                    val v = obj.optDouble(k, Double.NaN)
                    return if (v.isNaN()) "" else MacroSurpriseEvaluator.formatMacroNumber(v, unit, scale)
                }
                fun optText(k: String): String = if (obj.isNull(k)) "" else obj.optString(k, "").trim()
                val id = DesktopRssParser.stableId("cal|$currency|${MacroSurpriseEvaluator.normalizeMatchKey(title)}|${ms / 60_000L}")
                if (!seen.add(id)) continue
                out.add(
                    EconomicEvent(
                        id = id,
                        title = title,
                        country = currency,
                        impact = impact,
                        scheduledAtEpochMs = ms,
                        forecast = fmt("forecast"),
                        previous = fmt("previous"),
                        actual = fmt("actual"),
                        period = optText("period").ifBlank { optText("referencePeriod") },
                        source = optText("source"),
                        sourceUrl = optText("source_url").takeIf { it.startsWith("http") }.orEmpty(),
                        description = optText("comment"),
                        category = optText("category"),
                        feedProvider = "Trading Economics",
                        updatedAtEpochMs = now
                    )
                )
            }
            return out.sortedBy { it.scheduledAtEpochMs }
        }
    }

    private fun fetchBiQuoteCalendar(fromMs: Long, toMs: Long, now: Long): List<EconomicEvent> {
        val url = "https://biquote.io/api/calendar?countries=US,EU,GB,JP,CH,CN&from=${formatDateUtc(fromMs)}&to=${formatDateUtc(toMs)}"
        val req = Request.Builder().url(url).header("User-Agent", desktopUa).header("Accept", "application/json").build()
        client.newCall(req).execute().use { res ->
            if (!res.isSuccessful) throw IllegalStateException("BiQuote HTTP ${res.code}")
            val arr = JSONArray(res.body?.string().orEmpty())
            val out = mutableListOf<EconomicEvent>()
            val seen = mutableSetOf<String>()
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val title = obj.optString("name", "").trim()
                if (title.isBlank()) continue
                val currency = mapCurrency(obj.optString("countryCode", ""), obj.optString("currency", ""))
                val ms = DesktopRssParser.parseDateToEpoch(obj.optString("time", "")) ?: continue
                val impact = EventImpact.fromRaw(obj.optString("importance", "low"))
                if (!DesktopXauFilters.isEventImpactful(currency, title, impact)) continue
                val unit = when (obj.optString("unit", "").lowercase(Locale.US)) {
                    "percent" -> "%"
                    "currency" -> "$"
                    else -> ""
                }
                val scale = when (obj.optString("multiplier", "").lowercase(Locale.US)) {
                    "thousands" -> "K"
                    "millions" -> "M"
                    "billions" -> "B"
                    "trillions" -> "T"
                    else -> ""
                }
                val digits = if (obj.isNull("digits")) null else obj.optInt("digits", 1).coerceIn(0, 3)
                fun fmt(k: String): String {
                    if (obj.isNull(k)) return ""
                    val v = obj.optDouble(k, Double.NaN)
                    return if (v.isNaN()) "" else MacroSurpriseEvaluator.formatMacroNumber(v, unit, scale, digits)
                }
                fun optText(k: String): String = if (obj.isNull(k)) "" else obj.optString(k, "").trim()
                val id = DesktopRssParser.stableId("cal|$currency|${MacroSurpriseEvaluator.normalizeMatchKey(title)}|${ms / 60_000L}")
                if (!seen.add(id)) continue
                out.add(
                    EconomicEvent(
                        id = id,
                        title = title,
                        country = currency,
                        impact = impact,
                        scheduledAtEpochMs = ms,
                        forecast = fmt("forecast"),
                        previous = fmt("previous"),
                        actual = fmt("actual"),
                        revisedPrevious = fmt("revisedPrevious"),
                        period = optText("period").take(7),
                        sourceUrl = optText("sourceUrl").takeIf { it.startsWith("http") }.orEmpty(),
                        category = optText("sector"),
                        feedProvider = "BiQuote",
                        updatedAtEpochMs = now
                    )
                )
            }
            return out.sortedBy { it.scheduledAtEpochMs }
        }
    }

    private fun fetchForexFactoryFallback(now: Long): List<EconomicEvent> {
        val req = Request.Builder().url("https://nfs.faireconomy.media/ff_calendar_thisweek.json").header("User-Agent", desktopUa).build()
        client.newCall(req).execute().use { res ->
            if (!res.isSuccessful) throw IllegalStateException("ForexFactory HTTP ${res.code}")
            val arr = JSONArray(res.body?.string().orEmpty())
            val out = mutableListOf<EconomicEvent>()
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val title = obj.optString("title", "").trim()
                val country = obj.optString("country", "").trim().uppercase(Locale.US)
                val impact = EventImpact.fromRaw(obj.optString("impact", "Low"))
                if (!DesktopXauFilters.isEventImpactful(country, title, impact)) continue
                val ms = DesktopRssParser.parseDateToEpoch(obj.optString("date", "")) ?: continue
                val id = DesktopRssParser.stableId("cal|$country|${MacroSurpriseEvaluator.normalizeMatchKey(title)}|${ms / 60_000L}")
                out.add(
                    EconomicEvent(
                        id = id,
                        title = title,
                        country = country,
                        impact = impact,
                        scheduledAtEpochMs = ms,
                        forecast = obj.optString("forecast", ""),
                        previous = obj.optString("previous", ""),
                        actual = obj.optString("actual", ""),
                        feedProvider = "ForexFactory",
                        updatedAtEpochMs = now
                    )
                )
            }
            return out.sortedBy { it.scheduledAtEpochMs }
        }
    }

    private fun enrichWithBiQuote(primary: List<EconomicEvent>, bq: List<EconomicEvent>): List<EconomicEvent> {
        val bySlotKey = bq.associateBy { "${it.country}|${it.scheduledAtEpochMs / 60_000L}|${MacroSurpriseEvaluator.normalizeMatchKey(it.title)}" }
        val bySlot = bq.groupBy { "${it.country}|${it.scheduledAtEpochMs / 60_000L}" }
        return primary.map { ev ->
            val slot = "${ev.country}|${ev.scheduledAtEpochMs / 60_000L}"
            val norm = MacroSurpriseEvaluator.normalizeMatchKey(ev.title)
            val m = bySlotKey["$slot|$norm"] ?: bySlot[slot]?.firstOrNull {
                val ck = MacroSurpriseEvaluator.normalizeMatchKey(it.title)
                (norm.contains("cpi") && ck.contains("cpi") && norm.contains("core") == ck.contains("core")) ||
                    (norm.contains("nonfarm") && ck.contains("nonfarm")) ||
                    (norm.contains("joblessclaims") && ck.contains("joblessclaims")) ||
                    (norm.contains("unemploymentrate") && ck.contains("unemploymentrate"))
            }
            if (m == null) ev else ev.copy(
                actual = ev.actual.ifBlank { m.actual },
                forecast = ev.forecast.ifBlank { m.forecast },
                previous = ev.previous.ifBlank { m.previous },
                revisedPrevious = ev.revisedPrevious.ifBlank { m.revisedPrevious },
                sourceUrl = ev.sourceUrl.ifBlank { m.sourceUrl }
            )
        }
    }

    private fun mapCurrency(ccRaw: String, curRaw: String): String {
        val cur = curRaw.trim().uppercase(Locale.US)
        if (cur in setOf("USD", "EUR", "GBP", "JPY", "CHF", "CNY")) return cur
        return when (ccRaw.trim().uppercase(Locale.US)) {
            "US" -> "USD"
            "EU", "DE", "FR", "IT", "ES", "NL" -> "EUR"
            "GB", "UK" -> "GBP"
            "JP" -> "JPY"
            "CH" -> "CHF"
            "CN" -> "CNY"
            else -> cur.ifBlank { ccRaw.trim().uppercase(Locale.US) }
        }
    }

    private fun formatIsoUtc(ms: Long): String = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss.SSS'Z'", Locale.US).apply {
        timeZone = TimeZone.getTimeZone("UTC")
    }.format(Date(ms))

    private fun formatDateUtc(ms: Long): String = SimpleDateFormat("yyyy-MM-dd", Locale.US).apply {
        timeZone = TimeZone.getTimeZone("UTC")
    }.format(Date(ms))

    private fun forexSessionDayKey(epochMs: Long, nyTz: TimeZone): Int {
        val cal = Calendar.getInstance(nyTz).apply {
            timeInMillis = epochMs
            if (get(Calendar.HOUR_OF_DAY) >= 17) add(Calendar.DAY_OF_YEAR, 1)
        }
        return cal.get(Calendar.YEAR) * 1000 + cal.get(Calendar.DAY_OF_YEAR)
    }

    private fun computeSessionBounds(nowMs: Long): Triple<Long, Long, Long> {
        val nyTz = TimeZone.getTimeZone("America/New_York")
        val cal = Calendar.getInstance(nyTz).apply { timeInMillis = nowMs }
        val dow = cal.get(Calendar.DAY_OF_WEEK)
        val hour = cal.get(Calendar.HOUR_OF_DAY)
        val currentStart = Calendar.getInstance(nyTz).apply {
            timeInMillis = nowMs
            val back = when {
                dow == Calendar.SATURDAY -> 2
                dow == Calendar.SUNDAY && hour < 17 -> 3
                dow == Calendar.SUNDAY -> 0
                hour >= 17 -> 0
                else -> 1
            }
            add(Calendar.DAY_OF_YEAR, -back)
            set(Calendar.HOUR_OF_DAY, 17); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
        }
        val prevStart = (currentStart.clone() as Calendar).apply {
            do { add(Calendar.DAY_OF_YEAR, -1) }
            while (get(Calendar.DAY_OF_WEEK) == Calendar.FRIDAY || get(Calendar.DAY_OF_WEEK) == Calendar.SATURDAY)
        }
        val prevEnd = (prevStart.clone() as Calendar).apply { add(Calendar.DAY_OF_YEAR, 1) }
        return Triple(currentStart.timeInMillis, prevStart.timeInMillis, prevEnd.timeInMillis)
    }

    private fun computeAsianBoundsUtc(nowMs: Long): Pair<Long, Long> {
        val utc = TimeZone.getTimeZone("UTC")
        val start = Calendar.getInstance(utc).apply {
            timeInMillis = nowMs
            when (get(Calendar.DAY_OF_WEEK)) {
                Calendar.SATURDAY -> add(Calendar.DAY_OF_YEAR, -1)
                Calendar.SUNDAY -> add(Calendar.DAY_OF_YEAR, -2)
            }
            set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
        }
        val end = (start.clone() as Calendar).apply { set(Calendar.HOUR_OF_DAY, 7) }
        return start.timeInMillis to end.timeInMillis
    }

    private data class SwissBbo(val bid: Double, val ask: Double, val mid: Double)
    private data class TvSpot(val symbol: String, val price: Double, val prevClose: Double, val changePct: Double)
    private data class GpSpot(val price: Double, val prevClose: Double, val changePct: Double)
    private data class YhSpot(val price: Double, val prevClose: Double, val nySessionClose: Double, val changePct: Double)
    private data class TvTicker(val symbol: String, val price: Double, val changePct: Double)
    private data class QuadQuote(val swiss: SwissBbo?, val tv: TvSpot?, val gp: GpSpot?, val yh: YhSpot?)
    private data class ChangeCandidate(val pct: Double, val refClose: Double?, val label: String)
}
