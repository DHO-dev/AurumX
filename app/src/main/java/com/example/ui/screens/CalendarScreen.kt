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
import androidx.compose.material.icons.filled.EventBusy
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.model.EventImpact
import com.example.model.SourceAvailability
import com.example.ui.AurumUiState
import com.example.ui.components.CalendarEventRow
import com.example.ui.components.TimeFormatters
import com.example.ui.theme.LocalMarketColors

@Composable
fun CalendarScreen(
    uiState: AurumUiState,
    modifier: Modifier = Modifier
) {
    val marketColors = LocalMarketColors.current
    var onlyHighImpact by remember { mutableStateOf(false) }
    var onlyUsd by remember { mutableStateOf(false) }
    var onlyUpcoming by remember { mutableStateOf(true) }

    val now = System.currentTimeMillis()
    val filteredEvents = remember(uiState.calendarEvents, onlyHighImpact, onlyUsd, onlyUpcoming) {
        uiState.calendarEvents.filter { ev ->
            (!onlyHighImpact || ev.impact == EventImpact.HIGH) &&
                (!onlyUsd || ev.country == "USD") &&
                (!onlyUpcoming || ev.scheduledAtEpochMs >= now - 1_800_000L)
        }
    }

    val calendarSourceHealth = uiState.sourceHealth.firstOrNull { it.sourceId == "ff_calendar" }

    Column(modifier = modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                text = "CALENDRIER MACRO XAUUSD",
                style = MaterialTheme.typography.labelLarge,
                color = marketColors.goldAccent
            )
            Text(
                text = "Uniquement les annonces impactant XAUUSD : macro USD (Fed, CPI, PCE, NFP, PIB…) et décisions de taux majeures (BCE, BoE, BoJ).",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            if (calendarSourceHealth?.availability == SourceAvailability.UNAVAILABLE) {
                Surface(
                    shape = MaterialTheme.shapes.small,
                    color = marketColors.bearishContainer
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
                        selected = onlyUpcoming,
                        onClick = { onlyUpcoming = !onlyUpcoming },
                        label = { Text("À venir") },
                        modifier = Modifier.testTag("calendar_filter_upcoming")
                    )
                }
                item {
                    FilterChip(
                        selected = onlyHighImpact,
                        onClick = { onlyHighImpact = !onlyHighImpact },
                        label = { Text("Impact Fort") },
                        modifier = Modifier.testTag("calendar_filter_high")
                    )
                }
                item {
                    FilterChip(
                        selected = onlyUsd,
                        onClick = { onlyUsd = !onlyUsd },
                        label = { Text("USD uniquement") },
                        modifier = Modifier.testTag("calendar_filter_usd")
                    )
                }
            }
        }

        if (filteredEvents.isEmpty()) {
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
                    if (onlyUpcoming && uiState.calendarEvents.isNotEmpty()) {
                        androidx.compose.material3.OutlinedButton(
                            onClick = { onlyUpcoming = false },
                            modifier = Modifier.testTag("calendar_show_past_button")
                        ) {
                            Text("Voir les événements de la semaine (${uiState.calendarEvents.size})")
                        }
                    }
                }
            }
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(filteredEvents, key = { it.id }) { event ->
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            text = TimeFormatters.formatFullDateTime(event.scheduledAtEpochMs),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        CalendarEventRow(event = event)
                    }
                }
            }
        }
    }
}
