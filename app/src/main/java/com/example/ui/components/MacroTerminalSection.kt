package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountBalance
import androidx.compose.material.icons.filled.BarChart
import androidx.compose.material.icons.filled.CompareArrows
import androidx.compose.material.icons.filled.Groups
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.Timeline
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.model.BankResearchFilter
import com.example.model.CorrelationSnapshot
import com.example.model.CotGoldReport
import com.example.model.CrossAssetSnapshot
import com.example.model.CurrencyStrengthSnapshot
import com.example.model.DirectionalBias
import com.example.model.MacroConfluenceSnapshot
import com.example.model.MacroIndicatorItem
import com.example.model.MacroIndicatorKey
import com.example.model.MacroIndicatorPoint
import com.example.model.MacroTerminalBundle
import com.example.model.MarketRegime
import com.example.model.MarketRegimeAssessment
import com.example.model.MarketRegimeCalculator
import com.example.model.NewsArticle
import com.example.ui.theme.LocalMarketColors
import com.example.ui.theme.MonoFontFamily
import java.util.Locale
import kotlin.math.abs

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun MacroQuickPulseStrip(
    bundle: MacroTerminalBundle,
    confluence: MacroConfluenceSnapshot?,
    onOpenMacroTerminal: () -> Unit,
    modifier: Modifier = Modifier
) {
    val mc = LocalMarketColors.current
    val regime = remember(confluence, bundle.crossAssets) {
        MarketRegimeCalculator.evaluate(confluence, bundle.crossAssets)
    }
    val cpi = remember(bundle.indicators) { bundle.indicators.firstOrNull { it.key == MacroIndicatorKey.CPI_YOY } }
    val nfp = remember(bundle.indicators) { bundle.indicators.firstOrNull { it.key == MacroIndicatorKey.NFP_CHANGE } }
    val fed = remember(bundle.indicators) { bundle.indicators.firstOrNull { it.key == MacroIndicatorKey.FED_RATE } }
    val tips = remember(bundle.indicators) { bundle.indicators.firstOrNull { it.key == MacroIndicatorKey.REAL_YIELD_10Y } }

    if (regime == null && cpi == null && nfp == null && fed == null) return

    Card(
        modifier = modifier
            .fillMaxWidth()
            .clickable { onOpenMacroTerminal() }
            .testTag("macro_quick_pulse_card"),
        shape = MaterialTheme.shapes.medium,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Public,
                        contentDescription = null,
                        tint = mc.goldAccent,
                        modifier = Modifier.size(16.dp)
                    )
                    Text(
                        text = "MACRO US & RÉGIME",
                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                        color = mc.goldAccent
                    )
                }
                Text(
                    text = "Terminal →",
                    style = MaterialTheme.typography.labelSmall,
                    color = mc.goldAccent
                )
            }
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                regime?.let { r ->
                    val col = when (r.regime) {
                        MarketRegime.RISK_OFF -> mc.bullish
                        MarketRegime.RISK_ON -> mc.bearish
                        MarketRegime.MIXED -> mc.goldAccent
                    }
                    QuickMetricPill("RÉGIME", r.regime.shortFr, col)
                }
                cpi?.let {
                    QuickMetricPill("CPI", String.format(Locale.US, "%.1f%%", it.currentValue), biasColor(it.goldBias))
                }
                nfp?.let {
                    QuickMetricPill("NFP", String.format(Locale.US, "%+.0fk", it.currentValue), biasColor(it.goldBias))
                }
                fed?.let {
                    val txt = it.secondaryValue?.let { low ->
                        String.format(Locale.US, "%.2f–%.2f%%", low, it.currentValue)
                    } ?: String.format(Locale.US, "%.2f%%", it.currentValue)
                    QuickMetricPill("FOMC", txt, mc.goldAccent)
                }
                tips?.let {
                    QuickMetricPill("TIPS 10Y", String.format(Locale.US, "%.2f%%", it.currentValue), biasColor(it.goldBias))
                }
            }
        }
    }
}

@Composable
fun MacroTerminalFullSection(
    bundle: MacroTerminalBundle,
    confluence: MacroConfluenceSnapshot?,
    articles: List<NewsArticle>,
    isRefreshing: Boolean,
    onRefreshMacro: () -> Unit,
    onOpenArticle: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val mc = LocalMarketColors.current
    val regime = remember(confluence, bundle.crossAssets) {
        MarketRegimeCalculator.evaluate(confluence, bundle.crossAssets)
    }
    val bankArticles = remember(articles) {
        articles.filter { BankResearchFilter.isInstitutionalOrBankReport(it) }.take(8)
    }

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Header strip with force refresh
        Surface(
            shape = MaterialTheme.shapes.small,
            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(Modifier.weight(1f)) {
                    Text(
                        text = "TERMINAL MACRO • ÉCO DATA",
                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                        color = mc.goldAccent
                    )
                    Text(
                        text = "FRED (12h) • CFTC COT (24h) • Corrélations (6h) • ~10 Ko/jour",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                if (isRefreshing) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(20.dp),
                        strokeWidth = 2.dp,
                        color = mc.goldAccent
                    )
                } else {
                    IconButton(
                        onClick = onRefreshMacro,
                        modifier = Modifier.testTag("refresh_macro_terminal_button")
                    ) {
                        Icon(
                            imageVector = Icons.Default.Refresh,
                            contentDescription = "Actualiser les données macro",
                            tint = mc.goldAccent
                        )
                    }
                }
            }
        }

        // 1. Market Regime Card
        if (regime != null) {
            MarketRegimeCard(regime)
        }

        // 2. Real US Macro Indicators (CPI, Core PCE, NFP, Unemployment, FOMC, TIPS 10Y, BEI 10Y, 10Y-2Y)
        MacroIndicatorsCard(bundle.indicators, bundle.indicatorsUpdatedAtMs)

        // 3. CFTC COT Gold Positioning
        CotGoldCard(bundle.cotGold)

        // 4. G8 Currency Strength
        CurrencyStrengthCard(bundle.currencyStrength)

        // 5. Cross-Asset Overview
        CrossAssetOverviewCard(bundle.crossAssets)

        // 6. 30-day XAUUSD Correlations
        CorrelationsCard(bundle.correlations)

        // 7. Bank Research & Central Banks Filter (0 extra bytes!)
        BankResearchCard(bankArticles, onOpenArticle)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun MarketRegimeCard(assessment: MarketRegimeAssessment) {
    val mc = LocalMarketColors.current
    val accent = when (assessment.regime) {
        MarketRegime.RISK_OFF -> mc.bullish
        MarketRegime.RISK_ON -> mc.bearish
        MarketRegime.MIXED -> mc.goldAccent
    }
    val progress = ((assessment.score + 100) / 200f).coerceIn(0f, 1f)

    MacroSectionCard(title = "RÉGIME DE MARCHÉ", icon = Icons.Default.Speed, borderColor = accent.copy(alpha = 0.45f)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = assessment.regime.labelFr,
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                color = accent
            )
            Surface(
                shape = RoundedCornerShape(6.dp),
                color = accent.copy(alpha = 0.14f)
            ) {
                Text(
                    text = "Score ${if (assessment.score >= 0) "+" else ""}${assessment.score}",
                    style = MaterialTheme.typography.labelSmall.copy(fontFamily = MonoFontFamily, fontWeight = FontWeight.Bold),
                    color = accent,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                )
            }
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text("Risk-Off (Refuge)", style = MaterialTheme.typography.labelSmall, color = mc.bullish)
            Text("Risk-On (Actions)", style = MaterialTheme.typography.labelSmall, color = mc.bearish)
        }
        LinearProgressIndicator(
            progress = { progress },
            modifier = Modifier
                .fillMaxWidth()
                .height(6.dp)
                .clip(RoundedCornerShape(4.dp)),
            color = accent,
            trackColor = MaterialTheme.colorScheme.surfaceVariant
        )
        Text(assessment.summaryFr, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurface)
        Text(
            text = "Impact Or : ${assessment.goldImplicationFr}",
            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Medium),
            color = mc.goldAccent
        )
        if (assessment.signals.isNotEmpty()) {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                assessment.signals.forEach { sig ->
                    Surface(
                        shape = RoundedCornerShape(6.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant
                    ) {
                        Text(
                            text = sig,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun MacroIndicatorsCard(items: List<MacroIndicatorItem>, updatedAtMs: Long) {
    val mc = LocalMarketColors.current
    MacroSectionCard(
        title = "INDICATEURS US • CPI, NFP, FOMC, TIPS",
        icon = Icons.Default.BarChart,
        trailing = if (updatedAtMs > 0L) "FRED • ${TimeFormatters.formatClockTimeEat(updatedAtMs)}" else "FRED"
    ) {
        if (items.isEmpty()) {
            Text(
                text = "Données officielles FRED en cours de chargement ou indisponibles hors connexion.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            return@MacroSectionCard
        }
        items.forEachIndexed { idx, item ->
            if (idx > 0) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))
            val color = biasColor(item.goldBias)
            val valText = when (item.key) {
                MacroIndicatorKey.FED_RATE -> item.secondaryValue?.let { low ->
                    String.format(Locale.US, "%.2f–%.2f%%", low, item.currentValue)
                } ?: String.format(Locale.US, "%.2f%%", item.currentValue)
                MacroIndicatorKey.NFP_CHANGE -> String.format(Locale.US, "%+.0f k", item.currentValue)
                else -> String.format(Locale.US, "%.2f%%", item.currentValue)
            }
            val prevText = item.previousValue?.let { prev ->
                when (item.key) {
                    MacroIndicatorKey.NFP_CHANGE -> String.format(Locale.US, "Préc %+.0f k", prev)
                    else -> String.format(Locale.US, "Préc %.2f%%", prev)
                }
            }.orEmpty()

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = item.key.titleFr,
                            style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.SemiBold),
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Text(
                        text = listOf(item.observationDate, prevText).filter { it.isNotBlank() }.joinToString(" • "),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        text = item.noteFr,
                        style = MaterialTheme.typography.labelSmall,
                        color = color,
                        maxLines = 2
                    )
                }
                if (item.history.size >= 3) {
                    MiniSparkline(
                        points = item.history,
                        strokeColor = if (item.goldBias == DirectionalBias.NEUTRE) mc.goldAccent else color,
                        modifier = Modifier.size(width = 56.dp, height = 26.dp)
                    )
                }
                Column(horizontalAlignment = Alignment.End) {
                    Text(
                        text = valText,
                        style = MaterialTheme.typography.titleSmall.copy(fontFamily = MonoFontFamily, fontWeight = FontWeight.Bold),
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Surface(
                        shape = RoundedCornerShape(4.dp),
                        color = color.copy(alpha = 0.14f)
                    ) {
                        Text(
                            text = item.goldBias.shortFr,
                            style = MaterialTheme.typography.labelSmall,
                            color = color,
                            modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun CotGoldCard(cot: CotGoldReport?) {
    val mc = LocalMarketColors.current
    MacroSectionCard(
        title = "POSITIONNEMENT COT OR (CFTC)",
        icon = Icons.Default.Groups,
        trailing = cot?.latest?.reportDate?.let { "Rapport $it" } ?: "COMEX"
    ) {
        if (cot == null) {
            Text(
                text = "Rapport hebdomadaire CFTC (088691) indisponible ou en attente de chargement.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            return@MacroSectionCard
        }
        val latest = cot.latest
        val longFrac = (latest.nonCommLongRatioPct / 100.0).toFloat().coerceIn(0f, 1f)
        Text(
            text = cot.sentimentLabelFr,
            style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.SemiBold),
            color = if (latest.nonCommNet >= 0) mc.bullish else mc.bearish
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                String.format(Locale.US, "Longs %,d (%.0f%%)", latest.nonCommLong, latest.nonCommLongRatioPct),
                style = MaterialTheme.typography.labelSmall.copy(fontFamily = MonoFontFamily),
                color = mc.bullish
            )
            Text(
                String.format(Locale.US, "Shorts %,d", latest.nonCommShort),
                style = MaterialTheme.typography.labelSmall.copy(fontFamily = MonoFontFamily),
                color = mc.bearish
            )
        }
        LinearProgressIndicator(
            progress = { longFrac },
            modifier = Modifier
                .fillMaxWidth()
                .height(8.dp)
                .clip(RoundedCornerShape(4.dp)),
            color = mc.bullish,
            trackColor = mc.bearish.copy(alpha = 0.65f)
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            val netSign = if (latest.nonCommNet >= 0) "+" else ""
            val chgStr = cot.weeklyNetChange?.let { d ->
                val ds = if (d >= 0) "+" else ""
                String.format(Locale.US, " (%s%,d sem.)", ds, d)
            }.orEmpty()
            Column {
                Text("Spéculateurs Nets", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(
                    String.format(Locale.US, "%s%,d%s", netSign, latest.nonCommNet, chgStr),
                    style = MaterialTheme.typography.labelMedium.copy(fontFamily = MonoFontFamily, fontWeight = FontWeight.Bold),
                    color = if (latest.nonCommNet >= 0) mc.bullish else mc.bearish
                )
            }
            Column(horizontalAlignment = Alignment.End) {
                Text("Open Interest", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(
                    String.format(Locale.US, "%,d (%.0f%% OI)", latest.openInterest, latest.nonCommNetPctOi),
                    style = MaterialTheme.typography.labelMedium.copy(fontFamily = MonoFontFamily, fontWeight = FontWeight.SemiBold),
                    color = MaterialTheme.colorScheme.onSurface
                )
            }
        }
        Text(
            text = String.format(
                Locale.US,
                "Commerciaux (Hedgers) : %+,d  •  Petits traders : %+,d",
                latest.commNet,
                latest.nonReptNet
            ),
            style = MaterialTheme.typography.labelSmall.copy(fontFamily = MonoFontFamily),
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
private fun CurrencyStrengthCard(fx: CurrencyStrengthSnapshot?) {
    val mc = LocalMarketColors.current
    MacroSectionCard(
        title = "FORCE DES DEVISES G8",
        icon = Icons.Default.Timeline,
        trailing = fx?.let { "${it.pairsCount} paires USD" } ?: "FX"
    ) {
        if (fx == null || fx.currencies.isEmpty()) {
            Text(
                text = "Force relative des devises en attente du flux TradingView FX.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            return@MacroSectionCard
        }
        fx.usdStrength?.let { usd ->
            val hint = when {
                usd.score >= 25.0 -> "USD dominant → pression baissière sur XAUUSD"
                usd.score <= -25.0 -> "USD faible → vent porteur pour XAUUSD"
                else -> "USD équilibré face au panier G8"
            }
            Text(hint, style = MaterialTheme.typography.labelSmall, color = mc.goldAccent)
        }
        fx.currencies.forEach { c ->
            val isUsd = c.code == "USD"
            val col = if (c.score >= 0) mc.bullish else mc.bearish
            val barFrac = (abs(c.score) / 100.0).toFloat().coerceIn(0.03f, 1f)
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = c.code,
                    style = MaterialTheme.typography.labelMedium.copy(
                        fontFamily = MonoFontFamily,
                        fontWeight = if (isUsd) FontWeight.Bold else FontWeight.Medium
                    ),
                    color = if (isUsd) mc.goldAccent else MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.size(width = 38.dp, height = 18.dp)
                )
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .height(8.dp)
                        .clip(RoundedCornerShape(4.dp))
                        .background(MaterialTheme.colorScheme.surfaceVariant)
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(barFrac)
                            .height(8.dp)
                            .clip(RoundedCornerShape(4.dp))
                            .background(col)
                    )
                }
                Text(
                    text = String.format(Locale.US, "%+.2f%%", c.rawChangePct),
                    style = MaterialTheme.typography.labelSmall.copy(fontFamily = MonoFontFamily, fontWeight = FontWeight.SemiBold),
                    color = col,
                    modifier = Modifier.size(width = 56.dp, height = 16.dp)
                )
            }
        }
    }
}

@Composable
private fun CrossAssetOverviewCard(cross: CrossAssetSnapshot?) {
    val mc = LocalMarketColors.current
    MacroSectionCard(title = "VUE CROSS-ASSET MARCHÉS", icon = Icons.Default.Public, trailing = cross?.sourceName ?: "") {
        if (cross == null || cross.assets.isEmpty()) {
            Text(
                text = "Instantané multi-actifs indisponible pour le moment.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            return@MacroSectionCard
        }
        val grouped = cross.assets.groupBy { it.group }
        grouped.forEach { (group, list) ->
            Text(
                text = group.uppercase(Locale.FRANCE),
                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                color = mc.goldAccent,
                modifier = Modifier.padding(top = 4.dp)
            )
            list.forEach { a ->
                val col = if (a.changePercent >= 0) mc.bullish else mc.bearish
                val sign = if (a.changePercent >= 0) "+" else ""
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        "${a.symbol} • ${a.label}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = String.format(
                            Locale.US,
                            "%,.2f%s  (%s%.2f%%)",
                            a.price,
                            a.unit,
                            sign,
                            a.changePercent
                        ),
                        style = MaterialTheme.typography.labelSmall.copy(fontFamily = MonoFontFamily, fontWeight = FontWeight.SemiBold),
                        color = col
                    )
                }
            }
        }
    }
}

@Composable
private fun CorrelationsCard(corr: CorrelationSnapshot?) {
    val mc = LocalMarketColors.current
    MacroSectionCard(
        title = "CORRÉLATIONS XAUUSD (30J)",
        icon = Icons.Default.CompareArrows,
        trailing = corr?.sourceName ?: "Pearson r"
    ) {
        if (corr == null || corr.rows.isEmpty()) {
            Text(
                text = "Corrélations 30 jours calculées en local (activées hors mode Éco 4G ou sur actualisation manuelle).",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            return@MacroSectionCard
        }
        corr.rows.forEach { row ->
            val col = when {
                row.coefficient <= -0.30 -> mc.bearish
                row.coefficient >= 0.30 -> mc.bullish
                else -> MaterialTheme.colorScheme.onSurfaceVariant
            }
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        "${row.symbol} (${row.label})",
                        style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.SemiBold),
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        String.format(Locale.US, "%+.2f  (%dj)", row.coefficient, row.sampleDays),
                        style = MaterialTheme.typography.labelSmall.copy(fontFamily = MonoFontFamily, fontWeight = FontWeight.Bold),
                        color = col
                    )
                }
                LinearProgressIndicator(
                    progress = { abs(row.coefficient).toFloat().coerceIn(0.02f, 1f) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(5.dp)
                        .clip(RoundedCornerShape(4.dp)),
                    color = col,
                    trackColor = MaterialTheme.colorScheme.surfaceVariant
                )
                Text(row.interpretationFr, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

@Composable
private fun BankResearchCard(articles: List<NewsArticle>, onOpenArticle: (String) -> Unit) {
    val mc = LocalMarketColors.current
    MacroSectionCard(
        title = "RAPPORTS BANQUES & BANQUES CENTRALES",
        icon = Icons.Default.AccountBalance,
        trailing = "${articles.size} dépêches (0 Ko)"
    ) {
        if (articles.isEmpty()) {
            Text(
                text = "Aucune note Goldman, JPMorgan, UBS, Fed ou BCE détectée dans les dernières dépêches.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            return@MacroSectionCard
        }
        articles.forEachIndexed { idx, article ->
            if (idx > 0) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
            val tag = BankResearchFilter.detectInstitutionTag(article) ?: article.sourceName
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { onOpenArticle(article.id) }
                    .padding(vertical = 6.dp),
                verticalArrangement = Arrangement.spacedBy(3.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Surface(
                        shape = RoundedCornerShape(4.dp),
                        color = mc.goldContainer
                    ) {
                        Text(
                            text = tag,
                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                            color = mc.goldAccent,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                        )
                    }
                    Text(
                        text = "${article.bias.shortFr} • ${TimeFormatters.formatClockTimeEat(article.publishedAtEpochMs)}",
                        style = MaterialTheme.typography.labelSmall,
                        color = biasColor(article.bias)
                    )
                }
                Text(
                    text = if (article.isAnalyzed) article.summaryFr else article.title,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
private fun MacroSectionCard(
    title: String,
    icon: ImageVector,
    trailing: String = "",
    borderColor: Color? = null,
    content: @Composable () -> Unit
) {
    val mc = LocalMarketColors.current
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.medium,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, borderColor ?: MaterialTheme.colorScheme.outlineVariant)
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(icon, contentDescription = null, tint = mc.goldAccent, modifier = Modifier.size(16.dp))
                    Text(
                        text = title,
                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                        color = mc.goldAccent,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                if (trailing.isNotBlank()) {
                    Text(
                        text = trailing,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            content()
        }
    }
}

@Composable
private fun QuickMetricPill(label: String, value: String, valueColor: Color) {
    Surface(
        shape = RoundedCornerShape(6.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.8f)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(5.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Text(
                text = value,
                style = MaterialTheme.typography.labelSmall.copy(fontFamily = MonoFontFamily, fontWeight = FontWeight.Bold),
                color = valueColor
            )
        }
    }
}

@Composable
private fun MiniSparkline(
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
            val normY = ((p.value - minV) / range).toFloat().coerceIn(0f, 1f)
            val y = h - (normY * (h - 4f) + 2f)
            if (idx == 0) path.moveTo(x, y) else path.lineTo(x, y)
        }
        drawPath(
            path = path,
            color = strokeColor,
            style = Stroke(width = 3f, cap = StrokeCap.Round, join = StrokeJoin.Round)
        )
        val last = points.last()
        val lastY = h - ((((last.value - minV) / range).toFloat().coerceIn(0f, 1f)) * (h - 4f) + 2f)
        drawCircle(color = strokeColor, radius = 4f, center = Offset(w, lastY))
    }
}

@Composable
private fun biasColor(bias: DirectionalBias): Color {
    val mc = LocalMarketColors.current
    return when (bias) {
        DirectionalBias.HAUSSIER -> mc.bullish
        DirectionalBias.BAISSIER -> mc.bearish
        DirectionalBias.NEUTRE -> MaterialTheme.colorScheme.onSurfaceVariant
    }
}
