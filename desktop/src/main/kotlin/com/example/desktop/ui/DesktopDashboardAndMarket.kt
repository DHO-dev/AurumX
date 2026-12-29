package com.example.desktop.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.desktop.DesktopUiState
import com.example.desktop.data.DesktopXauFilters
import com.example.desktop.tray.DesktopNotifier
import com.example.desktop.ui.theme.LocalMarketColors
import com.example.desktop.ui.theme.MonoFontFamily
import com.example.model.DivergenceSeverity
import com.example.model.EventImpact
import com.example.model.GoldMarketHours
import com.example.model.GoldTechnicals
import com.example.model.H1TrendLabel
import com.example.model.MacroQuote
import com.example.model.TradingSessionHelper
import com.example.model.XauConfluenceCalculator
import kotlinx.coroutines.delay
import java.util.Locale
import kotlin.math.abs

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun DesktopDashboardView(
    state: DesktopUiState,
    onRefresh: (Boolean) -> Unit,
    onOpenNews: () -> Unit,
    onOpenCalendar: () -> Unit,
    onOpenMarket: () -> Unit,
    onOpenSettings: () -> Unit
) {
    val mc = LocalMarketColors.current
    var nowMs by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) {
        while (true) {
            nowMs = System.currentTimeMillis()
            delay(1_000L)
        }
    }
    val session = remember(nowMs / 1000L) { TradingSessionHelper.currentStatus(nowMs) }
    val clock = remember(nowMs / 1000L) { TradingSessionHelper.madagascarClock(nowMs) }
    val confluence = remember(state.synthesis, state.goldQuote, state.confluence) {
        XauConfluenceCalculator.evaluate(state.synthesis, state.goldQuote, state.confluence)
    }

    val holidayHint = remember(nowMs / 60_000L) {
        if (!state.marketStatus.isClosed) GoldMarketHours.upcomingHolidayWidgetHint(nowMs) else null
    }

    BoxWithConstraints(Modifier.fillMaxSize()) {
        val isWide = maxWidth >= 1000.dp

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(18.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            if (state.marketStatus.isClosed || state.marketStatus.isEarlyCloseWarning) {
                item { DesktopMarketStatusBanner(state.marketStatus) }
            } else if (holidayHint != null) {
                item {
                    DesktopCard(borderColor = mc.goldAccent.copy(alpha = 0.5f), containerColor = mc.goldContainer) {
                        Text(
                            text = "INFO JOUR FÉRIÉ À VENIR • $holidayHint",
                            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                            color = mc.goldAccent
                        )
                    }
                }
            }

            // Top Cockpit (2-col on wide screens, 1-col on compact laptops)
            item {
                val heroCard: @Composable (Modifier) -> Unit = { mod ->
                    DesktopCard(modifier = mod) {
                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Row(
                                Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(Modifier.weight(1f)) {
                                    Text("XAUUSD SPOT LIVE", style = MaterialTheme.typography.labelMedium, color = mc.goldAccent)
                                    val quote = state.goldQuote
                                    if (quote != null) {
                                        val sign = if (quote.changePercent >= 0) "+" else ""
                                        val color = if (quote.changePercent >= 0) mc.bullish else mc.bearish
                                        Row(
                                            verticalAlignment = Alignment.Bottom,
                                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                                            modifier = Modifier.clickable {
                                                DesktopNotifier.copyToClipboard(String.format(Locale.US, "%.2f", quote.price))
                                            }
                                        ) {
                                            Text(
                                                text = String.format(Locale.US, "%,.2f $", quote.price),
                                                style = MaterialTheme.typography.headlineLarge.copy(fontFamily = MonoFontFamily, fontWeight = FontWeight.Bold),
                                                color = MaterialTheme.colorScheme.onSurface
                                            )
                                            Text(
                                                text = "$sign${String.format(Locale.US, "%.2f%%", quote.changePercent)}",
                                                style = MaterialTheme.typography.titleMedium.copy(fontFamily = MonoFontFamily, fontWeight = FontWeight.Bold),
                                                color = color
                                            )
                                        }
                                        val spreadText = quote.spreadUsd?.let { String.format(Locale.US, " • Spread %.2f$", it) }.orEmpty()
                                        val cacheTag = if (state.isFromLocalCache) " • Cache local" else ""
                                        Text(
                                            "${quote.sourceName}$spreadText$cacheTag • Cliquer prix = copier",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    } else {
                                        Text("Cotation en attente...", style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                }
                                Button(
                                    onClick = { onRefresh(true) },
                                    enabled = !state.isRefreshing && !state.marketStatus.isClosed,
                                    colors = ButtonDefaults.buttonColors(containerColor = mc.goldAccent, contentColor = MaterialTheme.colorScheme.onPrimary)
                                ) {
                                    Text(if (state.isRefreshing) "Analyse..." else "Réanalyser IA")
                                }
                            }

                            StatDivider()

                            val syn = state.synthesis
                            if (syn != null) {
                                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                    Text(syn.sessionHeadlineFr, style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold), modifier = Modifier.weight(1f))
                                    BiasPill(syn.globalBias, "${syn.globalBias.shortFr} • ${syn.globalConviction}%")
                                }
                                Text(syn.sessionBriefFr, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                    Surface(Modifier.weight(1f), shape = RoundedCornerShape(8.dp), color = MaterialTheme.colorScheme.surfaceVariant) {
                                        Column(Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                                Text("SCALPING M5-M15", style = MaterialTheme.typography.labelSmall, color = mc.goldAccent)
                                                BiasPill(syn.scalpingBias)
                                            }
                                            Text(syn.scalpingBriefFr.ifBlank { "Conviction ${syn.scalpingConviction}%" }, style = MaterialTheme.typography.bodySmall)
                                        }
                                    }
                                    Surface(Modifier.weight(1f), shape = RoundedCornerShape(8.dp), color = MaterialTheme.colorScheme.surfaceVariant) {
                                        Column(Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                                Text("DAY TRADING H1-H4", style = MaterialTheme.typography.labelSmall, color = mc.goldAccent)
                                                BiasPill(syn.intradayBias)
                                            }
                                            Text(syn.intradayBriefFr.ifBlank { "Conviction ${syn.intradayConviction}%" }, style = MaterialTheme.typography.bodySmall)
                                        }
                                    }
                                }
                                if (syn.drivers.isNotEmpty()) {
                                    FlowRow(
                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                        verticalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        syn.drivers.take(6).forEach { drv ->
                                            BiasPill(drv.bias, "${drv.factor.shortTag}: ${drv.bias.shortFr}")
                                        }
                                    }
                                }
                                if (syn.scalpingRiskAlertFr.isNotBlank()) {
                                    Surface(
                                        Modifier.fillMaxWidth(),
                                        shape = RoundedCornerShape(8.dp),
                                        color = mc.bearishContainer,
                                        border = BorderStroke(1.dp, mc.bearish.copy(alpha = 0.45f))
                                    ) {
                                        Text(
                                            text = "Risque : ${syn.scalpingRiskAlertFr}",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = mc.bearish,
                                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp)
                                        )
                                    }
                                }
                            } else {
                                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                    Text(
                                        text = if (state.settings.geminiApiKey.isBlank()) {
                                            "Ajoutez votre clé API Gemini pour activer la synthèse fondamentale IA."
                                        } else "Synthèse IA en cours ou en attente de dépêches analysées.",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    if (state.settings.geminiApiKey.isBlank()) {
                                        Text(
                                            text = "Ouvrir Réglages → Clé API Gemini →",
                                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                            color = mc.bullish,
                                            modifier = Modifier.clickable { onOpenSettings() }
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                val sideColumn: @Composable (Modifier) -> Unit = { mod ->
                    Column(mod, verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        DesktopCard {
                            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Text("HORLOGE SESSION (MADAGASCAR EAT)", style = MaterialTheme.typography.labelMedium, color = mc.goldAccent)
                                Text(
                                    text = "${clock.formattedHm}:${clock.formattedSec}",
                                    style = MaterialTheme.typography.headlineMedium.copy(fontFamily = MonoFontFamily, fontWeight = FontWeight.Bold)
                                )
                                Text(
                                    text = "${session.type.labelFr} • ${session.closureReasonFr ?: session.type.volatilityLabelFr}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = if (state.marketStatus.isClosed) mc.bearish else mc.bullish
                                )
                                Text(
                                    text = "${session.nextSessionLabelFr} dans ${TradingSessionHelper.formatCountdownWithSeconds(session.nextChangeInMs)}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }

                        // 4 Pre-Trade Traffic-Light Checklist
                        DesktopCard {
                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text("FEUX TRICOLORES PRÉ-TRADE", style = MaterialTheme.typography.labelMedium, color = mc.goldAccent)
                                val imminentNews = state.calendarEvents.any {
                                    it.impact == EventImpact.HIGH && abs(it.scheduledAtEpochMs - nowMs) <= 15 * 60_000L
                                }
                                val spread = state.goldQuote?.spreadUsd
                                val adrPct = state.confluence?.keyLevels?.adrConsumedPercent
                                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    CheckBadge("Marché", if (state.marketStatus.isClosed) "Fermé" else "Ouvert", !state.marketStatus.isClosed, Modifier.weight(1f))
                                    CheckBadge("News", if (imminentNews) "±15m" else "Libre", !imminentNews, Modifier.weight(1f))
                                    CheckBadge("Spread", spread?.let { String.format(Locale.US, "%.2f$", it) } ?: "—", spread == null || spread <= 0.85, Modifier.weight(1f))
                                    CheckBadge("ADR 5j", adrPct?.let { "$it%" } ?: "—", adrPct == null || adrPct < 90, Modifier.weight(1f))
                                }
                            }
                        }

                        if (confluence != null) {
                            DesktopCard(modifier = Modifier.clickable { onOpenMarket() }) {
                                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                        Text("CONFLUENCE MACRO", style = MaterialTheme.typography.labelMedium, color = mc.goldAccent)
                                        BiasPill(confluence.dominantBias, "${confluence.scorePercent}% (${confluence.alignedCount}/${confluence.totalCount})")
                                    }
                                    Text(confluence.verdictFr, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                            }
                        }
                    }
                }

                if (isWide) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.Top) {
                        heroCard(Modifier.weight(1.3f))
                        sideColumn(Modifier.weight(0.9f))
                    }
                } else {
                    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        heroCard(Modifier.fillMaxWidth())
                        sideColumn(Modifier.fillMaxWidth())
                    }
                }
            }

            // Bottom preview: Upcoming Catalysts & Top News
            item {
                val catalystsCard: @Composable (Modifier) -> Unit = { mod ->
                    DesktopCard(modifier = mod) {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                Text("PROCHAINS CATALYSEURS", style = MaterialTheme.typography.labelMedium, color = mc.goldAccent)
                                Text("Agenda →", style = MaterialTheme.typography.labelSmall, color = mc.bullish, modifier = Modifier.clickable { onOpenCalendar() })
                            }
                            val nextEvents = state.calendarEvents
                                .filter { DesktopXauFilters.isEventImpactful(it.country, it.title, it.impact) && it.scheduledAtEpochMs >= nowMs - 10 * 60_000L }
                                .sortedBy { it.scheduledAtEpochMs }
                                .take(5)
                            if (nextEvents.isEmpty()) {
                                Text("Aucune annonce majeure à venir.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            } else {
                                nextEvents.forEachIndexed { idx, ev ->
                                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                        Column(Modifier.weight(1f)) {
                                            Text("${DesktopTimeFmt.clockHm(ev.scheduledAtEpochMs)} EAT • ${ev.country} • ${ev.title}", style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.SemiBold))
                                            Text("Prév: ${ev.forecast.ifBlank { "—" }} | Préc: ${ev.previous.ifBlank { "—" }}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                        }
                                        if (ev.actual.isNotBlank()) {
                                            Text(ev.actual, style = MaterialTheme.typography.labelMedium.copy(fontFamily = MonoFontFamily, fontWeight = FontWeight.Bold), color = mc.bullish)
                                        }
                                    }
                                    if (idx < nextEvents.lastIndex) StatDivider()
                                }
                            }
                        }
                    }
                }

                val newsCard: @Composable (Modifier) -> Unit = { mod ->
                    DesktopCard(modifier = mod) {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                Text("TOP NEWS IMPACTANTES", style = MaterialTheme.typography.labelMedium, color = mc.goldAccent)
                                Text("Tout voir →", style = MaterialTheme.typography.labelSmall, color = mc.bullish, modifier = Modifier.clickable { onOpenNews() })
                            }
                            val topNews = state.articles.sortedByDescending { (if (it.isAnalyzed) it.impactScore else 0) * 1_000_000L + it.publishedAtEpochMs / 1000L }.take(4)
                            if (topNews.isEmpty()) {
                                Text("Aucune actualité chargée pour l'instant.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            } else {
                                topNews.forEachIndexed { idx, art ->
                                    Column(
                                        modifier = Modifier.fillMaxWidth().clickable { DesktopNotifier.openExternalUrl(art.url) },
                                        verticalArrangement = Arrangement.spacedBy(2.dp)
                                    ) {
                                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                            Text(art.sourceName, style = MaterialTheme.typography.labelSmall, color = mc.goldAccent)
                                            if (art.isAnalyzed) BiasPill(art.bias, "${art.bias.shortFr} ${art.impactScore}/10")
                                        }
                                        Text(art.summaryFr, style = MaterialTheme.typography.bodySmall)
                                    }
                                    if (idx < topNews.lastIndex) StatDivider()
                                }
                            }
                        }
                    }
                }

                if (isWide) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.Top) {
                        catalystsCard(Modifier.weight(1f))
                        newsCard(Modifier.weight(1f))
                    }
                } else {
                    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        catalystsCard(Modifier.fillMaxWidth())
                        newsCard(Modifier.fillMaxWidth())
                    }
                }
            }
        }
    }
}

@Composable
private fun CheckBadge(label: String, detail: String, ok: Boolean, modifier: Modifier = Modifier) {
    val mc = LocalMarketColors.current
    val fg = if (ok) mc.bullish else mc.bearish
    val bg = if (ok) mc.bullishContainer.copy(alpha = 0.6f) else mc.bearishContainer.copy(alpha = 0.7f)
    Surface(modifier = modifier, shape = RoundedCornerShape(8.dp), color = bg, border = BorderStroke(1.dp, fg.copy(alpha = 0.4f))) {
        Column(Modifier.padding(vertical = 7.dp, horizontal = 4.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                Box(Modifier.size(6.dp).clip(CircleShape).background(fg))
                Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
            }
            Text(detail, style = MaterialTheme.typography.labelSmall.copy(fontFamily = MonoFontFamily, fontWeight = FontWeight.Bold), color = fg, maxLines = 1)
        }
    }
}

@Composable
fun DesktopMarketView(state: DesktopUiState) {
    val mc = LocalMarketColors.current
    val levels = state.confluence?.keyLevels
    val spot = state.goldQuote?.price
    val h1 = remember(levels, spot) { GoldTechnicals.computeH1Technicals(levels, spot) }
    val distances = remember(spot, levels) { GoldTechnicals.computeLevelDistances(spot, levels) }
    val rounds = remember(spot) { GoldTechnicals.computeRoundNumbers(spot, 50.0) }
    val divergence = remember(state.goldQuote, state.confluence) { GoldTechnicals.detectMacroDivergence(state.goldQuote, state.confluence) }

    BoxWithConstraints(Modifier.fillMaxSize()) {
        val isWide = maxWidth >= 1000.dp

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(18.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            if (state.marketStatus.isClosed || state.marketStatus.isEarlyCloseWarning) {
                item { DesktopMarketStatusBanner(state.marketStatus) }
            }

            item {
                val leftCol: @Composable (Modifier) -> Unit = { mod ->
                    Column(mod, verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        if (levels != null && levels.intradayBars.size >= 4) {
                            DesktopIntradayChart(levels, state.goldQuote)
                        } else {
                            DesktopCard {
                                Text("Graphique intraday en attente de bougies réelles (cliquez Actualiser).", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }

                        if (h1 != null) {
                            DesktopCard {
                                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                        Text("RSI(14) & EMA 20/50 LOCAL", style = MaterialTheme.typography.labelMedium, color = mc.goldAccent)
                                        val tc = when (h1.trend) {
                                            H1TrendLabel.HAUSSIER -> mc.bullish
                                            H1TrendLabel.BAISSIER -> mc.bearish
                                            H1TrendLabel.NEUTRE -> mc.neutral
                                        }
                                        Text(h1.trend.labelFr, style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold), color = tc)
                                    }
                                    h1.rsi14?.let { rsi ->
                                        val rc = if (rsi >= 70) mc.bearish else if (rsi <= 30) mc.bullish else mc.goldAccent
                                        KeyValueRow("RSI(14) • ${h1.rsiZoneFr}", String.format(Locale.US, "%.1f", rsi), rc)
                                        Box(Modifier.fillMaxWidth().height(8.dp).clip(RoundedCornerShape(4.dp)).background(MaterialTheme.colorScheme.surfaceVariant)) {
                                            Box(Modifier.fillMaxWidth((rsi / 100.0).toFloat().coerceIn(0.02f, 1f)).height(8.dp).clip(RoundedCornerShape(4.dp)).background(rc))
                                        }
                                    }
                                    KeyValueRow("EMA 20", h1.ema20?.let { String.format(Locale.US, "%,.2f $", it) } ?: "—")
                                    KeyValueRow("EMA 50", h1.ema50?.let { String.format(Locale.US, "%,.2f $", it) } ?: "—")
                                }
                            }
                        }

                        if (rounds != null || distances.isNotEmpty()) {
                            DesktopCard {
                                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Text("DISTANCES & CHIFFRES RONDS ($50)", style = MaterialTheme.typography.labelMedium, color = mc.goldAccent)
                                    rounds?.let { r ->
                                        KeyValueRow("Support rond", String.format(Locale.US, "%,.0f $ (%.2f$)", r.lowerMajor, r.lowerDeltaUsd), mc.bullish)
                                        KeyValueRow("Résistance ronde", String.format(Locale.US, "%,.0f $ (+%.2f$)", r.upperMajor, r.upperDeltaUsd), mc.bearish)
                                        StatDivider()
                                    }
                                    distances.forEach { d ->
                                        val sign = if (d.deltaUsd >= 0) "+" else ""
                                        KeyValueRow(
                                            "${d.label} (${String.format(Locale.US, "%,.2f$", d.price)})",
                                            "$sign${String.format(Locale.US, "%.2f $", d.deltaUsd)}",
                                            if (d.deltaUsd >= 0) mc.bearish else mc.bullish
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                val rightCol: @Composable (Modifier) -> Unit = { mod ->
                    Column(mod, verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        if (divergence != null) {
                            val accent = when (divergence.severity) {
                                DivergenceSeverity.DIVERGENCE -> mc.bearish
                                DivergenceSeverity.WATCH -> mc.goldAccent
                                DivergenceSeverity.ALIGNED -> mc.bullish
                            }
                            DesktopCard(borderColor = accent.copy(alpha = 0.5f)) {
                                Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                    Text(divergence.titleFr, style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold), color = accent)
                                    Text(divergence.detailFr, style = MaterialTheme.typography.bodySmall)
                                }
                            }
                        }

                        DesktopCard {
                            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Text("CORRÉLATIONS MACRO & RATIOS", style = MaterialTheme.typography.labelMedium, color = mc.goldAccent)
                                MacroLine("DXY (Dollar Index)", state.confluence?.dxy)
                                MacroLine("US10Y (Taux 10 ans)", state.confluence?.us10y)
                                MacroLine("XAGUSD (Argent Spot)", state.confluence?.xagUsd)
                                MacroLine("VIX (Volatilité)", state.confluence?.vix)
                                StatDivider()
                                KeyValueRow(
                                    "Ratio Or / Argent (Au/Ag)",
                                    state.confluence?.goldSilverRatio?.let { String.format(Locale.US, "%.2f", it) } ?: "—"
                                )
                            }
                        }

                        levels?.dailyPivots?.let { p ->
                            DesktopCard {
                                Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                                    Text("POINTS PIVOTS JOURNALIERS & ADR 5J", style = MaterialTheme.typography.labelMedium, color = mc.goldAccent)
                                    KeyValueRow("R2", String.format(Locale.US, "%,.2f $", p.r2), mc.bearish)
                                    KeyValueRow("R1", String.format(Locale.US, "%,.2f $", p.r1), mc.bearish)
                                    KeyValueRow("Pivot PP", String.format(Locale.US, "%,.2f $", p.pp), mc.goldAccent)
                                    KeyValueRow("S1", String.format(Locale.US, "%,.2f $", p.s1), mc.bullish)
                                    KeyValueRow("S2", String.format(Locale.US, "%,.2f $", p.s2), mc.bullish)
                                    levels.adrUsd?.let { adr ->
                                        StatDivider()
                                        val used = levels.todayRangeUsd ?: 0.0
                                        KeyValueRow(
                                            "ADR 5j / Amplitude jour",
                                            String.format(Locale.US, "%.2f $ / %.2f $ (%d%%)", adr, used, levels.adrConsumedPercent ?: 0),
                                            if ((levels.adrConsumedPercent ?: 0) >= 90) mc.bearish else mc.bullish
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                if (isWide) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.Top) {
                        leftCol(Modifier.weight(1.25f))
                        rightCol(Modifier.weight(0.95f))
                    }
                } else {
                    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        leftCol(Modifier.fillMaxWidth())
                        rightCol(Modifier.fillMaxWidth())
                    }
                }
            }
        }
    }
}

@Composable
private fun MacroLine(label: String, q: MacroQuote?) {
    val mc = LocalMarketColors.current
    if (q == null) {
        KeyValueRow(label, "—")
    } else {
        val sign = if (q.changePercent >= 0) "+" else ""
        val c = if (q.changePercent >= 0) mc.bullish else mc.bearish
        KeyValueRow(
            label,
            String.format(Locale.US, "%,.2f%s  (%s%.2f%%)", q.value, q.unitSuffix, sign, q.changePercent),
            c
        )
    }
}
