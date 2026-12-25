package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.EventBusy
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.remote.XauCalendarFilter
import com.example.data.repository.SyncProgress
import com.example.model.EventImpact
import com.example.model.GoldMarketHours
import com.example.model.SourceAvailability
import com.example.ui.AurumUiState
import com.example.ui.components.CalendarDayTableHeader
import com.example.ui.components.CalendarLiveSourceStrip
import com.example.ui.components.MacroSurpriseHistoryCard
import com.example.ui.components.NewsLockoutBanner
import com.example.ui.components.NextCatalystLiveBanner
import com.example.ui.components.TimeFormatters
import com.example.ui.components.TradingEconomicsEventRow
import com.example.ui.components.UpcomingHolidaysCard
import com.example.ui.theme.LocalMarketColors
import kotlinx.coroutines.delay

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CalendarScreen(
    uiState: AurumUiState,
    onRefresh: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val marketColors = LocalMarketColors.current
    var onlyToday by rememberSaveable { mutableStateOf(false) }
    var onlyHighImpact by rememberSaveable { mutableStateOf(false) }
    var onlyUsd by rememberSaveable { mutableStateOf(false) }
    var onlyUpcoming by rememberSaveable { mutableStateOf(false) }
    var onlyPublished by rememberSaveable { mutableStateOf(false) }
    var expandedEventId by rememberSaveable { mutableStateOf<String?>(null) }

    // Live 1-second timer synced to whole seconds for exact countdowns
    var nowMs by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) {
        while (true) {
            val current = System.currentTimeMillis()
            nowMs = current
            val delayMs = (1_000L - (current % 1_000L)).coerceIn(100L, 1_000L)
            delay(delayMs)
        }
    }

    // Enforce strict XAUUSD-impact filter even on cached events
    val xauEvents = remember(uiState.calendarEvents) {
        uiState.calendarEvents
            .filter { XauCalendarFilter.isImpactfulForXau(it.country, it.title, it.impact) }
            .sortedBy { it.scheduledAtEpochMs }
    }

    val todayKey = remember(nowMs / 60_000L) { TimeFormatters.madagascarDayKey(nowMs) }

    val publishedCount = remember(xauEvents) { xauEvents.count { it.actual.isNotBlank() } }

    // Next live catalyst banner prioritizes upcoming or live-window HIGH-impact XAUUSD news
    val nextCatalyst = remember(xauEvents, nowMs / 5_000L) {
        val liveHigh = xauEvents.firstOrNull {
            it.impact == EventImpact.HIGH &&
                it.actual.isBlank() &&
                it.scheduledAtEpochMs >= nowMs - 20 * 60_000L
        }
        liveHigh
            ?: xauEvents.firstOrNull { it.scheduledAtEpochMs >= nowMs - 20 * 60_000L && it.actual.isBlank() }
            ?: xauEvents.lastOrNull { it.actual.isNotBlank() }
    }

    val filteredEvents = remember(
        xauEvents,
        onlyToday,
        onlyHighImpact,
        onlyUsd,
        onlyUpcoming,
        onlyPublished,
        todayKey,
        nowMs / 30_000L
    ) {
        xauEvents.filter { ev ->
            (!onlyToday || TimeFormatters.madagascarDayKey(ev.scheduledAtEpochMs) == todayKey) &&
                (!onlyHighImpact || ev.impact == EventImpact.HIGH) &&
                (!onlyUsd || ev.country == "USD") &&
                (!onlyUpcoming || ev.scheduledAtEpochMs >= nowMs - 20 * 60_000L) &&
                (!onlyPublished || ev.actual.isNotBlank())
        }
    }

    // Group strictly by Madagascar calendar day (EAT / UTC+3)
    val groupedByDay = remember(filteredEvents) {
        filteredEvents.groupBy { TimeFormatters.madagascarDayKey(it.scheduledAtEpochMs) }
            .entries
            .toList()
    }

    val calendarSourceHealth = uiState.sourceHealth.firstOrNull { it.sourceId == "ff_calendar" }
    val isRefreshing = uiState.isCalendarRefreshing || uiState.syncProgress != SyncProgress.Idle

    Column(modifier = modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "CALENDRIER XAUUSD",
                    style = MaterialTheme.typography.labelLarge,
                    color = marketColors.goldAccent
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Schedule,
                        contentDescription = null,
                        tint = marketColors.goldAccent,
                        modifier = Modifier.size(13.dp)
                    )
                    Text(
                        text = "${TimeFormatters.formatClockTimeWithSeconds(nowMs)} EAT",
                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }
            }

            CalendarLiveSourceStrip(
                health = calendarSourceHealth,
                isSniperActive = uiState.isSniperActive,
                isRefreshing = isRefreshing,
                onRefreshClick = onRefresh
            )

            if (calendarSourceHealth?.availability == SourceAvailability.UNAVAILABLE) {
                Surface(
                    shape = MaterialTheme.shapes.small,
                    color = marketColors.bearishContainer,
                    border = BorderStroke(1.dp, marketColors.bearish.copy(alpha = 0.45f))
                ) {
                    Text(
                        text = "Source calendrier indisponible (${calendarSourceHealth.errorMessage ?: "erreur réseau"}). Aucun événement fictif généré.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.padding(10.dp)
                    )
                }
            }

            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                item {
                    FilterChip(
                        selected = !onlyToday && !onlyUpcoming && !onlyHighImpact && !onlyUsd && !onlyPublished,
                        onClick = {
                            onlyToday = false
                            onlyUpcoming = false
                            onlyHighImpact = false
                            onlyUsd = false
                            onlyPublished = false
                        },
                        label = { Text("Tous (${xauEvents.size})") },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = marketColors.bullishContainer,
                            selectedLabelColor = marketColors.bullish
                        ),
                        modifier = Modifier.testTag("calendar_filter_all")
                    )
                }
                item {
                    FilterChip(
                        selected = onlyToday,
                        onClick = { onlyToday = !onlyToday },
                        label = { Text("Aujourd'hui") },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = marketColors.bullishContainer,
                            selectedLabelColor = marketColors.bullish
                        ),
                        modifier = Modifier.testTag("calendar_filter_today")
                    )
                }
                item {
                    FilterChip(
                        selected = onlyUpcoming,
                        onClick = {
                            onlyUpcoming = !onlyUpcoming
                            if (onlyUpcoming) onlyPublished = false
                        },
                        label = { Text("À venir") },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = marketColors.bullishContainer,
                            selectedLabelColor = marketColors.bullish
                        ),
                        modifier = Modifier.testTag("calendar_filter_upcoming")
                    )
                }
                item {
                    FilterChip(
                        selected = onlyHighImpact,
                        onClick = { onlyHighImpact = !onlyHighImpact },
                        label = { Text("Fort impact") },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = marketColors.bearishContainer,
                            selectedLabelColor = marketColors.bearish
                        ),
                        modifier = Modifier.testTag("calendar_filter_high")
                    )
                }
                item {
                    FilterChip(
                        selected = onlyUsd,
                        onClick = { onlyUsd = !onlyUsd },
                        label = { Text("USD / Fed") },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = marketColors.bullishContainer,
                            selectedLabelColor = marketColors.bullish
                        ),
                        modifier = Modifier.testTag("calendar_filter_usd")
                    )
                }
                item {
                    FilterChip(
                        selected = onlyPublished,
                        onClick = {
                            onlyPublished = !onlyPublished
                            if (onlyPublished) onlyUpcoming = false
                        },
                        label = { Text("Publiés ($publishedCount)") },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = marketColors.bullishContainer,
                            selectedLabelColor = marketColors.bullish
                        ),
                        modifier = Modifier.testTag("calendar_filter_published")
                    )
                }
            }
        }

        PullToRefreshBox(
            isRefreshing = isRefreshing,
            onRefresh = onRefresh,
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
        ) {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 20.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                item(key = "calendar_news_lockout") {
                    NewsLockoutBanner(
                        calendarEvents = xauEvents,
                        isSniperActive = uiState.isSniperActive
                    )
                }

                if (nextCatalyst != null) {
                    item(key = "next_catalyst_live") {
                        NextCatalystLiveBanner(
                            event = nextCatalyst,
                            nowMs = nowMs
                        )
                    }
                }

                if (groupedByDay.isEmpty()) {
                    item {
                        Surface(
                            modifier = Modifier.fillMaxWidth(),
                            shape = MaterialTheme.shapes.medium,
                            color = MaterialTheme.colorScheme.surface,
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                        ) {
                            Column(
                                modifier = Modifier.padding(24.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.EventBusy,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Text(
                                    text = stringResource(R.string.empty_calendar_title),
                                    style = MaterialTheme.typography.titleSmall
                                )
                                Text(
                                    text = stringResource(R.string.empty_calendar_body),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                if ((onlyToday || onlyUpcoming || onlyHighImpact || onlyUsd || onlyPublished) && xauEvents.isNotEmpty()) {
                                    OutlinedButton(
                                        onClick = {
                                            onlyToday = false
                                            onlyUpcoming = false
                                            onlyHighImpact = false
                                            onlyUsd = false
                                            onlyPublished = false
                                        },
                                        modifier = Modifier.testTag("calendar_reset_filters_button")
                                    ) {
                                        Text("Afficher la semaine XAUUSD (${xauEvents.size})")
                                    }
                                }
                            }
                        }
                    }
                } else {
                    groupedByDay.forEach { (dayKey, dayEvents) ->
                        item(key = "day_table_$dayKey") {
                            Surface(
                                modifier = Modifier.fillMaxWidth(),
                                shape = MaterialTheme.shapes.medium,
                                color = MaterialTheme.colorScheme.surface,
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                            ) {
                                Column(modifier = Modifier.fillMaxWidth()) {
                                    CalendarDayTableHeader(
                                        dayLabel = TimeFormatters.formatMadagascarDayHeader(dayEvents.first().scheduledAtEpochMs),
                                        eventCount = dayEvents.size
                                    )
                                    dayEvents.forEachIndexed { index, event ->
                                        TradingEconomicsEventRow(
                                            event = event,
                                            nowMs = nowMs,
                                            isExpanded = expandedEventId == event.id,
                                            onToggleExpand = {
                                                expandedEventId = if (expandedEventId == event.id) null else event.id
                                            }
                                        )
                                        if (index < dayEvents.lastIndex) {
                                            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                item(key = "macro_surprise_history") {
                    MacroSurpriseHistoryCard(events = xauEvents)
                }

                item(key = "upcoming_gold_holidays") {
                    val upcomingHolidays = remember { GoldMarketHours.upcomingHolidays(limit = 5) }
                    UpcomingHolidaysCard(holidays = upcomingHolidays)
                }
            }
        }
    }
}
