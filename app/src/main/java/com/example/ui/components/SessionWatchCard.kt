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
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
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
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.model.EconomicEvent
import com.example.model.EventImpact
import com.example.model.ForexSessionType
import com.example.model.MadagascarClock
import com.example.model.TradingSessionHelper
import com.example.ui.theme.LocalMarketColors
import com.example.ui.theme.MonoFontFamily
import com.example.ui.theme.SessionAsiaActive
import com.example.ui.theme.SessionAsiaInactive
import com.example.ui.theme.SessionLondonActive
import com.example.ui.theme.SessionLondonInactive
import com.example.ui.theme.SessionNyActive
import com.example.ui.theme.SessionNyInactive
import com.example.ui.theme.SessionOverlapActive
import com.example.ui.theme.SessionOverlapInactive
import com.example.ui.theme.SessionRolloverActive
import com.example.ui.theme.SessionRolloverInactive
import kotlinx.coroutines.delay
import java.util.Locale
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

private data class WatchArcSpec(
    val type: ForexSessionType,
    val startHourMga: Float,
    val durationHours: Float,
    val activeColor: Color,
    val inactiveColor: Color
)

private val MADAGASCAR_WATCH_ARCS = listOf(
    WatchArcSpec(
        type = ForexSessionType.ROLLOVER,
        startHourMga = 1f,
        durationHours = 2f,
        activeColor = SessionRolloverActive,
        inactiveColor = SessionRolloverInactive
    ),
    WatchArcSpec(
        type = ForexSessionType.ASIE,
        startHourMga = 3f,
        durationHours = 7f,
        activeColor = SessionAsiaActive,
        inactiveColor = SessionAsiaInactive
    ),
    WatchArcSpec(
        type = ForexSessionType.LONDRES,
        startHourMga = 10f,
        durationHours = 6f,
        activeColor = SessionLondonActive,
        inactiveColor = SessionLondonInactive
    ),
    WatchArcSpec(
        type = ForexSessionType.LONDRES_NY,
        startHourMga = 16f,
        durationHours = 4f,
        activeColor = SessionOverlapActive,
        inactiveColor = SessionOverlapInactive
    ),
    WatchArcSpec(
        type = ForexSessionType.NEW_YORK,
        startHourMga = 20f,
        durationHours = 5f,
        activeColor = SessionNyActive,
        inactiveColor = SessionNyInactive
    )
)

@Composable
fun MadagascarSessionWatchCard(
    calendarEvents: List<EconomicEvent>,
    onOpenCalendar: () -> Unit,
    modifier: Modifier = Modifier
) {
    val marketColors = LocalMarketColors.current
    var nowMs by remember { mutableLongStateOf(System.currentTimeMillis()) }

    // Tick accurately on each second boundary for a smooth chronometer feel
    LaunchedEffect(Unit) {
        while (true) {
            val current = System.currentTimeMillis()
            nowMs = current
            val delayToNextSec = (1_000L - (current % 1_000L)).coerceIn(100L, 1_000L)
            delay(delayToNextSec)
        }
    }

    val clock = remember(nowMs) { TradingSessionHelper.madagascarClock(nowMs) }
    val session = remember(nowMs) { TradingSessionHelper.currentStatus(nowMs) }
    val dateShort = remember(nowMs / 60_000L) { TimeFormatters.formatMadagascarDateShort(nowMs) }
    val nextHighEvent = remember(calendarEvents, nowMs / 30_000L) {
        calendarEvents
            .filter { it.impact == EventImpact.HIGH && it.scheduledAtEpochMs >= nowMs - 60_000L }
            .minByOrNull { it.scheduledAtEpochMs }
    }

    val accentColor = when (session.type) {
        ForexSessionType.LONDRES_NY, ForexSessionType.LONDRES, ForexSessionType.NEW_YORK -> marketColors.bullish
        ForexSessionType.ROLLOVER, ForexSessionType.FERME -> marketColors.bearish
        ForexSessionType.ASIE -> marketColors.neutral
    }

    val badgeContainerColor = when (session.type) {
        ForexSessionType.LONDRES_NY, ForexSessionType.LONDRES, ForexSessionType.NEW_YORK -> marketColors.bullishContainer
        ForexSessionType.ROLLOVER, ForexSessionType.FERME -> marketColors.bearishContainer
        ForexSessionType.ASIE -> marketColors.neutralContainer
    }

    val pulseTransition = rememberInfiniteTransition(label = "liveWatchPulse")
    val pulseAlpha by pulseTransition.animateFloat(
        initialValue = 1f,
        targetValue = 0.25f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 900),
            repeatMode = RepeatMode.Reverse
        ),
        label = "pulseAlpha"
    )

    val cardBrush = if (marketColors.isDark) {
        Brush.radialGradient(
            colors = listOf(
                accentColor.copy(alpha = 0.11f),
                MaterialTheme.colorScheme.surface
            ),
            radius = 520f
        )
    } else {
        Brush.verticalGradient(
            colors = listOf(
                MaterialTheme.colorScheme.surface,
                MaterialTheme.colorScheme.surface
            )
        )
    }

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .testTag("madagascar_session_watch_card"),
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(
            width = 1.dp,
            color = if (session.type == ForexSessionType.LONDRES_NY) {
                accentColor.copy(alpha = 0.55f)
            } else {
                MaterialTheme.colorScheme.outline
            }
        )
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(cardBrush)
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // Header row: Live Madagascar badge + date
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(7.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(8.dp)
                            .alpha(if (session.type == ForexSessionType.FERME) 1f else pulseAlpha)
                            .clip(CircleShape)
                            .background(accentColor)
                    )
                    Text(
                        text = "MONTRE DE SESSION • MADAGASCAR",
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontWeight = FontWeight.Bold,
                            letterSpacing = 0.8.sp
                        ),
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }
                Surface(
                    shape = RoundedCornerShape(6.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                ) {
                    Text(
                        text = dateShort,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp)
                    )
                }
            }

            // Main watch + live session telemetry panel
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(14.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                SessionRadialWatch(
                    clock = clock,
                    activeType = session.type,
                    accentColor = accentColor,
                    isMarketClosed = session.type == ForexSessionType.FERME,
                    modifier = Modifier.size(144.dp)
                )

                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(7.dp)
                ) {
                    Text(
                        text = "SESSION ACTIVE",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )

                    Text(
                        text = session.type.labelFr,
                        style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Bold),
                        color = accentColor,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )

                    val badgeText = when {
                        session.type == ForexSessionType.FERME && !session.closureReasonFr.isNullOrBlank() ->
                            session.closureReasonFr.uppercase(Locale.FRANCE)
                        session.isHoliday && !session.closureReasonFr.isNullOrBlank() ->
                            session.closureReasonFr.uppercase(Locale.FRANCE)
                        else -> session.type.volatilityLabelFr.uppercase(Locale.FRANCE)
                    }
                    Surface(
                        shape = RoundedCornerShape(7.dp),
                        color = badgeContainerColor,
                        border = BorderStroke(1.dp, accentColor.copy(alpha = 0.4f))
                    ) {
                        Text(
                            text = badgeText,
                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                            color = accentColor,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Schedule,
                            contentDescription = "Plage horaire Madagascar",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(14.dp)
                        )
                        Text(
                            text = if (session.type == ForexSessionType.FERME) {
                                "IA & collecte en pause"
                            } else {
                                session.type.hoursLabelFr
                            },
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }

                    Column(verticalArrangement = Arrangement.spacedBy(1.dp)) {
                        Text(
                            text = if (session.type == ForexSessionType.FERME) {
                                "Réouverture estimée :"
                            } else {
                                "Suivante : ${session.nextSessionLabelFr}"
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = "dans ${TradingSessionHelper.formatCountdownWithSeconds(session.nextChangeInMs)}",
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1
                        )
                    }
                }
            }

            // Compact 4-session timeline legend in Madagascar time (EAT)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                SessionLegendPill(
                    label = "Asie",
                    hours = "03–10h",
                    isActive = session.type == ForexSessionType.ASIE,
                    dotColor = if (session.type == ForexSessionType.ASIE) SessionAsiaActive else SessionAsiaInactive,
                    modifier = Modifier.weight(1f)
                )
                SessionLegendPill(
                    label = "Londres",
                    hours = "10–16h",
                    isActive = session.type == ForexSessionType.LONDRES,
                    dotColor = if (session.type == ForexSessionType.LONDRES) SessionLondonActive else SessionLondonInactive,
                    modifier = Modifier.weight(1f)
                )
                SessionLegendPill(
                    label = "Overlap",
                    hours = "16–20h",
                    isActive = session.type == ForexSessionType.LONDRES_NY,
                    dotColor = if (session.type == ForexSessionType.LONDRES_NY) SessionOverlapActive else SessionOverlapInactive,
                    modifier = Modifier.weight(1f)
                )
                SessionLegendPill(
                    label = "NY",
                    hours = "20–01h",
                    isActive = session.type == ForexSessionType.NEW_YORK,
                    dotColor = if (session.type == ForexSessionType.NEW_YORK) SessionNyActive else SessionNyInactive,
                    modifier = Modifier.weight(1f)
                )
            }

            // Next high-impact catalyst bar (clickable -> Calendar)
            if (nextHighEvent != null) {
                val deltaMs = (nextHighEvent.scheduledAtEpochMs - nowMs).coerceAtLeast(0L)
                val isImminent = deltaMs <= 60 * 60 * 1000L
                val eventAccent = if (isImminent) marketColors.bearish else marketColors.bullish
                val eventBg = if (isImminent) marketColors.bearishContainer.copy(alpha = 0.72f) else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f)

                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(eventBg)
                        .border(
                            width = 1.dp,
                            color = if (isImminent) eventAccent.copy(alpha = 0.55f) else MaterialTheme.colorScheme.outlineVariant,
                            shape = RoundedCornerShape(10.dp)
                        )
                        .clickable(onClick = onOpenCalendar)
                        .testTag("session_watch_next_event")
                        .padding(horizontal = 10.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(7.dp)
                                    .clip(CircleShape)
                                    .background(marketColors.bearish)
                            )
                            Text(
                                text = "PROCHAINE ANNONCE • ${nextHighEvent.country} ${shortEventTag(nextHighEvent.title)}",
                                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                color = if (isImminent) marketColors.bearish else MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Text(
                            text = "${TimeFormatters.formatClockTime(nextHighEvent.scheduledAtEpochMs)} EAT • dans ${
                                TradingSessionHelper.formatCountdownWithSeconds(deltaMs)
                            }",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                        contentDescription = "Voir le calendrier économique",
                        tint = eventAccent,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun SessionRadialWatch(
    clock: MadagascarClock,
    activeType: ForexSessionType,
    accentColor: Color,
    isMarketClosed: Boolean,
    modifier: Modifier = Modifier
) {
    val marketColors = LocalMarketColors.current
    val faceBg = if (marketColors.isDark) Color(0xFF040607) else MaterialTheme.colorScheme.surfaceVariant
    val tickMajorColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.55f)
    val tickMinorColor = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.28f)
    val ringBg = MaterialTheme.colorScheme.outlineVariant
    val needleColor = if (marketColors.isDark) Color.White else MaterialTheme.colorScheme.onSurface

    Box(
        modifier = modifier,
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val diameter = size.minDimension
            val center = Offset(size.width / 2f, size.height / 2f)
            val arcStroke = diameter * 0.085f
            val outerRadius = (diameter / 2f) - arcStroke * 0.72f
            val arcTopLeft = Offset(center.x - outerRadius, center.y - outerRadius)
            val arcSize = Size(outerRadius * 2f, outerRadius * 2f)

            // Recessed watch dial background
            drawCircle(
                color = faceBg,
                radius = outerRadius - arcStroke * 0.55f,
                center = center
            )

            // Base hairline ring track
            drawCircle(
                color = ringBg,
                radius = outerRadius,
                center = center,
                style = Stroke(width = arcStroke * 0.35f)
            )

            // 24h session arc segments (00:00 EAT at top = -90 deg)
            val gapDeg = 3.2f
            MADAGASCAR_WATCH_ARCS.forEach { spec ->
                val isActive = spec.type == activeType && !isMarketClosed
                val startDeg = spec.startHourMga * 15f - 90f + (gapDeg / 2f)
                val sweepDeg = (spec.durationHours * 15f) - gapDeg

                if (isActive) {
                    // Subtle outer glow halo for the currently active session
                    drawArc(
                        color = spec.activeColor.copy(alpha = 0.26f),
                        startAngle = startDeg,
                        sweepAngle = sweepDeg,
                        useCenter = false,
                        topLeft = arcTopLeft,
                        size = arcSize,
                        style = Stroke(width = arcStroke * 1.55f, cap = StrokeCap.Butt)
                    )
                }

                drawArc(
                    color = if (isActive) spec.activeColor else spec.inactiveColor.copy(alpha = if (marketColors.isDark) 0.58f else 0.38f),
                    startAngle = startDeg,
                    sweepAngle = sweepDeg,
                    useCenter = false,
                    topLeft = arcTopLeft,
                    size = arcSize,
                    style = Stroke(
                        width = if (isActive) arcStroke * 1.05f else arcStroke * 0.72f,
                        cap = StrokeCap.Butt
                    )
                )
            }

            // 24 hour precision tick marks inside the bezel
            val tickOuterR = outerRadius - arcStroke * 0.76f
            for (h in 0 until 24) {
                val angleRad = ((h * 15f - 90f) * PI / 180.0)
                val isMajor = h % 6 == 0 || h == 10 || h == 16 || h == 20
                val innerR = tickOuterR - (if (isMajor) diameter * 0.052f else diameter * 0.025f)
                val start = Offset(
                    x = center.x + (tickOuterR * cos(angleRad)).toFloat(),
                    y = center.y + (tickOuterR * sin(angleRad)).toFloat()
                )
                val end = Offset(
                    x = center.x + (innerR * cos(angleRad)).toFloat(),
                    y = center.y + (innerR * sin(angleRad)).toFloat()
                )
                drawLine(
                    color = if (isMajor) tickMajorColor else tickMinorColor,
                    start = start,
                    end = end,
                    strokeWidth = if (isMajor) 2.2f else 1.2f,
                    cap = StrokeCap.Round
                )
            }

            // Live sweeping Madagascar time marker & needle tip
            val nowDeg = clock.fractionalHour * 15f - 90f
            val nowRad = (nowDeg * PI / 180.0)
            val markerInnerR = outerRadius - arcStroke * 1.05f
            val markerOuterR = outerRadius + arcStroke * 0.55f
            val markerStart = Offset(
                x = center.x + (markerInnerR * cos(nowRad)).toFloat(),
                y = center.y + (markerInnerR * sin(nowRad)).toFloat()
            )
            val markerTip = Offset(
                x = center.x + (outerRadius * cos(nowRad)).toFloat(),
                y = center.y + (outerRadius * sin(nowRad)).toFloat()
            )
            val markerEnd = Offset(
                x = center.x + (markerOuterR * cos(nowRad)).toFloat(),
                y = center.y + (markerOuterR * sin(nowRad)).toFloat()
            )

            drawLine(
                color = needleColor,
                start = markerStart,
                end = markerEnd,
                strokeWidth = 3f,
                cap = StrokeCap.Round
            )
            drawCircle(
                color = accentColor.copy(alpha = 0.45f),
                radius = arcStroke * 0.72f,
                center = markerTip
            )
            drawCircle(
                color = accentColor,
                radius = arcStroke * 0.36f,
                center = markerTip
            )
            drawCircle(
                color = Color.White,
                radius = arcStroke * 0.14f,
                center = markerTip
            )
        }

        // Digital Madagascar chronometer readout inside dial
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Text(
                text = "EAT",
                style = MaterialTheme.typography.labelSmall.copy(
                    fontSize = 8.5.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 1.sp
                ),
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Row(verticalAlignment = Alignment.Bottom) {
                Text(
                    text = clock.formattedHm,
                    style = MaterialTheme.typography.titleMedium.copy(
                        fontFamily = MonoFontFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = 20.sp,
                        fontFeatureSettings = "tnum"
                    ),
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = ":${clock.formattedSec}",
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontFamily = MonoFontFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = 11.sp,
                        fontFeatureSettings = "tnum"
                    ),
                    color = accentColor,
                    modifier = Modifier.padding(bottom = 2.dp)
                )
            }
            Spacer(Modifier.height(1.dp))
            Text(
                text = if (isMarketClosed) "FERMÉ" else "UTC+3",
                style = MaterialTheme.typography.labelSmall.copy(
                    fontSize = 8.5.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 0.6.sp
                ),
                color = if (isMarketClosed) marketColors.bearish else accentColor
            )
        }
    }
}

@Composable
private fun SessionLegendPill(
    label: String,
    hours: String,
    isActive: Boolean,
    dotColor: Color,
    modifier: Modifier = Modifier
) {
    val marketColors = LocalMarketColors.current
    val bgColor = if (isActive) {
        dotColor.copy(alpha = if (marketColors.isDark) 0.16f else 0.14f)
    } else {
        MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f)
    }
    val borderColor = if (isActive) dotColor.copy(alpha = 0.7f) else MaterialTheme.colorScheme.outlineVariant

    Column(
        modifier = modifier
            .clip(RoundedCornerShape(8.dp))
            .background(bgColor)
            .border(1.dp, borderColor, RoundedCornerShape(8.dp))
            .padding(horizontal = 6.dp, vertical = 5.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(1.dp)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(5.dp)
                    .clip(CircleShape)
                    .background(dotColor)
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall.copy(
                    fontSize = 9.5.sp,
                    fontWeight = if (isActive) FontWeight.Bold else FontWeight.Medium
                ),
                color = if (isActive) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        Text(
            text = hours,
            style = MaterialTheme.typography.labelSmall.copy(fontSize = 8.5.sp),
            color = if (isActive) dotColor else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.8f),
            maxLines = 1
        )
    }
}

private fun shortEventTag(title: String): String {
    val upper = title.uppercase(Locale.US)
    return when {
        "NFP" in upper || "NON-FARM" in upper -> "NFP"
        "CORE CPI" in upper -> "CPI Core"
        "CPI" in upper -> "CPI"
        "CORE PCE" in upper -> "PCE Core"
        "PCE" in upper -> "PCE"
        "PPI" in upper -> "PPI"
        "FOMC" in upper -> "FOMC"
        "POWELL" in upper -> "Powell"
        "UNEMPLOYMENT" in upper -> "Chômage"
        "GDP" in upper -> "PIB"
        "ISM" in upper -> "ISM"
        "RETAIL SALES" in upper -> "Ventes"
        "INTEREST RATE" in upper || "POLICY RATE" in upper || "REFINANCING" in upper -> "Taux"
        else -> "News"
    }
}
