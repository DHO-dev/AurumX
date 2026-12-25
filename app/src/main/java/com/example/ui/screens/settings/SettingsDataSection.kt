package com.example.ui.screens.settings

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DataUsage
import androidx.compose.material.icons.filled.DeleteSweep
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.data.local.DataUsageTracker
import com.example.ui.AurumUiState
import com.example.ui.theme.LocalMarketColors
import com.example.ui.theme.MonoFontFamily

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SettingsDataSection(
    uiState: AurumUiState,
    onToggleDarkTheme: (Boolean) -> Unit,
    onToggleKeepScreenOn: (Boolean) -> Unit,
    onToggleWidgetAutoRefresh: (Boolean) -> Unit,
    onToggleEcoMobileData: (Boolean) -> Unit,
    onSelectAutoRefreshMinutes: (Int) -> Unit,
    onSelectSpotPollingSeconds: (Int) -> Unit,
    onResetDataUsage: () -> Unit,
    onClearCacheAndRefresh: () -> Unit
) {
    val marketColors = LocalMarketColors.current

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        // Data usage meter
        Surface(
            shape = MaterialTheme.shapes.medium,
            color = MaterialTheme.colorScheme.surface,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.DataUsage,
                        contentDescription = null,
                        tint = marketColors.goldAccent,
                        modifier = Modifier.size(18.dp)
                    )
                    Text(
                        text = "DATA & CONSOMMATION (AUJOURD'HUI EAT)",
                        style = MaterialTheme.typography.labelMedium,
                        color = marketColors.goldAccent
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .padding(end = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        Text(
                            text = DataUsageTracker.formatBytesFr(uiState.todayDataBytes),
                            style = MaterialTheme.typography.headlineSmall.copy(
                                fontFamily = MonoFontFamily,
                                fontWeight = FontWeight.Bold,
                                fontFeatureSettings = "tnum"
                            ),
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = "HTTP ETag / 304, cache local hors-ligne & anti-doublon news actifs.",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    OutlinedButton(
                        onClick = onResetDataUsage,
                        modifier = Modifier.testTag("reset_data_usage_button")
                    ) {
                        Text("Réinitialiser", style = MaterialTheme.typography.labelSmall)
                    }
                }
            }
        }

        // Data optimization & polling rhythm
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
                    text = "ÉCONOMIE DATA & WIDGET",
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
                            text = "Mode Éco 4G / Wi-Fi automatique",
                            style = MaterialTheme.typography.titleSmall
                        )
                        Text(
                            text = if (uiState.isEcoMobileActive) {
                                "Données mobiles détectées — Spot ≥ 60 s & auto News/IA ≥ 30 min."
                            } else {
                                "Sur données mobiles, ralentit automatiquement le polling (Wi-Fi = vitesse normale)."
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = if (uiState.isEcoMobileActive) marketColors.goldAccent else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Switch(
                        checked = uiState.settings.ecoMobileDataEnabled,
                        onCheckedChange = onToggleEcoMobileData,
                        modifier = Modifier.testTag("eco_mobile_data_switch")
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Mise à jour auto du widget (20 s)",
                            style = MaterialTheme.typography.titleSmall
                        )
                        Text(
                            text = "Actualise Spot, % et session EAT toutes les 20 s écran allumé (~1 Ko/tick, pause week-end & écran éteint).",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Switch(
                        checked = uiState.settings.widgetAutoRefreshEnabled,
                        onCheckedChange = onToggleWidgetAutoRefresh,
                        modifier = Modifier.testTag("widget_auto_refresh_switch")
                    )
                }

                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = "Actualisation complète (news + IA)",
                        style = MaterialTheme.typography.titleSmall
                    )
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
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

                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = "Prix Spot en direct (0 quota IA)",
                        style = MaterialTheme.typography.titleSmall
                    )
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf(0 to "Off", 15 to "15 s", 20 to "20 s", 30 to "30 s", 60 to "60 s").forEach { (sec, label) ->
                            FilterChip(
                                selected = uiState.settings.spotPollingSeconds == sec,
                                onClick = { onSelectSpotPollingSeconds(sec) },
                                label = { Text(label) },
                                modifier = Modifier.testTag("spot_polling_$sec")
                            )
                        }
                    }
                    Text(
                        text = if (uiState.marketStatus.isClosed) {
                            "Marché fermé (${uiState.marketStatus.shortReasonFr}) : analyse IA, polling et sniper en pause automatique."
                        } else {
                            "Pause week-end, jours fériés Or, écran éteint, niveaux en cache 10 min et Sniper autour des annonces rouges."
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = if (uiState.marketStatus.isClosed) marketColors.bearish else marketColors.goldAccent
                    )
                }
            }
        }

        // Display & Session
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
                    text = "AFFICHAGE & SESSION",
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
                            text = "Thème Pro Noir / Vert / Rouge",
                            style = MaterialTheme.typography.titleSmall
                        )
                        Text(
                            text = "Palette terminal contrastée optimisée pour le scalping.",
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

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Garder l'écran allumé",
                            style = MaterialTheme.typography.titleSmall
                        )
                        Text(
                            text = "Empêche la mise en veille pendant vos sessions de scalping actives.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Switch(
                        checked = uiState.settings.keepScreenOn,
                        onCheckedChange = onToggleKeepScreenOn,
                        modifier = Modifier.testTag("keep_screen_on_switch")
                    )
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
}
