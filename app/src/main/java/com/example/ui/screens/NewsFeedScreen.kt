package com.example.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Newspaper
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.repository.SyncProgress
import com.example.model.DirectionalBias
import com.example.model.MacroFactor
import com.example.ui.AurumUiState
import com.example.ui.components.NewsScalpCard
import com.example.ui.components.SyncProgressBar
import com.example.ui.theme.LocalMarketColors

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NewsFeedScreen(
    uiState: AurumUiState,
    onBiasSelected: (DirectionalBias?) -> Unit,
    onFactorSelected: (MacroFactor?) -> Unit,
    onToggleHighImpact: () -> Unit,
    onSearchChanged: (String) -> Unit,
    onOpenArticle: (String) -> Unit,
    onRefresh: () -> Unit,
    onDismissError: () -> Unit,
    onOpenSources: () -> Unit,
    modifier: Modifier = Modifier
) {
    val marketColors = LocalMarketColors.current

    Column(modifier = modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            SyncProgressBar(
                syncProgress = uiState.syncProgress,
                errorMessage = uiState.lastErrorMessage,
                onDismissError = onDismissError,
                onRetry = onRefresh,
                onOpenSources = onOpenSources
            )

            OutlinedTextField(
                value = uiState.filter.searchQuery,
                onValueChange = onSearchChanged,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("news_search_input"),
                placeholder = { Text("Filtrer Fed, CPI, DXY, géopolitique…") },
                leadingIcon = {
                    Icon(Icons.Default.Search, contentDescription = "Rechercher")
                },
                trailingIcon = {
                    if (uiState.filter.searchQuery.isNotEmpty()) {
                        IconButton(onClick = { onSearchChanged("") }) {
                            Icon(Icons.Default.Close, contentDescription = "Effacer")
                        }
                    }
                },
                singleLine = true,
                shape = MaterialTheme.shapes.medium
            )

            // Bias + High impact filter strip
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                item {
                    FilterChip(
                        selected = uiState.filter.selectedBias == null,
                        onClick = { onBiasSelected(null) },
                        label = { Text("Tous (${uiState.articles.size})") },
                        modifier = Modifier.testTag("filter_bias_all")
                    )
                }
                items(DirectionalBias.entries) { bias ->
                    val selected = uiState.filter.selectedBias == bias
                    FilterChip(
                        selected = selected,
                        onClick = { onBiasSelected(if (selected) null else bias) },
                        label = { Text(bias.shortFr) },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = when (bias) {
                                DirectionalBias.HAUSSIER -> marketColors.bullishContainer
                                DirectionalBias.BAISSIER -> marketColors.bearishContainer
                                DirectionalBias.NEUTRE -> marketColors.neutralContainer
                            }
                        ),
                        modifier = Modifier.testTag("filter_bias_${bias.name.lowercase()}")
                    )
                }
                item {
                    FilterChip(
                        selected = uiState.filter.onlyHighImpact,
                        onClick = onToggleHighImpact,
                        label = { Text("Impact ≥ 7/10") },
                        modifier = Modifier.testTag("filter_high_impact")
                    )
                }
            }

            // Macro factor filter strip
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(MacroFactor.entries) { factor ->
                    val selected = uiState.filter.selectedFactor == factor
                    FilterChip(
                        selected = selected,
                        onClick = { onFactorSelected(if (selected) null else factor) },
                        label = { Text(factor.shortTag) },
                        modifier = Modifier.testTag("filter_factor_${factor.name.lowercase()}")
                    )
                }
            }
        }

        PullToRefreshBox(
            isRefreshing = uiState.syncProgress != SyncProgress.Idle,
            onRefresh = onRefresh,
            modifier = Modifier.weight(1f).fillMaxWidth()
        ) {
            if (uiState.filteredArticles.isEmpty()) {
                LazyColumn(modifier = Modifier.fillMaxSize()) {
                    item {
                        Surface(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(16.dp),
                            shape = MaterialTheme.shapes.medium,
                            color = MaterialTheme.colorScheme.surface
                        ) {
                            Column(
                                modifier = Modifier.padding(24.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Newspaper,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Text(
                                    text = stringResource(R.string.empty_news_title),
                                    style = MaterialTheme.typography.titleSmall
                                )
                                Text(
                                    text = stringResource(R.string.empty_news_body),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            } else {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    items(uiState.filteredArticles, key = { it.id }) { article ->
                        NewsScalpCard(
                            article = article,
                            onClick = { onOpenArticle(article.id) }
                        )
                    }
                }
            }
        }
    }
}
