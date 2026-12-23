package com.example.ui.components

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Block
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.ShowChart
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.model.ConfluenceScore
import com.example.model.DirectionalBias
import com.example.model.EconomicEvent
import com.example.model.EventImpact
import com.example.model.GoldSpotQuote
import com.example.model.KeyMarketLevels
import com.example.model.TradingSessionHelper
import com.example.ui.theme.LocalMarketColors
import com.example.ui.theme.MonoFontFamily
import kotlinx.coroutines.delay
import java.util.Locale
import kotlin.math.roundToInt

/**
 * #7 Anti-Spike News Lockout Banner + #2 Sniper Post-News status indicator.
 * Computed 100% locally (0 extra network bytes).
 */
@Composable
fun NewsLockoutBanner(
    calendarEvents: List<EconomicEvent>,
    isSniperActive: Boolean,
    modifier: Modifier = Modifier
) {
    val marketColors = LocalMarketColors.current
    var nowMs by remember { mutableLongStateOf(System.currentTimeMillis()) }

    LaunchedEffect(Unit) {
        while (true) {
            val current = System.currentTimeMillis()
            nowMs = current
            delay((1_000L - (current % 1_000L)).coerceIn(100L, 1_000L))
        }
    }

    val lockoutMsBefore = 10 * 60_000L
    val lockoutMsAfter = 5 * 60_000L
    val cautionMsBefore = 30 * 60_000L

    val dangerEvent = remember(calendarEvents, nowMs / 5_000L) {
        calendarEvents.firstOrNull { ev ->
            ev.impact == EventImpact.HIGH &&
                nowMs in (ev.scheduledAtEpochMs - lockoutMsBefore)..(ev.scheduledAtEpochMs + lockoutMsAfter)
        }
    }
    val cautionEvent = if (dangerEvent == null) {
        remember(calendarEvents, nowMs / 5_000L) {
            calendarEvents.firstOrNull { ev ->
                ev.impact == EventImpact.HIGH &&
                    nowMs in (ev.scheduledAtEpochMs - cautionMsBefore) until (ev.scheduledAtEpochMs - lockoutMsBefore)
            }
        }
    } else null

    if (dangerEvent == null && cautionEvent == null) return

    val isDanger = dangerEvent != null
    val activeEvent = dangerEvent ?: cautionEvent!!
    val deltaMs = activeEvent.scheduledAtEpochMs - nowMs
    val accent = if (isDanger) marketColors.bearish else marketColors.warning
    val bgColor = if (isDanger) marketColors.bearishContainer else marketColors.warningContainer.copy(alpha = 0.7f)

    val pulseTransition = rememberInfiniteTransition(label = "lockoutPulse")
    val pulseAlpha by pulseTransition.animateFloat(
        initialValue = 1f,
        targetValue = 0.3f,
        animationSpec = infiniteRepeatable(tween(650), RepeatMode.Reverse),
        label = "lockoutAlpha"
    )

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .testTag("news_lockout_banner"),
        shape = MaterialTheme.shapes.medium,
        color = bgColor,
        border = BorderStroke(if (isDanger) 1.5.dp else 1.dp, accent.copy(alpha = if (isDanger) 0.85f else 0.45f))
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Icon(
                imageVector = if (isDanger) Icons.Default.Block else Icons.Default.WarningAmber,
                contentDescription = "Alerte volatilité",
                tint = accent,
                modifier = Modifier
                    .size(20.dp)
                    .alpha(if (isDanger) pulseAlpha else 1f)
            )
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = if (isDanger) "ZONE DE RISQUE • NE PAS SCALPER" else "VOLATILITÉ IMMINENTE",
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontWeight = FontWeight.Bold,
                            letterSpacing = 0.6.sp
                        ),
                        color = accent,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (isSniperActive) {
                        Surface(
                            shape = RoundedCornerShape(4.dp),
                            color = marketColors.bullishContainer,
                            border = BorderStroke(1.dp, marketColors.bullish.copy(alpha = 0.55f))
                        ) {
                            Text(
                                text = "SNIPER LIVE",
                                style = MaterialTheme.typography.labelSmall.copy(
                                    fontSize = 8.sp,
                                    fontWeight = FontWeight.Bold
                                ),
                                color = marketColors.bullish,
                                modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp)
                            )
                        }
                    }
                }
                val timingText = when {
                    deltaMs > 0L -> "dans ${TradingSessionHelper.formatCountdownWithSeconds(deltaMs)}"
                    else -> "publiée il y a ${TradingSessionHelper.formatCountdownWithSeconds(-deltaMs)}"
                }
                Text(
                    text = "${activeEvent.country} • ${activeEvent.title} (${TimeFormatters.formatClockTimeEat(activeEvent.scheduledAtEpochMs)}) — $timingText",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

/**
 * #1 Live Bid / Ask / Spread strip + #6 Data Freshness Indicator (0 extra bytes).
 */
@Composable
fun BidAskSpreadStrip(
    goldQuote: GoldSpotQuote,
    isMarketClosed: Boolean,
    modifier: Modifier = Modifier
) {
    val marketColors = LocalMarketColors.current
    var nowMs by remember { mutableLongStateOf(System.currentTimeMillis()) }

    LaunchedEffect(goldQuote.updatedAtEpochMs) {
        while (true) {
            nowMs = System.currentTimeMillis()
            delay(1_000L)
        }
    }

    val ageSec = ((nowMs - goldQuote.updatedAtEpochMs) / 1_000L).coerceAtLeast(0L)
    val freshnessColor = when {
        isMarketClosed -> marketColors.neutral
        ageSec <= 60L -> marketColors.bullish
        ageSec <= 180L -> marketColors.warning
        else -> marketColors.bearish
    }
    val freshnessLabel = when {
        isMarketClosed -> "Fermé"
        ageSec < 60L -> "il y a ${ageSec}s"
        else -> "Retard ${ageSec / 60}m"
    }

    val spreadUsd = goldQuote.spreadUsd
    val spreadPts = goldQuote.spreadPoints
    val spreadColor = when {
        spreadUsd == null -> MaterialTheme.colorScheme.onSurfaceVariant
        spreadUsd <= 0.35 -> marketColors.bullish
        spreadUsd <= 0.65 -> marketColors.warning
        else -> marketColors.bearish
    }

    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(8.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f))
            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(8.dp))
            .padding(horizontal = 10.dp, vertical = 6.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (goldQuote.bid != null && goldQuote.ask != null) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                MiniQuoteTag("BID", String.format(Locale.US, "%.2f", goldQuote.bid), marketColors.bearish)
                MiniQuoteTag("ASK", String.format(Locale.US, "%.2f", goldQuote.ask), marketColors.bullish)
                if (spreadUsd != null && spreadPts != null) {
                    val spreadTag = if (spreadUsd > 0.65) "ÉLARGI" else "SPREAD"
                    MiniQuoteTag(
                        spreadTag,
                        String.format(Locale.US, "$%.2f (%d)", spreadUsd, spreadPts),
                        spreadColor
                    )
                }
            }
        } else {
            Text(
                text = goldQuote.sourceName,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
        }

        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(6.dp)
                    .clip(CircleShape)
                    .background(freshnessColor)
            )
            Text(
                text = freshnessLabel,
                style = MaterialTheme.typography.labelSmall.copy(
                    fontSize = 9.5.sp,
                    fontWeight = FontWeight.Medium,
                    fontFeatureSettings = "tnum"
                ),
                color = freshnessColor,
                maxLines = 1
            )
        }
    }
}

@Composable
private fun MiniQuoteTag(label: String, value: String, valueColor: Color) {
    Column(verticalArrangement = Arrangement.spacedBy(1.dp)) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall.copy(fontSize = 7.5.sp, letterSpacing = 0.5.sp),
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Text(
            text = value,
            style = MaterialTheme.typography.labelSmall.copy(
                fontFamily = MonoFontFamily,
                fontSize = 10.sp,
                fontWeight = FontWeight.Bold,
                fontFeatureSettings = "tnum"
            ),
            color = valueColor,
            maxLines = 1
        )
    }
}

/**
 * #4 Pure local Mathematical Confluence Meter (0-100%, 0 AI quota, 0 extra network bytes).
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ConfluenceMeterCard(
    confluenceScore: ConfluenceScore?,
    modifier: Modifier = Modifier
) {
    if (confluenceScore == null) return
    val marketColors = LocalMarketColors.current
    val accent = when (confluenceScore.dominantBias) {
        DirectionalBias.HAUSSIER -> marketColors.bullish
        DirectionalBias.BAISSIER -> marketColors.bearish
        DirectionalBias.NEUTRE -> marketColors.neutral
    }

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .testTag("confluence_meter_card"),
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, accent.copy(alpha = 0.35f))
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(9.dp)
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
                        imageVector = Icons.Default.Speed,
                        contentDescription = null,
                        tint = accent,
                        modifier = Modifier.size(16.dp)
                    )
                    Text(
                        text = "CONFLUENCE LIVE",
                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                        color = accent
                    )
                }
                Text(
                    text = "${confluenceScore.alignedCount}/${confluenceScore.totalCount} • ${confluenceScore.scorePercent}%",
                    style = MaterialTheme.typography.labelLarge.copy(
                        fontFamily = MonoFontFamily,
                        fontFeatureSettings = "tnum"
                    ),
                    color = accent
                )
            }

            // Segmented precision bar
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(6.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.surfaceVariant)
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth(fraction = (confluenceScore.scorePercent / 100f).coerceIn(0.05f, 1f))
                        .height(6.dp)
                        .clip(CircleShape)
                        .background(accent)
                )
            }

            Text(
                text = confluenceScore.verdictFr,
                style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium),
                color = MaterialTheme.colorScheme.onSurface
            )

            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                confluenceScore.signals.forEach { sig ->
                    val sigColor = when (sig.bias) {
                        DirectionalBias.HAUSSIER -> marketColors.bullish
                        DirectionalBias.BAISSIER -> marketColors.bearish
                        DirectionalBias.NEUTRE -> marketColors.neutral
                    }
                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .background(sigColor.copy(alpha = if (marketColors.isDark) 0.14f else 0.10f))
                            .border(1.dp, sigColor.copy(alpha = 0.4f), RoundedCornerShape(6.dp))
                            .padding(horizontal = 7.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(5.dp)
                                .clip(CircleShape)
                                .background(sigColor)
                        )
                        Text(
                            text = "${sig.label} ${sig.valueLabel}",
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontSize = 9.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                fontFeatureSettings = "tnum"
                            ),
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                }
            }
        }
    }
}

/**
 * #3 Native Jetpack Compose Intraday XAUUSD Chart (0 extra libraries, 0 extra network bytes).
 * Reuses real hourly bars fetched with key levels and overlays PDH / PDL / Today Open.
 */
@Composable
fun IntradayGoldChartCard(
    levels: KeyMarketLevels?,
    goldQuote: GoldSpotQuote?,
    modifier: Modifier = Modifier
) {
    val bars = levels?.intradayBars.orEmpty()
    if (bars.size < 4) return

    val marketColors = LocalMarketColors.current
    var scrubbedIndex by remember { mutableIntStateOf(-1) }

    val latestPrice = goldQuote?.price ?: bars.last().close
    val openRef = levels?.todayOpen ?: bars.first().close
    val isPositive = latestPrice >= openRef
    val lineColor = if (isPositive) marketColors.bullish else marketColors.bearish
    val pdhColor = marketColors.bearish
    val pdlColor = marketColors.bullish
    val openColor = MaterialTheme.colorScheme.onSurfaceVariant
    val gridColor = MaterialTheme.colorScheme.outlineVariant
    val crosshairColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.5f)
    val knobCenterColor = MaterialTheme.colorScheme.onSurface

    val minBar = bars.minOf { it.low }
    val maxBar = bars.maxOf { it.high }
    val refPrices = buildList {
        add(minBar); add(maxBar); add(latestPrice)
        levels?.previousDayHigh?.let { add(it) }
        levels?.previousDayLow?.let { add(it) }
        levels?.todayOpen?.let { add(it) }
    }
    val rawMin = refPrices.minOrNull() ?: minBar
    val rawMax = refPrices.maxOrNull() ?: maxBar
    val pad = ((rawMax - rawMin) * 0.08).coerceAtLeast(1.0)
    val chartMin = rawMin - pad
    val chartMax = rawMax + pad
    val chartSpan = (chartMax - chartMin).coerceAtLeast(0.01)

    val selectedBar = if (scrubbedIndex in bars.indices) bars[scrubbedIndex] else null

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .testTag("intraday_gold_chart_card"),
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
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
                        imageVector = Icons.Default.ShowChart,
                        contentDescription = null,
                        tint = lineColor,
                        modifier = Modifier.size(16.dp)
                    )
                    Text(
                        text = "GRAPHIQUE XAUUSD H1 (36H)",
                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                        color = lineColor
                    )
                }
                if (selectedBar != null) {
                    Text(
                        text = "${String.format(Locale.US, "$%.2f", selectedBar.close)} • ${TimeFormatters.formatClockTimeEat(selectedBar.timestampMs)}",
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontFamily = MonoFontFamily,
                            fontWeight = FontWeight.Bold,
                            fontFeatureSettings = "tnum"
                        ),
                        color = MaterialTheme.colorScheme.onSurface
                    )
                } else {
                    Text(
                        text = "Glisser pour inspecter",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(148.dp)
                    .pointerInput(bars.size) {
                        detectTapGestures { offset ->
                            val frac = (offset.x / size.width.toFloat()).coerceIn(0f, 1f)
                            scrubbedIndex = (frac * (bars.size - 1)).roundToInt()
                        }
                    }
                    .pointerInput(bars.size) {
                        detectHorizontalDragGestures(
                            onDragEnd = { scrubbedIndex = -1 },
                            onDragCancel = { scrubbedIndex = -1 }
                        ) { change, _ ->
                            change.consume()
                            val frac = (change.position.x / size.width.toFloat()).coerceIn(0f, 1f)
                            scrubbedIndex = (frac * (bars.size - 1)).roundToInt()
                        }
                    }
            ) {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val w = size.width
                    val h = size.height
                    val rightLabelPad = 4.dp.toPx()
                    val plotW = w - rightLabelPad

                    fun yFor(price: Double): Float {
                        val norm = ((price - chartMin) / chartSpan).toFloat().coerceIn(0f, 1f)
                        return h * (1f - norm)
                    }

                    // Faint horizontal grid lines
                    for (g in 1..3) {
                        val gy = h * (g / 4f)
                        drawLine(
                            color = gridColor,
                            start = Offset(0f, gy),
                            end = Offset(plotW, gy),
                            strokeWidth = 1f
                        )
                    }

                    val dash = PathEffect.dashPathEffect(floatArrayOf(10f, 8f), 0f)
                    levels?.previousDayHigh?.let { pdh ->
                        val y = yFor(pdh)
                        drawLine(pdhColor.copy(alpha = 0.65f), Offset(0f, y), Offset(plotW, y), 1.6f, pathEffect = dash)
                    }
                    levels?.todayOpen?.let { open ->
                        val y = yFor(open)
                        drawLine(openColor.copy(alpha = 0.55f), Offset(0f, y), Offset(plotW, y), 1.4f, pathEffect = dash)
                    }
                    levels?.previousDayLow?.let { pdl ->
                        val y = yFor(pdl)
                        drawLine(pdlColor.copy(alpha = 0.65f), Offset(0f, y), Offset(plotW, y), 1.6f, pathEffect = dash)
                    }

                    // Price line + translucent gradient area
                    val linePath = Path()
                    val fillPath = Path()
                    bars.forEachIndexed { idx, bar ->
                        val x = if (bars.size == 1) plotW else (idx.toFloat() / (bars.size - 1)) * plotW
                        val y = yFor(bar.close)
                        if (idx == 0) {
                            linePath.moveTo(x, y)
                            fillPath.moveTo(x, h)
                            fillPath.lineTo(x, y)
                        } else {
                            linePath.lineTo(x, y)
                            fillPath.lineTo(x, y)
                        }
                    }
                    fillPath.lineTo(plotW, h)
                    fillPath.close()

                    drawPath(
                        path = fillPath,
                        brush = Brush.verticalGradient(
                            colors = listOf(lineColor.copy(alpha = 0.25f), Color.Transparent)
                        )
                    )
                    drawPath(
                        path = linePath,
                        color = lineColor,
                        style = Stroke(width = 3.2f, cap = StrokeCap.Round, join = StrokeJoin.Round)
                    )

                    // Live endpoint marker
                    val endY = yFor(bars.last().close)
                    drawCircle(lineColor.copy(alpha = 0.35f), radius = 10f, center = Offset(plotW, endY))
                    drawCircle(lineColor, radius = 4.5f, center = Offset(plotW, endY))

                    // Touch scrubber vertical crosshair
                    if (scrubbedIndex in bars.indices) {
                        val sx = (scrubbedIndex.toFloat() / (bars.size - 1)) * plotW
                        val sy = yFor(bars[scrubbedIndex].close)
                        drawLine(
                            color = crosshairColor,
                            start = Offset(sx, 0f),
                            end = Offset(sx, h),
                            strokeWidth = 1.5f
                        )
                        drawCircle(knobCenterColor, radius = 6f, center = Offset(sx, sy))
                        drawCircle(lineColor, radius = 3.5f, center = Offset(sx, sy))
                    }
                }
            }

            // Legend + Madagascar EAT time bounds
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                    ChartLegendDot("PDH", pdhColor)
                    ChartLegendDot("Open", openColor)
                    ChartLegendDot("PDL", pdlColor)
                }
                Text(
                    text = "${TimeFormatters.formatClockTime(bars.first().timestampMs)} → ${TimeFormatters.formatClockTimeEat(bars.last().timestampMs)}",
                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.sp, fontFeatureSettings = "tnum"),
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
private fun ChartLegendDot(label: String, color: Color) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(3.dp)) {
        Box(
            modifier = Modifier
                .width(8.dp)
                .height(2.dp)
                .background(color)
        )
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.sp),
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}
