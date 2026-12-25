package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CompareArrows
import androidx.compose.material.icons.filled.EventBusy
import androidx.compose.material.icons.filled.ShowChart
import androidx.compose.material.icons.filled.Straighten
import androidx.compose.material.icons.filled.VerifiedUser
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.model.DivergenceSeverity
import com.example.model.EconomicEvent
import com.example.model.EventImpact
import com.example.model.GoldH1Technicals
import com.example.model.GoldMarketStatus
import com.example.model.GoldSpotQuote
import com.example.model.GoldTechnicals
import com.example.model.H1TrendLabel
import com.example.model.KeyMarketLevels
import com.example.model.MacroDivergenceInsight
import com.example.model.UpcomingGoldHoliday
import com.example.ui.theme.LocalMarketColors
import com.example.ui.theme.MonoFontFamily
import java.util.Locale
import kotlin.math.abs

private enum class TrafficLightState { GREEN, AMBER, RED, UNKNOWN }

private data class TrafficLightItem(
    val label: String,
    val detail: String,
    val state: TrafficLightState
)

/**
 * #1 Pre-trade traffic-light checklist (0 extra bytes — 100% local real data).
 * Checks: Market open, Outside HIGH news ±15 min, Normal spread, ADR < 90%.
 */
@Composable
fun PreTradeChecklistCard(
    marketStatus: GoldMarketStatus,
    goldQuote: GoldSpotQuote?,
    calendarEvents: List<EconomicEvent>,
    levels: KeyMarketLevels?,
    modifier: Modifier = Modifier
) {
    val marketColors = LocalMarketColors.current
    val nowBucket = System.currentTimeMillis() / 30_000L

    val items = remember(marketStatus, goldQuote, calendarEvents, levels, nowBucket) {
        val nowMs = System.currentTimeMillis()

        // 1. Market status
        val marketItem = when {
            marketStatus.isClosed -> TrafficLightItem(
                label = "Marché",
                detail = "Fermé",
                state = TrafficLightState.RED
            )
            marketStatus.isEarlyCloseWarning -> TrafficLightItem(
                label = "Marché",
                detail = "Clôt. tôt",
                state = TrafficLightState.AMBER
            )
            else -> TrafficLightItem(
                label = "Marché",
                detail = "Ouvert",
                state = TrafficLightState.GREEN
            )
        }

        // 2. High-impact news window (±15 min)
        val imminentHigh = calendarEvents.firstOrNull { ev ->
            ev.impact == EventImpact.HIGH &&
                abs(ev.scheduledAtEpochMs - nowMs) <= 15 * 60_000L
        }
        val upcomingSoon = if (imminentHigh == null) {
            calendarEvents.firstOrNull { ev ->
                ev.impact == EventImpact.HIGH &&
                    ev.scheduledAtEpochMs > nowMs &&
                    ev.scheduledAtEpochMs - nowMs <= 45 * 60_000L
            }
        } else null
        val newsItem = when {
            imminentHigh != null -> TrafficLightItem(
                label = "News",
                detail = "±15m",
                state = TrafficLightState.RED
            )
            upcomingSoon != null -> TrafficLightItem(
                label = "News",
                detail = "Bientôt",
                state = TrafficLightState.AMBER
            )
            else -> TrafficLightItem(
                label = "News",
                detail = "Libre",
                state = TrafficLightState.GREEN
            )
        }

        // 3. Broker spread (Swissquote Bid/Ask)
        val spreadUsd = goldQuote?.spreadUsd
        val spreadItem = when {
            spreadUsd == null -> TrafficLightItem(
                label = "Spread",
                detail = "—",
                state = TrafficLightState.UNKNOWN
            )
            spreadUsd <= 0.50 -> TrafficLightItem(
                label = "Spread",
                detail = String.format(Locale.US, "%.2f$", spreadUsd),
                state = TrafficLightState.GREEN
            )
            spreadUsd <= 0.85 -> TrafficLightItem(
                label = "Spread",
                detail = String.format(Locale.US, "%.2f$", spreadUsd),
                state = TrafficLightState.AMBER
            )
            else -> TrafficLightItem(
                label = "Spread",
                detail = String.format(Locale.US, "%.2f$", spreadUsd),
                state = TrafficLightState.RED
            )
        }

        // 4. ADR 5j consumption
        val adrPct = levels?.adrConsumedPercent
        val adrItem = when {
            adrPct == null -> TrafficLightItem(
                label = "ADR 5j",
                detail = "—",
                state = TrafficLightState.UNKNOWN
            )
            adrPct < 75 -> TrafficLightItem(
                label = "ADR 5j",
                detail = "$adrPct%",
                state = TrafficLightState.GREEN
            )
            adrPct < 90 -> TrafficLightItem(
                label = "ADR 5j",
                detail = "$adrPct%",
                state = TrafficLightState.AMBER
            )
            else -> TrafficLightItem(
                label = "ADR 5j",
                detail = "$adrPct%",
                state = TrafficLightState.RED
            )
        }

        listOf(marketItem, newsItem, spreadItem, adrItem)
    }

    val hasRed = items.any { it.state == TrafficLightState.RED }
    val hasAmber = items.any { it.state == TrafficLightState.AMBER }
    val verdictText = when {
        hasRed -> "Prudence"
        hasAmber -> "Vigilance"
        else -> "Conditions OK"
    }
    val verdictColor = when {
        hasRed -> marketColors.bearish
        hasAmber -> marketColors.goldAccent
        else -> marketColors.bullish
    }

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .testTag("pre_trade_checklist_card"),
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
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
                        imageVector = Icons.Default.VerifiedUser,
                        contentDescription = null,
                        tint = verdictColor,
                        modifier = Modifier.size(16.dp)
                    )
                    Text(
                        text = "FEUX TRICOLORES PRÉ-TRADE",
                        style = MaterialTheme.typography.labelMedium,
                        color = marketColors.goldAccent
                    )
                }
                Text(
                    text = verdictText,
                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                    color = verdictColor
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                items.forEach { item ->
                    val dotColor = when (item.state) {
                        TrafficLightState.GREEN -> marketColors.bullish
                        TrafficLightState.AMBER -> marketColors.goldAccent
                        TrafficLightState.RED -> marketColors.bearish
                        TrafficLightState.UNKNOWN -> MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.45f)
                    }
                    val bgColor = when (item.state) {
                        TrafficLightState.GREEN -> marketColors.bullishContainer.copy(alpha = 0.45f)
                        TrafficLightState.AMBER -> marketColors.goldAccent.copy(alpha = 0.12f)
                        TrafficLightState.RED -> marketColors.bearishContainer.copy(alpha = 0.55f)
                        TrafficLightState.UNKNOWN -> MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f)
                    }
                    Surface(
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(8.dp),
                        color = bgColor,
                        border = BorderStroke(1.dp, dotColor.copy(alpha = 0.35f))
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 6.dp, vertical = 7.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(7.dp)
                                        .clip(CircleShape)
                                        .background(dotColor)
                                )
                                Text(
                                    text = item.label,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            Text(
                                text = item.detail,
                                style = MaterialTheme.typography.labelSmall.copy(
                                    fontFamily = MonoFontFamily,
                                    fontWeight = FontWeight.Bold,
                                    fontFeatureSettings = "tnum"
                                ),
                                color = dotColor,
                                maxLines = 1
                            )
                        }
                    }
                }
            }
        }
    }
}

/**
 * #2 Exact $ distances to PDH, PDL, PP, Asian H/L + nearest $50 psychological round numbers.
 */
@Composable
fun DistancesAndRoundNumbersCard(
    spot: Double?,
    levels: KeyMarketLevels?,
    modifier: Modifier = Modifier
) {
    val marketColors = LocalMarketColors.current
    val distances = remember(spot, levels) { GoldTechnicals.computeLevelDistances(spot, levels) }
    val rounds = remember(spot) { GoldTechnicals.computeRoundNumbers(spot, stepUsd = 50.0) }
    if (distances.isEmpty() && rounds == null) return

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .testTag("distances_round_numbers_card"),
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
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.Straighten,
                    contentDescription = null,
                    tint = marketColors.goldAccent,
                    modifier = Modifier.size(16.dp)
                )
                Text(
                    text = "DISTANCES & CHIFFRES RONDS ($50)",
                    style = MaterialTheme.typography.labelMedium,
                    color = marketColors.goldAccent
                )
            }

            if (rounds != null) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    RoundMagnetPill(
                        title = "Support rond",
                        price = rounds.lowerMajor,
                        deltaUsd = rounds.lowerDeltaUsd,
                        accent = marketColors.bullish,
                        modifier = Modifier.weight(1f)
                    )
                    RoundMagnetPill(
                        title = "Résistance ronde",
                        price = rounds.upperMajor,
                        deltaUsd = rounds.upperDeltaUsd,
                        accent = marketColors.bearish,
                        modifier = Modifier.weight(1f)
                    )
                }
            }

            if (distances.isNotEmpty()) {
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                distances.forEach { d ->
                    val sign = if (d.deltaUsd >= 0) "+" else ""
                    val color = if (d.deltaUsd >= 0) marketColors.bearish else marketColors.bullish
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = d.label,
                                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = String.format(Locale.US, "%,.2f $", d.price),
                                style = MaterialTheme.typography.labelSmall.copy(
                                    fontFamily = MonoFontFamily,
                                    fontFeatureSettings = "tnum"
                                ),
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Text(
                            text = "$sign${String.format(Locale.US, "%.2f $", d.deltaUsd)}",
                            style = MaterialTheme.typography.labelMedium.copy(
                                fontFamily = MonoFontFamily,
                                fontWeight = FontWeight.Bold,
                                fontFeatureSettings = "tnum"
                            ),
                            color = color
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun RoundMagnetPill(
    title: String,
    price: Double,
    deltaUsd: Double,
    accent: Color,
    modifier: Modifier = Modifier
) {
    val sign = if (deltaUsd >= 0) "+" else ""
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(8.dp),
        color = accent.copy(alpha = 0.08f),
        border = BorderStroke(1.dp, accent.copy(alpha = 0.30f))
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Text(
                text = String.format(Locale.US, "%,.0f $", price),
                style = MaterialTheme.typography.titleSmall.copy(
                    fontFamily = MonoFontFamily,
                    fontWeight = FontWeight.Bold,
                    fontFeatureSettings = "tnum"
                ),
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = "$sign${String.format(Locale.US, "%.2f $", deltaUsd)}",
                style = MaterialTheme.typography.labelSmall.copy(
                    fontFamily = MonoFontFamily,
                    fontWeight = FontWeight.Bold,
                    fontFeatureSettings = "tnum"
                ),
                color = accent
            )
        }
    }
}

/**
 * #3 Local Wilder RSI(14) & EMA(20/50) trend from real intraday bars.
 */
@Composable
fun H1TechnicalsCard(
    technicals: GoldH1Technicals?,
    modifier: Modifier = Modifier
) {
    if (technicals == null) return
    val marketColors = LocalMarketColors.current

    val rsi = technicals.rsi14
    val rsiColor = when {
        rsi == null -> MaterialTheme.colorScheme.onSurfaceVariant
        rsi >= 70.0 -> marketColors.bearish
        rsi <= 30.0 -> marketColors.bullish
        rsi >= 55.0 -> marketColors.bullish
        rsi <= 45.0 -> marketColors.bearish
        else -> marketColors.goldAccent
    }
    val trendColor = when (technicals.trend) {
        H1TrendLabel.HAUSSIER -> marketColors.bullish
        H1TrendLabel.BAISSIER -> marketColors.bearish
        H1TrendLabel.NEUTRE -> marketColors.goldAccent
    }

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .testTag("h1_technicals_card"),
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
                        text = "RSI(14) & EMA 20/50 LOCAL",
                        style = MaterialTheme.typography.labelMedium,
                        color = marketColors.goldAccent
                    )
                }
                Surface(
                    shape = RoundedCornerShape(6.dp),
                    color = trendColor.copy(alpha = 0.14f),
                    border = BorderStroke(1.dp, trendColor.copy(alpha = 0.45f))
                ) {
                    Text(
                        text = technicals.trend.labelFr,
                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                        color = trendColor,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                    )
                }
            }

            if (rsi != null) {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "RSI(14) : ${technicals.rsiZoneFr}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Text(
                            text = String.format(Locale.US, "%.1f", rsi),
                            style = MaterialTheme.typography.titleMedium.copy(
                                fontFamily = MonoFontFamily,
                                fontWeight = FontWeight.Bold,
                                fontFeatureSettings = "tnum"
                            ),
                            color = rsiColor
                        )
                    }
                    // Visual gauge 0..100
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(8.dp)
                            .clip(RoundedCornerShape(4.dp))
                            .background(MaterialTheme.colorScheme.surfaceVariant)
                    ) {
                        val fraction = (rsi / 100.0).toFloat().coerceIn(0.02f, 1f)
                        Box(
                            modifier = Modifier
                                .fillMaxWidth(fraction)
                                .height(8.dp)
                                .clip(RoundedCornerShape(4.dp))
                                .background(rsiColor)
                        )
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text("0 • Survendu (30)", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text("Surachat (70) • 100", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                EmaStatBox(
                    label = "EMA 20",
                    value = technicals.ema20,
                    modifier = Modifier.weight(1f)
                )
                EmaStatBox(
                    label = "EMA 50",
                    value = technicals.ema50,
                    modifier = Modifier.weight(1f)
                )
            }
            Text(
                text = "Calculé localement sur ${technicals.barCount} bougies intraday réelles (0 Ko extra).",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun EmaStatBox(
    label: String,
    value: Double?,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(8.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f)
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
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Text(
                text = value?.let { String.format(Locale.US, "%,.2f $", it) } ?: "—",
                style = MaterialTheme.typography.labelLarge.copy(
                    fontFamily = MonoFontFamily,
                    fontWeight = FontWeight.Bold,
                    fontFeatureSettings = "tnum"
                ),
                color = MaterialTheme.colorScheme.onSurface
            )
        }
    }
}

/**
 * #5 Gold vs DXY / XAGUSD / US10Y divergence detector card.
 */
@Composable
fun MacroDivergenceCard(
    insight: MacroDivergenceInsight?,
    modifier: Modifier = Modifier
) {
    if (insight == null) return
    val marketColors = LocalMarketColors.current
    val (accent, bg) = when (insight.severity) {
        DivergenceSeverity.DIVERGENCE -> marketColors.bearish to marketColors.bearishContainer.copy(alpha = 0.65f)
        DivergenceSeverity.WATCH -> marketColors.goldAccent to marketColors.goldAccent.copy(alpha = 0.12f)
        DivergenceSeverity.ALIGNED -> marketColors.bullish to marketColors.bullishContainer.copy(alpha = 0.45f)
    }

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .testTag("macro_divergence_card"),
        shape = MaterialTheme.shapes.medium,
        color = bg,
        border = BorderStroke(1.dp, accent.copy(alpha = 0.50f))
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.Top
        ) {
            Icon(
                imageVector = Icons.Default.CompareArrows,
                contentDescription = insight.titleFr,
                tint = accent,
                modifier = Modifier
                    .padding(top = 2.dp)
                    .size(18.dp)
            )
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = insight.titleFr,
                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                    color = accent
                )
                Text(
                    text = insight.detailFr,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurface
                )
            }
        }
    }
}

/**
 * #6 Upcoming Gold holidays & US early-close sessions (EAT Madagascar time).
 */
@Composable
fun UpcomingHolidaysCard(
    holidays: List<UpcomingGoldHoliday>,
    modifier: Modifier = Modifier
) {
    if (holidays.isEmpty()) return
    val marketColors = LocalMarketColors.current

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .testTag("upcoming_holidays_card"),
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
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.EventBusy,
                    contentDescription = null,
                    tint = marketColors.goldAccent,
                    modifier = Modifier.size(16.dp)
                )
                Text(
                    text = "PROCHAINS JOURS FÉRIÉS OR (XAUUSD)",
                    style = MaterialTheme.typography.labelMedium,
                    color = marketColors.goldAccent
                )
            }

            holidays.forEachIndexed { index, holiday ->
                val badgeColor = if (holiday.isFullClose) marketColors.bearish else marketColors.goldAccent
                val badgeText = if (holiday.isFullClose) "FERMÉ" else "TÔT"
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(1.dp)
                    ) {
                        Text(
                            text = "${holiday.nameFr} • ${holiday.dateLabelEat}",
                            style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.SemiBold),
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = holiday.hoursNoteFr,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Surface(
                        shape = RoundedCornerShape(6.dp),
                        color = badgeColor.copy(alpha = 0.14f),
                        border = BorderStroke(1.dp, badgeColor.copy(alpha = 0.45f))
                    ) {
                        Text(
                            text = badgeText,
                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                            color = badgeColor,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                        )
                    }
                }
                if (index < holidays.lastIndex) {
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                }
            }
        }
    }
}
