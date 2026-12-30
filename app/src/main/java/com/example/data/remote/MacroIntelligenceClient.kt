package com.example.data.remote

import android.content.Context
import android.util.Log
import com.example.data.local.DataUsageTracker
import com.example.model.CorrelationCalculator
import com.example.model.CorrelationRow
import com.example.model.CorrelationSnapshot
import com.example.model.CotGoldReport
import com.example.model.CotWeekPoint
import com.example.model.CrossAssetQuote
import com.example.model.CrossAssetSnapshot
import com.example.model.CurrencyStrengthCalculator
import com.example.model.CurrencyStrengthSnapshot
import com.example.model.DirectionalBias
import com.example.model.MacroIndicatorItem
import com.example.model.MacroIndicatorKey
import com.example.model.MacroIndicatorPoint
import com.example.model.MacroIntelligenceParser
import com.example.model.MacroTerminalBundle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.Calendar
import java.util.TimeZone
import java.util.concurrent.TimeUnit

private const val TAG = "MacroIntelClient"
private const val INDICATORS_TTL_MS = 12 * 60 * 60 * 1000L // 12h cache (~3 KB total)
private const val COT_TTL_MS = 24 * 60 * 60 * 1000L // 24h cache (weekly CFTC report ~3 KB)
private const val CORRELATIONS_TTL_MS = 6 * 60 * 60 * 1000L // 6h cache (daily closes ~7 KB)
private const val CROSS_ASSETS_TTL_MS = 3 * 60 * 1000L // 3 min (~2 KB total)
private const val CROSS_ASSETS_ECO_TTL_MS = 6 * 60 * 1000L // 6 min in metered/Eco 4G mode

/**
 * Ultra-lightweight, disk-cached PolairyX-style macro intelligence client for XauCore Android:
 * - Real US Macro Indicators (CPI YoY, Core PCE YoY, NFP, Unemployment, FOMC, TIPS 10Y, BEI 10Y, 10Y-2Y) via FRED CSV
 * - Real Gold COMEX Positioning (COT 088691) via CFTC Socrata JSON
 * - Real G8 Currency Strength + Cross-Assets via 2 compact TradingView scanner POSTs
 * - Real 30-day XAUUSD Rolling Pearson Correlations via Yahoo Finance daily closes
 */
class MacroIntelligenceClient(context: Context) {
    private val cacheFile = File(context.filesDir, "macro_intel_cache.json")
    private val jsonMediaType = "application/json; charset=utf-8".toMediaType()
    private val httpClient = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(14, TimeUnit.SECONDS)
        .addNetworkInterceptor(DataUsageTracker.networkInterceptor())
        .build()

    fun loadCached(): MacroTerminalBundle = loadFromDisk() ?: MacroTerminalBundle()

    suspend fun fetchBundle(
        forceRefresh: Boolean = false,
        ecoMode: Boolean = false,
        includeSlowData: Boolean = true
    ): MacroTerminalBundle = withContext(Dispatchers.IO) {
        val now = System.currentTimeMillis()
        val cached = loadFromDisk() ?: MacroTerminalBundle()

        val needIndicators = includeSlowData && (forceRefresh ||
            cached.indicators.isEmpty() ||
            (now - cached.indicatorsUpdatedAtMs) >= INDICATORS_TTL_MS)
        val needCot = includeSlowData && (forceRefresh ||
            cached.cotGold == null ||
            (now - (cached.cotGold.updatedAtEpochMs)) >= COT_TTL_MS)
        val needCorr = includeSlowData && (!ecoMode || forceRefresh) && (forceRefresh ||
            cached.correlations == null ||
            (now - (cached.correlations.updatedAtEpochMs)) >= CORRELATIONS_TTL_MS)
        val crossTtl = if (ecoMode) CROSS_ASSETS_ECO_TTL_MS else CROSS_ASSETS_TTL_MS
        val needCross = forceRefresh ||
            cached.crossAssets == null ||
            (now - cached.crossAssets.updatedAtEpochMs) >= crossTtl
        val needFx = forceRefresh ||
            cached.currencyStrength == null ||
            (now - cached.currencyStrength.updatedAtEpochMs) >= crossTtl

        if (!needIndicators && !needCot && !needCorr && !needCross && !needFx) {
            return@withContext cached
        }

        val updated = coroutineScope {
            val indDef = async {
                if (!needIndicators) null
                else runCatching { fetchFredIndicators(now) }
                    .onFailure { Log.w(TAG, "FRED indicators fetch failed", it) }
                    .getOrNull()
            }
            val cotDef = async {
                if (!needCot) null
                else runCatching { fetchCftcCotGold(now) }
                    .onFailure { Log.w(TAG, "CFTC COT fetch failed", it) }
                    .getOrNull()
            }
            val crossDef = async {
                if (!needCross) null
                else runCatching { fetchCrossAssets(now) }
                    .onFailure { Log.w(TAG, "Cross-assets fetch failed", it) }
                    .getOrNull()
            }
            val fxDef = async {
                if (!needFx) null
                else runCatching { fetchG8CurrencyStrength(now) }
                    .onFailure { Log.w(TAG, "G8 currency strength fetch failed", it) }
                    .getOrNull()
            }
            val corrDef = async {
                if (!needCorr) null
                else runCatching { fetchCorrelations30d(now) }
                    .onFailure { Log.w(TAG, "Correlations fetch failed", it) }
                    .getOrNull()
            }

            val newInd = indDef.await()
            val newCot = cotDef.await()
            val newCross = crossDef.await()
            val newFx = fxDef.await()
            val newCorr = corrDef.await()

            MacroTerminalBundle(
                indicators = if (!newInd.isNullOrEmpty()) newInd else cached.indicators,
                indicatorsUpdatedAtMs = if (!newInd.isNullOrEmpty()) now else cached.indicatorsUpdatedAtMs,
                cotGold = newCot ?: cached.cotGold,
                currencyStrength = newFx ?: cached.currencyStrength,
                crossAssets = newCross ?: cached.crossAssets,
                correlations = newCorr ?: cached.correlations
            )
        }

        if (updated.hasAnyData) saveToDisk(updated)
        updated
    }

    private suspend fun fetchFredIndicators(nowMs: Long): List<MacroIndicatorItem> = coroutineScope {
        val startMonthly = MacroIntelligenceParser.isoDateMonthsAgo(26, nowMs)
        val startDaily = MacroIntelligenceParser.isoDateDaysAgo(50, nowMs)
        val specs = listOf(
            "CPIAUCSL" to startMonthly,
            "PCEPILFE" to startMonthly,
            "PAYEMS" to startMonthly,
            "UNRATE" to startMonthly,
            "DFEDTARU" to startDaily,
            "DFEDTARL" to startDaily,
            "DFII10" to startDaily,
            "T10YIE" to startDaily,
            "T10Y2Y" to startDaily
        )
        val pairs = specs.map { (id, cosd) ->
            async(Dispatchers.IO) {
                val url = "https://fred.stlouisfed.org/graph/fredgraph.csv?id=$id&cosd=$cosd"
                val csv = httpGetString(url) ?: return@async null
                val pts = MacroIntelligenceParser.parseFredCsv(csv)
                if (pts.isEmpty()) null else id to pts
            }
        }.awaitAll().filterNotNull().toMap()
        MacroIntelligenceParser.buildIndicators(pairs)
    }

    private fun fetchCftcCotGold(nowMs: Long): CotGoldReport? {
        val url = "https://publicreporting.cftc.gov/resource/jun7-fc8e.json" +
            "?cftc_contract_market_code=088691&\$order=report_date_as_yyyy_mm_dd%20DESC&\$limit=6"
        val body = httpGetString(url) ?: return null
        val arr = JSONArray(body)
        if (arr.length() == 0) return null

        val weeks = mutableListOf<CotWeekPoint>()
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            val rawDate = o.optString("report_date_as_yyyy_mm_dd").take(10)
            if (rawDate.isBlank()) continue
            val oi = o.optString("open_interest_all").toDoubleOrNull()?.toLong() ?: continue
            val ncL = o.optString("noncomm_positions_long_all").toDoubleOrNull()?.toLong() ?: 0L
            val ncS = o.optString("noncomm_positions_short_all").toDoubleOrNull()?.toLong() ?: 0L
            val cL = o.optString("comm_positions_long_all").toDoubleOrNull()?.toLong() ?: 0L
            val cS = o.optString("comm_positions_short_all").toDoubleOrNull()?.toLong() ?: 0L
            val nrL = o.optString("nonrept_positions_long_all").toDoubleOrNull()?.toLong() ?: 0L
            val nrS = o.optString("nonrept_positions_short_all").toDoubleOrNull()?.toLong() ?: 0L
            weeks += CotWeekPoint(
                reportDate = MacroIntelligenceParser.formatObsDateFr(rawDate, monthly = false),
                nonCommLong = ncL,
                nonCommShort = ncS,
                commLong = cL,
                commShort = cS,
                nonReptLong = nrL,
                nonReptShort = nrS,
                openInterest = oi
            )
        }
        val latest = weeks.firstOrNull() ?: return null
        return CotGoldReport(
            latest = latest,
            previous = weeks.getOrNull(1),
            history = weeks,
            updatedAtEpochMs = nowMs
        )
    }

    private fun fetchCrossAssets(nowMs: Long): CrossAssetSnapshot? {
        data class Spec(val ticker: String, val sym: String, val label: String, val group: String, val unit: String = "")
        val specs = listOf(
            Spec("OANDA:XAUUSD", "XAUUSD", "Or Spot", "Métaux", "$"),
            Spec("TVC:SILVER", "XAGUSD", "Argent", "Métaux", "$"),
            Spec("TVC:DXY", "DXY", "Dollar Index", "Devises & Taux"),
            Spec("TVC:US10Y", "US10Y", "Taux US 10 ans", "Devises & Taux", "%"),
            Spec("TVC:US02Y", "US02Y", "Taux US 2 ans", "Devises & Taux", "%"),
            Spec("SP:SPX", "SPX", "S&P 500", "Actions & Vol."),
            Spec("TVC:VIX", "VIX", "Volatilité VIX", "Actions & Vol."),
            Spec("TVC:USOIL", "WTI", "Pétrole WTI", "Énergie", "$")
        )
        val payload = JSONObject()
            .put("symbols", JSONObject().put("tickers", JSONArray(specs.map { it.ticker })))
            .put("columns", JSONArray(listOf("close", "change")))
            .toString()

        val found = mutableMapOf<String, CrossAssetQuote>()
        for (endpoint in listOf("global/scan", "cfd/scan")) {
            val body = httpPostJson("https://scanner.tradingview.com/$endpoint", payload) ?: continue
            val data = JSONObject(body).optJSONArray("data") ?: continue
            for (i in 0 until data.length()) {
                val item = data.optJSONObject(i) ?: continue
                val ticker = item.optString("s")
                val spec = specs.firstOrNull { it.ticker.equals(ticker, ignoreCase = true) } ?: continue
                val d = item.optJSONArray("d") ?: continue
                val price = d.optDouble(0, Double.NaN)
                val chg = d.optDouble(1, 0.0).takeIf { it.isFinite() } ?: 0.0
                if (price.isFinite() && price > 0.0 && !found.containsKey(spec.sym)) {
                    found[spec.sym] = CrossAssetQuote(spec.sym, spec.label, spec.group, price, chg, spec.unit)
                }
            }
            if (found.size >= 5) break
        }
        val ordered = specs.mapNotNull { found[it.sym] }
        return if (ordered.size >= 3) CrossAssetSnapshot(ordered, nowMs) else null
    }

    private fun fetchG8CurrencyStrength(nowMs: Long): CurrencyStrengthSnapshot? {
        val pairs = listOf("EURUSD", "GBPUSD", "USDJPY", "USDCHF", "USDCAD", "AUDUSD", "NZDUSD")
        val payload = JSONObject()
            .put("symbols", JSONObject().put("tickers", JSONArray(pairs.map { "FX_IDC:$it" })))
            .put("columns", JSONArray(listOf("change")))
            .toString()
        val body = httpPostJson("https://scanner.tradingview.com/forex/scan", payload) ?: return null
        val data = JSONObject(body).optJSONArray("data") ?: return null
        val map = mutableMapOf<String, Double>()
        for (i in 0 until data.length()) {
            val item = data.optJSONObject(i) ?: continue
            val ticker = item.optString("s").substringAfter(':')
            val chg = item.optJSONArray("d")?.optDouble(0, Double.NaN) ?: continue
            if (chg.isFinite() && ticker.length == 6) {
                map[ticker.uppercase()] = chg
            }
        }
        return CurrencyStrengthCalculator.compute(map, nowMs)
    }

    private suspend fun fetchCorrelations30d(nowMs: Long): CorrelationSnapshot? = coroutineScope {
        val targets = listOf(
            Triple("DX-Y.NYB", "DXY", "Dollar Index"),
            Triple("^TNX", "US10Y", "Taux US 10Y"),
            Triple("SI=F", "XAGUSD", "Argent (Futures)"),
            Triple("^GSPC", "SPX", "S&P 500"),
            Triple("^VIX", "VIX", "Volatilité VIX")
        )
        val goldDef = async(Dispatchers.IO) { fetchYahooDailyCloses("GC=F") }
        val otherDefs = targets.map { (ySym, sym, label) ->
            async(Dispatchers.IO) {
                val closes = fetchYahooDailyCloses(ySym)
                if (closes.isEmpty()) null else Triple(sym, label, closes)
            }
        }
        val goldCloses = goldDef.await()
        if (goldCloses.size < 10) return@coroutineScope null
        val rows = otherDefs.awaitAll().filterNotNull().mapNotNull { (sym, label, closes) ->
            val (r, days) = CorrelationCalculator.pearsonOnReturns(goldCloses, closes) ?: return@mapNotNull null
            CorrelationRow(
                symbol = sym,
                label = label,
                coefficient = r,
                sampleDays = days,
                interpretationFr = CorrelationCalculator.interpretForGold(sym, r)
            )
        }.sortedByDescending { kotlin.math.abs(it.coefficient) }
        if (rows.isEmpty()) null else CorrelationSnapshot(rows, nowMs)
    }

    private fun fetchYahooDailyCloses(symbol: String): Map<String, Double> {
        val encoded = java.net.URLEncoder.encode(symbol, "UTF-8")
        val url = "https://query1.finance.yahoo.com/v8/finance/chart/$encoded?range=1mo&interval=1d"
        val body = httpGetString(url) ?: return emptyMap()
        val result = JSONObject(body).optJSONObject("chart")?.optJSONArray("result")?.optJSONObject(0)
            ?: return emptyMap()
        val timestamps = result.optJSONArray("timestamp") ?: return emptyMap()
        val closes = result.optJSONObject("indicators")?.optJSONArray("quote")
            ?.optJSONObject(0)?.optJSONArray("close") ?: return emptyMap()
        val cal = Calendar.getInstance(TimeZone.getTimeZone("UTC"))
        val out = linkedMapOf<String, Double>()
        val n = minOf(timestamps.length(), closes.length())
        for (i in 0 until n) {
            val ts = timestamps.optLong(i, 0L)
            val c = closes.optDouble(i, Double.NaN)
            if (ts <= 0L || !c.isFinite() || c <= 0.0) continue
            cal.timeInMillis = ts * 1000L
            val key = "%04d-%02d-%02d".format(
                cal.get(Calendar.YEAR),
                cal.get(Calendar.MONTH) + 1,
                cal.get(Calendar.DAY_OF_MONTH)
            )
            out[key] = c
        }
        return out
    }

    private fun httpGetString(url: String): String? {
        val req = Request.Builder()
            .url(url)
            .header("User-Agent", "Mozilla/5.0 (Linux; Android 14) XauCore/1.0")
            .header("Accept", "application/json,text/csv,*/*")
            .get()
            .build()
        return httpClient.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) return@use null
            resp.body?.string()
        }
    }

    private fun httpPostJson(url: String, jsonBody: String): String? {
        val req = Request.Builder()
            .url(url)
            .header("User-Agent", "Mozilla/5.0 (Linux; Android 14) XauCore/1.0")
            .header("Content-Type", "application/json")
            .post(jsonBody.toRequestBody(jsonMediaType))
            .build()
        return httpClient.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) return@use null
            resp.body?.string()
        }
    }

    fun clearCache() {
        runCatching { cacheFile.delete() }
    }

    private fun saveToDisk(b: MacroTerminalBundle) {
        runCatching {
            val root = JSONObject()
            root.put("indicatorsUpdatedAtMs", b.indicatorsUpdatedAtMs)
            val indArr = JSONArray()
            b.indicators.forEach { item ->
                val o = JSONObject()
                    .put("key", item.key.name)
                    .put("cur", item.currentValue)
                    .put("obsDate", item.observationDate)
                    .put("prevDate", item.previousDate)
                    .put("bias", item.goldBias.name)
                    .put("note", item.noteFr)
                item.previousValue?.let { o.put("prev", it) }
                item.secondaryValue?.let { o.put("sec", it) }
                val hist = JSONArray()
                item.history.forEach { p -> hist.put(JSONObject().put("d", p.date).put("v", p.value)) }
                o.put("hist", hist)
                indArr.put(o)
            }
            root.put("indicators", indArr)

            b.cotGold?.let { cot ->
                val o = JSONObject().put("updated", cot.updatedAtEpochMs).put("src", cot.sourceName)
                val arr = JSONArray()
                cot.history.forEach { w ->
                    arr.put(
                        JSONObject()
                            .put("d", w.reportDate)
                            .put("ncL", w.nonCommLong).put("ncS", w.nonCommShort)
                            .put("cL", w.commLong).put("cS", w.commShort)
                            .put("nrL", w.nonReptLong).put("nrS", w.nonReptShort)
                            .put("oi", w.openInterest)
                    )
                }
                o.put("weeks", arr)
                root.put("cot", o)
            }

            b.currencyStrength?.let { fx ->
                val o = JSONObject().put("updated", fx.updatedAtEpochMs).put("pairs", fx.pairsCount)
                val arr = JSONArray()
                fx.currencies.forEach { c ->
                    arr.put(
                        JSONObject().put("code", c.code).put("name", c.nameFr)
                            .put("score", c.score).put("raw", c.rawChangePct)
                    )
                }
                o.put("items", arr)
                root.put("fx", o)
            }

            b.crossAssets?.let { ca ->
                val o = JSONObject().put("updated", ca.updatedAtEpochMs)
                val arr = JSONArray()
                ca.assets.forEach { a ->
                    arr.put(
                        JSONObject().put("sym", a.symbol).put("lbl", a.label)
                            .put("grp", a.group).put("p", a.price)
                            .put("chg", a.changePercent).put("u", a.unit)
                    )
                }
                o.put("assets", arr)
                root.put("cross", o)
            }

            b.correlations?.let { corr ->
                val o = JSONObject().put("updated", corr.updatedAtEpochMs)
                val arr = JSONArray()
                corr.rows.forEach { r ->
                    arr.put(
                        JSONObject().put("sym", r.symbol).put("lbl", r.label)
                            .put("r", r.coefficient).put("n", r.sampleDays)
                            .put("txt", r.interpretationFr)
                    )
                }
                o.put("rows", arr)
                root.put("corr", o)
            }

            cacheFile.writeText(root.toString(), Charsets.UTF_8)
        }
    }

    private fun loadFromDisk(): MacroTerminalBundle? {
        if (!cacheFile.exists()) return null
        return runCatching {
            val root = JSONObject(cacheFile.readText(Charsets.UTF_8))
            val indUpdated = root.optLong("indicatorsUpdatedAtMs", 0L)
            val indicators = buildList {
                val arr = root.optJSONArray("indicators") ?: return@buildList
                for (i in 0 until arr.length()) {
                    val o = arr.optJSONObject(i) ?: continue
                    val key = runCatching { MacroIndicatorKey.valueOf(o.optString("key")) }.getOrNull() ?: continue
                    val cur = o.optDouble("cur", Double.NaN).takeIf { it.isFinite() } ?: continue
                    val histArr = o.optJSONArray("hist") ?: JSONArray()
                    val hist = buildList {
                        for (j in 0 until histArr.length()) {
                            val h = histArr.optJSONObject(j) ?: continue
                            val v = h.optDouble("v", Double.NaN)
                            if (v.isFinite()) add(MacroIndicatorPoint(h.optString("d"), v))
                        }
                    }
                    add(
                        MacroIndicatorItem(
                            key = key,
                            currentValue = cur,
                            previousValue = o.optDouble("prev", Double.NaN).takeIf { it.isFinite() },
                            secondaryValue = o.optDouble("sec", Double.NaN).takeIf { it.isFinite() },
                            observationDate = o.optString("obsDate"),
                            previousDate = o.optString("prevDate"),
                            goldBias = DirectionalBias.fromRaw(o.optString("bias")),
                            noteFr = o.optString("note"),
                            history = hist
                        )
                    )
                }
            }
            val cot = root.optJSONObject("cot")?.let { o ->
                val arr = o.optJSONArray("weeks") ?: return@let null
                val weeks = buildList {
                    for (i in 0 until arr.length()) {
                        val w = arr.optJSONObject(i) ?: continue
                        add(
                            CotWeekPoint(
                                w.optString("d"),
                                w.optLong("ncL"), w.optLong("ncS"),
                                w.optLong("cL"), w.optLong("cS"),
                                w.optLong("nrL"), w.optLong("nrS"),
                                w.optLong("oi")
                            )
                        )
                    }
                }
                val latest = weeks.firstOrNull() ?: return@let null
                CotGoldReport(latest, weeks.getOrNull(1), weeks, o.optLong("updated"), o.optString("src", "CFTC COMEX (088691)"))
            }
            val fx = root.optJSONObject("fx")?.let { o ->
                val arr = o.optJSONArray("items") ?: return@let null
                val items = buildList {
                    for (i in 0 until arr.length()) {
                        val c = arr.optJSONObject(i) ?: continue
                        add(
                            com.example.model.CurrencyStrengthItem(
                                c.optString("code"), c.optString("name"),
                                c.optDouble("score", 0.0), c.optDouble("raw", 0.0)
                            )
                        )
                    }
                }
                if (items.isEmpty()) null else CurrencyStrengthSnapshot(items, o.optInt("pairs"), o.optLong("updated"))
            }
            val cross = root.optJSONObject("cross")?.let { o ->
                val arr = o.optJSONArray("assets") ?: return@let null
                val assets = buildList {
                    for (i in 0 until arr.length()) {
                        val a = arr.optJSONObject(i) ?: continue
                        val p = a.optDouble("p", Double.NaN)
                        if (p.isFinite()) add(CrossAssetQuote(a.optString("sym"), a.optString("lbl"), a.optString("grp"), p, a.optDouble("chg", 0.0), a.optString("u")))
                    }
                }
                if (assets.isEmpty()) null else CrossAssetSnapshot(assets, o.optLong("updated"))
            }
            val corr = root.optJSONObject("corr")?.let { o ->
                val arr = o.optJSONArray("rows") ?: return@let null
                val rows = buildList {
                    for (i in 0 until arr.length()) {
                        val r = arr.optJSONObject(i) ?: continue
                        add(CorrelationRow(r.optString("sym"), r.optString("lbl"), r.optDouble("r", 0.0), r.optInt("n"), r.optString("txt")))
                    }
                }
                if (rows.isEmpty()) null else CorrelationSnapshot(rows, o.optLong("updated"))
            }
            MacroTerminalBundle(indicators, indUpdated, cot, fx, cross, corr)
        }.getOrNull()
    }
}
