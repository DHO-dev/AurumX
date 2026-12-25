package com.example.notifications

import android.app.AlarmManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import com.example.data.local.AurumDatabase
import com.example.data.local.CalendarEventEntity
import com.example.data.local.DataUsageTracker
import com.example.data.local.LocalSnapshotCache
import com.example.data.local.SourceHealthEntity
import com.example.data.remote.MarketFeedClient
import com.example.model.DirectionalBias
import com.example.model.GoldMarketHours
import com.example.model.MacroSurpriseEvaluator
import com.example.model.SourceAvailability
import com.example.widget.XauCoreWidgetProvider
import kotlinx.coroutines.runBlocking

class XauAlertReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action == XauNotificationHelper.ACTION_SNIPER_CHECK) {
            handleSniperCheck(context.applicationContext, intent)
            return
        }

        val channelId = intent.getStringExtra(XauNotificationHelper.EXTRA_CHANNEL_ID)
            ?: XauNotificationHelper.CHANNEL_MACRO
        val notificationId = intent.getIntExtra(XauNotificationHelper.EXTRA_NOTIFICATION_ID, 7000)
        val title = intent.getStringExtra(XauNotificationHelper.EXTRA_TITLE) ?: "Alerte XauCore"
        val body = intent.getStringExtra(XauNotificationHelper.EXTRA_BODY).orEmpty()

        val briefingType = intent.getStringExtra(XauNotificationHelper.EXTRA_BRIEFING_TYPE)
        val marketStatus = GoldMarketHours.status()

        if (!briefingType.isNullOrBlank() && marketStatus.isClosed) {
            // Do not send a London/NY opening briefing on a holiday or weekend close;
            // send a single clear market-closed notice instead.
            XauNotificationHelper.notifyMarketClosedOnce(context, marketStatus)
        } else if (body.isNotBlank()) {
            XauNotificationHelper.showNotification(
                context = context,
                channelId = channelId,
                notificationId = notificationId,
                title = title,
                body = body
            )
        }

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

    private fun handleSniperCheck(appContext: Context, intent: Intent) {
        if (GoldMarketHours.isMarketClosed()) return
        val targetId = intent.getStringExtra(XauNotificationHelper.EXTRA_SNIPER_EVENT_ID).orEmpty()
        if (targetId.isBlank()) return
        if (XauNotificationHelper.hasNotifiedSniperEvent(appContext, targetId)) return
        if (!XauNotificationHelper.hasNotificationPermission(appContext)) return
        if (!hasInternet(appContext)) return

        val pendingResult = goAsync()
        Thread {
            try {
                DataUsageTracker.init(appContext)
                runBlocking {
                    val dao = AurumDatabase.getInstance(appContext).aurumDao()
                    val existingById = dao.getCalendarEventsSnapshot().associateBy { it.id }
                    val existingTarget = existingById[targetId]
                    if (existingTarget != null && existingTarget.actual.isNotBlank()) {
                        XauNotificationHelper.markNotifiedSniperEvent(appContext, targetId)
                        return@runBlocking
                    }

                    val cache = LocalSnapshotCache(appContext)
                    val feedClient = MarketFeedClient(cache)
                    val calRes = feedClient.fetchEconomicCalendar(sniperMode = true)
                    if (calRes.health.availability != SourceAvailability.ONLINE || calRes.notModified) {
                        return@runBlocking
                    }

                    val merged = calRes.events.map { incoming ->
                        val prev = existingById[incoming.id]
                        val preserved = incoming.copy(
                            actual = incoming.actual.ifBlank { prev?.actual.orEmpty() },
                            forecast = incoming.forecast.ifBlank { prev?.forecast.orEmpty() },
                            previous = incoming.previous.ifBlank { prev?.previous.orEmpty() },
                            revisedPrevious = incoming.revisedPrevious.ifBlank { prev?.revisedPrevious.orEmpty() },
                            period = incoming.period.ifBlank { prev?.period.orEmpty() },
                            source = incoming.source.ifBlank { prev?.source.orEmpty() },
                            sourceUrl = incoming.sourceUrl.ifBlank { prev?.sourceUrl.orEmpty() },
                            description = incoming.description.ifBlank { prev?.description.orEmpty() },
                            category = incoming.category.ifBlank { prev?.category.orEmpty() },
                            feedProvider = incoming.feedProvider.ifBlank { prev?.feedProvider.orEmpty() }
                        )
                        if (prev != null && prev.isAiAnalyzed) {
                            preserved.copy(
                                aiBias = prev.aiBias?.let { DirectionalBias.fromRaw(it) },
                                aiConviction = prev.aiConviction,
                                aiSummaryFr = prev.aiSummaryFr,
                                aiScenarioFr = prev.aiScenarioFr,
                                isAiAnalyzed = true,
                                aiContextHash = prev.aiContextHash
                            )
                        } else {
                            preserved
                        }
                    }

                    if (merged.isNotEmpty()) {
                        dao.upsertCalendarEvents(merged.map { CalendarEventEntity.fromDomain(it) })
                        val totalCount = dao.getCalendarEventsSnapshot().size
                        dao.upsertSourceHealth(
                            listOf(SourceHealthEntity.fromDomain(calRes.health.copy(itemCount = totalCount)))
                        )
                    }

                    val targetEvent = merged.firstOrNull { it.id == targetId }
                    if (targetEvent != null &&
                        targetEvent.actual.isNotBlank() &&
                        !XauNotificationHelper.hasNotifiedSniperEvent(appContext, targetId)
                    ) {
                        val verdict = MacroSurpriseEvaluator.assess(targetEvent)?.verdictShortFr.orEmpty()
                        XauNotificationHelper.notifyMacroReleaseActual(appContext, targetEvent, verdict)
                    }

                    XauCoreWidgetProvider.updateAllWidgets(appContext)
                }
            } catch (_: Exception) {
                // Silent failure; next sniper offset alarm (+60s/+180s) will retry cleanly
            } finally {
                pendingResult.finish()
            }
        }.start()
    }

    private fun hasInternet(context: Context): Boolean {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
            ?: return false
        val network = cm.activeNetwork ?: return false
        val caps = cm.getNetworkCapabilities(network) ?: return false
        return caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
    }
}

