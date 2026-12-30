package com.example.desktop.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import com.example.desktop.DesktopUiState
import com.example.desktop.data.DesktopDataUsageTracker
import com.example.desktop.data.DesktopSettings
import com.example.desktop.data.DesktopXauFilters
import com.example.desktop.tray.DesktopNotifier
import com.example.desktop.ui.theme.LocalMarketColors
import com.example.desktop.ui.theme.MonoFontFamily
import com.example.model.DirectionalBias
import com.example.model.EventImpact
import com.example.model.GoldMarketHours
import com.example.model.MacroSurpriseEvaluator
import com.example.model.NewsSourceCatalog
import com.example.model.ScalpingHorizon
import com.example.model.SourceAvailability
import com.example.model.TradingSessionHelper
import kotlinx.coroutines.delay
import java.util.Locale

private enum class CalendarWindow(val label: String) {
    ALL("Semaine"),
    TODAY("Aujourd'hui"),
    TOMORROW("Demain")
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun DesktopNewsView(
    state: DesktopUiState,
    onAnalyzePendingNews: () -> Unit
) {
    val mc = LocalMarketColors.current
    var biasFilter by remember { mutableStateOf<DirectionalBias?>(null) }
    var horizonFilter by remember { mutableStateOf<ScalpingHorizon?>(null) }
    var onlyHigh by remember { mutableStateOf(false) }
    var query by remember { mutableStateOf("") }

    val analyzedCount = remember(state.articles) { state.articles.count { it.isAnalyzed } }
    val pendingCount = state.articles.size - analyzedCount

    val filtered = remember(state.articles, biasFilter, horizonFilter, onlyHigh, query) {
        state.articles.filter { art ->
            (biasFilter == null || art.bias == biasFilter) &&
                (horizonFilter == null || art.horizon == horizonFilter) &&
                (!onlyHigh || art.impactScore >= 7) &&
                (query.isBlank() || art.title.contains(query, true) || art.summaryFr.contains(query, true) || art.sourceName.contains(query, true))
        }
    }

    BoxWithConstraints(Modifier.fillMaxSize()) {
        val twoCols = maxWidth >= 1080.dp
        val rows = remember(filtered, twoCols) { if (twoCols) filtered.chunked(2) else filtered.map { listOf(it) } }

        Column(Modifier.fillMaxSize().padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("FLUX D'ACTUALITÉS XAUUSD", style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold), color = mc.goldAccent)
                    Surface(shape = RoundedCornerShape(6.dp), color = MaterialTheme.colorScheme.surfaceVariant) {
                        Text("$analyzedCount/${state.articles.size} analysées IA", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp))
                    }
                }
                Button(
                    onClick = onAnalyzePendingNews,
                    enabled = !state.isRefreshing && state.settings.geminiApiKey.isNotBlank(),
                    colors = ButtonDefaults.buttonColors(containerColor = mc.goldAccent, contentColor = MaterialTheme.colorScheme.onPrimary)
                ) {
                    Text(if (pendingCount > 0) "Analyser IA ($pendingCount)" else "Réanalyser synthèse")
                }
            }

            FlowRow(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    placeholder = { Text("Rechercher (Fed, CPI, DXY, Or...)") },
                    trailingIcon = {
                        if (query.isNotEmpty()) {
                            TextButton(onClick = { query = "" }) { Text("×") }
                        }
                    },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(if (twoCols) 0.36f else 1f)
                )
                FilterChip(selected = biasFilter == null && horizonFilter == null && !onlyHigh, onClick = { biasFilter = null; horizonFilter = null; onlyHigh = false }, label = { Text("Tous (${state.articles.size})") })
                FilterChip(selected = biasFilter == DirectionalBias.HAUSSIER, onClick = { biasFilter = if (biasFilter == DirectionalBias.HAUSSIER) null else DirectionalBias.HAUSSIER }, label = { Text("Haussier") })
                FilterChip(selected = biasFilter == DirectionalBias.BAISSIER, onClick = { biasFilter = if (biasFilter == DirectionalBias.BAISSIER) null else DirectionalBias.BAISSIER }, label = { Text("Baissier") })
                FilterChip(selected = biasFilter == DirectionalBias.NEUTRE, onClick = { biasFilter = if (biasFilter == DirectionalBias.NEUTRE) null else DirectionalBias.NEUTRE }, label = { Text("Neutre") })
                FilterChip(selected = onlyHigh, onClick = { onlyHigh = !onlyHigh }, label = { Text("Impact ≥ 7") })
                FilterChip(selected = horizonFilter == ScalpingHorizon.TRES_COURT_TERME, onClick = { horizonFilter = if (horizonFilter == ScalpingHorizon.TRES_COURT_TERME) null else ScalpingHorizon.TRES_COURT_TERME }, label = { Text("Scalp") })
            }

            if (filtered.isEmpty()) {
                DesktopCard {
                    Text(
                        text = if (state.articles.isEmpty()) "Aucune actualité chargée pour le moment." else "Aucune dépêche ne correspond à ce filtre.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            } else {
                LazyColumn(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    items(rows, key = { it.first().id }) { pair ->
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.Top) {
                            pair.forEach { art ->
                                DesktopCard(
                                    modifier = Modifier.weight(1f).clickable { DesktopNotifier.openExternalUrl(art.url) }
                                ) {
                                    Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                            Text("${art.sourceName} • ${DesktopTimeFmt.dateTime(art.publishedAtEpochMs)} EAT", style = MaterialTheme.typography.labelSmall, color = mc.goldAccent)
                                            if (art.isAnalyzed) BiasPill(art.bias, "${art.bias.shortFr} • ${art.impactScore}/10 • ${art.conviction}%")
                                        }
                                        Text(art.title, style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold))
                                        Text(art.summaryFr, style = MaterialTheme.typography.bodySmall)
                                        if (art.economicReasonFr.isNotBlank()) {
                                            Text(art.economicReasonFr, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                        }
                                        art.analysisError?.let { err ->
                                            Text("IA : $err", style = MaterialTheme.typography.labelSmall, color = mc.bearish)
                                        }
                                        if (art.isAnalyzed && art.macroFactors.isNotEmpty()) {
                                            FlowRow(
                                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                                verticalArrangement = Arrangement.spacedBy(4.dp)
                                            ) {
                                                Surface(shape = RoundedCornerShape(5.dp), color = MaterialTheme.colorScheme.surfaceVariant) {
                                                    Text(art.horizon.labelFr, Modifier.padding(horizontal = 6.dp, vertical = 2.dp), style = MaterialTheme.typography.labelSmall, color = mc.goldAccent)
                                                }
                                                art.macroFactors.take(3).forEach { f ->
                                                    Surface(shape = RoundedCornerShape(5.dp), color = MaterialTheme.colorScheme.surfaceVariant) {
                                                        Text(f.shortTag, Modifier.padding(horizontal = 6.dp, vertical = 2.dp), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                            if (twoCols && pair.size == 1) {
                                Spacer(Modifier.weight(1f))
                            }
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun DesktopCalendarView(
    state: DesktopUiState,
    onRefreshCalendar: () -> Unit,
    onAnalyzeEvent: (String) -> Unit
) {
    val mc = LocalMarketColors.current
    var nowMs by remember { mutableLongStateOf(System.currentTimeMillis()) }
    var onlyHigh by remember { mutableStateOf(false) }
    var onlyUsd by remember { mutableStateOf(false) }
    var onlyPublished by remember { mutableStateOf(false) }
    var dateWindow by remember { mutableStateOf(CalendarWindow.ALL) }
    var expandedEventId by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(Unit) {
        while (true) {
            nowMs = System.currentTimeMillis()
            delay(1_000L)
        }
    }

    val todayKey = remember(nowMs / 60_000L) { DesktopTimeFmt.dayKey(nowMs) }
    val tomorrowKey = remember(nowMs / 60_000L) { DesktopTimeFmt.dayKey(nowMs + 86_400_000L) }

    val nextMajorEvent = remember(state.calendarEvents, nowMs / 60_000L) {
        state.calendarEvents.filter {
            it.impact == EventImpact.HIGH &&
                DesktopXauFilters.isEventImpactful(it.country, it.title, it.impact) &&
                it.scheduledAtEpochMs >= nowMs - 2 * 60_000L
        }.minByOrNull { it.scheduledAtEpochMs }
    }

    val events = remember(state.calendarEvents, onlyHigh, onlyUsd, onlyPublished, dateWindow, todayKey, tomorrowKey) {
        state.calendarEvents.filter { ev ->
            val evKey = DesktopTimeFmt.dayKey(ev.scheduledAtEpochMs)
            val dateOk = when (dateWindow) {
                CalendarWindow.ALL -> true
                CalendarWindow.TODAY -> evKey == todayKey
                CalendarWindow.TOMORROW -> evKey == tomorrowKey
            }
            dateOk &&
                DesktopXauFilters.isEventImpactful(ev.country, ev.title, ev.impact) &&
                (!onlyHigh || ev.impact == EventImpact.HIGH) &&
                (!onlyUsd || ev.country == "USD") &&
                (!onlyPublished || ev.actual.isNotBlank())
        }.sortedBy { it.scheduledAtEpochMs }
    }
    val grouped = remember(events) { events.groupBy { DesktopTimeFmt.dayKey(it.scheduledAtEpochMs) }.entries.toList() }
    val holidays = remember { GoldMarketHours.upcomingHolidays(limit = 6) }

    Column(Modifier.fillMaxSize().padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        // Next Major Event Hero Countdown
        nextMajorEvent?.let { ev ->
            val delta = ev.scheduledAtEpochMs - nowMs
            val isAnalyzing = ev.id in state.analyzingEventIds
            val accent = if (delta <= 15 * 60_000L) mc.bearish else mc.goldAccent
            DesktopCard(
                borderColor = accent.copy(alpha = 0.55f),
                containerColor = if (delta <= 15 * 60_000L) mc.bearishContainer else mc.goldContainer
            ) {
                FlowRow(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            text = "PROCHAIN CATALYSEUR FORT • ${ev.country} • ${DesktopTimeFmt.dateTime(ev.scheduledAtEpochMs)} EAT",
                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                            color = accent
                        )
                        Text(ev.title, style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold))
                        Text(
                            text = "Prév : ${ev.forecast.ifBlank { "N/D" }}  |  Préc : ${ev.previous.ifBlank { "N/D" }}" +
                                (if (ev.actual.isNotBlank()) "  |  Actuel : ${ev.actual}" else ""),
                            style = MaterialTheme.typography.labelSmall.copy(fontFamily = MonoFontFamily),
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = if (delta > 0) TradingSessionHelper.formatCountdownWithSeconds(delta) else "EN COURS",
                            style = MaterialTheme.typography.titleMedium.copy(fontFamily = MonoFontFamily, fontWeight = FontWeight.Bold),
                            color = accent
                        )
                        Button(
                            onClick = {
                                expandedEventId = ev.id
                                onAnalyzeEvent(ev.id)
                            },
                            enabled = !isAnalyzing && state.settings.geminiApiKey.isNotBlank(),
                            colors = ButtonDefaults.buttonColors(containerColor = mc.goldAccent, contentColor = MaterialTheme.colorScheme.onPrimary)
                        ) {
                            Text(if (isAnalyzing) "..." else "Scénario IA")
                        }
                    }
                }
            }
        }

        FlowRow(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                CalendarWindow.entries.forEach { win ->
                    FilterChip(selected = dateWindow == win, onClick = { dateWindow = win }, label = { Text(win.label) })
                }
                FilterChip(selected = onlyHigh, onClick = { onlyHigh = !onlyHigh }, label = { Text("Fort impact") })
                FilterChip(selected = onlyUsd, onClick = { onlyUsd = !onlyUsd }, label = { Text("USD / Fed") })
                FilterChip(selected = onlyPublished, onClick = { onlyPublished = !onlyPublished }, label = { Text("Publiés") })
            }
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                if (state.isSniperActive) {
                    Text("SNIPER LIVE ACTIF", style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold), color = mc.bearish)
                }
                Text("${DesktopTimeFmt.clockHms(nowMs)} EAT", style = MaterialTheme.typography.labelMedium.copy(fontFamily = MonoFontFamily, fontWeight = FontWeight.Bold), color = mc.goldAccent)
                OutlinedButton(
                    onClick = onRefreshCalendar,
                    enabled = !state.isCalendarRefreshing
                ) {
                    if (state.isCalendarRefreshing) {
                        CircularProgressIndicator(strokeWidth = 2.dp, modifier = Modifier.padding(end = 6.dp).size(14.dp), color = mc.goldAccent)
                    }
                    Text(if (state.isCalendarRefreshing) "Actualisation..." else "Actualiser")
                }
            }
        }

        LazyColumn(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            if (grouped.isEmpty()) {
                item {
                    DesktopCard {
                        Text(
                            text = if (state.calendarEvents.isEmpty()) "Aucun événement chargé (cliquez Actualiser)." else "Aucun événement ne correspond aux filtres sélectionnés.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            grouped.forEach { (_, dayEvents) ->
                item {
                    DesktopCard {
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(DesktopTimeFmt.dayHeader(dayEvents.first().scheduledAtEpochMs), style = MaterialTheme.typography.labelMedium, color = mc.goldAccent)
                            // Table Header
                            Row(Modifier.fillMaxWidth().padding(vertical = 2.dp)) {
                                Text("HEURE", Modifier.weight(0.7f), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                Text("PAYS", Modifier.weight(0.5f), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                Text("ÉVÉNEMENT", Modifier.weight(2.4f), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                Text("DÉLAI", Modifier.weight(0.8f), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                Text("ACTUEL", Modifier.weight(0.85f), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                Text("PRÉV.", Modifier.weight(0.75f), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                Text("PRÉC.", Modifier.weight(0.8f), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            StatDivider()
                            dayEvents.forEachIndexed { idx, ev ->
                                val surprise = remember(ev.actual, ev.forecast, ev.title) { MacroSurpriseEvaluator.assess(ev) }
                                val actualColor = when (surprise?.biasForXau) {
                                    DirectionalBias.HAUSSIER -> mc.bullish
                                    DirectionalBias.BAISSIER -> mc.bearish
                                    else -> MaterialTheme.colorScheme.onSurface
                                }
                                val delta = ev.scheduledAtEpochMs - nowMs
                                val statusTxt = when {
                                    ev.actual.isNotBlank() -> "Publié"
                                    delta > 0 -> TradingSessionHelper.formatCountdown(delta)
                                    delta > -15 * 60_000L -> "En cours"
                                    else -> "Passé"
                                }
                                val isExpanded = expandedEventId == ev.id
                                val isAnalyzing = ev.id in state.analyzingEventIds
                                Column(Modifier.fillMaxWidth()) {
                                    Row(
                                        Modifier.fillMaxWidth().clickable {
                                            expandedEventId = if (isExpanded) null else ev.id
                                        }.padding(vertical = 5.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(DesktopTimeFmt.clockHm(ev.scheduledAtEpochMs), Modifier.weight(0.7f), style = MaterialTheme.typography.labelMedium.copy(fontFamily = MonoFontFamily))
                                        Text(ev.country, Modifier.weight(0.5f), style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold), color = if (ev.impact == EventImpact.HIGH) mc.bearish else mc.goldAccent)
                                        Column(Modifier.weight(2.4f)) {
                                            Text(ev.title, style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.SemiBold))
                                            if (surprise != null) {
                                                Text(surprise.verdictShortFr, style = MaterialTheme.typography.labelSmall, color = actualColor)
                                            } else if (ev.isAiAnalyzed && ev.aiBias != null) {
                                                Text("IA : ${ev.aiBias!!.shortFr} (${ev.aiConviction}%)", style = MaterialTheme.typography.labelSmall, color = mc.goldAccent)
                                            } else if (ev.period.isNotBlank() || ev.feedProvider.isNotBlank()) {
                                                Text(listOf(ev.period, ev.feedProvider).filter { it.isNotBlank() }.joinToString(" • "), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                            }
                                        }
                                        Text(
                                            text = statusTxt,
                                            Modifier.weight(0.8f),
                                            style = MaterialTheme.typography.labelSmall.copy(fontFamily = MonoFontFamily),
                                            color = if (ev.actual.isNotBlank()) mc.bullish else if (delta in -15 * 60_000L..15 * 60_000L) mc.bearish else MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                        Text(ev.actual.ifBlank { "—" }, Modifier.weight(0.85f), style = MaterialTheme.typography.labelMedium.copy(fontFamily = MonoFontFamily, fontWeight = FontWeight.Bold), color = actualColor)
                                        Text(ev.forecast.ifBlank { "—" }, Modifier.weight(0.75f), style = MaterialTheme.typography.labelMedium.copy(fontFamily = MonoFontFamily))
                                        Text(
                                            text = if (ev.revisedPrevious.isNotBlank()) "${ev.previous} (${ev.revisedPrevious})" else ev.previous.ifBlank { "—" },
                                            Modifier.weight(0.8f),
                                            style = MaterialTheme.typography.labelSmall.copy(fontFamily = MonoFontFamily),
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                    if (isExpanded) {
                                        Surface(
                                            Modifier.fillMaxWidth().padding(bottom = 6.dp),
                                            shape = RoundedCornerShape(8.dp),
                                            color = MaterialTheme.colorScheme.surfaceVariant
                                        ) {
                                            Column(Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                                if (surprise != null) {
                                                    Text(surprise.explanationFr, style = MaterialTheme.typography.bodySmall, color = actualColor)
                                                }
                                                if (ev.description.isNotBlank()) {
                                                    Text(ev.description, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                                }
                                                val meta = listOfNotNull(
                                                    ev.source.takeIf { it.isNotBlank() }?.let { "Source : $it" },
                                                    ev.category.takeIf { it.isNotBlank() },
                                                    ev.feedProvider.takeIf { it.isNotBlank() }
                                                ).joinToString(" • ")
                                                if (meta.isNotBlank()) {
                                                    Text(meta, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                                }
                                                if (ev.isAiAnalyzed && (ev.aiSummaryFr.isNotBlank() || ev.aiScenarioFr.isNotBlank())) {
                                                    StatDivider()
                                                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                                        ev.aiBias?.let { BiasPill(it, "${it.shortFr} • ${ev.aiConviction}%") }
                                                        Text("Analyse IA Gemini", style = MaterialTheme.typography.labelSmall, color = mc.goldAccent)
                                                    }
                                                    if (ev.aiSummaryFr.isNotBlank()) Text(ev.aiSummaryFr, style = MaterialTheme.typography.bodySmall)
                                                    if (ev.aiScenarioFr.isNotBlank()) Text(ev.aiScenarioFr, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                                }
                                                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                                    Button(
                                                        onClick = { onAnalyzeEvent(ev.id) },
                                                        enabled = !isAnalyzing && state.settings.geminiApiKey.isNotBlank(),
                                                        colors = ButtonDefaults.buttonColors(containerColor = mc.goldAccent, contentColor = MaterialTheme.colorScheme.onPrimary)
                                                    ) {
                                                        if (isAnalyzing) {
                                                            CircularProgressIndicator(strokeWidth = 2.dp, modifier = Modifier.padding(end = 6.dp).size(16.dp), color = MaterialTheme.colorScheme.onPrimary)
                                                        }
                                                        Text(if (ev.isAiAnalyzed) "Réanalyser scénario IA" else "Analyser scénario IA")
                                                    }
                                                    if (ev.sourceUrl.isNotBlank()) {
                                                        OutlinedButton(onClick = { DesktopNotifier.openExternalUrl(ev.sourceUrl) }) {
                                                            Text("Ouvrir la source officielle →")
                                                        }
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }
                                if (idx < dayEvents.lastIndex) StatDivider()
                            }
                        }
                    }
                }
            }

            item {
                DesktopCard {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("PROCHAINS JOURS FÉRIÉS OR (XAUUSD)", style = MaterialTheme.typography.labelMedium, color = mc.goldAccent)
                        holidays.forEachIndexed { i, h ->
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                Column {
                                    Text("${h.nameFr} • ${h.dateLabelEat}", style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.SemiBold))
                                    Text(h.hoursNoteFr, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                                val c = if (h.isFullClose) mc.bearish else mc.goldAccent
                                Surface(shape = RoundedCornerShape(6.dp), color = c.copy(alpha = 0.14f), border = BorderStroke(1.dp, c.copy(alpha = 0.45f))) {
                                    Text(if (h.isFullClose) "FERMÉ" else "TÔT", Modifier.padding(horizontal = 8.dp, vertical = 3.dp), style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold), color = c)
                                }
                            }
                            if (i < holidays.lastIndex) StatDivider()
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun DesktopSettingsView(
    state: DesktopUiState,
    hasCrashLog: Boolean,
    onUpdateSettings: ((DesktopSettings) -> DesktopSettings) -> Unit,
    onResetDataUsage: () -> Unit,
    onClearCache: () -> Unit,
    onOpenDataDir: () -> Unit,
    onTestNotification: () -> Unit
) {
    val mc = LocalMarketColors.current
    val s = state.settings
    var apiKeyDraft by remember(s.geminiApiKey) { mutableStateOf(s.geminiApiKey) }
    var showKey by remember { mutableStateOf(false) }
    var targetDraft by remember(s.customAlertPrice) { mutableStateOf(s.customAlertPrice?.let { String.format(Locale.US, "%.2f", it) }.orEmpty()) }
    var savedMsg by remember { mutableStateOf<String?>(null) }

    BoxWithConstraints(Modifier.fillMaxSize()) {
        val isWide = maxWidth >= 1000.dp

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(18.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item {
                val alertsCard: @Composable (Modifier) -> Unit = { mod ->
                    DesktopCard(modifier = mod) {
                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Text("ALERTES BUREAU WINDOWS", style = MaterialTheme.typography.labelMedium, color = mc.goldAccent)
                            SettingSwitch("Annonces majeures (15 min + Actuel)", s.macroAlertsEnabled) { v -> onUpdateSettings { it.copy(macroAlertsEnabled = v) } }
                            SettingSwitch("Dépêches fort impact (≥ 8/10)", s.highImpactNewsAlertsEnabled) { v -> onUpdateSettings { it.copy(highImpactNewsAlertsEnabled = v) } }
                            SettingSwitch("Cassure PDH / PDL / Asie", s.levelBreakAlertsEnabled) { v -> onUpdateSettings { it.copy(levelBreakAlertsEnabled = v) } }
                            SettingSwitch("Rappel réouverture (15 min avant)", s.reopenAlertsEnabled) { v -> onUpdateSettings { it.copy(reopenAlertsEnabled = v) } }
                            SettingSwitch("Alerte spike volatilité (< 2 min)", s.spikeAlertsEnabled) { v -> onUpdateSettings { it.copy(spikeAlertsEnabled = v) } }
                            if (s.spikeAlertsEnabled) {
                                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    listOf(3.0, 5.0, 8.0, 12.0).forEach { thr ->
                                        FilterChip(selected = s.spikeAlertThresholdUsd == thr, onClick = { onUpdateSettings { it.copy(spikeAlertThresholdUsd = thr) } }, label = { Text("${thr.toInt()} $") })
                                    }
                                }
                            }
                            SettingSwitch("Alerte spread anormal", s.spreadAlertsEnabled) { v -> onUpdateSettings { it.copy(spreadAlertsEnabled = v) } }
                            if (s.spreadAlertsEnabled) {
                                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    listOf(0.50, 0.80, 1.20, 1.80).forEach { thr ->
                                        FilterChip(selected = s.spreadAlertThresholdUsd == thr, onClick = { onUpdateSettings { it.copy(spreadAlertThresholdUsd = thr) } }, label = { Text(String.format(Locale.US, "%.2f $", thr)) })
                                    }
                                }
                            }
                            SettingSwitch("Briefings quotidiens (10h45 / 15h45 EAT)", s.sessionBriefingsEnabled) { v -> onUpdateSettings { it.copy(sessionBriefingsEnabled = v) } }
                            SettingSwitch("Son système lors des alertes", s.soundEnabled) { v -> onUpdateSettings { it.copy(soundEnabled = v) } }
                            SettingSwitch("Rester actif près de l'horloge Windows (à la fermeture)", s.minimizeToTray) { v -> onUpdateSettings { it.copy(minimizeToTray = v) } }
                            StatDivider()
                            Text("PRIX CIBLE XAUUSD", style = MaterialTheme.typography.labelSmall, color = mc.goldAccent)
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                                OutlinedTextField(
                                    value = targetDraft,
                                    onValueChange = { targetDraft = it },
                                    singleLine = true,
                                    placeholder = { Text("Ex: 2950.00") },
                                    trailingIcon = {
                                        if (targetDraft.isNotEmpty()) {
                                            TextButton(onClick = {
                                                targetDraft = ""
                                                onUpdateSettings { it.copy(customAlertPrice = null) }
                                            }) { Text("×") }
                                        }
                                    },
                                    modifier = Modifier.weight(1f)
                                )
                                FilterChip(selected = s.customAlertAbove, onClick = { onUpdateSettings { it.copy(customAlertAbove = true) } }, label = { Text("≥") })
                                FilterChip(selected = !s.customAlertAbove, onClick = { onUpdateSettings { it.copy(customAlertAbove = false) } }, label = { Text("≤") })
                                Button(onClick = {
                                    val v = targetDraft.replace(",", ".").toDoubleOrNull()
                                    onUpdateSettings { it.copy(customAlertPrice = v?.takeIf { p -> p > 0.0 }) }
                                }) { Text("OK") }
                            }
                            s.customAlertPrice?.let { activeTarget ->
                                val cond = if (s.customAlertAbove) "≥" else "≤"
                                Text(
                                    "Alerte active : XAUUSD $cond ${String.format(Locale.US, "%,.2f $", activeTarget)}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = mc.bullish
                                )
                            }
                            OutlinedButton(onClick = onTestNotification, modifier = Modifier.fillMaxWidth()) { Text("Tester la notification Windows") }
                        }
                    }
                }

                val rightCol: @Composable (Modifier) -> Unit = { mod ->
                    Column(mod, verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        DesktopCard {
                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text("CLÉ API GEMINI", style = MaterialTheme.typography.labelMedium, color = mc.goldAccent)
                                OutlinedTextField(
                                    value = apiKeyDraft,
                                    onValueChange = { apiKeyDraft = it; savedMsg = null },
                                    singleLine = true,
                                    placeholder = { Text("Collez votre clé AIza...") },
                                    visualTransformation = if (showKey) VisualTransformation.None else PasswordVisualTransformation(),
                                    modifier = Modifier.fillMaxWidth()
                                )
                                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Button(
                                        onClick = {
                                            onUpdateSettings { it.copy(geminiApiKey = apiKeyDraft.trim()) }
                                            savedMsg = "Clé enregistrée localement sur ce PC."
                                        },
                                        colors = ButtonDefaults.buttonColors(containerColor = mc.goldAccent, contentColor = MaterialTheme.colorScheme.onPrimary)
                                    ) { Text("Enregistrer") }
                                    OutlinedButton(onClick = { showKey = !showKey }) { Text(if (showKey) "Masquer" else "Afficher") }
                                }
                                savedMsg?.let { Text(it, style = MaterialTheme.typography.labelSmall, color = mc.bullish) }
                            }
                        }

                        DesktopCard {
                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text("DONNÉES, DIAGNOSTIC & AFFICHAGE", style = MaterialTheme.typography.labelMedium, color = mc.goldAccent)
                                SettingSwitch("Thème sombre (Terminal)", s.darkTheme) { v -> onUpdateSettings { it.copy(darkTheme = v) } }
                                SettingSwitch("Mode partage 4G (Éco mégas : 60s / 30m)", s.ecoMode4G) { v -> onUpdateSettings { it.copy(ecoMode4G = v) } }
                                if (s.ecoMode4G) {
                                    Text(
                                        "Mode Éco actif : Spot min 60s, News/IA min 30m, niveaux H1 toutes les 10m.",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = mc.bullish
                                    )
                                }
                                Text("Actualisation Spot (secondes)", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    listOf(0 to "Off", 10 to "10s", 20 to "20s", 30 to "30s", 60 to "60s").forEach { (sec, label) ->
                                        FilterChip(selected = s.spotPollingSeconds == sec, onClick = { onUpdateSettings { it.copy(spotPollingSeconds = sec) } }, label = { Text(label) })
                                    }
                                }
                                Text("Actualisation News / IA (minutes)", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    listOf(0 to "Off", 5 to "5m", 15 to "15m", 30 to "30m", 60 to "60m").forEach { (m, label) ->
                                        FilterChip(selected = s.autoRefreshMinutes == m, onClick = { onUpdateSettings { it.copy(autoRefreshMinutes = m) } }, label = { Text(label) })
                                    }
                                }
                                KeyValueRow("Consommation aujourd'hui", DesktopDataUsageTracker.formatBytes(state.todayDataBytes), mc.goldAccent)
                                if (hasCrashLog) {
                                    Text("Un journal d'erreur (crash.log) est présent dans le dossier données.", style = MaterialTheme.typography.labelSmall, color = mc.bearish)
                                }
                                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    OutlinedButton(onClick = onResetDataUsage) { Text("Réinitialiser compteur") }
                                    OutlinedButton(onClick = onClearCache) { Text("Vider cache & actualiser") }
                                    OutlinedButton(onClick = onOpenDataDir) { Text("Ouvrir dossier données / logs") }
                                }
                                Text(
                                    "XauCore Desktop v1.0.4 • Fuseau Madagascar (EAT / UTC+3) • Raccourcis : F5 / Ctrl+R, F11 (Plein écran), Ctrl+1..5",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }

                        DesktopCard {
                            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Text("SANTÉ DES FLUX & SOURCES", style = MaterialTheme.typography.labelMedium, color = mc.goldAccent)
                                NewsSourceCatalog.allSources.forEach { src ->
                                    val isRss = src.isRssNews
                                    val enabled = !isRss || src.id !in s.disabledSourceIds
                                    val health = state.sourceHealth.firstOrNull { it.sourceId == src.id }
                                    val color = when (health?.availability) {
                                        SourceAvailability.ONLINE -> mc.bullish
                                        SourceAvailability.UNAVAILABLE -> mc.bearish
                                        SourceAvailability.DISABLED -> MaterialTheme.colorScheme.onSurfaceVariant
                                        null -> MaterialTheme.colorScheme.onSurfaceVariant
                                    }
                                    val statusTxt = buildString {
                                        when (health?.availability) {
                                            SourceAvailability.ONLINE -> append("En ligne (${health.itemCount})")
                                            SourceAvailability.UNAVAILABLE -> append("Indispo")
                                            SourceAvailability.DISABLED -> append("Désactivée")
                                            null -> append("En attente")
                                        }
                                        health?.lastCheckedEpochMs?.takeIf { it > 0L }?.let {
                                            append(" • ${DesktopTimeFmt.clockHm(it)} EAT")
                                        }
                                        health?.errorMessage?.takeIf { it.isNotBlank() }?.let {
                                            append(" • $it")
                                        }
                                    }
                                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                        Column(Modifier.weight(1f)) {
                                            Text(src.name, style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.SemiBold))
                                            Text(statusTxt, style = MaterialTheme.typography.labelSmall, color = color)
                                        }
                                        if (isRss) {
                                            Switch(checked = enabled, onCheckedChange = { on ->
                                                onUpdateSettings { prev ->
                                                    val set = prev.disabledSourceIds.toMutableSet()
                                                    if (on) set.remove(src.id) else set.add(src.id)
                                                    prev.copy(disabledSourceIds = set)
                                                }
                                            })
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                if (isWide) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.Top) {
                        alertsCard(Modifier.weight(1f))
                        rightCol(Modifier.weight(1f))
                    }
                } else {
                    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        alertsCard(Modifier.fillMaxWidth())
                        rightCol(Modifier.fillMaxWidth())
                    }
                }
            }
        }
    }
}

@Composable
private fun SettingSwitch(title: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
        Text(title, style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f))
        Switch(checked = checked, onCheckedChange = onChange)
    }
}
