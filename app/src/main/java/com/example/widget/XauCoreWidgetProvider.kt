package com.example.widget

import android.app.AlarmManager
import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.PowerManager
import android.os.SystemClock
import android.widget.RemoteViews
import com.example.MainActivity
import com.example.R
import com.example.data.local.DataUsageTracker
import com.example.data.local.LocalSnapshotCache
import com.example.model.ForexSessionType
import com.example.model.GoldMarketHours
import com.example.model.TradingSessionHelper
import com.example.ui.components.TimeFormatters
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import java.util.Locale
import java.util.concurrent.TimeUnit

/**
 * Native RemoteViews home screen widget for XauCore.
 * Supports optional automatic 20-second refresh while the screen is ON and the market is open
 * using a single lightweight Swissquote BBO request (~1 Ko), transparently counted in DataUsageTracker.
 * Uses zero extra dependencies and never wakes the phone when the screen is off.
 */
class XauCoreWidgetProvider : AppWidgetProvider() {

    override fun onEnabled(context: Context) {
        super.onEnabled(context)
        if (isAutoRefreshEnabled(context)) {
            scheduleNextTick(context)
        }
    }

    override fun onDisabled(context: Context) {
        super.onDisabled(context)
        cancelScheduledTick(context)
    }

    override fun onUpdate(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetIds: IntArray
    ) {
        appWidgetIds.forEach { appWidgetId ->
            updateSingleWidget(context, appWidgetManager, appWidgetId)
        }
        if (isAutoRefreshEnabled(context)) {
            scheduleNextTick(context)
        }
    }

    override fun onReceive(context: Context, intent: Intent) {
        super.onReceive(context, intent)
        val isManual = intent.action == ACTION_WIDGET_MANUAL_REFRESH
        if (intent.action != ACTION_WIDGET_TICK && !isManual) return

        val appContext = context.applicationContext
        val manager = AppWidgetManager.getInstance(appContext)
        val ids = manager.getAppWidgetIds(ComponentName(appContext, XauCoreWidgetProvider::class.java))
        if (ids.isEmpty()) {
            cancelScheduledTick(appContext)
            return
        }

        if (!isManual) {
            if (!isAutoRefreshEnabled(appContext)) {
                cancelScheduledTick(appContext)
                return
            }
            // Schedule next 20s tick right away (non-wakeup ELAPSED_REALTIME)
            scheduleNextTick(appContext)
        }

        // Update session label & watch immediately from local cache
        updateAllWidgets(appContext)

        // Manual refresh always fetches live Swissquote BBO when online;
        // automatic ticks pause when screen is off or market is closed (weekend).
        val pm = appContext.getSystemService(Context.POWER_SERVICE) as? PowerManager
        val isScreenOn = pm?.isInteractive ?: true
        val isWeekend = TradingSessionHelper.currentStatus().type == ForexSessionType.FERME
        if (!hasInternet(appContext)) return
        if (!isManual && (!isScreenOn || isWeekend)) return

        val pendingResult = goAsync()
        Thread {
            try {
                DataUsageTracker.init(appContext)
                val cache = LocalSnapshotCache(appContext)
                val freshMid = fetchSwissquoteSpotMid()
                if (freshMid != null && freshMid > 0.0) {
                    val prevSnap = cache.loadWidgetSnapshot()
                    val updatedPct = computeUpdatedChangePct(
                        newPrice = freshMid,
                        prevPrice = prevSnap.spotPrice,
                        prevChangePct = prevSnap.changePercent
                    )
                    val now = System.currentTimeMillis()
                    cache.saveWidgetSnapshot(
                        prevSnap.copy(
                            spotPrice = freshMid,
                            changePercent = updatedPct,
                            updatedTimeEat = "${TimeFormatters.formatClockTimeWithSeconds(now)} EAT"
                        )
                    )
                    updateAllWidgets(appContext)
                }
            } catch (_: Exception) {
                // Keep previous cached values cleanly on transient network error
            } finally {
                pendingResult.finish()
            }
        }.start()
    }

    companion object {
        const val ACTION_WIDGET_TICK = "com.example.widget.ACTION_WIDGET_TICK"
        const val ACTION_WIDGET_MANUAL_REFRESH = "com.example.widget.ACTION_WIDGET_MANUAL_REFRESH"
        private const val TICK_INTERVAL_WIFI_MS = 20_000L
        private const val TICK_INTERVAL_4G_ECO_MS = 60_000L
        private const val TICK_WINDOW_MS = 4_000L
        private const val REQ_CODE_WIDGET_TICK = 9401
        private const val REQ_CODE_WIDGET_MANUAL = 9402
        private const val PREFS_WIDGET = "xau_widget_prefs"
        private const val KEY_AUTO_REFRESH = "widget_auto_refresh_enabled"
        private const val KEY_ECO_MOBILE_DATA = "widget_eco_mobile_data_enabled"
        private const val SWISSQUOTE_URL =
            "https://forex-data-feed.swissquote.com/public-quotes/bboquotes/instrument/XAU/USD"

        private const val COLOR_GREEN = "#00E676"
        private const val COLOR_RED = "#FF4D5E"
        private const val COLOR_GOLD = "#F5B942"
        private const val COLOR_NEUTRAL = "#94A3B8"

        private val httpClient: OkHttpClient by lazy {
            OkHttpClient.Builder()
                .connectTimeout(6, TimeUnit.SECONDS)
                .readTimeout(6, TimeUnit.SECONDS)
                .followRedirects(true)
                .addNetworkInterceptor(DataUsageTracker.networkInterceptor())
                .build()
        }

        fun isAutoRefreshEnabled(context: Context): Boolean {
            return context.getSharedPreferences(PREFS_WIDGET, Context.MODE_PRIVATE)
                .getBoolean(KEY_AUTO_REFRESH, true)
        }

        fun isEcoMobileDataEnabled(context: Context): Boolean {
            return context.getSharedPreferences(PREFS_WIDGET, Context.MODE_PRIVATE)
                .getBoolean(KEY_ECO_MOBILE_DATA, true)
        }

        fun setEcoMobileDataEnabled(context: Context, enabled: Boolean) {
            context.getSharedPreferences(PREFS_WIDGET, Context.MODE_PRIVATE)
                .edit()
                .putBoolean(KEY_ECO_MOBILE_DATA, enabled)
                .apply()
            if (isAutoRefreshEnabled(context)) {
                scheduleNextTick(context)
            }
            updateAllWidgets(context)
        }

        fun setAutoRefreshEnabled(context: Context, enabled: Boolean) {
            context.getSharedPreferences(PREFS_WIDGET, Context.MODE_PRIVATE)
                .edit()
                .putBoolean(KEY_AUTO_REFRESH, enabled)
                .apply()
            if (enabled) {
                scheduleNextTick(context)
            } else {
                cancelScheduledTick(context)
            }
        }

        private fun isMeteredMobileData(context: Context): Boolean {
            val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
                ?: return false
            val network = cm.activeNetwork ?: return false
            val caps = cm.getNetworkCapabilities(network) ?: return false
            val onWifi = caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)
            return cm.isActiveNetworkMetered && !onWifi
        }

        private fun effectiveTickIntervalMs(context: Context): Long {
            return if (isEcoMobileDataEnabled(context) && isMeteredMobileData(context)) {
                TICK_INTERVAL_4G_ECO_MS
            } else {
                TICK_INTERVAL_WIFI_MS
            }
        }

        fun scheduleNextTick(context: Context) {
            val manager = AppWidgetManager.getInstance(context)
            val ids = manager.getAppWidgetIds(ComponentName(context, XauCoreWidgetProvider::class.java))
            if (ids.isEmpty() || !isAutoRefreshEnabled(context)) return

            val am = context.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return
            val pi = tickPendingIntent(context)
            val triggerAt = SystemClock.elapsedRealtime() + effectiveTickIntervalMs(context)
            runCatching {
                am.setWindow(AlarmManager.ELAPSED_REALTIME, triggerAt, TICK_WINDOW_MS, pi)
            }.onFailure {
                am.set(AlarmManager.ELAPSED_REALTIME, triggerAt, pi)
            }
        }

        fun cancelScheduledTick(context: Context) {
            val am = context.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return
            val intent = Intent(context, XauCoreWidgetProvider::class.java).apply {
                action = ACTION_WIDGET_TICK
            }
            val pi = PendingIntent.getBroadcast(
                context,
                REQ_CODE_WIDGET_TICK,
                intent,
                PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE
            )
            if (pi != null) {
                am.cancel(pi)
                pi.cancel()
            }
        }

        private fun tickPendingIntent(context: Context): PendingIntent {
            val intent = Intent(context, XauCoreWidgetProvider::class.java).apply {
                action = ACTION_WIDGET_TICK
            }
            return PendingIntent.getBroadcast(
                context,
                REQ_CODE_WIDGET_TICK,
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
        }

        fun updateAllWidgets(context: Context) {
            val manager = AppWidgetManager.getInstance(context)
            val component = ComponentName(context, XauCoreWidgetProvider::class.java)
            val ids = manager.getAppWidgetIds(component)
            if (ids.isEmpty()) return
            ids.forEach { id -> updateSingleWidget(context, manager, id) }
        }

        private fun updateSingleWidget(
            context: Context,
            manager: AppWidgetManager,
            appWidgetId: Int
        ) {
            val snap = LocalSnapshotCache(context).loadWidgetSnapshot()
            val session = TradingSessionHelper.currentStatus()
            val views = RemoteViews(context.packageName, R.layout.widget_xaucore)

            val launchIntent = Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            }
            val pendingIntent = PendingIntent.getActivity(
                context,
                appWidgetId,
                launchIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            views.setOnClickPendingIntent(R.id.widget_root, pendingIntent)

            val manualRefreshIntent = Intent(context, XauCoreWidgetProvider::class.java).apply {
                action = ACTION_WIDGET_MANUAL_REFRESH
            }
            val manualRefreshPi = PendingIntent.getBroadcast(
                context,
                REQ_CODE_WIDGET_MANUAL,
                manualRefreshIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            views.setOnClickPendingIntent(R.id.widget_refresh_btn, manualRefreshPi)

            val nowMs = System.currentTimeMillis()
            val clock = TradingSessionHelper.madagascarClock(nowMs)
            val watchBitmap = WidgetSessionWatchRenderer.render(
                clock = clock,
                activeType = session.type,
                sizePx = 240
            )
            views.setImageViewBitmap(R.id.widget_session_watch, watchBitmap)

            val marketStatus = GoldMarketHours.status(nowMs)
            val sessionAccentHex = WidgetSessionWatchRenderer.sessionAccentHex(session.type)
            val sessionHeader = if (marketStatus.isClosed) {
                "• Fermé (${marketStatus.shortReasonFr})"
            } else if (marketStatus.isEarlyCloseWarning) {
                "• ${session.type.shortLabelFr} • Férié US"
            } else {
                "• ${session.type.labelFr}"
            }
            views.setTextViewText(R.id.widget_session, sessionHeader)
            views.setTextColor(
                R.id.widget_session,
                Color.parseColor(if (marketStatus.isEarlyCloseWarning) COLOR_GOLD else sessionAccentHex)
            )

            val isEco4gActive = isEcoMobileDataEnabled(context) && isMeteredMobileData(context)
            val ecoSuffix = if (!marketStatus.isClosed && isAutoRefreshEnabled(context) && isEco4gActive) {
                " • 4G 60s"
            } else {
                ""
            }
            val nextSessionCountdown = TradingSessionHelper.formatCountdown(session.nextChangeInMs)
            val updatedShort = snap.updatedTimeEat.ifBlank { "—" }
            val updatedLine = if (marketStatus.isClosed) {
                "Réouv. dans $nextSessionCountdown • IA pause"
            } else {
                "${session.nextSessionLabelFr} ($nextSessionCountdown) • $updatedShort$ecoSuffix"
            }
            views.setTextViewText(R.id.widget_updated, updatedLine)

            val spotText = snap.spotPrice?.let {
                String.format(Locale.US, "%,.2f $", it)
            } ?: "—"
            views.setTextViewText(R.id.widget_spot_price, spotText)

            val pct = snap.changePercent
            val pctText = pct?.let {
                val sign = if (it >= 0.0) "+" else ""
                "$sign${String.format(Locale.US, "%.2f%%", it)}"
            } ?: "—"
            val pctColor = when {
                pct == null -> COLOR_NEUTRAL
                pct > 0.0 -> COLOR_GREEN
                pct < 0.0 -> COLOR_RED
                else -> COLOR_NEUTRAL
            }
            views.setTextViewText(R.id.widget_spot_change, pctText)
            views.setTextColor(R.id.widget_spot_change, Color.parseColor(pctColor))

            if (marketStatus.isClosed) {
                val reopenShort = marketStatus.reopenEpochMs?.let {
                    GoldMarketHours.formatReopenShortEat(it)
                } ?: "—"
                views.setTextViewText(R.id.widget_bias_line, "Réouv. $reopenShort EAT")
                views.setTextColor(R.id.widget_bias_line, Color.parseColor(COLOR_GOLD))
            } else {
                views.setTextViewText(
                    R.id.widget_bias_line,
                    "Scalp : ${snap.scalpBiasShort}  •  Day : ${snap.globalBiasShort}"
                )
                val biasColor = when {
                    snap.scalpBiasShort.contains("HAUSS", ignoreCase = true) -> COLOR_GREEN
                    snap.scalpBiasShort.contains("BAISS", ignoreCase = true) -> COLOR_RED
                    else -> "#CBD5E1"
                }
                views.setTextColor(R.id.widget_bias_line, Color.parseColor(biasColor))
            }

            val holidayHint = GoldMarketHours.upcomingHolidayWidgetHint(nowMs)
            val eventLine = when {
                marketStatus.isClosed -> "Fermeture : ${marketStatus.shortReasonFr} • ${snap.nextEventLabel}"
                holidayHint != null -> "$holidayHint • ${snap.nextEventLabel}"
                else -> snap.nextEventLabel
            }
            views.setTextViewText(R.id.widget_next_event, eventLine)

            manager.updateAppWidget(appWidgetId, views)
        }

        private fun hasInternet(context: Context): Boolean {
            val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
                ?: return false
            val network = cm.activeNetwork ?: return false
            val caps = cm.getNetworkCapabilities(network) ?: return false
            return caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
        }

        private fun computeUpdatedChangePct(
            newPrice: Double,
            prevPrice: Double?,
            prevChangePct: Double?
        ): Double? {
            if (prevPrice == null || prevChangePct == null || prevPrice <= 0.0) return prevChangePct
            val factor = 1.0 + (prevChangePct / 100.0)
            if (factor <= 0.0) return prevChangePct
            val impliedRefClose = prevPrice / factor
            return if (impliedRefClose > 0.0) ((newPrice - impliedRefClose) / impliedRefClose) * 100.0 else prevChangePct
        }

        private fun fetchSwissquoteSpotMid(): Double? {
            val request = Request.Builder()
                .url(SWISSQUOTE_URL)
                .header("User-Agent", "Mozilla/5.0 (Linux; Android 14) XauCore/1.0")
                .header("Accept", "application/json")
                .build()

            httpClient.newCall(request).execute().use { response ->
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
                        if (!bid.isNaN() && !ask.isNaN() && bid > 0.0 && ask > 0.0 && ask >= bid) {
                            val mid = (bid + ask) / 2.0
                            val name = tier.optString("spreadProfile").lowercase(Locale.US)
                            if (name == "standard" || name == "prime") return mid
                            if (fallbackMid == null) fallbackMid = mid
                        }
                    }
                    if (fallbackMid != null) return fallbackMid
                }
                return null
            }
        }
    }
}
