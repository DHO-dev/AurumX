package com.example.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.widget.RemoteViews
import com.example.MainActivity
import com.example.R
import com.example.data.local.LocalSnapshotCache
import com.example.model.TradingSessionHelper
import java.util.Locale

/**
 * Native RemoteViews home screen widget for XauCore.
 * Uses zero network calls and zero extra dependencies (reads LocalSnapshotCache directly).
 */
class XauCoreWidgetProvider : AppWidgetProvider() {

    override fun onUpdate(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetIds: IntArray
    ) {
        appWidgetIds.forEach { appWidgetId ->
            updateSingleWidget(context, appWidgetManager, appWidgetId)
        }
    }

    companion object {
        private const val COLOR_GREEN = "#00E676"
        private const val COLOR_RED = "#FF4D5E"
        private const val COLOR_NEUTRAL = "#94A3B8"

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

            views.setTextViewText(R.id.widget_session, "• ${session.type.shortLabelFr} (${session.type.hoursLabelFr})")
            views.setTextViewText(R.id.widget_updated, snap.updatedTimeEat)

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

            views.setTextViewText(R.id.widget_next_event, snap.nextEventLabel)

            manager.updateAppWidget(appWidgetId, views)
        }
    }
}
