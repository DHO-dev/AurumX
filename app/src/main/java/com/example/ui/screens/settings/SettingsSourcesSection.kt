package com.example.ui.screens.settings

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.model.NewsSourceCatalog
import com.example.model.SourceAvailability
import com.example.ui.AurumUiState
import com.example.ui.components.TimeFormatters
import com.example.ui.theme.LocalMarketColors

@Composable
fun SettingsSourcesSection(
    uiState: AurumUiState,
    onToggleSource: (String, Boolean) -> Unit
) {
    val marketColors = LocalMarketColors.current
    val healthById = uiState.sourceHealth.associateBy { it.sourceId }

    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(
            text = "FLUX FINANCIERS ACTIFS (${NewsSourceCatalog.allSources.size})",
            style = MaterialTheme.typography.labelMedium,
            color = marketColors.goldAccent
        )
        Text(
            text = "Toute source inaccessible est signalée explicitement sans jamais générer de donnée fictive.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )

        NewsSourceCatalog.allSources.forEach { def ->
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
                            Text(text = def.name, style = MaterialTheme.typography.titleSmall)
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
                                "Statut : ${health.availability.labelFr} • ${health.itemCount} éléments • ${TimeFormatters.formatClockTimeEat(health.lastCheckedEpochMs)}"
                            SourceAvailability.UNAVAILABLE ->
                                "Statut : Indisponible (${health.errorMessage ?: "erreur"}) • ${TimeFormatters.formatClockTimeEat(health.lastCheckedEpochMs)}"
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
    }
}
