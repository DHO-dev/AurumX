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
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.repository.SyncProgress
import com.example.ui.AurumUiState
import com.example.ui.components.CalendarEventRow
import com.example.ui.components.GlobalBiasHeroCard
import com.example.ui.components.NewsScalpCard
import com.example.ui.components.RiskDisclaimerBanner
import com.example.ui.components.SourceHealthAlertStrip
import com.example.ui.components.SyncProgressBar
import com.example.ui.theme.LocalMarketColors

@Composable
fun DashboardScreen(
    uiState: AurumUiState,
    isExpandedWidth: Boolean,
    onRefresh: () -> Unit,
    onForceReanalyze: () -> Unit,
    onDismissError: () -> Unit,
    onOpenArticle: (String) -> Unit,
    onOpenAllNews: () -> Unit,
    onOpenCalendar: () -> Unit,
    onOpenSources: () -> Unit,
    modifier: Modifier = Modifier
) {
    val marketColors = LocalMarketColors.current
    val now = System.currentTimeMillis()

    val topNews = uiState.articles
        .sortedByDescending { (if (it.isAnalyzed) it.impactScore else 0) * 1_000_000L + (it.publishedAtEpochMs / 1000L) }
        .take(5)

    val upcomingEvents = uiState.calendarEvents
        .filter { it.scheduledAtEpochMs >= now - 1_800_000L }
        .take(4)

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            RiskDisclaimerBanner()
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

        if (isExpandedWidth) {
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(16.dp),
                    verticalAlignment = Alignment.Top
                ) {
                    GlobalBiasHeroCard(
                        synthesis = uiState.synthesis,
                        goldQuote = uiState.goldQuote,
                        isBusy = uiState.syncProgress != SyncProgress.Idle,
                        onForceReanalyze = onForceReanalyze,
                        modifier = Modifier.weight(1.25f)
                    )
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        SectionHeaderRow(
                            title = "PROCHAINS CATALYSEURS",
                            actionLabel = "Calendrier →",
                            testTag = "open_calendar_link",
                            onAction = onOpenCalendar
                        )
                        if (upcomingEvents.isEmpty()) {
                            EmptyPanel(
                                title = stringResource(R.string.empty_calendar_title),
                                body = stringResource(R.string.empty_calendar_body)
                            )
                        } else {
                            upcomingEvents.forEach { ev ->
                                CalendarEventRow(event = ev)
                            }
                        }
                    }
                }
            }
        } else {
            item {
                GlobalBiasHeroCard(
                    synthesis = uiState.synthesis,
                    goldQuote = uiState.goldQuote,
                    isBusy = uiState.syncProgress != SyncProgress.Idle,
                    onForceReanalyze = onForceReanalyze
                )
            }

            item {
                SectionHeaderRow(
                    title = "ÉVÉNEMENTS MACRO À VENIR",
                    actionLabel = "Voir tout →",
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
                items(upcomingEvents, key = { "dash_ev_${it.id}" }) { ev ->
                    CalendarEventRow(event = ev)
                }
            }
        }

        item {
            Spacer(Modifier.height(4.dp))
            SectionHeaderRow(
                title = "NEWS LES PLUS IMPACTANTES (XAUUSD)",
                actionLabel = "Flux complet →",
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
