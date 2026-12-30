package com.example.desktop.ui

import androidx.compose.foundation.Canvas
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.desktop.DesktopUiState
import com.example.desktop.ui.theme.LocalMarketColors
import com.example.desktop.ui.theme.MonoFontFamily
import com.example.model.BankResearchFilter
import com.example.model.DirectionalBias
import com.example.model.MacroIndicatorKey
import com.example.model.MacroIndicatorPoint
import com.example.model.MarketRegime
import com.example.model.MarketRegimeCalculator
import java.util.Locale
import kotlin.math.abs

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun DesktopMacroQuickStrip(
    state: DesktopUiState,
    onOpenMacro: () -> Unit
) {
    val mc = LocalMarketColors.current
    val bundle = state.macroBundle
    val regime = remember(state.confluence, bundle.crossAssets) {
        MarketRegimeCalculator.evaluate(state.confluence, bundle.crossAssets)
    }
    val cpi = remember(bundle.indicators) { bundle.indicators.firstOrNull { it.key == MacroIndicatorKey.CPI_YOY } }
    val pce = remember(bundle.indicators) { bundle.indicators.firstOrNull { it.key == MacroIndicatorKey.CORE_PCE_YOY } }
    val nfp = remember(bundle.indicators) { bundle.indicators.firstOrNull { it.key == MacroIndicatorKey.NFP_CHANGE } }
    val fed = remember(bundle.indicators) { bundle.indicators.firstOrNull { it.key == MacroIndicatorKey.FED_RATE } }
    val tips = remember(bundle.indicators) { bundle.indicators.firstOrNull { it.key == MacroIndicatorKey.REAL_YIELD_10Y } }
    if (regime == null && cpi == null && nfp == null && fed == null) return

    DesktopCard(modifier = Modifier.clickable { onOpenMacro() }) {
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text("MACRO US & RÉGIME DE MARCHÉ (CPI • NFP • FOMC • COT)", style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold), color = mc.goldAccent)
                Text("Ouvrir Terminal Macro →", style = MaterialTheme.typography.labelSmall, color = mc.goldAccent)
            }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                regime?.let { r ->
                    val col = when (r.regime) {
                        MarketRegime.RISK_OFF -> mc.bullish
                        MarketRegime.RISK_ON -> mc.bearish
                        MarketRegime.MIXED -> mc.goldAccent
                    }
                    QuoteMiniPill("RÉGIME", r.regime.shortFr, col)
                }
                cpi?.let { QuoteMiniPill("CPI", String.format(Locale.US, "%.1f%%", it.currentValue), desktopBiasColor(it.goldBias)) }
                pce?.let { QuoteMiniPill("CORE PCE", String.format(Locale.US, "%.1f%%", it.currentValue), desktopBiasColor(it.goldBias)) }
                nfp?.let { QuoteMiniPill("NFP", String.format(Locale.US, "%+.0fk", it.currentValue), desktopBiasColor(it.goldBias)) }
                fed?.let {
                    val txt = it.secondaryValue?.let { low ->
                        String.format(Locale.US, "%.2f–%.2f%%", low, it.currentValue)
                    } ?: String.format(Locale.US, "%.2f%%", it.currentValue)
                    QuoteMiniPill("FOMC", txt, mc.goldAccent)
                }
                tips?.let { QuoteMiniPill("TIPS 10Y", String.format(Locale.US, "%.2f%%", it.currentValue), desktopBiasColor(it.goldBias)) }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun DesktopMacroView(
    state: DesktopUiState,
    onRefreshMacro: () -> Unit,
    onOpenNews: () -> Unit
) {
    val mc = LocalMarketColors.current
    val bundle = state.macroBundle
    val regime = remember(state.confluence, bundle.crossAssets) {
        MarketRegimeCalculator.evaluate(state.confluence, bundle.crossAssets)
    }
    val bankArticles = remember(state.articles) {
        state.articles.filter { BankResearchFilter.isInstitutionalOrBankReport(it) }.take(10)
    }

    BoxWithConstraints(Modifier.fillMaxSize()) {
        val isWide = maxWidth >= 1000.dp

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(18.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // Header
            item {
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(
                            "Terminal Macro & Positionnement",
                            style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold)
                        )
                        Text(
                            "Données réelles ultra-légères : FRED (cache 12h) • CFTC COT Or (24h) • Corrélations 30j (6h) • TradingView FX",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Button(
                        onClick = onRefreshMacro,
                        enabled = !state.isMacroRefreshing,
                        colors = ButtonDefaults.buttonColors(containerColor = mc.goldAccent, contentColor = MaterialTheme.colorScheme.onPrimary)
                    ) {
                        Text(if (state.isMacroRefreshing) "Mise à jour..." else "Actualiser Macro")
                    }
                }
            }

            // Market Regime Banner Card
            if (regime != null) {
                item {
                    val accent = when (regime.regime) {
                        MarketRegime.RISK_OFF -> mc.bullish
                        MarketRegime.RISK_ON -> mc.bearish
                        MarketRegime.MIXED -> mc.goldAccent
                    }
                    DesktopCard(borderColor = accent.copy(alpha = 0.55f)) {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                Text("RÉGIME DE MARCHÉ • ${regime.regime.labelFr}", style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold), color = accent)
                                Surface(shape = RoundedCornerShape(6.dp), color = accent.copy(alpha = 0.14f)) {
                                    Text(
                                        "Score ${if (regime.score >= 0) "+" else ""}${regime.score} / 100",
                                        style = MaterialTheme.typography.labelMedium.copy(fontFamily = MonoFontFamily, fontWeight = FontWeight.Bold),
                                        color = accent,
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                                    )
                                }
                            }
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                Text("Risk-Off (Refuge)", style = MaterialTheme.typography.labelSmall, color = mc.bullish)
                                Text("Risk-On (Actions)", style = MaterialTheme.typography.labelSmall, color = mc.bearish)
                            }
                            LinearProgressIndicator(
                                progress = { ((regime.score + 100) / 200f).coerceIn(0f, 1f) },
                                modifier = Modifier.fillMaxWidth().height(8.dp).clip(RoundedCornerShape(4.dp)),
                                color = accent,
                                trackColor = MaterialTheme.colorScheme.surfaceVariant
                            )
                            Text(regime.summaryFr, style = MaterialTheme.typography.bodySmall)
                            Text("Implication XAUUSD : ${regime.goldImplicationFr}", style = MaterialTheme.typography.labelMedium, color = mc.goldAccent)
                            if (regime.signals.isNotEmpty()) {
                                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                    regime.signals.forEach { sig ->
                                        Surface(shape = RoundedCornerShape(6.dp), color = MaterialTheme.colorScheme.surfaceVariant) {
                                            Text(sig, style = MaterialTheme.typography.labelSmall, modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp))
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // Main 2-column Macro Grid
            item {
                val leftCol: @Composable (Modifier) -> Unit = { mod ->
                    Column(mod, verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        // FRED Indicators Card
                        DesktopCard {
                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                    Text("INDICATEURS US (INFLATION, NFP, FOMC, TIPS)", style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold), color = mc.goldAccent)
                                    Text(
                                        bundle.indicatorsUpdatedAtMs.takeIf { it > 0L }?.let { "FRED • ${DesktopTimeFmt.clockHm(it)} EAT" } ?: "FRED",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                if (bundle.indicators.isEmpty()) {
                                    Text(
                                        "En attente des données officielles FRED (Inflation CPI, Core PCE, NFP, Chômage, FOMC, TIPS 10Y).",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                } else {
                                    bundle.indicators.forEachIndexed { idx, item ->
                                        if (idx > 0) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))
                                        val col = desktopBiasColor(item.goldBias)
                                        val valTxt = when (item.key) {
                                            MacroIndicatorKey.FED_RATE -> item.secondaryValue?.let { low ->
                                                String.format(Locale.US, "%.2f–%.2f%%", low, item.currentValue)
                                            } ?: String.format(Locale.US, "%.2f%%", item.currentValue)
                                            MacroIndicatorKey.NFP_CHANGE -> String.format(Locale.US, "%+.0f k", item.currentValue)
                                            else -> String.format(Locale.US, "%.2f%%", item.currentValue)
                                        }
                                        val prevTxt = item.previousValue?.let { p ->
                                            when (item.key) {
                                                MacroIndicatorKey.NFP_CHANGE -> String.format(Locale.US, "Préc %+.0f k", p)
                                                else -> String.format(Locale.US, "Préc %.2f%%", p)
                                            }
                                        }.orEmpty()
                                        Row(
                                            Modifier.fillMaxWidth().padding(vertical = 3.dp),
                                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                                Text(item.key.titleFr, style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.SemiBold))
                                                Text(
                                                    listOf(item.observationDate, prevTxt).filter { it.isNotBlank() }.joinToString(" • "),
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                                )
                                                Text(item.noteFr, style = MaterialTheme.typography.labelSmall, color = col)
                                            }
                                            if (item.history.size >= 3) {
                                                DesktopSparkline(
                                                    points = item.history,
                                                    strokeColor = if (item.goldBias == DirectionalBias.NEUTRE) mc.goldAccent else col,
                                                    modifier = Modifier.size(width = 72.dp, height = 28.dp)
                                                )
                                            }
                                            Column(horizontalAlignment = Alignment.End) {
                                                Text(valTxt, style = MaterialTheme.typography.titleSmall.copy(fontFamily = MonoFontFamily, fontWeight = FontWeight.Bold))
                                                BiasPill(item.goldBias)
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        // CFTC COT Gold Card
                        DesktopCard {
                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                    Text("POSITIONNEMENT COT OR (CFTC COMEX 088691)", style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold), color = mc.goldAccent)
                                    Text(bundle.cotGold?.latest?.reportDate?.let { "Rapport $it" } ?: "Hebdo", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                                val cot = bundle.cotGold
                                if (cot == null) {
                                    Text("Rapport hebdomadaire CFTC en attente de chargement.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                } else {
                                    val l = cot.latest
                                    Text(cot.sentimentLabelFr, style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.SemiBold), color = if (l.nonCommNet >= 0) mc.bullish else mc.bearish)
                                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                        Text(String.format(Locale.US, "Longs %,d (%.0f%%)", l.nonCommLong, l.nonCommLongRatioPct), style = MaterialTheme.typography.labelSmall.copy(fontFamily = MonoFontFamily), color = mc.bullish)
                                        Text(String.format(Locale.US, "Shorts %,d", l.nonCommShort), style = MaterialTheme.typography.labelSmall.copy(fontFamily = MonoFontFamily), color = mc.bearish)
                                    }
                                    LinearProgressIndicator(
                                        progress = { (l.nonCommLongRatioPct / 100.0).toFloat().coerceIn(0f, 1f) },
                                        modifier = Modifier.fillMaxWidth().height(9.dp).clip(RoundedCornerShape(4.dp)),
                                        color = mc.bullish,
                                        trackColor = mc.bearish.copy(alpha = 0.65f)
                                    )
                                    val ns = if (l.nonCommNet >= 0) "+" else ""
                                    val ds = cot.weeklyNetChange?.let { d ->
                                        val s = if (d >= 0) "+" else ""
                                        String.format(Locale.US, " (%s%,d / sem.)", s, d)
                                    }.orEmpty()
                                    KeyValueRow("Fonds spéculateurs (Net)", String.format(Locale.US, "%s%,d%s", ns, l.nonCommNet, ds), if (l.nonCommNet >= 0) mc.bullish else mc.bearish)
                                    KeyValueRow("Commerciaux / Hedgers (Net)", String.format(Locale.US, "%+,d", l.commNet))
                                    KeyValueRow("Petits traders (Net)", String.format(Locale.US, "%+,d", l.nonReptNet))
                                    KeyValueRow("Open Interest total", String.format(Locale.US, "%,d (Net %.1f%% OI)", l.openInterest, l.nonCommNetPctOi), mc.goldAccent)
                                }
                            }
                        }
                    }
                }

                val rightCol: @Composable (Modifier) -> Unit = { mod ->
                    Column(mod, verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        // G8 Currency Strength Meter
                        DesktopCard {
                            Column(verticalArrangement = Arrangement.spacedBy(7.dp)) {
                                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                    Text("FORCE DES DEVISES G8", style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold), color = mc.goldAccent)
                                    Text(bundle.currencyStrength?.let { "${it.pairsCount} paires USD" } ?: "FX", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                                val fx = bundle.currencyStrength
                                if (fx == null || fx.currencies.isEmpty()) {
                                    Text("Force relative des devises en attente.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                } else {
                                    fx.usdStrength?.let { usd ->
                                        val txt = when {
                                            usd.score >= 25.0 -> "USD dominant → vent contraire sur XAUUSD"
                                            usd.score <= -25.0 -> "USD faible → vent porteur pour XAUUSD"
                                            else -> "USD équilibré face au panier G8"
                                        }
                                        Text(txt, style = MaterialTheme.typography.labelSmall, color = mc.goldAccent)
                                    }
                                    fx.currencies.forEach { c ->
                                        val isUsd = c.code == "USD"
                                        val col = if (c.score >= 0) mc.bullish else mc.bearish
                                        val frac = (abs(c.score) / 100.0).toFloat().coerceIn(0.03f, 1f)
                                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                            Text(
                                                c.code,
                                                style = MaterialTheme.typography.labelMedium.copy(fontFamily = MonoFontFamily, fontWeight = if (isUsd) FontWeight.Bold else FontWeight.Medium),
                                                color = if (isUsd) mc.goldAccent else MaterialTheme.colorScheme.onSurface,
                                                modifier = Modifier.width(38.dp)
                                            )
                                            Box(Modifier.weight(1f).height(9.dp).clip(RoundedCornerShape(4.dp)).background(MaterialTheme.colorScheme.surfaceVariant)) {
                                                Box(Modifier.fillMaxWidth(frac).height(9.dp).clip(RoundedCornerShape(4.dp)).background(col))
                                            }
                                            Text(
                                                String.format(Locale.US, "%+.2f%%", c.rawChangePct),
                                                style = MaterialTheme.typography.labelSmall.copy(fontFamily = MonoFontFamily, fontWeight = FontWeight.SemiBold),
                                                color = col,
                                                modifier = Modifier.width(56.dp)
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        // Cross-Asset Overview
                        DesktopCard {
                            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Text("ASSET OVERVIEW MULTI-MARCHÉS", style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold), color = mc.goldAccent)
                                val cross = bundle.crossAssets
                                if (cross == null || cross.assets.isEmpty()) {
                                    Text("Instantané multi-actifs indisponible.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                } else {
                                    cross.assets.groupBy { it.group }.forEach { (grp, list) ->
                                        Text(grp.uppercase(Locale.FRANCE), style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold), color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 4.dp))
                                        list.forEach { a ->
                                            val col = if (a.changePercent >= 0) mc.bullish else mc.bearish
                                            val s = if (a.changePercent >= 0) "+" else ""
                                            KeyValueRow("${a.symbol} • ${a.label}", String.format(Locale.US, "%,.2f%s  (%s%.2f%%)", a.price, a.unit, s, a.changePercent), col)
                                        }
                                    }
                                }
                            }
                        }

                        // 30d Correlations
                        DesktopCard {
                            Column(verticalArrangement = Arrangement.spacedBy(7.dp)) {
                                Text("CORRÉLATIONS XAUUSD (30 JOURS • PEARSON r)", style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold), color = mc.goldAccent)
                                val corr = bundle.correlations
                                if (corr == null || corr.rows.isEmpty()) {
                                    Text("En attente (désactivé auto en mode Éco 4G : cliquez Actualiser Macro).", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                } else {
                                    corr.rows.forEach { r ->
                                        val col = when {
                                            r.coefficient <= -0.30 -> mc.bearish
                                            r.coefficient >= 0.30 -> mc.bullish
                                            else -> MaterialTheme.colorScheme.onSurfaceVariant
                                        }
                                        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                            KeyValueRow("${r.symbol} (${r.label})", String.format(Locale.US, "%+.2f (%dj)", r.coefficient, r.sampleDays), col)
                                            LinearProgressIndicator(
                                                progress = { abs(r.coefficient).toFloat().coerceIn(0.02f, 1f) },
                                                modifier = Modifier.fillMaxWidth().height(5.dp).clip(RoundedCornerShape(4.dp)),
                                                color = col,
                                                trackColor = MaterialTheme.colorScheme.surfaceVariant
                                            )
                                            Text(r.interpretationFr, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                if (isWide) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.Top) {
                        leftCol(Modifier.weight(1.1f))
                        rightCol(Modifier.weight(0.9f))
                    }
                } else {
                    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        leftCol(Modifier.fillMaxWidth())
                        rightCol(Modifier.fillMaxWidth())
                    }
                }
            }

            // Institutional / Bank Research Feed (0 extra bytes!)
            item {
                DesktopCard {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                            Text("RAPPORTS DE BANQUES & BANQUES CENTRALES (${bankArticles.size})", style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold), color = mc.goldAccent)
                            Text("Fil RSS →", style = MaterialTheme.typography.labelSmall, color = mc.goldAccent, modifier = Modifier.clickable { onOpenNews() })
                        }
                        if (bankArticles.isEmpty()) {
                            Text(
                                "Aucune dépêche institutionnelle (Goldman, JPMorgan, UBS, Fed, BCE, WGC) trouvée dans le flux actuel.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        } else {
                            bankArticles.forEachIndexed { idx, art ->
                                if (idx > 0) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                                val tag = BankResearchFilter.detectInstitutionTag(art) ?: art.sourceName
                                Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                                    Surface(shape = RoundedCornerShape(4.dp), color = mc.goldContainer) {
                                        Text(tag, style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold), color = mc.goldAccent, modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp))
                                    }
                                    Text(
                                        if (art.isAnalyzed) art.summaryFr else art.title,
                                        style = MaterialTheme.typography.bodySmall,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f)
                                    )
                                    BiasPill(art.bias)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun DesktopSparkline(
    points: List<MacroIndicatorPoint>,
    strokeColor: Color,
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier) {
        if (points.size < 2) return@Canvas
        val minV = points.minOf { it.value }
        val maxV = points.maxOf { it.value }
        val range = (maxV - minV).takeIf { it > 1e-6 } ?: 1.0
        val path = Path()
        val w = size.width
        val h = size.height
        points.forEachIndexed { idx, p ->
            val x = (idx.toFloat() / (points.size - 1).toFloat()) * w
            val y = h - ((((p.value - minV) / range).toFloat().coerceIn(0f, 1f)) * (h - 4f) + 2f)
            if (idx == 0) path.moveTo(x, y) else path.lineTo(x, y)
        }
        drawPath(path = path, color = strokeColor, style = Stroke(width = 2.5f, cap = StrokeCap.Round, join = StrokeJoin.Round))
        val lastY = h - ((((points.last().value - minV) / range).toFloat().coerceIn(0f, 1f)) * (h - 4f) + 2f)
        drawCircle(color = strokeColor, radius = 3.5f, center = Offset(w, lastY))
    }
}

@Composable
private fun desktopBiasColor(bias: DirectionalBias): Color {
    val mc = LocalMarketColors.current
    return when (bias) {
        DirectionalBias.HAUSSIER -> mc.bullish
        DirectionalBias.BAISSIER -> mc.bearish
        DirectionalBias.NEUTRE -> MaterialTheme.colorScheme.onSurfaceVariant
    }
}
