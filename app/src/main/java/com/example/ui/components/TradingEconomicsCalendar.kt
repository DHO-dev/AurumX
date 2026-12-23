package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.model.EconomicEvent
import com.example.model.EventImpact
import com.example.model.TradingSessionHelper
import com.example.ui.theme.LocalMarketColors
import com.example.ui.theme.MonoFontFamily
import java.util.Locale

private val COL_TIME_WIDTH = 46.dp
private val COL_ACTUAL_WIDTH = 48.dp
private val COL_PREV_WIDTH = 46.dp
private val COL_FCST_WIDTH = 46.dp

private const val LIVE_WINDOW_AFTER_MS = 5 * 60 * 1000L
private const val IMMINENT_WINDOW_MS = 15 * 60 * 1000L

@Composable
fun NextCatalystLiveBanner(
    event: EconomicEvent,
    nowMs: Long,
    modifier: Modifier = Modifier
) {
    val marketColors = LocalMarketColors.current
    val deltaMs = event.scheduledAtEpochMs - nowMs
    val isLiveNow = deltaMs in -LIVE_WINDOW_AFTER_MS..0L && event.actual.isBlank()
    val isImminent = deltaMs in 1L..IMMINENT_WINDOW_MS
    val isPublished = event.actual.isNotBlank()

    val accent = when {
        isLiveNow || isImminent -> marketColors.bearish
        isPublished -> marketColors.bullish
        event.impact == EventImpact.HIGH -> marketColors.bearish
        else -> marketColors.bullish
    }
    val pulseTransition = rememberInfiniteTransition(label = "catalystLivePulse")
    val pulseAlpha by pulseTransition.animateFloat(
        initialValue = 1f,
        targetValue = 0.28f,
        animationSpec = infiniteRepeatable(tween(700), RepeatMode.Reverse),
        label = "pulseAlpha"
    )

    val cardBrush = if (marketColors.isDark) {
        Brush.horizontalGradient(
            colors = listOf(
                accent.copy(alpha = if (isLiveNow || isImminent) 0.20f else 0.10f),
                MaterialTheme.colorScheme.surface
            )
        )
    } else {
        Brush.horizontalGradient(
            colors = listOf(MaterialTheme.colorScheme.surface, MaterialTheme.colorScheme.surface)
        )
    }

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .testTag("next_catalyst_live_banner"),
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(
            width = 1.dp,
            color = accent.copy(alpha = if (isLiveNow || isImminent) 0.72f else 0.42f)
        )
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(cardBrush)
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Top
            ) {
                Column(
                    modifier = Modifier.weight(1f).padding(end = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(7.dp)
                                .alpha(if (isLiveNow || isImminent) pulseAlpha else 1f)
                                .clip(CircleShape)
                                .background(accent)
                        )
                        Text(
                            text = when {
                                isLiveNow -> "PUBLICATION EN DIRECT"
                                isPublished -> "DERNIER CATALYSEUR PUBLIÉ"
                                else -> "PROCHAIN CATALYSEUR LIVE"
                            },
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontWeight = FontWeight.Bold,
                                letterSpacing = 0.7.sp
                            ),
                            color = accent
                        )
                    }

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        CountryBadge(code = event.country)
                        ImpactBars(impact = event.impact)
                        Text(
                            text = "${TimeFormatters.formatClockTimeEat(event.scheduledAtEpochMs)} • ${TimeFormatters.formatMadagascarDateShort(event.scheduledAtEpochMs)}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }

                    Text(
                        text = event.title,
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                // Live countdown digital readout box
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = accent.copy(alpha = if (marketColors.isDark) 0.16f else 0.12f),
                    border = BorderStroke(1.dp, accent.copy(alpha = 0.55f))
                ) {
                    Column(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Text(
                            text = when {
                                isLiveNow -> "LIVE"
                                isPublished -> "STATUT"
                                else -> "DANS"
                            },
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontSize = 8.5.sp,
                                fontWeight = FontWeight.Bold,
                                letterSpacing = 0.8.sp
                            ),
                            color = accent
                        )
                        Text(
                            text = when {
                                isLiveNow -> "EN COURS"
                                isPublished -> "PUBLIÉ"
                                else -> TradingSessionHelper.formatCountdownWithSeconds(deltaMs.coerceAtLeast(0L))
                            },
                            style = MaterialTheme.typography.labelLarge.copy(
                                fontFamily = MonoFontFamily,
                                fontWeight = FontWeight.Bold,
                                fontSize = 13.sp,
                                fontFeatureSettings = "tnum"
                            ),
                            color = if (isLiveNow || isImminent) accent else MaterialTheme.colorScheme.onSurface,
                            maxLines = 1
                        )
                    }
                }
            }

            // 3-column Trading Economics numeric strip
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                val actualColor = evaluateActualColorForXau(
                    actual = event.actual,
                    forecast = event.forecast,
                    title = event.title,
                    bullish = marketColors.bullish,
                    bearish = marketColors.bearish,
                    neutral = MaterialTheme.colorScheme.onSurface
                )
                HeroMetricCell(
                    label = "ACTUEL",
                    value = event.actual.ifBlank { "—" },
                    valueColor = if (event.actual.isBlank()) MaterialTheme.colorScheme.onSurfaceVariant else actualColor,
                    modifier = Modifier.weight(1f)
                )
                HeroMetricCell(
                    label = "PRÉCÉDENT",
                    value = event.previous.ifBlank { "—" },
                    valueColor = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f)
                )
                HeroMetricCell(
                    label = "PRÉVISION",
                    value = event.forecast.ifBlank { "—" },
                    valueColor = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.weight(1f)
                )
            }
        }
    }
}

@Composable
private fun HeroMetricCell(
    label: String,
    value: String,
    valueColor: Color,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(8.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 6.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall.copy(
                    fontSize = 8.5.sp,
                    letterSpacing = 0.6.sp
                ),
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Text(
                text = value,
                style = MaterialTheme.typography.labelLarge.copy(
                    fontFamily = MonoFontFamily,
                    fontWeight = FontWeight.Bold,
                    fontFeatureSettings = "tnum"
                ),
                color = valueColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
fun CalendarDayTableHeader(
    dayLabel: String,
    eventCount: Int,
    modifier: Modifier = Modifier
) {
    val marketColors = LocalMarketColors.current
    Column(
        modifier = modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.85f))
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 7.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "$dayLabel • EAT",
                style = MaterialTheme.typography.labelSmall.copy(
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 0.7.sp
                ),
                color = marketColors.goldAccent
            )
            Text(
                text = "$eventCount evt${if (eventCount > 1) "s" else ""}",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 5.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "HEURE",
                style = MaterialTheme.typography.labelSmall.copy(fontSize = 8.5.sp, fontWeight = FontWeight.Bold),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.width(COL_TIME_WIDTH)
            )
            Spacer(Modifier.width(6.dp))
            Text(
                text = "ÉVÉNEMENT XAU",
                style = MaterialTheme.typography.labelSmall.copy(fontSize = 8.5.sp, fontWeight = FontWeight.Bold),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.weight(1f)
            )
            Spacer(Modifier.width(4.dp))
            Text(
                text = "ACT.",
                style = MaterialTheme.typography.labelSmall.copy(fontSize = 8.5.sp, fontWeight = FontWeight.Bold),
                color = MaterialTheme.colorScheme.onSurface,
                textAlign = TextAlign.End,
                modifier = Modifier.width(COL_ACTUAL_WIDTH)
            )
            Spacer(Modifier.width(2.dp))
            Text(
                text = "PRÉC.",
                style = MaterialTheme.typography.labelSmall.copy(fontSize = 8.5.sp, fontWeight = FontWeight.Bold),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.End,
                modifier = Modifier.width(COL_PREV_WIDTH)
            )
            Spacer(Modifier.width(2.dp))
            Text(
                text = "PRÉV.",
                style = MaterialTheme.typography.labelSmall.copy(fontSize = 8.5.sp, fontWeight = FontWeight.Bold),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.End,
                modifier = Modifier.width(COL_FCST_WIDTH)
            )
        }
        HorizontalDivider(color = MaterialTheme.colorScheme.outline)
    }
}

@Composable
fun TradingEconomicsEventRow(
    event: EconomicEvent,
    nowMs: Long,
    isExpanded: Boolean,
    onToggleExpand: () -> Unit,
    modifier: Modifier = Modifier
) {
    val marketColors = LocalMarketColors.current
    val deltaMs = event.scheduledAtEpochMs - nowMs
    val isLiveNow = deltaMs in -LIVE_WINDOW_AFTER_MS..0L && event.actual.isBlank()
    val isImminent = deltaMs in 1L..IMMINENT_WINDOW_MS
    val isUpcoming = deltaMs > 0L
    val isPublished = event.actual.isNotBlank()

    val statusColor = when {
        isLiveNow || isImminent -> marketColors.bearish
        isPublished -> marketColors.bullish
        isUpcoming && deltaMs <= 6 * 3_600_000L -> marketColors.bullish
        else -> MaterialTheme.colorScheme.onSurfaceVariant
    }

    val actualColor = evaluateActualColorForXau(
        actual = event.actual,
        forecast = event.forecast,
        title = event.title,
        bullish = marketColors.bullish,
        bearish = marketColors.bearish,
        neutral = MaterialTheme.colorScheme.onSurface
    )

    val rowBg = when {
        isLiveNow -> marketColors.bearishContainer.copy(alpha = 0.35f)
        isImminent -> marketColors.bearishContainer.copy(alpha = 0.18f)
        isExpanded -> MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.42f)
        else -> Color.Transparent
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .background(rowBg)
            .clickable(onClick = onToggleExpand)
            .testTag("calendar_event_row_${event.id}")
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 9.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            // Madagascar Time + Impact Bars
            Column(
                modifier = Modifier.width(COL_TIME_WIDTH),
                verticalArrangement = Arrangement.spacedBy(3.dp)
            ) {
                Text(
                    text = TimeFormatters.formatClockTime(event.scheduledAtEpochMs),
                    style = MaterialTheme.typography.labelMedium.copy(
                        fontFamily = MonoFontFamily,
                        fontWeight = FontWeight.Bold,
                        fontFeatureSettings = "tnum"
                    ),
                    color = if (isLiveNow || isImminent) marketColors.bearish else MaterialTheme.colorScheme.onSurface,
                    maxLines = 1
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    ImpactBars(impact = event.impact)
                    Text(
                        text = "EAT",
                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 7.5.sp),
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            Spacer(Modifier.width(6.dp))

            // Event Title + Country + Live Countdown Pill
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(3.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    CountryBadge(code = event.country)
                    if (event.isAiAnalyzed && event.aiBias != null) {
                        val bColor = when (event.aiBias) {
                            com.example.model.DirectionalBias.HAUSSIER -> marketColors.bullish
                            com.example.model.DirectionalBias.BAISSIER -> marketColors.bearish
                            com.example.model.DirectionalBias.NEUTRE -> marketColors.neutral
                        }
                        Box(
                            modifier = Modifier
                                .size(6.dp)
                                .clip(CircleShape)
                                .background(bColor)
                        )
                    }
                    Icon(
                        imageVector = if (isExpanded) Icons.Default.KeyboardArrowUp else Icons.Default.KeyboardArrowDown,
                        contentDescription = if (isExpanded) "Réduire" else "Détails",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
                        modifier = Modifier.size(13.dp)
                    )
                }

                Text(
                    text = event.title,
                    style = MaterialTheme.typography.bodySmall.copy(
                        fontWeight = if (event.impact == EventImpact.HIGH) FontWeight.SemiBold else FontWeight.Medium,
                        lineHeight = 15.sp
                    ),
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = if (isExpanded) 4 else 2,
                    overflow = TextOverflow.Ellipsis
                )

                val countdownText = when {
                    isLiveNow -> "EN DIRECT"
                    isUpcoming && deltaMs <= 24 * 3_600_000L ->
                        "dans ${TradingSessionHelper.formatCountdownWithSeconds(deltaMs)}"
                    isUpcoming ->
                        "dans ${TradingSessionHelper.formatCountdown(deltaMs)}"
                    isPublished -> "Publié"
                    else -> "Terminé"
                }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    if (isLiveNow || isImminent || isPublished) {
                        Box(
                            modifier = Modifier
                                .size(5.dp)
                                .clip(CircleShape)
                                .background(statusColor)
                        )
                    }
                    Text(
                        text = countdownText,
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontSize = 9.5.sp,
                            fontWeight = if (isLiveNow || isImminent || isPublished) FontWeight.Bold else FontWeight.Medium,
                            fontFeatureSettings = "tnum"
                        ),
                        color = statusColor,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            Spacer(Modifier.width(4.dp))

            // Actuel
            Text(
                text = event.actual.ifBlank { "—" },
                style = MaterialTheme.typography.labelSmall.copy(
                    fontFamily = MonoFontFamily,
                    fontWeight = if (event.actual.isNotBlank()) FontWeight.Bold else FontWeight.Normal,
                    fontSize = 10.sp,
                    fontFeatureSettings = "tnum"
                ),
                color = if (event.actual.isBlank()) MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f) else actualColor,
                textAlign = TextAlign.End,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.width(COL_ACTUAL_WIDTH)
            )

            Spacer(Modifier.width(2.dp))

            // Précédent
            Text(
                text = event.previous.ifBlank { "—" },
                style = MaterialTheme.typography.labelSmall.copy(
                    fontFamily = MonoFontFamily,
                    fontSize = 9.5.sp,
                    fontFeatureSettings = "tnum"
                ),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.End,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.width(COL_PREV_WIDTH)
            )

            Spacer(Modifier.width(2.dp))

            // Prévision
            Text(
                text = event.forecast.ifBlank { "—" },
                style = MaterialTheme.typography.labelSmall.copy(
                    fontFamily = MonoFontFamily,
                    fontSize = 9.5.sp,
                    fontWeight = FontWeight.Medium,
                    fontFeatureSettings = "tnum"
                ),
                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.9f),
                textAlign = TextAlign.End,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.width(COL_FCST_WIDTH)
            )
        }

        AnimatedVisibility(visible = isExpanded) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 10.dp, end = 10.dp, bottom = 10.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    HeroMetricCell(
                        label = "ACTUEL",
                        value = event.actual.ifBlank { "En attente" },
                        valueColor = if (event.actual.isBlank()) MaterialTheme.colorScheme.onSurfaceVariant else actualColor,
                        modifier = Modifier.weight(1f)
                    )
                    HeroMetricCell(
                        label = "PRÉCÉDENT",
                        value = event.previous.ifBlank { "N/D" },
                        valueColor = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.weight(1f)
                    )
                    HeroMetricCell(
                        label = "PRÉVISION",
                        value = event.forecast.ifBlank { "N/D" },
                        valueColor = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.weight(1f)
                    )
                }

                if (event.isAiAnalyzed && (event.aiBias != null || event.aiSummaryFr.isNotBlank() || event.aiScenarioFr.isNotBlank())) {
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = MaterialTheme.colorScheme.surface,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(10.dp),
                            verticalArrangement = Arrangement.spacedBy(5.dp)
                        ) {
                            if (event.aiBias != null) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = "LECTURE IA XAUUSD",
                                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                        color = marketColors.goldAccent
                                    )
                                    BiasBadge(bias = event.aiBias, conviction = event.aiConviction)
                                }
                            }
                            if (event.aiSummaryFr.isNotBlank()) {
                                Text(
                                    text = event.aiSummaryFr,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                            }
                            if (event.aiScenarioFr.isNotBlank()) {
                                Text(
                                    text = "Scénario : ${event.aiScenarioFr}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = marketColors.goldAccent
                                )
                            }
                        }
                    }
                } else {
                    Text(
                        text = "Analyse IA disponible dès la prochaine synchronisation des annonces majeures.",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }
}

@Composable
private fun CountryBadge(code: String) {
    val marketColors = LocalMarketColors.current
    val isUsd = code.equals("USD", ignoreCase = true)
    Surface(
        shape = RoundedCornerShape(4.dp),
        color = if (isUsd) marketColors.bullishContainer else MaterialTheme.colorScheme.surfaceVariant,
        border = BorderStroke(
            width = 1.dp,
            color = if (isUsd) marketColors.bullish.copy(alpha = 0.45f) else MaterialTheme.colorScheme.outlineVariant
        )
    ) {
        Text(
            text = code.uppercase(Locale.US),
            style = MaterialTheme.typography.labelSmall.copy(
                fontSize = 8.5.sp,
                fontWeight = FontWeight.Bold
            ),
            color = if (isUsd) marketColors.bullish else MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 4.dp, vertical = 1.dp)
        )
    }
}

@Composable
private fun ImpactBars(impact: EventImpact) {
    val marketColors = LocalMarketColors.current
    val activeCount = when (impact) {
        EventImpact.HIGH -> 3
        EventImpact.MEDIUM -> 2
        EventImpact.LOW -> 1
    }
    val activeColor = when (impact) {
        EventImpact.HIGH -> marketColors.bearish
        EventImpact.MEDIUM -> marketColors.warning
        EventImpact.LOW -> marketColors.neutral
    }
    val inactiveColor = MaterialTheme.colorScheme.outline

    Row(
        horizontalArrangement = Arrangement.spacedBy(2.dp),
        verticalAlignment = Alignment.Bottom
    ) {
        for (bar in 1..3) {
            Box(
                modifier = Modifier
                    .width(3.dp)
                    .height((4 + bar * 3).dp)
                    .clip(RoundedCornerShape(1.dp))
                    .background(if (bar <= activeCount) activeColor else inactiveColor.copy(alpha = 0.5f))
            )
        }
    }
}

private fun parseNumericMacro(raw: String): Double? {
    val cleaned = raw.trim()
        .replace(",", "")
        .replace("%", "")
        .replace("$", "")
        .uppercase(Locale.US)
    if (cleaned.isBlank()) return null
    val multiplier = when {
        cleaned.endsWith("T") -> 1e12
        cleaned.endsWith("B") -> 1e9
        cleaned.endsWith("M") -> 1e6
        cleaned.endsWith("K") -> 1e3
        else -> 1.0
    }
    val numPart = cleaned.trimEnd('T', 'B', 'M', 'K', ' ')
    return numPart.toDoubleOrNull()?.times(multiplier)
}

/**
 * Colors Actual vs Forecast from XAUUSD perspective:
 * - Hawkish / stronger USD data => Red (bearish XAUUSD)
 * - Dovish / weaker USD data => Green (bullish XAUUSD)
 * - Inverse for unemployment / jobless claims (higher = weaker economy = bullish XAUUSD)
 */
private fun evaluateActualBiasForXau(
    actual: String,
    forecast: String,
    title: String
): com.example.model.DirectionalBias? {
    val a = parseNumericMacro(actual) ?: return null
    val f = parseNumericMacro(forecast) ?: return null
    if (a == f) return com.example.model.DirectionalBias.NEUTRE
    val isInverseMetric = title.contains("unemployment", ignoreCase = true) ||
        title.contains("jobless", ignoreCase = true) ||
        title.contains("claims", ignoreCase = true)
    return if (a > f) {
        if (isInverseMetric) com.example.model.DirectionalBias.HAUSSIER
        else com.example.model.DirectionalBias.BAISSIER
    } else {
        if (isInverseMetric) com.example.model.DirectionalBias.BAISSIER
        else com.example.model.DirectionalBias.HAUSSIER
    }
}

private fun evaluateActualColorForXau(
    actual: String,
    forecast: String,
    title: String,
    bullish: Color,
    bearish: Color,
    neutral: Color
): Color {
    return when (evaluateActualBiasForXau(actual, forecast, title)) {
        com.example.model.DirectionalBias.HAUSSIER -> bullish
        com.example.model.DirectionalBias.BAISSIER -> bearish
        com.example.model.DirectionalBias.NEUTRE, null -> neutral
    }
}

@Composable
fun MacroSurpriseHistoryCard(
    events: List<EconomicEvent>,
    modifier: Modifier = Modifier
) {
    val marketColors = LocalMarketColors.current
    val surprises = events
        .filter { it.actual.isNotBlank() && it.forecast.isNotBlank() }
        .sortedByDescending { it.scheduledAtEpochMs }
        .take(6)

    if (surprises.isEmpty()) return

    var bullCount = 0
    var bearCount = 0
    var inlineCount = 0
    surprises.forEach { ev ->
        when (evaluateActualBiasForXau(ev.actual, ev.forecast, ev.title)) {
            com.example.model.DirectionalBias.HAUSSIER -> bullCount++
            com.example.model.DirectionalBias.BAISSIER -> bearCount++
            else -> inlineCount++
        }
    }

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .testTag("macro_surprise_history_card"),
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
                Text(
                    text = "HISTORIQUE DES SURPRISES (ACTUEL VS PRÉVISION)",
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 0.6.sp
                    ),
                    color = marketColors.goldAccent
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                HeroMetricCell(
                    label = "HAUSSIER OR",
                    value = bullCount.toString(),
                    valueColor = marketColors.bullish,
                    modifier = Modifier.weight(1f)
                )
                HeroMetricCell(
                    label = "BAISSIER OR",
                    value = bearCount.toString(),
                    valueColor = marketColors.bearish,
                    modifier = Modifier.weight(1f)
                )
                HeroMetricCell(
                    label = "EN LIGNE",
                    value = inlineCount.toString(),
                    valueColor = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f)
                )
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

            surprises.forEachIndexed { index, ev ->
                val bias = evaluateActualBiasForXau(ev.actual, ev.forecast, ev.title)
                val verdictColor = when (bias) {
                    com.example.model.DirectionalBias.HAUSSIER -> marketColors.bullish
                    com.example.model.DirectionalBias.BAISSIER -> marketColors.bearish
                    else -> marketColors.neutral
                }
                val verdictText = when (bias) {
                    com.example.model.DirectionalBias.HAUSSIER -> "HAUSSIER OR"
                    com.example.model.DirectionalBias.BAISSIER -> "BAISSIER OR"
                    else -> "NEUTRE"
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .padding(end = 8.dp),
                        verticalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        Text(
                            text = "${ev.country} • ${ev.title}",
                            style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium),
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = TimeFormatters.formatFullDateTime(ev.scheduledAtEpochMs),
                            style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.5.sp),
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Column(horizontalAlignment = Alignment.End) {
                        Text(
                            text = "${ev.actual} vs ${ev.forecast}",
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontFamily = MonoFontFamily,
                                fontWeight = FontWeight.Bold,
                                fontFeatureSettings = "tnum"
                            ),
                            color = verdictColor
                        )
                        Text(
                            text = verdictText,
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontSize = 8.5.sp,
                                fontWeight = FontWeight.Bold
                            ),
                            color = verdictColor
                        )
                    }
                }
                if (index < surprises.lastIndex) {
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))
                }
            }
        }
    }
}

