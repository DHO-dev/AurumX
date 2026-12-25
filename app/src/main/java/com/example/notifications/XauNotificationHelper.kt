package com.example.notifications

import android.Manifest
import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.AudioAttributes
import android.media.AudioManager
import android.media.RingtoneManager
import android.net.Uri
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.example.MainActivity
import com.example.R
import com.example.model.EconomicEvent
import com.example.model.EventImpact
import com.example.model.GoldMarketHours
import com.example.model.GoldMarketStatus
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

    const val ACTION_SNIPER_CHECK = "com.example.notifications.ACTION_SNIPER_CHECK"
    const val EXTRA_SNIPER_EVENT_ID = "extra_sniper_event_id"
    const val EXTRA_SNIPER_EVENT_TITLE = "extra_sniper_event_title"
    const val EXTRA_SNIPER_EVENT_COUNTRY = "extra_sniper_event_country"
    const val EXTRA_SNIPER_ATTEMPT = "extra_sniper_attempt"

    const val BRIEFING_LONDON = "london"
    const val BRIEFING_NY = "ny"

    const val SOUND_SILENT_SENTINEL = "silent"
    const val SOUND_FILE_PREFIX = "file:"

    private const val LEAD_TIME_MS = 15 * 60 * 1000L
    private val SNIPER_OFFSETS_MS = longArrayOf(15_000L, 60_000L, 180_000L)
    private const val REQ_CODE_LONDON = 9101
    private const val REQ_CODE_NY = 9102
    private const val REQ_CODE_REOPEN = 9103
    private const val PREFS_NAME = "xau_alert_prefs"
    private const val KEY_SCHEDULED_IDS = "scheduled_macro_req_codes"
    private const val KEY_NOTIFIED_SNIPER_IDS = "notified_sniper_event_ids"
    private const val KEY_LAST_CLOSED_NOTIFIED_DAY = "last_market_closed_notified_day"
    private const val KEY_SOUND_URI = "notification_sound_uri"
    private const val KEY_CHANNEL_VERSION = "notification_channel_version"
    private const val KEY_LAST_CREATED_VERSION = "last_created_channel_version"
    private const val KEY_VOLUME_PERCENT = "notification_volume_percent"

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

    fun getStoredSoundUri(context: Context): String {
        return context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getString(KEY_SOUND_URI, "")
            .orEmpty()
    }

    fun getStoredVolumePercent(context: Context): Int {
        return context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getInt(KEY_VOLUME_PERCENT, 100)
            .coerceIn(0, 100)
    }

    fun applyVolumeConfig(context: Context, volumePercent: Int, syncSystemStream: Boolean = false) {
        val clamped = volumePercent.coerceIn(0, 100)
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putInt(KEY_VOLUME_PERCENT, clamped)
            .apply()

        if (syncSystemStream) {
            val isCustomFile = getStoredSoundUri(context).startsWith(SOUND_FILE_PREFIX)
            if (!isCustomFile) {
                runCatching {
                    val am = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager ?: return
                    val max = am.getStreamMaxVolume(AudioManager.STREAM_NOTIFICATION)
                    if (max > 0) {
                        val target = kotlin.math.round((clamped / 100.0) * max).toInt().coerceIn(0, max)
                        am.setStreamVolume(AudioManager.STREAM_NOTIFICATION, target, 0)
                    }
                }
            }
        }
    }

    private fun getStoredChannelVersion(context: Context): Int {
        return context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getInt(KEY_CHANNEL_VERSION, 1)
    }

    fun activeChannelId(context: Context, channelOrBase: String): String {
        val base = when {
            channelOrBase.startsWith(CHANNEL_MACRO) -> CHANNEL_MACRO
            channelOrBase.startsWith(CHANNEL_NEWS) -> CHANNEL_NEWS
            channelOrBase.startsWith(CHANNEL_BRIEFING) -> CHANNEL_BRIEFING
            else -> CHANNEL_MACRO
        }
        val version = getStoredChannelVersion(context)
        return if (version <= 1) base else "${base}_v$version"
    }

    private fun channelIdForVersion(base: String, version: Int): String {
        return if (version <= 1) base else "${base}_v$version"
    }

    fun applySoundConfig(context: Context, soundUri: String, channelVersion: Int) {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val previousVersion = prefs.getInt(KEY_LAST_CREATED_VERSION, 0)
        prefs.edit()
            .putString(KEY_SOUND_URI, soundUri)
            .putInt(KEY_CHANNEL_VERSION, channelVersion.coerceAtLeast(1))
            .apply()

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && previousVersion != channelVersion) {
            val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
            if (nm != null) {
                val bases = listOf(CHANNEL_MACRO, CHANNEL_NEWS, CHANNEL_BRIEFING)
                if (previousVersion >= 1) {
                    bases.forEach { base ->
                        runCatching { nm.deleteNotificationChannel(channelIdForVersion(base, previousVersion)) }
                    }
                }
                if (channelVersion > 1) {
                    bases.forEach { base ->
                        runCatching { nm.deleteNotificationChannel(base) }
                    }
                }
            }
        }
        ensureChannels(context)
    }

    fun resolveRingtoneTitle(context: Context, uri: Uri?): String {
        if (uri == null) return "Silencieux"
        val defaultUri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)
        if (uri == defaultUri) return "Son par défaut"
        return XauCustomSoundPlayer.resolveDisplayName(context, uri)
    }

    fun ensureChannels(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val version = prefs.getInt(KEY_CHANNEL_VERSION, 1).coerceAtLeast(1)
        val soundUriRaw = prefs.getString(KEY_SOUND_URI, "").orEmpty()

        val audioAttrs = AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_NOTIFICATION)
            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
            .build()

        // For copied local music files ("file:..."), mute the channel so Android/Xiaomi
        // never plays the default beep; XauCustomSoundPlayer plays the exact audio directly.
        val resolvedSoundUri: Uri? = when {
            soundUriRaw == SOUND_SILENT_SENTINEL -> null
            soundUriRaw.startsWith(SOUND_FILE_PREFIX) -> null
            soundUriRaw.isNotBlank() -> runCatching { Uri.parse(soundUriRaw) }.getOrNull()
            else -> RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)
        }

        val macroChannel = NotificationChannel(
            channelIdForVersion(CHANNEL_MACRO, version),
            "Alertes annonces & niveaux XAUUSD",
            NotificationManager.IMPORTANCE_HIGH
        ).apply {
            description = "Rappels 15 min avant NFP, CPI, PCE, FOMC et alertes de cassure/prix cible."
            setSound(resolvedSoundUri, if (resolvedSoundUri != null) audioAttrs else null)
        }
        val newsChannel = NotificationChannel(
            channelIdForVersion(CHANNEL_NEWS, version),
            "Dépêches fort impact (≥ 8/10)",
            NotificationManager.IMPORTANCE_HIGH
        ).apply {
            description = "Alertes instantanées lorsqu'une actualité majeure XAUUSD est analysée."
            setSound(resolvedSoundUri, if (resolvedSoundUri != null) audioAttrs else null)
        }
        val briefingChannel = NotificationChannel(
            channelIdForVersion(CHANNEL_BRIEFING, version),
            "Briefings Londres & New York",
            NotificationManager.IMPORTANCE_DEFAULT
        ).apply {
            description = "Rappels d'ouverture de session avant Londres (10h45 EAT) et New York (15h45 EAT)."
            setSound(resolvedSoundUri, if (resolvedSoundUri != null) audioAttrs else null)
        }

        nm.createNotificationChannels(listOf(macroChannel, newsChannel, briefingChannel))
        prefs.edit().putInt(KEY_LAST_CREATED_VERSION, version).apply()
    }

    fun showTestNotification(context: Context) {
        showNotification(
            context = context,
            channelId = CHANNEL_MACRO,
            notificationId = 6999,
            title = "Test son XauCore",
            body = "Aperçu du son choisi pour vos alertes de trading XAUUSD."
        )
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
        val resolvedChannelId = activeChannelId(context, channelId)
        val isBriefing = resolvedChannelId.startsWith(CHANNEL_BRIEFING)

        val openIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val contentPendingIntent = PendingIntent.getActivity(
            context,
            notificationId,
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val builder = NotificationCompat.Builder(context, resolvedChannelId)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle(title)
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setPriority(
                if (isBriefing) NotificationCompat.PRIORITY_DEFAULT
                else NotificationCompat.PRIORITY_HIGH
            )
            .setAutoCancel(true)
            .setContentIntent(contentPendingIntent)

        val soundUriRaw = getStoredSoundUri(context)

        // Legacy API < 26 sound support (API 26+ reads sound from the versioned channel)
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) {
            when {
                soundUriRaw == SOUND_SILENT_SENTINEL -> builder.setSilent(true)
                soundUriRaw.startsWith(SOUND_FILE_PREFIX) -> builder.setSilent(true)
                soundUriRaw.isNotBlank() -> runCatching { builder.setSound(Uri.parse(soundUriRaw)) }
                else -> builder.setSound(RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION))
            }
        }

        NotificationManagerCompat.from(context).notify(notificationId, builder.build())

        if (soundUriRaw.startsWith(SOUND_FILE_PREFIX)) {
            val filePath = soundUriRaw.removePrefix(SOUND_FILE_PREFIX)
            XauCustomSoundPlayer.play(
                context = context,
                filePath = filePath,
                volumePercent = getStoredVolumePercent(context)
            )
        }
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

    fun notifyMacroReleaseActual(
        context: Context,
        event: EconomicEvent,
        verdictShort: String
    ) {
        if (event.actual.isBlank()) return
        val title = "${event.country} • ${event.title} : ${event.actual}"
        val prevPart = if (event.revisedPrevious.isNotBlank()) {
            "${event.previous.ifBlank { "N/D" }} (rév. ${event.revisedPrevious})"
        } else {
            event.previous.ifBlank { "N/D" }
        }
        val body = buildString {
            append("Actuel : ${event.actual}")
            if (event.forecast.isNotBlank()) append(" • Prév. : ${event.forecast}")
            append(" • Préc. : $prevPart")
            if (verdictShort.isNotBlank()) append("\nImpact XAUUSD : $verdictShort")
        }
        showNotification(
            context = context,
            channelId = CHANNEL_MACRO,
            notificationId = 6500 + (event.id.hashCode() and 0x03FF),
            title = title,
            body = body
        )
        markNotifiedSniperEvent(context, event.id)
    }

    fun hasNotifiedSniperEvent(context: Context, eventId: String): Boolean {
        if (eventId.isBlank()) return false
        return context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getStringSet(KEY_NOTIFIED_SNIPER_IDS, emptySet())
            ?.contains(eventId) == true
    }

    fun markNotifiedSniperEvent(context: Context, eventId: String) {
        if (eventId.isBlank()) return
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val current = prefs.getStringSet(KEY_NOTIFIED_SNIPER_IDS, emptySet()).orEmpty().toMutableList()
        if (eventId !in current) {
            current.add(eventId)
            val trimmed = if (current.size > 80) current.takeLast(80) else current
            prefs.edit().putStringSet(KEY_NOTIFIED_SNIPER_IDS, trimmed.toSet()).apply()
        }
    }

    /**
     * Sends at most ONE notification per Madagascar calendar day when the Gold market
     * is closed for a holiday or weekend, preventing spam while keeping the trader informed.
     */
    fun notifyMarketClosedOnce(context: Context, status: GoldMarketStatus) {
        if (!status.isClosed || !hasNotificationPermission(context)) return
        val dayKey = status.closureDayKeyEat
        if (dayKey.isBlank()) return
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        if (prefs.getString(KEY_LAST_CLOSED_NOTIFIED_DAY, "") == dayKey) return

        val title = if (status.isHoliday) {
            "Marché Or fermé — ${status.shortReasonFr}"
        } else {
            "Marché Or fermé — Week-end"
        }
        val body = "${status.detailFr} Aucune analyse IA ne sera lancée jusqu'à la réouverture."
        showNotification(
            context = context,
            channelId = CHANNEL_BRIEFING,
            notificationId = 9199,
            title = title,
            body = body
        )
        prefs.edit().putString(KEY_LAST_CLOSED_NOTIFIED_DAY, dayKey).apply()
    }

    fun syncMacroEventAlarms(
        context: Context,
        events: List<EconomicEvent>,
        enabled: Boolean
    ) {
        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val previousCodes = prefs.getStringSet(KEY_SCHEDULED_IDS, emptySet()).orEmpty()

        // Cancel previously scheduled alarms cleanly (both T-15m reminders and sniper checks)
        previousCodes.forEach { rawCode ->
            val code = rawCode.toIntOrNull() ?: return@forEach
            val actions = listOf(null, ACTION_SNIPER_CHECK)
            actions.forEach { actionStr ->
                val cancelIntent = Intent(context, XauAlertReceiver::class.java).apply {
                    if (actionStr != null) action = actionStr
                }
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
            val reqCode = 7000 + (ev.id.hashCode() and 0x03FF)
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

        // Schedule lightweight closed-app background sniper checks at T+15s, T+60s, T+180s
        // for upcoming HIGH-impact events whose Actual has not been published yet.
        val sniperTargets = events
            .filter {
                it.impact == EventImpact.HIGH &&
                    it.actual.isBlank() &&
                    it.scheduledAtEpochMs >= now - 180_000L &&
                    it.scheduledAtEpochMs <= now + 48 * 3_600_000L &&
                    !hasNotifiedSniperEvent(context, it.id)
            }
            .sortedBy { it.scheduledAtEpochMs }
            .take(8)

        sniperTargets.forEach { ev ->
            val baseBucket = (ev.id.hashCode() and 0xFF) // 0..255
            SNIPER_OFFSETS_MS.forEachIndexed { attemptIndex, offsetMs ->
                val triggerAt = ev.scheduledAtEpochMs + offsetMs
                if (triggerAt > now + 2_000L) {
                    val sniperCode = 8000 + (attemptIndex * 300) + baseBucket
                    val sniperIntent = Intent(context, XauAlertReceiver::class.java).apply {
                        action = ACTION_SNIPER_CHECK
                        putExtra(EXTRA_SNIPER_EVENT_ID, ev.id)
                        putExtra(EXTRA_SNIPER_EVENT_TITLE, ev.title)
                        putExtra(EXTRA_SNIPER_EVENT_COUNTRY, ev.country)
                        putExtra(EXTRA_SNIPER_ATTEMPT, attemptIndex)
                    }
                    val pi = PendingIntent.getBroadcast(
                        context,
                        sniperCode,
                        sniperIntent,
                        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                    )
                    alarmManager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAt, pi)
                    newCodes.add(sniperCode.toString())
                }
            }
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

    /**
     * Schedules a single reminder 15 minutes before XAUUSD reopens after a weekend or holiday.
     */
    fun syncReopenAlarm(context: Context, enabled: Boolean) {
        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return
        val cancelPi = PendingIntent.getBroadcast(
            context,
            REQ_CODE_REOPEN,
            Intent(context, XauAlertReceiver::class.java),
            PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE
        )
        if (cancelPi != null) {
            alarmManager.cancel(cancelPi)
            cancelPi.cancel()
        }
        if (!enabled || !hasNotificationPermission(context)) return

        val now = System.currentTimeMillis()
        val status = GoldMarketHours.status(now)
        if (!status.isClosed) return
        val reopenMs = status.reopenEpochMs ?: return
        val triggerAt = reopenMs - LEAD_TIME_MS
        if (triggerAt <= now + 5_000L) return

        ensureChannels(context)
        val intent = Intent(context, XauAlertReceiver::class.java).apply {
            putExtra(EXTRA_CHANNEL_ID, CHANNEL_BRIEFING)
            putExtra(EXTRA_NOTIFICATION_ID, REQ_CODE_REOPEN)
            putExtra(EXTRA_TITLE, "Réouverture XAUUSD dans 15 min")
            putExtra(
                EXTRA_BODY,
                "Le marché de l'or rouvre à ${status.reopenLabelEat} (${status.shortReasonFr} terminé). Ouvrez XauCore pour relancer l'analyse."
            )
        }
        val pi = PendingIntent.getBroadcast(
            context,
            REQ_CODE_REOPEN,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        alarmManager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAt, pi)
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
