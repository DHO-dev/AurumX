package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.model.NewsSourceCatalog
import com.example.model.SourceAvailability
import com.example.ui.AurumUiState
import com.example.ui.components.TimeFormatters
import com.example.ui.theme.LocalMarketColors

@Composable
fun SourcesConfigScreen(
    uiState: AurumUiState,
    onToggleDarkTheme: (Boolean) -> Unit,
    onSelectAutoRefreshMinutes: (Int) -> Unit,
    onToggleSource: (String, Boolean) -> Unit,
    onClearCacheAndRefresh: () -> Unit,
    modifier: Modifier = Modifier
) {
    val marketColors = LocalMarketColors.current
    val healthById = uiState.sourceHealth.associateBy { it.sourceId }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            Text(
                text = "SOURCES DE DONNÉES & CONFIGURATION",
                style = MaterialTheme.typography.labelLarge,
                color = marketColors.goldAccent
            )
            Text(
                text = "Transparence complète des flux financiers connectés à AurumX. Toute source inaccessible est signalée explicitement sans jamais générer d'information fictive.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 4.dp)
            )
        }

        // Session preferences
        item {
            Surface(
                shape = MaterialTheme.shapes.medium,
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Text(
                        text = "SESSION SCALPING",
                        style = MaterialTheme.typography.labelMedium,
                        color = marketColors.goldAccent
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Thème Terminal Sombre (Obsidian)",
                                style = MaterialTheme.typography.titleSmall
                            )
                            Text(
                                text = "Optimisé pour la lecture prolongée en session.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Switch(
                            checked = uiState.settings.darkTheme,
                            onCheckedChange = onToggleDarkTheme,
                            modifier = Modifier.testTag("theme_switch")
                        )
                    }

                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            text = "Actualisation automatique",
                            style = MaterialTheme.typography.titleSmall
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            listOf(0 to "Manuel", 2 to "2 min", 5 to "5 min", 10 to "10 min").forEach { (mins, label) ->
                                FilterChip(
                                    selected = uiState.settings.autoRefreshMinutes == mins,
                                    onClick = { onSelectAutoRefreshMinutes(mins) },
                                    label = { Text(label) },
                                    modifier = Modifier.testTag("refresh_interval_$mins")
                                )
                            }
                        }
                    }

                    OutlinedButton(
                        onClick = onClearCacheAndRefresh,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("clear_cache_button"),
                        colors = ButtonDefaults.outlinedButtonColors(
                            contentColor = marketColors.goldAccent
                        )
                    ) {
                        Icon(Icons.Default.DeleteSweep, contentDescription = null)
                        Text(
                            text = "  Purger le cache local et réanalyser",
                            style = MaterialTheme.typography.labelMedium
                        )
                    }
                }
            }
        }

        item {
            Text(
                text = "FLUX FINANCIERS ACTIFS (${NewsSourceCatalog.allSources.size})",
                style = MaterialTheme.typography.labelMedium,
                color = marketColors.goldAccent
            )
        }

        items(NewsSourceCatalog.allSources, key = { it.id }) { def ->
            val health = healthById[def.id]
            val enabled = def.id !in uiState.settings.disabledSourceIds
            val statusColor = when (health?.availability) {
                SourceAvailability.ONLINE -> marketColors.bullish
                SourceAvailability.UNAVAILABLE -> marketColors.bearish
                SourceAvailability.DISABLED, null -> marketColors.neutral
            }

            Surface(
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
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = def.name,
                                style = MaterialTheme.typography.titleSmall
                            )
                            Text(
                                text = "${def.category.labelFr} • ${def.domain}",
                                style = MaterialTheme.typography.labelSmall,
                                color = marketColors.goldAccent
                            )
                        }
                        Switch(
                            checked = enabled,
                            onCheckedChange = { onToggleSource(def.id, it) },
                            modifier = Modifier.testTag("source_toggle_${def.id}")
                        )
                    }

                    Text(
                        text = def.descriptionFr,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )

                    if (health != null) {
                        val statusLine = when (health.availability) {
                            SourceAvailability.ONLINE ->
                                "Statut : ${health.availability.labelFr} • ${health.itemCount} éléments • ${TimeFormatters.formatClockTime(health.lastCheckedEpochMs)}"
                            SourceAvailability.UNAVAILABLE ->
                                "Statut : Indisponible (${health.errorMessage ?: "erreur"}) • ${TimeFormatters.formatClockTime(health.lastCheckedEpochMs)}"
                            SourceAvailability.DISABLED ->
                                "Statut : Désactivée"
                        }
                        Text(
                            text = statusLine,
                            style = MaterialTheme.typography.labelSmall,
                            color = statusColor
                        )
                    }
                }
            }
        }

        // Legal & Risk disclaimer
        item {
            Surface(
                shape = MaterialTheme.shapes.medium,
                color = marketColors.warningContainer.copy(alpha = 0.65f),
                border = BorderStroke(1.dp, marketColors.warning.copy(alpha = 0.45f))
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(14.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.Top
                ) {
                    Icon(
                        imageVector = Icons.Default.Shield,
                        contentDescription = null,
                        tint = marketColors.warning
                    )
                    Text(
                        text = stringResource(R.string.disclaimer_full),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }
            }
        }
    }
}
