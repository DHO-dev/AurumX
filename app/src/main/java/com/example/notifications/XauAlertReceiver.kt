package com.example.notifications

import android.app.AlarmManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

class XauAlertReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val channelId = intent.getStringExtra(XauNotificationHelper.EXTRA_CHANNEL_ID)
            ?: XauNotificationHelper.CHANNEL_MACRO
        val notificationId = intent.getIntExtra(XauNotificationHelper.EXTRA_NOTIFICATION_ID, 7000)
        val title = intent.getStringExtra(XauNotificationHelper.EXTRA_TITLE) ?: "Alerte XauCore"
        val body = intent.getStringExtra(XauNotificationHelper.EXTRA_BODY).orEmpty()

        if (body.isNotBlank()) {
            XauNotificationHelper.showNotification(
                context = context,
                channelId = channelId,
                notificationId = notificationId,
                title = title,
                body = body
            )
        }

        val briefingType = intent.getStringExtra(XauNotificationHelper.EXTRA_BRIEFING_TYPE)
        if (!briefingType.isNullOrBlank()) {
            val am = context.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return
            when (briefingType) {
                XauNotificationHelper.BRIEFING_LONDON -> XauNotificationHelper.scheduleNextWeekdayBriefing(
                    context = context,
                    alarmManager = am,
                    reqCode = notificationId,
                    briefingType = briefingType,
                    hourUtc = 7,
                    minuteUtc = 45,
                    title = title,
                    body = body
                )
                XauNotificationHelper.BRIEFING_NY -> XauNotificationHelper.scheduleNextWeekdayBriefing(
                    context = context,
                    alarmManager = am,
                    reqCode = notificationId,
                    briefingType = briefingType,
                    hourUtc = 12,
                    minuteUtc = 45,
                    title = title,
                    body = body
                )
            }
        }
    }
}
