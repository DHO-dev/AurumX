package com.example.notifications

import android.Manifest
import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.example.MainActivity
import com.example.R
import com.example.model.EconomicEvent
import com.example.model.EventImpact
import com.example.model.NewsArticle
import java.util.Calendar
import java.util.TimeZone

object XauNotificationHelper {
    const val CHANNEL_MACRO = "xau_macro_alerts"
    const val CHANNEL_NEWS = "xau_news_alerts"
    const val CHANNEL_BRIEFING = "xau_session_briefings"

    const val EXTRA_CHANNEL_ID = "extra_channel_id"
    const val EXTRA_TITLE = "extra_title"
    const val EXTRA_BODY = "extra_body"
    const val EXTRA_NOTIFICATION_ID = "extra_notification_id"
    const val EXTRA_BRIEFING_TYPE = "extra_briefing_type"

    const val BRIEFING_LONDON = "london"
    const val BRIEFING_NY = "ny"

    private const val LEAD_TIME_MS = 15 * 60 * 1000L
    private const val REQ_CODE_LONDON = 9101
    private const val REQ_CODE_NY = 9102
    private const val PREFS_NAME = "xau_alert_prefs"
    private const val KEY_SCHEDULED_IDS = "scheduled_macro_req_codes"

    fun hasNotificationPermission(context: Context): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
        } else {
            NotificationManagerCompat.from(context).areNotificationsEnabled()
        }
    }

    fun ensureChannels(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return

        val macroChannel = NotificationChannel(
            CHANNEL_MACRO,
            "Alertes annonces majeures XAUUSD",
            NotificationManager.IMPORTANCE_HIGH
        ).apply {
            description = "Rappels 15 min avant NFP, CPI, PCE, FOMC et décisions de taux."
        }
        val newsChannel = NotificationChannel(
            CHANNEL_NEWS,
            "Dépêches fort impact (≥ 8/10)",
            NotificationManager.IMPORTANCE_HIGH
        ).apply {
            description = "Alertes instantanées lorsqu'une actualité majeure XAUUSD est analysée."
        }
        val briefingChannel = NotificationChannel(
            CHANNEL_BRIEFING,
            "Briefings Londres & New York",
            NotificationManager.IMPORTANCE_DEFAULT
        ).apply {
            description = "Rappels d'ouverture de session avant Londres (10h45 EAT) et New York (15h45 EAT)."
        }

        nm.createNotificationChannels(listOf(macroChannel, newsChannel, briefingChannel))
    }

    fun showNotification(
        context: Context,
        channelId: String,
        notificationId: Int,
        title: String,
        body: String
    ) {
        if (!hasNotificationPermission(context)) return
        ensureChannels(context)

        val openIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val contentPendingIntent = PendingIntent.getActivity(
            context,
            notificationId,
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val notification = NotificationCompat.Builder(context, channelId)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle(title)
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setPriority(
                if (channelId == CHANNEL_BRIEFING) NotificationCompat.PRIORITY_DEFAULT
                else NotificationCompat.PRIORITY_HIGH
            )
            .setAutoCancel(true)
            .setContentIntent(contentPendingIntent)
            .build()

        NotificationManagerCompat.from(context).notify(notificationId, notification)
    }

    fun notifyHighImpactArticle(context: Context, article: NewsArticle) {
        if (!article.isAnalyzed || article.impactScore < 8) return
        val title = "${article.bias.shortFr} (${article.conviction}%) • Impact ${article.impactScore}/10"
        val body = "${article.summaryFr}\nSource : ${article.sourceName}"
        showNotification(
            context = context,
            channelId = CHANNEL_NEWS,
            notificationId = 5000 + (article.id.hashCode() and 0x0FFF),
            title = title,
            body = body
        )
    }

    fun notifyPriceLevelAlert(context: Context, alertId: String, title: String, body: String) {
        showNotification(
            context = context,
            channelId = CHANNEL_MACRO,
            notificationId = 6000 + (alertId.hashCode() and 0x0FFF),
            title = title,
            body = body
        )
    }

    fun syncMacroEventAlarms(
        context: Context,
        events: List<EconomicEvent>,
        enabled: Boolean
    ) {
        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val previousCodes = prefs.getStringSet(KEY_SCHEDULED_IDS, emptySet()).orEmpty()

        // Cancel previously scheduled alarms cleanly
        previousCodes.forEach { rawCode ->
            val code = rawCode.toIntOrNull() ?: return@forEach
            val cancelIntent = Intent(context, XauAlertReceiver::class.java)
            val pi = PendingIntent.getBroadcast(
                context,
                code,
                cancelIntent,
                PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE
            )
            if (pi != null) {
                alarmManager.cancel(pi)
                pi.cancel()
            }
        }

        if (!enabled || !hasNotificationPermission(context)) {
            prefs.edit().remove(KEY_SCHEDULED_IDS).apply()
            return
        }

        ensureChannels(context)
        val now = System.currentTimeMillis()
        val upcomingMajor = events
            .filter { it.impact == EventImpact.HIGH && (it.scheduledAtEpochMs - LEAD_TIME_MS) > now + 5_000L }
            .sortedBy { it.scheduledAtEpochMs }
            .take(12)

        val newCodes = mutableSetOf<String>()
        upcomingMajor.forEach { ev ->
            val reqCode = 7000 + (ev.id.hashCode() and 0x0FFF)
            val triggerAt = ev.scheduledAtEpochMs - LEAD_TIME_MS
            val biasHint = if (ev.isAiAnalyzed && ev.aiBias != null) {
                " • Biais IA : ${ev.aiBias.shortFr} (${ev.aiConviction}%)"
            } else {
                ""
            }
            val body = "Publication ${ev.country} dans 15 min$biasHint. Prév : ${ev.forecast.ifBlank { "N/D" }} / Préc : ${ev.previous.ifBlank { "N/D" }}."

            val intent = Intent(context, XauAlertReceiver::class.java).apply {
                putExtra(EXTRA_CHANNEL_ID, CHANNEL_MACRO)
                putExtra(EXTRA_NOTIFICATION_ID, reqCode)
                putExtra(EXTRA_TITLE, "Volatilité XAUUSD : ${ev.title}")
                putExtra(EXTRA_BODY, body)
            }
            val pi = PendingIntent.getBroadcast(
                context,
                reqCode,
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            alarmManager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAt, pi)
            newCodes.add(reqCode.toString())
        }

        prefs.edit().putStringSet(KEY_SCHEDULED_IDS, newCodes).apply()
    }

    fun syncSessionBriefingAlarms(context: Context, enabled: Boolean) {
        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return
        listOf(REQ_CODE_LONDON, REQ_CODE_NY).forEach { code ->
            val pi = PendingIntent.getBroadcast(
                context,
                code,
                Intent(context, XauAlertReceiver::class.java),
                PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE
            )
            if (pi != null) {
                alarmManager.cancel(pi)
                pi.cancel()
            }
        }

        if (!enabled || !hasNotificationPermission(context)) return
        ensureChannels(context)

        scheduleNextWeekdayBriefing(
            context = context,
            alarmManager = alarmManager,
            reqCode = REQ_CODE_LONDON,
            briefingType = BRIEFING_LONDON,
            hourUtc = 7,
            minuteUtc = 45,
            title = "Ouverture Londres — Briefing XAUUSD",
            body = "La session de Londres démarre dans 15 min. Ouvrez XauCore pour vérifier le biais Scalping / Day Trading et le Range Asiatique."
        )
        scheduleNextWeekdayBriefing(
            context = context,
            alarmManager = alarmManager,
            reqCode = REQ_CODE_NY,
            briefingType = BRIEFING_NY,
            hourUtc = 12,
            minuteUtc = 45,
            title = "Ouverture New York — Briefing XAUUSD",
            body = "Le chevauchement Londres–NY approche. Vérifiez DXY, US10Y et les annonces USD avant d'entrer en position."
        )
    }

    fun scheduleNextWeekdayBriefing(
        context: Context,
        alarmManager: AlarmManager,
        reqCode: Int,
        briefingType: String,
        hourUtc: Int,
        minuteUtc: Int,
        title: String,
        body: String
    ) {
        val now = System.currentTimeMillis()
        val cal = Calendar.getInstance(TimeZone.getTimeZone("UTC")).apply {
            timeInMillis = now
            set(Calendar.HOUR_OF_DAY, hourUtc)
            set(Calendar.MINUTE, minuteUtc)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
            if (timeInMillis <= now + 30_000L) {
                add(Calendar.DAY_OF_YEAR, 1)
            }
            while (get(Calendar.DAY_OF_WEEK) == Calendar.SATURDAY ||
                get(Calendar.DAY_OF_WEEK) == Calendar.SUNDAY
            ) {
                add(Calendar.DAY_OF_YEAR, 1)
            }
        }

        val intent = Intent(context, XauAlertReceiver::class.java).apply {
            putExtra(EXTRA_CHANNEL_ID, CHANNEL_BRIEFING)
            putExtra(EXTRA_NOTIFICATION_ID, reqCode)
            putExtra(EXTRA_TITLE, title)
            putExtra(EXTRA_BODY, body)
            putExtra(EXTRA_BRIEFING_TYPE, briefingType)
        }
        val pi = PendingIntent.getBroadcast(
            context,
            reqCode,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        alarmManager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, cal.timeInMillis, pi)
    }
}
