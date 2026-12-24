package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.TrendingDown
import androidx.compose.material.icons.automirrored.filled.TrendingFlat
import androidx.compose.material.icons.automirrored.filled.TrendingUp
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.ShowChart
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.model.DirectionalBias
import com.example.model.GoldSpotQuote
import com.example.model.KeyMarketLevels
import com.example.model.MacroConfluenceSnapshot
import com.example.model.MacroQuote
import com.example.model.SessionSynthesis
import com.example.ui.theme.LocalMarketColors
import java.util.Locale

import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.background
import androidx.compose.ui.draw.clip
import com.example.ui.theme.MonoFontFamily

@Composable
fun MacroConfluenceRow(
    confluence: MacroConfluenceSnapshot?,
    modifier: Modifier = Modifier
) {
    val marketColors = LocalMarketColors.current
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            MacroQuoteCard(
                quote = confluence?.dxy,
                fallbackSymbol = "DXY",
                fallbackLabel = "Dollar Index",
                inverseToGold = true,
                deadbandPct = 0.03,
                modifier = Modifier.weight(1f)
            )
            MacroQuoteCard(
                quote = confluence?.us10y,
                fallbackSymbol = "US10Y",
                fallbackLabel = "Taux US 10 ans",
                inverseToGold = true,
                deadbandPct = 0.03,
                modifier = Modifier.weight(1f)
            )
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            MacroQuoteCard(
                quote = confluence?.xagUsd,
                fallbackSymbol = "XAGUSD",
                fallbackLabel = "Argent Spot",
                inverseToGold = false,
                deadbandPct = 0.15,
                modifier = Modifier.weight(1f)
            )
            MacroQuoteCard(
                quote = confluence?.vix,
                fallbackSymbol = "VIX",
                fallbackLabel = "Indice volatilité",
                inverseToGold = false,
                deadbandPct = 0.8,
                modifier = Modifier.weight(1f)
            )
        }
        confluence?.goldSilverRatio?.let { ratio ->
            val ratioHint = when {
                ratio >= 88.0 -> "Or dominant"
                ratio <= 75.0 -> "Argent fort"
                else -> "Zone neutre"
            }
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("gold_silver_ratio_chip"),
                shape = RoundedCornerShape(8.dp),
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 7.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Ratio Or / Argent (Au/Ag)",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        text = "${String.format(Locale.US, "%.1f", ratio)}  •  $ratioHint",
                        style = MaterialTheme.typography.labelMedium.copy(
                            fontFamily = MonoFontFamily,
                            fontWeight = FontWeight.Bold
                        ),
                        color = marketColors.goldAccent
                    )
                }
            }
        }
    }
}

@Composable
private fun MacroQuoteCard(
    quote: MacroQuote?,
    fallbackSymbol: String,
    fallbackLabel: String,
    inverseToGold: Boolean,
    deadbandPct: Double,
    modifier: Modifier = Modifier
) {
    val marketColors = LocalMarketColors.current

    Surface(
        modifier = modifier,
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = quote?.symbol ?: fallbackSymbol,
                    style = MaterialTheme.typography.labelMedium,
                    color = marketColors.goldAccent
                )
                if (quote != null) {
                    val bullishForGold = if (inverseToGold) {
                        quote.changePercent < -deadbandPct
                    } else {
                        quote.changePercent > deadbandPct
                    }
                    val bearishForGold = if (inverseToGold) {
                        quote.changePercent > deadbandPct
                    } else {
                        quote.changePercent < -deadbandPct
                    }
                    val goldImpactColor = when {
                        bullishForGold -> marketColors.bullish
                        bearishForGold -> marketColors.bearish
                        else -> marketColors.neutral
                    }
                    val goldHint = when {
                        bullishForGold -> "↑ or"
                        bearishForGold -> "↓ or"
                        else -> "• or"
                    }
                    Text(
                        text = goldHint,
                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                        color = goldImpactColor
                    )
                }
            }

            if (quote != null) {
                val sign = if (quote.changePercent >= 0) "+" else ""
                val pctColor = if (quote.changePercent >= 0) marketColors.bullish else marketColors.bearish
                Row(
                    verticalAlignment = Alignment.Bottom,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = String.format(Locale.US, "%.2f%s", quote.value, quote.unitSuffix),
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = "$sign${String.format(Locale.US, "%.2f%%", quote.changePercent)}",
                        style = MaterialTheme.typography.labelSmall,
                        color = pctColor,
                        modifier = Modifier.padding(bottom = 1.dp)
                    )
                }
                Text(
                    text = quote.labelFr,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            } else {
                Text(
                    text = "—",
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(
                    text = "$fallbackLabel indisponible",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
fun KeyLevelsCard(
    levels: KeyMarketLevels?,
    goldQuote: GoldSpotQuote?,
    modifier: Modifier = Modifier
) {
    val marketColors = LocalMarketColors.current
    if (levels == null || !levels.hasAnyLevel) return

    val positionHint = goldQuote?.price?.let { spot ->
        when {
            levels.previousDayHigh != null && spot > levels.previousDayHigh ->
                "Spot au-dessus du PDH (biais cassure haussière)"
            levels.previousDayLow != null && spot < levels.previousDayLow ->
                "Spot sous le PDL (biais cassure baissière)"
            levels.asianRangeHigh != null && spot > levels.asianRangeHigh ->
                "Spot au-dessus du Range Asiatique"
            levels.asianRangeLow != null && spot < levels.asianRangeLow ->
                "Spot sous le Range Asiatique"
            levels.asianRangeHigh != null && levels.asianRangeLow != null ->
                "Spot à l'intérieur du Range Asiatique"
            else -> null
        }
    }

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .testTag("key_levels_card"),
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
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.ShowChart,
                        contentDescription = null,
                        tint = marketColors.goldAccent,
                        modifier = Modifier.size(16.dp)
                    )
                    Text(
                        text = "NIVEAUX CLÉS XAUUSD",
                        style = MaterialTheme.typography.labelMedium,
                        color = marketColors.goldAccent
                    )
                }
                Text(
                    text = if (levels.asianSessionComplete) "Session 17h NY" else "Asie en cours",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                LevelPill(
                    label = "PDH (Veille)",
                    value = levels.previousDayHigh,
                    accentColor = marketColors.bearish,
                    modifier = Modifier.weight(1f)
                )
                LevelPill(
                    label = "PDL (Veille)",
                    value = levels.previousDayLow,
                    accentColor = marketColors.bullish,
                    modifier = Modifier.weight(1f)
                )
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                LevelPill(
                    label = "Open Jour",
                    value = levels.todayOpen,
                    accentColor = marketColors.goldAccent,
                    modifier = Modifier.weight(1f)
                )
                val asiaText = if (levels.asianRangeHigh != null && levels.asianRangeLow != null) {
                    String.format(Locale.US, "%.1f – %.1f", levels.asianRangeLow, levels.asianRangeHigh)
                } else {
                    "N/D"
                }
                LevelCustomPill(
                    label = "Range Asie (03–10h EAT)",
                    valueText = asiaText,
                    accentColor = marketColors.neutral,
                    modifier = Modifier.weight(1f)
                )
            }

            levels.dailyPivots?.let { piv ->
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = "POINTS PIVOTS JOURNALIERS (CLASSIQUES)",
                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        PivotMiniCell("S2", piv.s2, marketColors.bullish, Modifier.weight(1f))
                        PivotMiniCell("S1", piv.s1, marketColors.bullish, Modifier.weight(1f))
                        PivotMiniCell("PP", piv.pp, marketColors.goldAccent, Modifier.weight(1f))
                        PivotMiniCell("R1", piv.r1, marketColors.bearish, Modifier.weight(1f))
                        PivotMiniCell("R2", piv.r2, marketColors.bearish, Modifier.weight(1f))
                    }
                }
            }

            val adr = levels.adrUsd
            val curRange = levels.todayRangeUsd
            val adrPct = levels.adrConsumedPercent
            if (adr != null && adr > 0.0 && curRange != null && adrPct != null) {
                val barColor = when {
                    adrPct >= 90 -> marketColors.bearish
                    adrPct >= 75 -> marketColors.goldAccent
                    else -> marketColors.bullish
                }
                val fraction = (adrPct / 100f).coerceIn(0f, 1f)
                Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "ADR (5j) : $${String.format(Locale.US, "%.1f", curRange)} / $${String.format(Locale.US, "%.1f", adr)}",
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontFamily = MonoFontFamily,
                                fontWeight = FontWeight.SemiBold
                            ),
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = "$adrPct% consommé",
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontWeight = FontWeight.Bold
                            ),
                            color = barColor
                        )
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(6.dp)
                            .clip(RoundedCornerShape(4.dp))
                            .background(MaterialTheme.colorScheme.surfaceVariant)
                    ) {
                        if (fraction > 0f) {
                            Spacer(
                                modifier = Modifier
                                    .fillMaxWidth(fraction)
                                    .fillMaxHeight()
                                    .background(barColor)
                            )
                        }
                    }
                    if (adrPct >= 90) {
                        Text(
                            text = "Amplitude journalière quasi épuisée — prudence sur les breakouts.",
                            style = MaterialTheme.typography.labelSmall,
                            color = marketColors.bearish
                        )
                    }
                }
            }

            if (positionHint != null) {
                Text(
                    text = positionHint,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
private fun PivotMiniCell(
    label: String,
    value: Double,
    accentColor: Color,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(6.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
        border = BorderStroke(1.dp, accentColor.copy(alpha = 0.32f))
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 4.dp, vertical = 6.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                color = accentColor
            )
            Text(
                text = String.format(Locale.US, "%.0f", value),
                style = MaterialTheme.typography.labelSmall.copy(
                    fontFamily = MonoFontFamily,
                    fontWeight = FontWeight.SemiBold
                ),
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1
            )
        }
    }
}

@Composable
private fun LevelPill(
    label: String,
    value: Double?,
    accentColor: Color,
    modifier: Modifier = Modifier
) {
    val formatted = value?.let { String.format(Locale.US, "$%.2f", it) } ?: "N/D"
    LevelCustomPill(label = label, valueText = formatted, accentColor = accentColor, modifier = modifier)
}

@Composable
private fun LevelCustomPill(
    label: String,
    valueText: String,
    accentColor: Color,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(8.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
        border = BorderStroke(1.dp, accentColor.copy(alpha = 0.28f))
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 7.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = valueText,
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
fun DualHorizonBiasSection(
    synthesis: SessionSynthesis,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        HorizonMiniCard(
            title = "SCALPING",
            timeframe = "M5–M15",
            bias = synthesis.scalpingBias,
            conviction = synthesis.scalpingConviction,
            brief = synthesis.scalpingBriefFr,
            isScalp = true,
            modifier = Modifier.weight(1f)
        )
        HorizonMiniCard(
            title = "DAY TRADING",
            timeframe = "H1–H4",
            bias = synthesis.intradayBias,
            conviction = synthesis.intradayConviction,
            brief = synthesis.intradayBriefFr,
            isScalp = false,
            modifier = Modifier.weight(1f)
        )
    }
}

@Composable
private fun HorizonMiniCard(
    title: String,
    timeframe: String,
    bias: DirectionalBias,
    conviction: Int,
    brief: String,
    isScalp: Boolean,
    modifier: Modifier = Modifier
) {
    val marketColors = LocalMarketColors.current
    val (biasColor, bgColor, icon) = when (bias) {
        DirectionalBias.HAUSSIER -> Triple(
            marketColors.bullish,
            marketColors.bullishContainer.copy(alpha = 0.72f),
            Icons.AutoMirrored.Filled.TrendingUp
        )
        DirectionalBias.BAISSIER -> Triple(
            marketColors.bearish,
            marketColors.bearishContainer.copy(alpha = 0.72f),
            Icons.AutoMirrored.Filled.TrendingDown
        )
        DirectionalBias.NEUTRE -> Triple(
            marketColors.neutral,
            marketColors.neutralContainer.copy(alpha = 0.72f),
            Icons.AutoMirrored.Filled.TrendingFlat
        )
    }

    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(10.dp),
        color = bgColor,
        border = BorderStroke(1.dp, biasColor.copy(alpha = 0.45f))
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 9.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    if (isScalp) {
                        Icon(
                            imageVector = Icons.Default.Bolt,
                            contentDescription = null,
                            tint = marketColors.goldAccent,
                            modifier = Modifier.size(13.dp)
                        )
                    }
                    Text(
                        text = title,
                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }
                Text(
                    text = timeframe,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = bias.labelFr,
                    tint = biasColor,
                    modifier = Modifier.size(15.dp)
                )
                Text(
                    text = "${bias.shortFr} • $conviction%",
                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                    color = biasColor
                )
            }
            if (brief.isNotBlank()) {
                Spacer(Modifier.height(1.dp))
                Text(
                    text = brief,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.9f),
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}
