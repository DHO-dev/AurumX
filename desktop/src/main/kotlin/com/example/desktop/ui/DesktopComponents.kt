package com.example.desktop.ui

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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.onPointerEvent
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.desktop.ui.theme.LocalMarketColors
import com.example.desktop.ui.theme.MonoFontFamily
import com.example.model.DirectionalBias
import com.example.model.EconomicEvent
import com.example.model.EventImpact
import com.example.model.GoldMarketStatus
import com.example.model.GoldSpotQuote
import com.example.model.KeyMarketLevels
import com.example.model.TradingSessionHelper
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import kotlin.math.abs
import kotlin.math.roundToInt

object DesktopTimeFmt {
    private val eatTz = TimeZone.getTimeZone("Indian/Antananarivo")

    fun clockHm(ms: Long): String = SimpleDateFormat("HH:mm", Locale.FRANCE).apply { timeZone = eatTz }.format(Date(ms))
    fun clockHms(ms: Long): String = SimpleDateFormat("HH:mm:ss", Locale.FRANCE).apply { timeZone = eatTz }.format(Date(ms))
    fun dayHeader(ms: Long): String = SimpleDateFormat("EEEE d MMMM yyyy", Locale.FRANCE).apply { timeZone = eatTz }.format(Date(ms)).uppercase(Locale.FRANCE)
    fun dayKey(ms: Long): String = SimpleDateFormat("yyyy-MM-dd", Locale.US).apply { timeZone = eatTz }.format(Date(ms))
    fun dateTime(ms: Long): String = SimpleDateFormat("dd/MM HH:mm", Locale.FRANCE).apply { timeZone = eatTz }.format(Date(ms))
    fun shortHour(ms: Long): String = SimpleDateFormat("dd/MM HH'h'", Locale.FRANCE).apply { timeZone = eatTz }.format(Date(ms))
}

@Composable
fun DesktopCard(
    modifier: Modifier = Modifier,
    borderColor: Color = MaterialTheme.colorScheme.outlineVariant,
    containerColor: Color = MaterialTheme.colorScheme.surface,
    content: @Composable () -> Unit
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.medium,
        color = containerColor,
        border = BorderStroke(1.dp, borderColor)
    ) {
        Box(modifier = Modifier.padding(14.dp)) {
            content()
        }
    }
}

@Composable
fun BiasPill(bias: DirectionalBias, textOverride: String? = null) {
    val mc = LocalMarketColors.current
    val (fg, bg) = when (bias) {
        DirectionalBias.HAUSSIER -> mc.bullish to mc.bullishContainer
        DirectionalBias.BAISSIER -> mc.bearish to mc.bearishContainer
        DirectionalBias.NEUTRE -> mc.neutral to mc.neutralContainer
    }
    Surface(
        shape = RoundedCornerShape(6.dp),
        color = bg,
        border = BorderStroke(1.dp, fg.copy(alpha = 0.5f))
    ) {
        Text(
            text = textOverride ?: bias.shortFr,
            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
            color = fg,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
        )
    }
}

@Composable
fun DesktopMarketStatusBanner(status: GoldMarketStatus) {
    if (!status.isClosed && !status.isEarlyCloseWarning) return
    val mc = LocalMarketColors.current
    val accent = if (status.isClosed) mc.bearish else mc.goldAccent
    val bg = if (status.isClosed) mc.bearishContainer else mc.goldContainer

    DesktopCard(borderColor = accent.copy(alpha = 0.55f), containerColor = bg) {
        Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
            val title = when {
                status.isClosed && status.isHoliday -> "MARCHÉ OR FERMÉ • JOUR FÉRIÉ (${status.shortReasonFr.uppercase()})"
                status.isClosed -> "MARCHÉ OR FERMÉ • ${status.shortReasonFr.uppercase()}"
                else -> "JOUR FÉRIÉ US • ${status.shortReasonFr.uppercase()}"
            }
            Text(title, style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold), color = accent)
            Text(
                text = if (status.isClosed) "${status.detailFr} Analyse IA et collecte auto suspendues." else status.detailFr,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurface
            )
        }
    }
}

@Composable
fun DesktopNewsLockoutBanner(
    events: List<EconomicEvent>,
    nowMs: Long,
    isSniperActive: Boolean,
    onOpenCalendar: () -> Unit
) {
    val imminent = remember(events, nowMs / 1000L) {
        events.filter {
            it.impact == EventImpact.HIGH &&
                abs(it.scheduledAtEpochMs - nowMs) <= 15 * 60_000L
        }.minByOrNull { abs(it.scheduledAtEpochMs - nowMs) }
    } ?: return

    val mc = LocalMarketColors.current
    val delta = imminent.scheduledAtEpochMs - nowMs
    val stateLabel = when {
        imminent.actual.isNotBlank() -> "PUBLIÉ : ${imminent.actual}"
        delta > 0 -> "DANS ${TradingSessionHelper.formatCountdownWithSeconds(delta)}"
        else -> "PUBLICATION EN COURS${if (isSniperActive) " • SNIPER LIVE" else ""}"
    }
    val accent = if (delta <= 0 && imminent.actual.isBlank()) mc.bearish else mc.goldAccent
    val bg = if (delta <= 0 && imminent.actual.isBlank()) mc.bearishContainer else mc.goldContainer

    DesktopCard(
        modifier = Modifier.clickable { onOpenCalendar() },
        borderColor = accent.copy(alpha = 0.65f),
        containerColor = bg
    ) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = "ALERTE VOLATILITÉ MACRO • ${imminent.country} • $stateLabel",
                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                    color = accent
                )
                Text(
                    text = "${imminent.title} (${DesktopTimeFmt.clockHm(imminent.scheduledAtEpochMs)} EAT • Prév: ${imminent.forecast.ifBlank { "N/D" }})",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurface
                )
            }
            Text("Agenda →", style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold), color = accent)
        }
    }
}

@Composable
fun DesktopSessionTimelineBar(fractionalHourEat: Float, isClosed: Boolean) {
    val mc = LocalMarketColors.current
    val railBg = MaterialTheme.colorScheme.surfaceVariant
    // EAT hours mapped 0..24:
    // 00-01 NY (blue/amber), 01-03 Rollover (gray), 03-10 Asie (slate), 10-16 Londres (green), 16-20 Overlap (gold), 20-24 NY (green-light)
    val cAsia = Color(0xFF4F6D7A)
    val cLon = mc.bullish.copy(alpha = 0.75f)
    val cOvl = mc.goldAccent
    val cNy = Color(0xFF26A69A)
    val cRoll = mc.neutral.copy(alpha = 0.45f)
    val cClosed = mc.bearish

    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Canvas(Modifier.fillMaxWidth().height(12.dp)) {
            val w = size.width
            val h = 6.dp.toPx()
            val y = (size.height - h) / 2f
            drawRoundRect(railBg, Offset(0f, y), Size(w, h), CornerRadius(3.dp.toPx()))

            fun seg(startH: Float, endH: Float, col: Color) {
                val x0 = (startH / 24f) * w
                val x1 = (endH / 24f) * w
                drawRect(color = if (isClosed) col.copy(alpha = 0.25f) else col, topLeft = Offset(x0, y), size = Size((x1 - x0).coerceAtLeast(1f), h))
            }
            seg(0f, 1f, cNy)
            seg(1f, 3f, cRoll)
            seg(3f, 10f, cAsia)
            seg(10f, 16f, cLon)
            seg(16f, 20f, cOvl)
            seg(20f, 24f, cNy)

            val cx = ((fractionalHourEat.coerceIn(0f, 24f)) / 24f) * w
            drawCircle(color = if (isClosed) cClosed else mc.onSurfaceDotFallback(), radius = 5.5.dp.toPx(), center = Offset(cx, size.height / 2f))
            drawCircle(color = if (isClosed) cClosed else cOvl, radius = 3.dp.toPx(), center = Offset(cx, size.height / 2f))
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text("03h Asie", style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.sp), color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text("10h Londres", style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.sp), color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text("16h Overlap", style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.sp), color = mc.goldAccent)
            Text("20h NY", style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.sp), color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text("01h Roll", style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.sp), color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
fun DesktopRangeBar(
    lowLabel: String,
    highLabel: String,
    low: Double,
    high: Double,
    spot: Double,
    modifier: Modifier = Modifier
) {
    val mc = LocalMarketColors.current
    val span = (high - low).coerceAtLeast(0.01)
    val pos = ((spot - low) / span).toFloat().coerceIn(0f, 1f)
    val pct = (pos * 100f).roundToInt()
    val railColor = MaterialTheme.colorScheme.surfaceVariant
    val gradStart = mc.bullish
    val gradEnd = mc.bearish

    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(3.dp)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(lowLabel, style = MaterialTheme.typography.labelSmall.copy(fontFamily = MonoFontFamily), color = mc.bullish)
            Text("Position range : $pct%", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(highLabel, style = MaterialTheme.typography.labelSmall.copy(fontFamily = MonoFontFamily), color = mc.bearish)
        }
        Canvas(Modifier.fillMaxWidth().height(10.dp)) {
            val h = 5.dp.toPx()
            val y = (size.height - h) / 2f
            drawRoundRect(railColor, Offset(0f, y), Size(size.width, h), CornerRadius(3.dp.toPx()))
            drawRoundRect(
                brush = Brush.horizontalGradient(listOf(gradStart.copy(alpha = 0.7f), gradEnd.copy(alpha = 0.7f))),
                topLeft = Offset(0f, y),
                size = Size(size.width * pos, h),
                cornerRadius = CornerRadius(3.dp.toPx())
            )
            val mx = (size.width * pos).coerceIn(4f, size.width - 4f)
            drawCircle(color = mc.onSurfaceDotFallback(), radius = 4.5.dp.toPx(), center = Offset(mx, size.height / 2f))
            drawCircle(color = mc.goldAccent, radius = 2.5.dp.toPx(), center = Offset(mx, size.height / 2f))
        }
    }
}

private fun computeEmaSeries(values: List<Double>, period: Int): List<Double?> {
    if (values.size < period) return List(values.size) { null }
    val out = MutableList<Double?>(values.size) { null }
    val k = 2.0 / (period + 1.0)
    var ema = values.take(period).average()
    out[period - 1] = ema
    for (i in period until values.size) {
        ema = (values[i] - ema) * k + ema
        out[i] = ema
    }
    return out
}

@OptIn(ExperimentalComposeUiApi::class, ExperimentalLayoutApi::class)
@Composable
fun DesktopIntradayChart(levels: KeyMarketLevels, goldQuote: GoldSpotQuote?, hasRealChange: Boolean = true) {
    val mc = LocalMarketColors.current
    val bars = levels.intradayBars
    if (bars.size < 4) return

    var showCandles by remember { mutableStateOf(true) }
    var showEmas by remember { mutableStateOf(true) }
    var hoverIndex by remember { mutableStateOf<Int?>(null) }
    val textMeasurer = rememberTextMeasurer()

    val closes = remember(bars, goldQuote?.price) {
        bars.mapIndexed { idx, b ->
            if (idx == bars.lastIndex && goldQuote != null && goldQuote.price > 0.0) goldQuote.price else b.close
        }
    }
    val ema20 = remember(closes) { computeEmaSeries(closes, 20) }
    val ema50 = remember(closes) { computeEmaSeries(closes, 50) }

    val minLow = remember(bars, levels, goldQuote) {
        val candidates = bars.map { it.low } + listOfNotNull(levels.previousDayLow, levels.asianRangeLow, goldQuote?.price)
        val rawMin = candidates.minOrNull() ?: bars.first().close
        rawMin - ((candidates.maxOrNull() ?: rawMin) - rawMin).coerceAtLeast(1.0) * 0.04
    }
    val maxHigh = remember(bars, levels, goldQuote) {
        val candidates = bars.map { it.high } + listOfNotNull(levels.previousDayHigh, levels.asianRangeHigh, goldQuote?.price)
        val rawMax = candidates.maxOrNull() ?: bars.first().close
        rawMax + (rawMax - (candidates.minOrNull() ?: rawMax)).coerceAtLeast(1.0) * 0.04
    }
    val span = (maxHigh - minLow).coerceAtLeast(1.0)
    val lineColor = when {
        !hasRealChange -> mc.goldAccent
        (goldQuote?.changePercent ?: 0.0) >= 0 -> mc.bullish
        else -> mc.bearish
    }
    val refGreen = mc.bullish
    val refRed = mc.bearish
    val refGold = mc.goldAccent
    val refEma50 = Color(0xFF38BDF8)
    val refGray = mc.neutral
    val refGrid = MaterialTheme.colorScheme.outlineVariant
    val labelColor = MaterialTheme.colorScheme.onSurfaceVariant
    val crosshairColor = MaterialTheme.colorScheme.onSurface

    val axisTextStyle = remember(labelColor) {
        TextStyle(color = labelColor, fontSize = 10.sp, fontFamily = MonoFontFamily)
    }

    DesktopCard {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            FlowRow(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(
                    text = "GRAPHIQUE H1 XAUUSD (${bars.size} bougies)",
                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                    color = mc.goldAccent
                )
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                    ChartToggleChip("Bougies", showCandles) { showCandles = true }
                    ChartToggleChip("Ligne", !showCandles) { showCandles = false }
                    ChartToggleChip("EMA 20/50", showEmas) { showEmas = !showEmas }
                }
            }

            // Interactive Hover Crosshair Readout
            val activeIdx = hoverIndex?.coerceIn(0, bars.lastIndex)
            if (activeIdx != null) {
                val b = bars[activeIdx]
                val c = closes[activeIdx]
                val deltaSpot = goldQuote?.price?.let { c - it }
                val e20 = ema20.getOrNull(activeIdx)
                val e50 = ema50.getOrNull(activeIdx)
                Surface(
                    shape = RoundedCornerShape(6.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    FlowRow(
                        Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        Text("${DesktopTimeFmt.shortHour(b.timestampMs)} EAT", style = MaterialTheme.typography.labelSmall.copy(fontFamily = MonoFontFamily, fontWeight = FontWeight.Bold), color = mc.goldAccent)
                        Text(String.format(Locale.US, "C: %,.2f $", c), style = MaterialTheme.typography.labelSmall.copy(fontFamily = MonoFontFamily))
                        Text(String.format(Locale.US, "H: %,.2f", b.high), style = MaterialTheme.typography.labelSmall.copy(fontFamily = MonoFontFamily), color = mc.bullish)
                        Text(String.format(Locale.US, "L: %,.2f", b.low), style = MaterialTheme.typography.labelSmall.copy(fontFamily = MonoFontFamily), color = mc.bearish)
                        deltaSpot?.let { d ->
                            val sign = if (d >= 0) "+" else ""
                            Text(String.format(Locale.US, "Δ Spot: %s%.2f$", sign, d), style = MaterialTheme.typography.labelSmall.copy(fontFamily = MonoFontFamily), color = if (d >= 0) mc.bullish else mc.bearish)
                        }
                        e20?.let { Text(String.format(Locale.US, "EMA20: %,.2f", it), style = MaterialTheme.typography.labelSmall.copy(fontFamily = MonoFontFamily), color = refGold) }
                        e50?.let { Text(String.format(Locale.US, "EMA50: %,.2f", it), style = MaterialTheme.typography.labelSmall.copy(fontFamily = MonoFontFamily), color = refEma50) }
                    }
                }
            } else {
                Text(
                    text = String.format(Locale.US, "Plage H1 : %,.2f $ – %,.2f $  •  Survolez le graphique pour inspecter chaque bougie (EAT)", minLow, maxHigh),
                    style = MaterialTheme.typography.labelSmall.copy(fontFamily = MonoFontFamily),
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            Canvas(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(270.dp)
                    .onPointerEvent(PointerEventType.Move) { ev ->
                        val pos = ev.changes.firstOrNull()?.position ?: return@onPointerEvent
                        val rightPad = 70f
                        val padX = 8f
                        val usableW = (size.width - padX - rightPad).coerceAtLeast(1f)
                        val rel = ((pos.x - padX) / usableW).coerceIn(0f, 1f)
                        hoverIndex = (rel * (bars.size - 1)).roundToInt().coerceIn(0, bars.lastIndex)
                    }
                    .onPointerEvent(PointerEventType.Exit) {
                        hoverIndex = null
                    }
            ) {
                val padX = 8f
                val padTop = 10f
                val padBottom = 22f
                val rightAxisW = 70f
                val plotW = (size.width - padX - rightAxisW).coerceAtLeast(1f)
                val plotH = (size.height - padTop - padBottom).coerceAtLeast(1f)
                val plotRight = padX + plotW

                fun yFor(price: Double): Float = padTop + plotH - (((price - minLow) / span) * plotH).toFloat()
                fun xFor(idx: Int): Float = padX + (idx.toFloat() / (bars.size - 1).coerceAtLeast(1)) * plotW

                val dash = PathEffect.dashPathEffect(floatArrayOf(8f, 6f), 0f)
                val fineDash = PathEffect.dashPathEffect(floatArrayOf(4f, 4f), 0f)

                // Grid + Right Price Axis (5 ticks)
                listOf(0f, 0.25f, 0.5f, 0.75f, 1f).forEach { frac ->
                    val gy = padTop + plotH * frac
                    val priceAt = maxHigh - span * frac
                    drawLine(refGrid.copy(alpha = 0.45f), Offset(padX, gy), Offset(plotRight, gy), strokeWidth = 1f)
                    val label = String.format(Locale.US, "%.1f", priceAt)
                    val res = textMeasurer.measure(label, axisTextStyle)
                    drawText(res, topLeft = Offset(plotRight + 6f, (gy - res.size.height / 2f).coerceIn(0f, size.height - res.size.height)))
                }

                // Bottom Time Axis (EAT)
                val tickStep = maxOf(1, bars.size / 4)
                val tickIndices = (0 until bars.size step tickStep).toMutableList()
                if (tickIndices.lastOrNull() != bars.lastIndex) tickIndices.add(bars.lastIndex)
                tickIndices.forEach { idx ->
                    val tx = xFor(idx)
                    val lbl = DesktopTimeFmt.shortHour(bars[idx].timestampMs)
                    val res = textMeasurer.measure(lbl, axisTextStyle)
                    val left = (tx - res.size.width / 2f).coerceIn(0f, (plotRight - res.size.width).coerceAtLeast(0f))
                    drawText(res, topLeft = Offset(left, size.height - res.size.height - 2f))
                }

                // Key horizontal levels
                fun drawLevel(price: Double?, color: Color, tag: String) {
                    if (price == null || price < minLow || price > maxHigh) return
                    val y = yFor(price)
                    drawLine(color.copy(alpha = 0.65f), Offset(padX, y), Offset(plotRight, y), strokeWidth = 1.4f, pathEffect = dash)
                    val tagRes = textMeasurer.measure(tag, TextStyle(color = color, fontSize = 9.sp, fontWeight = FontWeight.Bold, fontFamily = MonoFontFamily))
                    drawText(tagRes, topLeft = Offset(padX + 4f, (y - tagRes.size.height - 1f).coerceAtLeast(padTop)))
                }
                drawLevel(levels.previousDayHigh, refRed, "PDH")
                drawLevel(levels.previousDayLow, refGreen, "PDL")
                drawLevel(levels.dailyPivots?.pp, refGray, "PP")
                drawLevel(levels.asianRangeHigh, Color(0xFF94A3B8), "Asie H")
                drawLevel(levels.asianRangeLow, Color(0xFF94A3B8), "Asie L")

                // Bars / Line
                if (showCandles) {
                    val bodyW = (plotW / bars.size.toFloat() * 0.56f).coerceIn(3f, 12f)
                    bars.forEachIndexed { idx, bar ->
                        val cx = xFor(idx)
                        val open = if (idx == 0) bar.close else closes[idx - 1]
                        val close = closes[idx]
                        val bull = close >= open
                        val col = if (bull) refGreen else refRed
                        drawLine(col, Offset(cx, yFor(bar.high)), Offset(cx, yFor(bar.low)), strokeWidth = 1.5f)
                        val topY = yFor(maxOf(open, close))
                        val botY = yFor(minOf(open, close))
                        val rectH = (botY - topY).coerceAtLeast(2f)
                        drawRect(col, topLeft = Offset(cx - bodyW / 2f, topY), size = Size(bodyW, rectH))
                    }
                } else {
                    val linePath = Path()
                    val areaPath = Path()
                    closes.forEachIndexed { idx, c ->
                        val x = xFor(idx)
                        val y = yFor(c)
                        if (idx == 0) {
                            linePath.moveTo(x, y)
                            areaPath.moveTo(x, padTop + plotH)
                            areaPath.lineTo(x, y)
                        } else {
                            linePath.lineTo(x, y)
                            areaPath.lineTo(x, y)
                        }
                    }
                    areaPath.lineTo(plotRight, padTop + plotH)
                    areaPath.close()
                    drawPath(
                        areaPath,
                        brush = Brush.verticalGradient(
                            colors = listOf(lineColor.copy(alpha = 0.24f), Color.Transparent),
                            startY = padTop,
                            endY = padTop + plotH
                        )
                    )
                    drawPath(linePath, color = lineColor, style = Stroke(width = 2.6f, cap = StrokeCap.Round))
                }

                // EMA overlays
                if (showEmas) {
                    fun drawEma(series: List<Double?>, color: Color) {
                        val p = Path()
                        var started = false
                        series.forEachIndexed { idx, v ->
                            if (v != null) {
                                val x = xFor(idx)
                                val y = yFor(v)
                                if (!started) { p.moveTo(x, y); started = true } else p.lineTo(x, y)
                            }
                        }
                        if (started) drawPath(p, color = color, style = Stroke(width = 1.8f, cap = StrokeCap.Round))
                    }
                    drawEma(ema20, refGold)
                    drawEma(ema50, refEma50)
                }

                // Live Spot Horizontal Line + Axis Pill
                val livePrice = goldQuote?.price ?: closes.last()
                val spotY = yFor(livePrice)
                drawLine(lineColor.copy(alpha = 0.8f), Offset(padX, spotY), Offset(plotRight, spotY), strokeWidth = 1.2f, pathEffect = fineDash)
                val pillTxt = String.format(Locale.US, "%.1f", livePrice)
                val pillRes = textMeasurer.measure(pillTxt, TextStyle(color = Color.Black, fontSize = 10.sp, fontWeight = FontWeight.Bold, fontFamily = MonoFontFamily))
                val pillTop = (spotY - pillRes.size.height / 2f - 2f).coerceIn(padTop, size.height - padBottom - pillRes.size.height - 4f)
                drawRoundRect(
                    color = lineColor,
                    topLeft = Offset(plotRight + 2f, pillTop),
                    size = Size(rightAxisW - 4f, pillRes.size.height + 4f),
                    cornerRadius = CornerRadius(4f)
                )
                drawText(pillRes, topLeft = Offset(plotRight + 6f, pillTop + 2f))

                // Interactive Crosshair
                activeIdx?.let { idx ->
                    val hx = xFor(idx)
                    val hy = yFor(closes[idx])
                    drawLine(crosshairColor.copy(alpha = 0.45f), Offset(hx, padTop), Offset(hx, padTop + plotH), strokeWidth = 1f, pathEffect = fineDash)
                    drawLine(crosshairColor.copy(alpha = 0.35f), Offset(padX, hy), Offset(plotRight, hy), strokeWidth = 1f, pathEffect = fineDash)
                    drawCircle(crosshairColor.copy(alpha = 0.25f), radius = 8f, center = Offset(hx, hy))
                    drawCircle(refGold, radius = 3.5f, center = Offset(hx, hy))
                }
            }

            FlowRow(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                LegendDot("PDH", mc.bearish)
                LegendDot("PDL", mc.bullish)
                LegendDot("Pivot PP", mc.neutral)
                if (showEmas) {
                    LegendDot("EMA 20", mc.goldAccent)
                    LegendDot("EMA 50", refEma50)
                }
                LegendDot("Spot", lineColor)
                Text("Source : ${levels.sourceName}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

@Composable
private fun ChartToggleChip(label: String, selected: Boolean, onClick: () -> Unit) {
    val mc = LocalMarketColors.current
    Surface(
        shape = RoundedCornerShape(6.dp),
        color = if (selected) mc.goldContainer else MaterialTheme.colorScheme.surfaceVariant,
        border = BorderStroke(1.dp, if (selected) mc.goldAccent else MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.clickable { onClick() }
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall.copy(fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium),
            color = if (selected) mc.goldAccent else MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
        )
    }
}

@Composable
private fun LegendDot(label: String, color: Color) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        Box(Modifier.size(8.dp).clip(CircleShape).background(color))
        Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
fun KeyValueRow(label: String, value: String, valueColor: Color = MaterialTheme.colorScheme.onSurface) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
        Text(label, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, style = MaterialTheme.typography.labelMedium.copy(fontFamily = MonoFontFamily, fontWeight = FontWeight.Bold), color = valueColor)
    }
}

@Composable
fun StatDivider() {
    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
}
