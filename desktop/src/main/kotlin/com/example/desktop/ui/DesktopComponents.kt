package com.example.desktop.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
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
import androidx.compose.material3.HorizontalDivider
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
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.desktop.ui.theme.LocalMarketColors
import com.example.desktop.ui.theme.MonoFontFamily
import com.example.model.DirectionalBias
import com.example.model.GoldMarketStatus
import com.example.model.GoldSpotQuote
import com.example.model.KeyMarketLevels
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

object DesktopTimeFmt {
    private val eatTz = TimeZone.getTimeZone("Indian/Antananarivo")

    fun clockHm(ms: Long): String = SimpleDateFormat("HH:mm", Locale.FRANCE).apply { timeZone = eatTz }.format(Date(ms))
    fun clockHms(ms: Long): String = SimpleDateFormat("HH:mm:ss", Locale.FRANCE).apply { timeZone = eatTz }.format(Date(ms))
    fun dayHeader(ms: Long): String = SimpleDateFormat("EEEE d MMMM yyyy", Locale.FRANCE).apply { timeZone = eatTz }.format(Date(ms)).uppercase(Locale.FRANCE)
    fun dayKey(ms: Long): String = SimpleDateFormat("yyyy-MM-dd", Locale.US).apply { timeZone = eatTz }.format(Date(ms))
    fun dateTime(ms: Long): String = SimpleDateFormat("dd/MM HH:mm", Locale.FRANCE).apply { timeZone = eatTz }.format(Date(ms))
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
fun DesktopIntradayChart(levels: KeyMarketLevels, goldQuote: GoldSpotQuote?) {
    val mc = LocalMarketColors.current
    val bars = levels.intradayBars
    if (bars.size < 4) return

    val minLow = remember(bars, levels, goldQuote) {
        val candidates = bars.map { it.low } + listOfNotNull(levels.previousDayLow, levels.asianRangeLow, goldQuote?.price)
        candidates.minOrNull() ?: bars.first().close
    }
    val maxHigh = remember(bars, levels, goldQuote) {
        val candidates = bars.map { it.high } + listOfNotNull(levels.previousDayHigh, levels.asianRangeHigh, goldQuote?.price)
        candidates.maxOrNull() ?: bars.first().close
    }
    val span = (maxHigh - minLow).coerceAtLeast(1.0)
    val lineColor = if ((goldQuote?.changePercent ?: 0.0) >= 0) mc.bullish else mc.bearish
    val refGreen = mc.bullish
    val refRed = mc.bearish
    val refGray = mc.neutral
    val refGrid = MaterialTheme.colorScheme.outlineVariant

    DesktopCard {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text("GRAPHIQUE INTRADAY XAUUSD (${bars.size} bougies H1)", style = MaterialTheme.typography.labelMedium, color = mc.goldAccent)
                Text(
                    text = String.format(Locale.US, "%,.2f $ – %,.2f $", minLow, maxHigh),
                    style = MaterialTheme.typography.labelSmall.copy(fontFamily = MonoFontFamily),
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Canvas(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(220.dp)
            ) {
                val padX = 10f
                val padY = 10f
                val usableW = (size.width - padX * 2f).coerceAtLeast(1f)
                val usableH = (size.height - padY * 2f).coerceAtLeast(1f)
                fun yFor(price: Double): Float = padY + usableH - (((price - minLow) / span) * usableH).toFloat()
                val dash = PathEffect.dashPathEffect(floatArrayOf(8f, 6f), 0f)
                val fineDash = PathEffect.dashPathEffect(floatArrayOf(4f, 4f), 0f)

                // Subtle 3-line grid
                listOf(0.25f, 0.5f, 0.75f).forEach { frac ->
                    val gy = padY + usableH * frac
                    drawLine(refGrid.copy(alpha = 0.55f), Offset(padX, gy), Offset(size.width - padX, gy), strokeWidth = 1f)
                }

                levels.previousDayHigh?.let { pdh ->
                    val y = yFor(pdh)
                    drawLine(refRed.copy(alpha = 0.70f), Offset(padX, y), Offset(size.width - padX, y), strokeWidth = 1.5f, pathEffect = dash)
                }
                levels.previousDayLow?.let { pdl ->
                    val y = yFor(pdl)
                    drawLine(refGreen.copy(alpha = 0.70f), Offset(padX, y), Offset(size.width - padX, y), strokeWidth = 1.5f, pathEffect = dash)
                }
                levels.dailyPivots?.pp?.let { pp ->
                    val y = yFor(pp)
                    drawLine(refGray.copy(alpha = 0.65f), Offset(padX, y), Offset(size.width - padX, y), strokeWidth = 1.5f, pathEffect = dash)
                }
                goldQuote?.price?.let { spot ->
                    val y = yFor(spot)
                    drawLine(lineColor.copy(alpha = 0.45f), Offset(padX, y), Offset(size.width - padX, y), strokeWidth = 1.2f, pathEffect = fineDash)
                }

                val path = Path()
                bars.forEachIndexed { idx, bar ->
                    val x = padX + (idx.toFloat() / (bars.size - 1).coerceAtLeast(1)) * usableW
                    val y = yFor(bar.close)
                    if (idx == 0) path.moveTo(x, y) else path.lineTo(x, y)
                }
                drawPath(path = path, color = lineColor, style = Stroke(width = 2.8f, cap = StrokeCap.Round))

                val lastY = yFor(goldQuote?.price ?: bars.last().close)
                val endX = size.width - padX
                drawCircle(color = lineColor.copy(alpha = 0.28f), radius = 10f, center = Offset(endX, lastY))
                drawCircle(color = lineColor, radius = 4.5f, center = Offset(endX, lastY))
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically) {
                LegendDot("PDH", mc.bearish)
                LegendDot("PDL", mc.bullish)
                LegendDot("Pivot PP", mc.neutral)
                LegendDot("Spot", lineColor)
                Text("Source : ${levels.sourceName}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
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
