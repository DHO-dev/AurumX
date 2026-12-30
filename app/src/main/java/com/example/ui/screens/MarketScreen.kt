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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CandlestickChart
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.ShowChart
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.data.repository.SyncProgress
import com.example.model.GoldTechnicals
import com.example.model.XauConfluenceCalculator
import com.example.ui.AurumUiState
import com.example.ui.components.ConfluenceMeterCard
import com.example.ui.components.DistancesAndRoundNumbersCard
import com.example.ui.components.H1TechnicalsCard
import com.example.ui.components.IntradayGoldChartCard
import com.example.ui.components.KeyLevelsCard
import com.example.ui.components.MacroConfluenceRow
import com.example.ui.components.MacroDivergenceCard
import com.example.ui.components.MarketStatusBanner
import com.example.ui.theme.LocalMarketColors
import java.util.Locale

private enum class MarketSubTab(val label: String, val testTag: String) {
    LEVELS("Niveaux", "market_tab_levels"),
    MACRO("Ratios", "market_tab_macro"),
    TERMINAL("Macro Pro", "market_tab_terminal")
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MarketScreen(
    uiState: AurumUiState,
    isExpandedWidth: Boolean,
    onRefresh: () -> Unit,
    onRefreshMacro: () -> Unit = {},
    onOpenArticle: (String) -> Unit = {},
    modifier: Modifier = Modifier
) {
    val marketColors = LocalMarketColors.current
    val isRefreshing = uiState.syncProgress != SyncProgress.Idle
    var selectedTab by rememberSaveable { mutableStateOf(MarketSubTab.LEVELS) }

    val confluenceScore = remember(uiState.synthesis, uiState.goldQuote, uiState.macroConfluence) {
        XauConfluenceCalculator.evaluate(
            synthesis = uiState.synthesis,
            goldQuote = uiState.goldQuote,
            confluence = uiState.macroConfluence
        )
    }

    val divergenceInsight = remember(uiState.goldQuote, uiState.macroConfluence) {
        GoldTechnicals.detectMacroDivergence(
            goldQuote = uiState.goldQuote,
            confluence = uiState.macroConfluence
        )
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
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "MARCHÉ & STRUCTURE XAUUSD",
                            style = MaterialTheme.typography.labelLarge,
                            color = marketColors.goldAccent
                        )
                        uiState.goldQuote?.let { quote ->
                            val sign = if (quote.changePercent >= 0) "+" else ""
                            val pctColor = if (quote.changePercent >= 0) marketColors.bullish else marketColors.bearish
                            Text(
                                text = "${String.format(Locale.US, "%,.2f $", quote.price)} ($sign${String.format(Locale.US, "%.2f%%", quote.changePercent)})",
                                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                                color = pctColor
                            )
                        }
                    }
                    Text(
                        text = if (isExpandedWidth) {
                            "Vue complète des niveaux techniques, pivots journaliers, ADR 5j et corrélations macro."
                        } else {
                            "Séparez niveaux techniques et corrélations macro pour une lecture rapide."
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            if (uiState.marketStatus.isClosed || uiState.marketStatus.isEarlyCloseWarning) {
                item {
                    MarketStatusBanner(status = uiState.marketStatus)
                }
            }

            if (isExpandedWidth) {
                item {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(16.dp),
                        verticalAlignment = Alignment.Top
                    ) {
                        Column(
                            modifier = Modifier.weight(1.1f),
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            LevelsAndChartSection(uiState = uiState)
                        }
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            ConfluenceMeterCard(confluenceScore = confluenceScore)
                            MacroDivergenceCard(insight = divergenceInsight)
                            MacroConfluenceRow(confluence = uiState.macroConfluence)
                            MacroLegendCard()
                        }
                    }
                }
                item(key = "market_expanded_macro_terminal") {
                    com.example.ui.components.MacroTerminalFullSection(
                        bundle = uiState.macroBundle,
                        confluence = uiState.macroConfluence,
                        articles = uiState.articles,
                        isRefreshing = uiState.isMacroRefreshing,
                        onRefreshMacro = onRefreshMacro,
                        onOpenArticle = onOpenArticle
                    )
                }
            } else {
                item {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        MarketSubTab.entries.forEach { tab ->
                            val selected = selectedTab == tab
                            val icon = when (tab) {
                                MarketSubTab.LEVELS -> Icons.Default.CandlestickChart
                                MarketSubTab.MACRO -> Icons.Default.ShowChart
                                MarketSubTab.TERMINAL -> Icons.Default.Public
                            }
                            Surface(
                                onClick = { selectedTab = tab },
                                modifier = Modifier
                                    .weight(1f)
                                    .minimumInteractiveComponentSize()
                                    .testTag(tab.testTag),
                                shape = RoundedCornerShape(10.dp),
                                color = if (selected) {
                                    marketColors.bullishContainer
                                } else {
                                    MaterialTheme.colorScheme.surface
                                },
                                border = BorderStroke(
                                    width = 1.dp,
                                    color = if (selected) {
                                        marketColors.bullish.copy(alpha = 0.65f)
                                    } else {
                                        MaterialTheme.colorScheme.outlineVariant
                                    }
                                )
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 12.dp, vertical = 12.dp),
                                    horizontalArrangement = Arrangement.Center,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Icon(
                                        imageVector = icon,
                                        contentDescription = null,
                                        tint = if (selected) marketColors.bullish else MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Text(
                                        text = "  ${tab.label}",
                                        style = MaterialTheme.typography.labelMedium.copy(
                                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
                                        ),
                                        color = if (selected) marketColors.bullish else MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1
                                    )
                                }
                            }
                        }
                    }
                }

                when (selectedTab) {
                    MarketSubTab.LEVELS -> {
                        item(key = "market_levels_section") {
                            LevelsAndChartSection(uiState = uiState)
                        }
                    }
                    MarketSubTab.MACRO -> {
                        if (confluenceScore != null) {
                            item(key = "market_confluence_meter") {
                                ConfluenceMeterCard(confluenceScore = confluenceScore)
                            }
                        }
                        if (divergenceInsight != null) {
                            item(key = "market_macro_divergence") {
                                MacroDivergenceCard(insight = divergenceInsight)
                            }
                        }
                        item(key = "market_macro_grid") {
                            MacroConfluenceRow(confluence = uiState.macroConfluence)
                        }
                        item(key = "market_macro_legend") {
                            MacroLegendCard()
                        }
                    }
                    MarketSubTab.TERMINAL -> {
                        item(key = "market_macro_terminal_section") {
                            com.example.ui.components.MacroTerminalFullSection(
                                bundle = uiState.macroBundle,
                                confluence = uiState.macroConfluence,
                                articles = uiState.articles,
                                isRefreshing = uiState.isMacroRefreshing,
                                onRefreshMacro = onRefreshMacro,
                                onOpenArticle = onOpenArticle
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun LevelsAndChartSection(uiState: AurumUiState) {
    val levels = uiState.macroConfluence?.keyLevels
    val spot = uiState.goldQuote?.price
    val hasChart = (levels?.intradayBars?.size ?: 0) >= 4
    val hasLevels = levels?.hasAnyLevel == true
    val h1Technicals = remember(levels, spot) {
        GoldTechnicals.computeH1Technicals(levels = levels, liveSpot = spot)
    }

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        if (hasChart) {
            IntradayGoldChartCard(
                levels = levels,
                goldQuote = uiState.goldQuote
            )
        }
        if (h1Technicals != null) {
            H1TechnicalsCard(technicals = h1Technicals)
        }
        if (hasLevels) {
            KeyLevelsCard(
                levels = levels,
                goldQuote = uiState.goldQuote
            )
        }
        if (spot != null || hasLevels) {
            DistancesAndRoundNumbersCard(
                spot = spot,
                levels = levels
            )
        }
        if (!hasChart && !hasLevels && h1Technicals == null) {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = MaterialTheme.shapes.medium,
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(20.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.ShowChart,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        text = "Niveaux & graphique en attente",
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = "Tirez vers le bas pour actualiser les bougies intraday, les pivots et l'ADR 5 jours.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }
}

@Composable
private fun MacroLegendCard() {
    val marketColors = LocalMarketColors.current
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Text(
                text = "REPÈRES DE CORRÉLATION XAUUSD",
                style = MaterialTheme.typography.labelMedium,
                color = marketColors.goldAccent
            )
            Text(
                text = "• DXY & US10Y (inverse) : une hausse du dollar ou des taux US tend à peser sur l'or.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Text(
                text = "• XAGUSD (directe) : l'argent confirme généralement les impulsions des métaux précieux.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Text(
                text = "• VIX (refuge) : un pic de stress sur les marchés actions soutient souvent la demande refuge sur l'or.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}
