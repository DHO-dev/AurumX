package com.example.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Newspaper
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.BorderStroke
import androidx.compose.material3.HorizontalDivider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.example.R
import com.example.data.remote.XauCalendarFilter
import androidx.compose.material.icons.filled.CandlestickChart
import com.example.data.repository.SyncProgress
import com.example.model.EconomicEvent
import com.example.model.XauConfluenceCalculator
import com.example.ui.AurumUiState
import com.example.ui.components.CalendarDayTableHeader
import com.example.ui.components.ConfluenceMeterCard
import com.example.ui.components.GlobalBiasHeroCard
import com.example.ui.components.MadagascarSessionWatchCard
import com.example.ui.components.MarketStatusBanner
import com.example.ui.components.NewsLockoutBanner
import com.example.ui.components.NewsScalpCard
import com.example.ui.components.PreTradeChecklistCard
import com.example.ui.components.RiskDisclaimerBanner
import com.example.ui.components.SourceHealthAlertStrip
import com.example.ui.components.SyncProgressBar
import com.example.ui.components.TradingEconomicsEventRow
import com.example.ui.theme.LocalMarketColors
import kotlinx.coroutines.delay

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DashboardScreen(
    uiState: AurumUiState,
    isExpandedWidth: Boolean,
    onRefresh: () -> Unit,
    onForceReanalyze: () -> Unit,
    onDismissError: () -> Unit,
    onOpenArticle: (String) -> Unit,
    onOpenMarket: () -> Unit,
    onOpenAllNews: () -> Unit,
    onOpenCalendar: () -> Unit,
    onOpenSources: () -> Unit,
    onOpenEcoSettings: () -> Unit = onOpenSources,
    modifier: Modifier = Modifier
) {
    val isRefreshing = uiState.syncProgress != SyncProgress.Idle

    val topNews = uiState.articles
        .sortedByDescending { (if (it.isAnalyzed) it.impactScore else 0) * 1_000_000L + (it.publishedAtEpochMs / 1000L) }
        .take(3)

    val confluenceScore = remember(uiState.synthesis, uiState.goldQuote, uiState.macroConfluence) {
        XauConfluenceCalculator.evaluate(
            synthesis = uiState.synthesis,
            goldQuote = uiState.goldQuote,
            confluence = uiState.macroConfluence
        )
    }

    val upcomingEvents = remember(uiState.calendarEvents) {
        val currentMs = System.currentTimeMillis()
        uiState.calendarEvents
            .filter {
                XauCalendarFilter.isImpactfulForXau(it.country, it.title, it.impact) &&
                    it.scheduledAtEpochMs >= currentMs - 5 * 60_000L
            }
            .sortedBy { it.scheduledAtEpochMs }
            .take(3)
    }

    PullToRefreshBox(
        isRefreshing = isRefreshing,
        onRefresh = onRefresh,
        modifier = modifier.fillMaxSize()
    ) {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item {
                RiskDisclaimerBanner()
            }

            if (uiState.marketStatus.isClosed || uiState.marketStatus.isEarlyCloseWarning) {
                item {
                    MarketStatusBanner(status = uiState.marketStatus)
                }
            }

            item {
                SyncProgressBar(
                    syncProgress = uiState.syncProgress,
                    errorMessage = uiState.lastErrorMessage,
                    onDismissError = onDismissError,
                    onRetry = onRefresh,
                    onOpenSources = onOpenSources
                )
            }

            item {
                SourceHealthAlertStrip(
                    sourceHealth = uiState.sourceHealth,
                    onOpenSources = onOpenSources
                )
            }

            item {
                NewsLockoutBanner(
                    calendarEvents = uiState.calendarEvents,
                    isSniperActive = uiState.isSniperActive
                )
            }

            if (uiState.isEcoMobileActive) {
                item {
                    val marketColors = LocalMarketColors.current
                    Surface(
                        onClick = onOpenEcoSettings,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("eco_4g_active_banner"),
                        shape = MaterialTheme.shapes.small,
                        color = marketColors.goldAccent.copy(alpha = 0.12f),
                        border = BorderStroke(1.dp, marketColors.goldAccent.copy(alpha = 0.45f))
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 8.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "ÉCO 4G ACTIF • Spot ≥ 60 s • News/IA ≥ 30 min",
                                style = MaterialTheme.typography.labelSmall,
                                color = marketColors.goldAccent
                            )
                            Text(
                                text = "Configurer →",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }
                }
            }

            item {
                MadagascarSessionWatchCard(
                    calendarEvents = uiState.calendarEvents,
                    onOpenCalendar = onOpenCalendar
                )
            }

            item(key = "dash_pre_trade_checklist") {
                PreTradeChecklistCard(
                    marketStatus = uiState.marketStatus,
                    goldQuote = uiState.goldQuote,
                    calendarEvents = uiState.calendarEvents,
                    levels = uiState.macroConfluence?.keyLevels
                )
            }

            item(key = "dash_macro_quick_pulse") {
                com.example.ui.components.MacroQuickPulseStrip(
                    bundle = uiState.macroBundle,
                    confluence = uiState.macroConfluence,
                    onOpenMacroTerminal = onOpenMarket
                )
            }

            if (isExpandedWidth) {
                item {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(16.dp),
                        verticalAlignment = Alignment.Top
                    ) {
                        Column(
                            modifier = Modifier.weight(1.25f),
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            GlobalBiasHeroCard(
                                synthesis = uiState.synthesis,
                                goldQuote = uiState.goldQuote,
                                isBusy = isRefreshing,
                                onForceReanalyze = onForceReanalyze,
                                isSpotPollingActive = uiState.isSpotPollingActive,
                                isMarketClosed = uiState.isEcoWeekendPaused,
                                levels = uiState.macroConfluence?.keyLevels
                            )
                            ConfluenceMeterCard(confluenceScore = confluenceScore)
                            OpenMarketShortcutCard(onOpenMarket = onOpenMarket)
                        }
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            SectionHeaderRow(
                                title = "PROCHAINS CATALYSEURS",
                                actionLabel = "Agenda →",
                                testTag = "open_calendar_link",
                                onAction = onOpenCalendar
                            )
                            if (upcomingEvents.isEmpty()) {
                                EmptyPanel(
                                    title = stringResource(R.string.empty_calendar_title),
                                    body = stringResource(R.string.empty_calendar_body)
                                )
                            } else {
                                DashboardCalendarPreviewCard(events = upcomingEvents)
                            }
                        }
                    }
                }
            } else {
                item {
                    GlobalBiasHeroCard(
                        synthesis = uiState.synthesis,
                        goldQuote = uiState.goldQuote,
                        isBusy = isRefreshing,
                        onForceReanalyze = onForceReanalyze,
                        isSpotPollingActive = uiState.isSpotPollingActive,
                        isMarketClosed = uiState.isEcoWeekendPaused,
                        levels = uiState.macroConfluence?.keyLevels
                    )
                }

                if (confluenceScore != null) {
                    item {
                        ConfluenceMeterCard(confluenceScore = confluenceScore)
                    }
                }

                item {
                    OpenMarketShortcutCard(onOpenMarket = onOpenMarket)
                }

                item {
                    SectionHeaderRow(
                        title = "ÉVÉNEMENTS MACRO À VENIR",
                        actionLabel = "Agenda →",
                        testTag = "open_calendar_link",
                        onAction = onOpenCalendar
                    )
                }

                if (upcomingEvents.isEmpty()) {
                    item {
                        EmptyPanel(
                            title = stringResource(R.string.empty_calendar_title),
                            body = stringResource(R.string.empty_calendar_body)
                        )
                    }
                } else {
                    item(key = "dash_calendar_preview_table") {
                        DashboardCalendarPreviewCard(events = upcomingEvents)
                    }
                }
            }

            item {
                Spacer(Modifier.height(4.dp))
                SectionHeaderRow(
                    title = "TOP NEWS IMPACTANTES",
                    actionLabel = "Tout voir →",
                    testTag = "open_all_news_link",
                    onAction = onOpenAllNews
                )
            }

            if (topNews.isEmpty()) {
                item {
                    EmptyPanel(
                        title = stringResource(R.string.empty_news_title),
                        body = stringResource(R.string.empty_news_body)
                    )
                }
            } else {
                items(topNews, key = { "dash_news_${it.id}" }) { article ->
                    NewsScalpCard(
                        article = article,
                        onClick = { onOpenArticle(article.id) }
                    )
                }
            }
        }
    }
}

@Composable
private fun SectionHeaderRow(
    title: String,
    actionLabel: String,
    testTag: String,
    onAction: () -> Unit
) {
    val marketColors = LocalMarketColors.current
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.labelLarge,
            color = marketColors.goldAccent
        )
        TextButton(
            onClick = onAction,
            modifier = Modifier.testTag(testTag)
        ) {
            Text(
                text = actionLabel,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurface
            )
        }
    }
}

@Composable
private fun EmptyPanel(title: String, body: String) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surface
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(20.dp),
            contentAlignment = Alignment.Center
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.Newspaper,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = body,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
private fun DashboardCalendarPreviewCard(events: List<EconomicEvent>) {
    var nowMs by remember { mutableLongStateOf(System.currentTimeMillis()) }
    var expandedId by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(Unit) {
        while (true) {
            val current = System.currentTimeMillis()
            nowMs = current
            val delayMs = (1_000L - (current % 1_000L)).coerceIn(100L, 1_000L)
            delay(delayMs)
        }
    }

    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            CalendarDayTableHeader(
                dayLabel = "PROCHAINES ANNONCES",
                eventCount = events.size
            )
            events.forEachIndexed { index, ev ->
                TradingEconomicsEventRow(
                    event = ev,
                    nowMs = nowMs,
                    isExpanded = expandedId == ev.id,
                    onToggleExpand = {
                        expandedId = if (expandedId == ev.id) null else ev.id
                    }
                )
                if (index < events.lastIndex) {
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                }
            }
        }
    }
}

@Composable
private fun OpenMarketShortcutCard(onOpenMarket: () -> Unit) {
    val marketColors = LocalMarketColors.current
    Surface(
        onClick = onOpenMarket,
        modifier = Modifier
            .fillMaxWidth()
            .testTag("open_market_shortcut_card"),
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, marketColors.goldAccent.copy(alpha = 0.35f))
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.weight(1f)
            ) {
                Icon(
                    imageVector = Icons.Default.CandlestickChart,
                    contentDescription = null,
                    tint = marketColors.goldAccent
                )
                Column(verticalArrangement = Arrangement.spacedBy(1.dp)) {
                    Text(
                        text = "Graphique, Pivots, ADR & Macro",
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = "DXY • US10Y • XAGUSD • VIX • Ratio Au/Ag",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            Text(
                text = "Marché →",
                style = MaterialTheme.typography.labelMedium,
                color = marketColors.goldAccent
            )
        }
    }
}


