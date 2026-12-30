package com.example.data.remote

import android.util.Log
import com.example.data.local.DataUsageTracker
import com.example.model.KeyMarketLevels
import com.example.model.MacroConfluenceSnapshot
import com.example.model.MacroQuote
import com.example.model.PriceBarPoint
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
import java.util.TimeZone
import java.util.concurrent.TimeUnit

private const val TAG = "MacroConfluenceClient"

/**
 * Fetches real-time macro confluence indicators (DXY, US10Y) and computes
 * intraday/day-trading key XAUUSD levels (PDH, PDL, Open, Asian Range) from real bars.
 * No mock or fallback synthetic prices are ever produced.
 */
class MacroConfluenceClient {

    private val client: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(8, TimeUnit.SECONDS)
        .readTimeout(10, TimeUnit.SECONDS)
        .followRedirects(true)
        .addNetworkInterceptor(DataUsageTracker.networkInterceptor())
        .build()

    private data class TvTickerQuote(
        val symbol: String,
        val price: Double,
        val changePct: Double
    )

    suspend fun fetchSnapshot(
        nowMs: Long = System.currentTimeMillis(),
        includeKeyLevels: Boolean = true,
        cachedKeyLevels: KeyMarketLevels? = null
    ): MacroConfluenceSnapshot =
        withContext(Dispatchers.IO) {
            coroutineScope {
                val tvMacroDeferred = async {
                    runCatching { fetchTradingViewMacroQuotes() }
                        .onFailure { Log.w(TAG, "TradingView macro scan failed", it) }
                        .getOrDefault(emptyMap())
                }
                val levelsDeferred = async {
                    if (!includeKeyLevels && cachedKeyLevels != null) {
                        cachedKeyLevels
                    } else {
                        runCatching { fetchKeyLevels("XAUUSD=X", "Yahoo Spot XAUUSD=X", nowMs) }
                            .onFailure { Log.w(TAG, "XAUUSD=X key levels fetch failed", it) }
                            .getOrNull()
                            ?: runCatching { fetchKeyLevels("GC=F", "Yahoo Futures GC=F", nowMs) }
                                .onFailure { Log.w(TAG, "GC=F key levels fallback failed", it) }
                                .getOrNull()
                            ?: cachedKeyLevels
                    }
                }

                val tvMap = tvMacroDeferred.await()
                val tvDxy = listOf("TVC:DXY", "CAPITALCOM:DXY", "ICE:DXY")
                    .firstNotNullOfOrNull { tvMap[it] }
                val tvUs10y = listOf("TVC:US10Y", "FRED:DGS10")
                    .firstNotNullOfOrNull { tvMap[it] }
                val tvXag = listOf("OANDA:XAGUSD", "FX_IDC:XAGUSD", "TVC:SILVER")
                    .firstNotNullOfOrNull { tvMap[it] }
                val tvVix = listOf("TVC:VIX", "CBOE:VIX")
                    .firstNotNullOfOrNull { tvMap[it] }
                val tvXau = listOf("OANDA:XAUUSD", "FX_IDC:XAUUSD", "TVC:GOLD")
                    .firstNotNullOfOrNull { tvMap[it] }

                val dxy = tvDxy?.let {
                    MacroQuote(
                        symbol = "DXY",
                        labelFr = "Dollar Index",
                        value = it.price,
                        changePercent = it.changePct,
                        unitSuffix = "",
                        updatedAtEpochMs = nowMs,
                        sourceName = it.symbol
                    )
                } ?: runCatching { fetchYahooMacroQuote("DX-Y.NYB", "DXY", "Dollar Index (DXY)", "", nowMs) }
                    .onFailure { Log.w(TAG, "Yahoo DXY fetch failed", it) }
                    .getOrNull()

                val us10y = tvUs10y?.let {
                    MacroQuote(
                        symbol = "US10Y",
                        labelFr = "Taux US 10 ans",
                        value = it.price,
                        changePercent = it.changePct,
                        unitSuffix = "%",
                        updatedAtEpochMs = nowMs,
                        sourceName = it.symbol
                    )
                } ?: runCatching { fetchYahooMacroQuote("^TNX", "US10Y", "Rendement US 10 ans", "%", nowMs) }
                    .onFailure { Log.w(TAG, "Yahoo US10Y fetch failed", it) }
                    .getOrNull()

                val xagUsd = tvXag?.let {
                    MacroQuote(
                        symbol = "XAGUSD",
                        labelFr = "Argent Spot",
                        value = it.price,
                        changePercent = it.changePct,
                        unitSuffix = " $",
                        updatedAtEpochMs = nowMs,
                        sourceName = it.symbol
                    )
                } ?: runCatching { fetchYahooMacroQuote("SI=F", "XAGUSD", "Argent Futures", " $", nowMs) }.getOrNull()

                val vix = tvVix?.let {
                    MacroQuote(
                        symbol = "VIX",
                        labelFr = "Indice Volatilité",
                        value = it.price,
                        changePercent = it.changePct,
                        unitSuffix = "",
                        updatedAtEpochMs = nowMs,
                        sourceName = it.symbol
                    )
                } ?: runCatching { fetchYahooMacroQuote("^VIX", "VIX", "Indice Volatilité", "", nowMs) }.getOrNull()

                val levels = levelsDeferred.await()
                val refGold = tvXau?.price ?: levels?.intradayBars?.lastOrNull()?.close
                val gsRatio = if (refGold != null && xagUsd != null && xagUsd.value > 0.0) {
                    refGold / xagUsd.value
                } else {
                    null
                }

                MacroConfluenceSnapshot(
                    dxy = dxy,
                    us10y = us10y,
                    xagUsd = xagUsd,
                    vix = vix,
                    goldSilverRatio = gsRatio,
                    keyLevels = levels,
                    updatedAtEpochMs = nowMs
                )
            }
        }

    private fun fetchTradingViewMacroQuotes(): Map<String, TvTickerQuote> {
        val tickers = listOf(
            "TVC:DXY", "CAPITALCOM:DXY", "ICE:DXY",
            "TVC:US10Y",
            "OANDA:XAGUSD", "FX_IDC:XAGUSD", "TVC:SILVER",
            "TVC:VIX", "CBOE:VIX",
            "OANDA:XAUUSD", "FX_IDC:XAUUSD", "TVC:GOLD"
        )
        val payload = JSONObject()
            .put(
                "symbols",
                JSONObject()
                    .put("tickers", JSONArray(tickers))
                    .put("query", JSONObject().put("types", JSONArray()))
            )
            .put("columns", JSONArray(listOf("name", "close", "change", "change_abs")))
            .toString()

        val result = mutableMapOf<String, TvTickerQuote>()
        val endpoints = listOf(
            "https://scanner.tradingview.com/cfd/scan",
            "https://scanner.tradingview.com/forex/scan",
            "https://scanner.tradingview.com/global/scan"
        )
        for (url in endpoints) {
            val req = Request.Builder()
                .url(url)
                .header("User-Agent", "Mozilla/5.0 (Linux; Android 14; Mobile) AppleWebKit/537.36 Chrome/126.0.0.0 Safari/537.36")
                .header("Accept", "application/json")
                .header("Origin", "https://www.tradingview.com")
                .header("Referer", "https://www.tradingview.com/")
                .post(payload.toRequestBody("application/json; charset=utf-8".toMediaType()))
                .build()
            runCatching {
                client.newCall(req).execute().use { response ->
                    if (!response.isSuccessful) return@use
                    val data = JSONObject(response.body?.string().orEmpty()).optJSONArray("data") ?: return@use
                    for (i in 0 until data.length()) {
                        val entry = data.optJSONObject(i) ?: continue
                        val sym = entry.optString("s")
                        val cols = entry.optJSONArray("d") ?: continue
                        val close = cols.optDouble(1, Double.NaN)
                        if (close.isNaN() || close <= 0.0) continue
                        val change = cols.optDouble(2, Double.NaN)
                        val changeAbs = cols.optDouble(3, Double.NaN)
                        val pct = when {
                            !change.isNaN() -> change
                            !changeAbs.isNaN() && (close - changeAbs) > 0.0 -> (changeAbs / (close - changeAbs)) * 100.0
                            else -> continue
                        }
                        result[sym] = TvTickerQuote(sym, close, pct)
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

    private fun fetchYahooMacroQuote(
        yahooSymbol: String,
        displaySymbol: String,
        labelFr: String,
        unitSuffix: String,
        nowMs: Long
    ): MacroQuote? {
        val url = "https://query1.finance.yahoo.com/v8/finance/chart/$yahooSymbol?interval=15m&range=1d"
        val request = Request.Builder()
            .url(url)
            .header("User-Agent", "Mozilla/5.0 (Linux; Android 14) XauCore/1.0")
            .header("Accept", "application/json")
            .build()

        client.newCall(request).execute().use { response ->
            if (!response.isSuccessful) return null
            val meta = JSONObject(response.body?.string().orEmpty())
                .optJSONObject("chart")
                ?.optJSONArray("result")
                ?.optJSONObject(0)
                ?.optJSONObject("meta")
                ?: return null
            val price = meta.optDouble("regularMarketPrice", Double.NaN)
            if (price.isNaN() || price <= 0.0) return null
            val prevClose = meta.optDouble("regularMarketPreviousClose", Double.NaN)
                .let { if (it.isNaN() || it <= 0.0) meta.optDouble("previousClose", Double.NaN) else it }
                .let { if (it.isNaN() || it <= 0.0) meta.optDouble("chartPreviousClose", Double.NaN) else it }
            val changePct = if (!prevClose.isNaN() && prevClose > 0.0) {
                ((price - prevClose) / prevClose) * 100.0
            } else {
                0.0
            }
            return MacroQuote(
                symbol = displaySymbol,
                labelFr = labelFr,
                value = price,
                changePercent = changePct,
                unitSuffix = unitSuffix,
                updatedAtEpochMs = nowMs,
                sourceName = "Yahoo $yahooSymbol"
            )
        }
    }

    /**
     * Computes Forex-aligned daily key levels from hourly OHLC bars:
     * - Current session starts at 17:00 America/New_York (standard XAUUSD broker daily rollover).
     * - PDH / PDL cover the previous complete Forex trading session.
     * - Asian Range covers 00:00 UTC to 07:00 UTC of the active UTC trading day.
     */
    private fun fetchKeyLevels(symbol: String, sourceLabel: String, nowMs: Long): KeyMarketLevels? {
        val url = "https://query1.finance.yahoo.com/v8/finance/chart/$symbol?interval=1h&range=7d"
        val request = Request.Builder()
            .url(url)
            .header("User-Agent", "Mozilla/5.0 (Linux; Android 14) XauCore/1.0")
            .header("Accept", "application/json")
            .build()

        client.newCall(request).execute().use { response ->
            if (!response.isSuccessful) return null
            val result = JSONObject(response.body?.string().orEmpty())
                .optJSONObject("chart")
                ?.optJSONArray("result")
                ?.optJSONObject(0)
                ?: return null
            val timestamps = result.optJSONArray("timestamp") ?: return null
            val quoteObj = result.optJSONObject("indicators")
                ?.optJSONArray("quote")
                ?.optJSONObject(0)
                ?: return null
            val opens = quoteObj.optJSONArray("open")
            val highs = quoteObj.optJSONArray("high")
            val lows = quoteObj.optJSONArray("low")
            val closes = quoteObj.optJSONArray("close")
            if (opens == null || highs == null || lows == null) return null

            val (currentStartMs, prevStartMs, prevEndMs) = computeSessionBounds(nowMs)
            val (asiaStartMs, asiaEndMs) = computeAsianBoundsUtc(nowMs)

            var todayOpen: Double? = null
            var todayHigh: Double? = null
            var todayLow: Double? = null
            var pdh: Double? = null
            var pdl: Double? = null
            var pdc: Double? = null
            var asiaHigh: Double? = null
            var asiaLow: Double? = null
            val bars = mutableListOf<PriceBarPoint>()

            // Track daily high/low buckets (aligned on 17:00 NY Forex rollover) for 100% local ADR calculation
            val nyTz = TimeZone.getTimeZone("America/New_York")
            val dailyHighs = mutableMapOf<Int, Double>()
            val dailyLows = mutableMapOf<Int, Double>()
            val currentSessionDayKey = forexSessionDayKey(currentStartMs, nyTz)

            val count = minOf(timestamps.length(), opens.length(), highs.length(), lows.length())
            for (i in 0 until count) {
                val barMs = timestamps.optLong(i, 0L) * 1000L
                val o = opens.optDouble(i, Double.NaN)
                val h = highs.optDouble(i, Double.NaN)
                val l = lows.optDouble(i, Double.NaN)
                val c = closes?.optDouble(i, Double.NaN) ?: Double.NaN
                if (h.isNaN() || l.isNaN() || h <= 0.0 || l <= 0.0) continue

                if (barMs >= currentStartMs) {
                    if (todayOpen == null && !o.isNaN() && o > 0.0) todayOpen = o
                    todayHigh = if (todayHigh == null || h > todayHigh) h else todayHigh
                    todayLow = if (todayLow == null || l < todayLow) l else todayLow
                }
                if (barMs in prevStartMs until prevEndMs) {
                    pdh = if (pdh == null || h > pdh) h else pdh
                    pdl = if (pdl == null || l < pdl) l else pdl
                    if (!c.isNaN() && c > 0.0) pdc = c
                }
                if (barMs in asiaStartMs until asiaEndMs) {
                    asiaHigh = if (asiaHigh == null || h > asiaHigh) h else asiaHigh
                    asiaLow = if (asiaLow == null || l < asiaLow) l else asiaLow
                }

                val dayKey = forexSessionDayKey(barMs, nyTz)
                if (dayKey != currentSessionDayKey) {
                    val prevDH = dailyHighs[dayKey]
                    val prevDL = dailyLows[dayKey]
                    dailyHighs[dayKey] = if (prevDH == null || h > prevDH) h else prevDH
                    dailyLows[dayKey] = if (prevDL == null || l < prevDL) l else prevDL
                }

                val plotClose = if (!c.isNaN() && c > 0.0) c else ((h + l) / 2.0)
                bars.add(PriceBarPoint(timestampMs = barMs, close = plotClose, high = h, low = l))
            }

            // Compute Average Daily Range (ADR) over up to 5 completed prior trading days
            val completedRanges = dailyHighs.keys.sortedDescending()
                .mapNotNull { dk ->
                    val dh = dailyHighs[dk] ?: return@mapNotNull null
                    val dl = dailyLows[dk] ?: return@mapNotNull null
                    val r = dh - dl
                    if (r > 0.5) r else null
                }
                .take(5)
            val adrUsd = if (completedRanges.isNotEmpty()) completedRanges.average() else null

            val levels = KeyMarketLevels(
                todayOpen = todayOpen,
                previousDayHigh = pdh,
                previousDayLow = pdl,
                previousDayClose = pdc,
                asianRangeHigh = asiaHigh,
                asianRangeLow = asiaLow,
                todayHigh = todayHigh,
                todayLow = todayLow,
                adrUsd = adrUsd,
                asianSessionComplete = nowMs >= asiaEndMs,
                updatedAtEpochMs = nowMs,
                sourceName = sourceLabel,
                intradayBars = bars.takeLast(36)
            )
            return if (levels.hasAnyLevel || bars.isNotEmpty()) levels else null
        }
    }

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
            val daysBack = when {
                dow == Calendar.SATURDAY -> 2 // Fri session started Thu 17:00 NY
                dow == Calendar.SUNDAY && hour < 17 -> 3
                dow == Calendar.SUNDAY -> 0
                hour >= 17 -> 0
                else -> 1
            }
            add(Calendar.DAY_OF_YEAR, -daysBack)
            set(Calendar.HOUR_OF_DAY, 17)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }

        val prevStart = (currentStart.clone() as Calendar).apply {
            do {
                add(Calendar.DAY_OF_YEAR, -1)
            } while (get(Calendar.DAY_OF_WEEK) == Calendar.FRIDAY || get(Calendar.DAY_OF_WEEK) == Calendar.SATURDAY)
        }

        val prevEnd = (prevStart.clone() as Calendar).apply {
            add(Calendar.DAY_OF_YEAR, 1)
        }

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
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
        val end = (start.clone() as Calendar).apply {
            set(Calendar.HOUR_OF_DAY, 7)
        }
        return start.timeInMillis to end.timeInMillis
    }
}
