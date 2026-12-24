package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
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
import androidx.compose.material.icons.filled.OpenInNew
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.model.DirectionalBias
import com.example.model.EconomicEvent
import com.example.model.EventImpact
import com.example.model.MacroSurpriseEvaluator
import com.example.model.SourceAvailability
import com.example.model.SourceHealth
import com.example.model.TradingSessionHelper
import com.example.ui.theme.LocalMarketColors
import com.example.ui.theme.MonoFontFamily
import java.util.Locale

private val COL_TIME_WIDTH = 44.dp
private val COL_ACTUAL_WIDTH = 54.dp
private val COL_PREV_WIDTH = 46.dp
private val COL_FCST_WIDTH = 44.dp

private const val LIVE_WINDOW_AFTER_MS = 20 * 60 * 1000L
private const val IMMINENT_WINDOW_MS = 15 * 60 * 1000L

@Composable
fun CalendarLiveSourceStrip(
    health: SourceHealth?,
    isSniperActive: Boolean,
    isRefreshing: Boolean,
    onRefreshClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val marketColors = LocalMarketColors.current
    val isOnline = health?.availability == SourceAvailability.ONLINE
    val statusColor = when {
        isSniperActive -> marketColors.bearish
        isOnline -> marketColors.bullish
        health == null -> MaterialTheme.colorScheme.onSurfaceVariant
        else -> marketColors.bearish
    }
    val pulseTransition = rememberInfiniteTransition(label = "sourceLivePulse")
    val pulseAlpha by pulseTransition.animateFloat(
        initialValue = 1f,
        targetValue = 0.25f,
        animationSpec = infiniteRepeatable(tween(650), RepeatMode.Reverse),
        label = "sourcePulseAlpha"
    )
    val providerText = when {
        health?.errorMessage?.startsWith("Flux live :") == true ->
            health.errorMessage.removePrefix("Flux live :").trim()
        health?.errorMessage?.startsWith("Secours") == true -> health.errorMessage
        health?.domain?.contains("biquote", ignoreCase = true) == true -> "BiQuote"
        health?.domain?.contains("faireconomy", ignoreCase = true) == true -> "ForexFactory"
        isOnline -> "Trading Economics"
        else -> "Hors ligne"
    }
    val lastSyncLabel = health?.lastCheckedEpochMs?.takeIf { it > 0L }?.let {
        "${TimeFormatters.formatClockTimeWithSeconds(it)} EAT"
    } ?: "—"

    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(10.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f),
        border = BorderStroke(1.dp, statusColor.copy(alpha = if (isSniperActive) 0.55f else 0.28f))
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 10.dp, end = 2.dp, top = 2.dp, bottom = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(
                modifier = Modifier.weight(1f).padding(vertical = 4.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(7.dp)
                            .alpha(if (isSniperActive || isRefreshing) pulseAlpha else 1f)
                            .clip(CircleShape)
                            .background(statusColor)
                    )
                    Text(
                        text = if (isSniperActive) "SNIPER ACTIF • $providerText" else providerText,
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontWeight = FontWeight.Bold,
                            fontSize = 10.sp
                        ),
                        color = statusColor,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Text(
                    text = if (isSniperActive) {
                        "Vérification automatique toutes les 10–20s jusqu'à publication"
                    } else {
                        "Màj calendrier : $lastSyncLabel • Actuel / Prév. / Préc. temps réel"
                    },
                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.5.sp),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            IconButton(
                onClick = onRefreshClick,
                enabled = !isRefreshing,
                modifier = Modifier.testTag("calendar_quick_refresh_button")
            ) {
                if (isRefreshing) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(18.dp),
                        strokeWidth = 2.dp,
                        color = marketColors.bullish
                    )
                } else {
                    Icon(
                        imageVector = Icons.Default.Refresh,
                        contentDescription = "Actualiser les chiffres du calendrier",
                        tint = marketColors.bullish,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }
        }
    }
}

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
    val surprise = MacroSurpriseEvaluator.assess(event)

    val accent = when {
        isLiveNow || isImminent -> marketColors.bearish
        isPublished && surprise?.biasForXau == DirectionalBias.HAUSSIER -> marketColors.bullish
        isPublished && surprise?.biasForXau == DirectionalBias.BAISSIER -> marketColors.bearish
        isPublished -> marketColors.goldAccent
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
                accent.copy(alpha = if (isLiveNow || isImminent) 0.22f else 0.10f),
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
            color = accent.copy(alpha = if (isLiveNow || isImminent) 0.78f else 0.45f)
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
                                isLiveNow -> "PUBLICATION EN DIRECT • SNIPER"
                                isPublished -> "DERNIER RÉSULTAT PUBLIÉ"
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
                        if (event.period.isNotBlank()) {
                            Text(
                                text = event.period,
                                style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.5.sp),
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1
                            )
                        }
                        Text(
                            text = "• ${TimeFormatters.formatClockTimeEat(event.scheduledAtEpochMs)}",
                            style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.5.sp),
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

                // Live countdown / verdict box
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
                                isLiveNow -> "SNIPER"
                                isPublished && surprise != null -> "VERDICT"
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
                                isPublished && surprise != null -> surprise.biasForXau.shortFr
                                isPublished -> "PUBLIÉ"
                                else -> TradingSessionHelper.formatCountdownWithSeconds(deltaMs.coerceAtLeast(0L))
                            },
                            style = MaterialTheme.typography.labelLarge.copy(
                                fontFamily = MonoFontFamily,
                                fontWeight = FontWeight.Bold,
                                fontSize = 12.sp,
                                fontFeatureSettings = "tnum"
                            ),
                            color = if (isLiveNow || isImminent || isPublished) accent else MaterialTheme.colorScheme.onSurface,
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
                    label = if (surprise != null) "ACTUEL (${surprise.deltaText})" else "ACTUEL",
                    value = event.actual.ifBlank { if (isLiveNow) "Live..." else "—" },
                    valueColor = if (event.actual.isBlank()) {
                        if (isLiveNow) marketColors.bearish else MaterialTheme.colorScheme.onSurfaceVariant
                    } else actualColor,
                    accentBorder = if (event.actual.isNotBlank()) actualColor.copy(alpha = 0.55f) else null,
                    modifier = Modifier.weight(1f)
                )
                HeroMetricCell(
                    label = if (event.revisedPrevious.isNotBlank()) "PRÉC. (RÉV. ${event.revisedPrevious})" else "PRÉCÉDENT",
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

            if (event.source.isNotBlank()) {
                Text(
                    text = "Source officielle : ${event.source}",
                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.5.sp),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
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
    accentBorder: Color? = null,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(8.dp),
        color = if (accentBorder != null) valueColor.copy(alpha = 0.10f)
        else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f),
        border = BorderStroke(1.dp, accentBorder ?: MaterialTheme.colorScheme.outlineVariant)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 6.dp, vertical = 6.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall.copy(
                    fontSize = 8.sp,
                    letterSpacing = 0.4.sp
                ),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = value,
                style = MaterialTheme.typography.labelLarge.copy(
                    fontFamily = MonoFontFamily,
                    fontWeight = FontWeight.Bold,
                    fontSize = 13.sp,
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
            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.88f))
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
                textAlign = TextAlign.Center,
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
    val uriHandler = LocalUriHandler.current
    val deltaMs = event.scheduledAtEpochMs - nowMs
    val isLiveNow = deltaMs in -LIVE_WINDOW_AFTER_MS..0L && event.actual.isBlank()
    val isImminent = deltaMs in 1L..IMMINENT_WINDOW_MS
    val isUpcoming = deltaMs > 0L
    val isPublished = event.actual.isNotBlank()
    val surprise = MacroSurpriseEvaluator.assess(event)

    val actualColor = evaluateActualColorForXau(
        actual = event.actual,
        forecast = event.forecast,
        title = event.title,
        bullish = marketColors.bullish,
        bearish = marketColors.bearish,
        neutral = MaterialTheme.colorScheme.onSurface
    )

    val statusColor = when {
        isLiveNow || isImminent -> marketColors.bearish
        isPublished && surprise?.biasForXau == DirectionalBias.HAUSSIER -> marketColors.bullish
        isPublished && surprise?.biasForXau == DirectionalBias.BAISSIER -> marketColors.bearish
        isPublished -> marketColors.goldAccent
        isUpcoming && deltaMs <= 6 * 3_600_000L -> marketColors.bullish
        else -> MaterialTheme.colorScheme.onSurfaceVariant
    }

    val rowBg = when {
        isLiveNow -> marketColors.bearishContainer.copy(alpha = 0.32f)
        isImminent -> marketColors.bearishContainer.copy(alpha = 0.16f)
        isExpanded -> MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f)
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
                    horizontalArrangement = Arrangement.spacedBy(3.dp)
                ) {
                    ImpactBars(impact = event.impact)
                    Text(
                        text = "EAT",
                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 7.sp),
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            Spacer(Modifier.width(6.dp))

            // Event Title + Country + Period + Live Status / Verdict
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.5.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    CountryBadge(code = event.country)
                    if (event.period.isNotBlank()) {
                        Text(
                            text = event.period,
                            style = MaterialTheme.typography.labelSmall.copy(fontSize = 8.5.sp),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    if (event.isAiAnalyzed && event.aiBias != null) {
                        val bColor = when (event.aiBias) {
                            DirectionalBias.HAUSSIER -> marketColors.bullish
                            DirectionalBias.BAISSIER -> marketColors.bearish
                            DirectionalBias.NEUTRE -> marketColors.neutral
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

                val statusText = when {
                    isLiveNow -> "EN DIRECT • ATTENTE CHIFFRE"
                    isUpcoming && deltaMs <= 24 * 3_600_000L ->
                        "dans ${TradingSessionHelper.formatCountdownWithSeconds(deltaMs)}"
                    isUpcoming ->
                        "dans ${TradingSessionHelper.formatCountdown(deltaMs)}"
                    isPublished && surprise != null -> surprise.verdictShortFr
                    isPublished -> "Publié"
                    else -> "Chiffre en attente"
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
                        text = statusText,
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontSize = 9.sp,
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

            // Actuel pill badge (highlighted green/red when published vs forecast)
            Box(
                modifier = Modifier
                    .width(COL_ACTUAL_WIDTH)
                    .clip(RoundedCornerShape(5.dp))
                    .background(
                        when {
                            event.actual.isBlank() -> Color.Transparent
                            surprise?.biasForXau == DirectionalBias.HAUSSIER -> marketColors.bullishContainer.copy(alpha = 0.85f)
                            surprise?.biasForXau == DirectionalBias.BAISSIER -> marketColors.bearishContainer.copy(alpha = 0.85f)
                            else -> MaterialTheme.colorScheme.surfaceVariant
                        }
                    )
                    .padding(horizontal = 3.dp, vertical = 3.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = event.actual.ifBlank { if (isLiveNow) "LIVE" else "—" },
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontFamily = MonoFontFamily,
                        fontWeight = if (event.actual.isNotBlank() || isLiveNow) FontWeight.Bold else FontWeight.Normal,
                        fontSize = 9.8.sp,
                        fontFeatureSettings = "tnum"
                    ),
                    color = when {
                        event.actual.isNotBlank() -> actualColor
                        isLiveNow -> marketColors.bearish
                        else -> MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.55f)
                    },
                    textAlign = TextAlign.Center,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            Spacer(Modifier.width(2.dp))

            // Précédent (amber star dot when revised)
            Row(
                modifier = Modifier.width(COL_PREV_WIDTH),
                horizontalArrangement = Arrangement.End,
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (event.revisedPrevious.isNotBlank()) {
                    Text(
                        text = "•",
                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.sp, fontWeight = FontWeight.Bold),
                        color = marketColors.warning
                    )
                    Spacer(Modifier.width(1.dp))
                }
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
                    overflow = TextOverflow.Ellipsis
                )
            }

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
                        label = if (surprise != null) "ACTUEL (${surprise.deltaText})" else "ACTUEL",
                        value = event.actual.ifBlank { "En attente" },
                        valueColor = if (event.actual.isBlank()) MaterialTheme.colorScheme.onSurfaceVariant else actualColor,
                        accentBorder = if (event.actual.isNotBlank()) actualColor.copy(alpha = 0.5f) else null,
                        modifier = Modifier.weight(1f)
                    )
                    HeroMetricCell(
                        label = if (event.revisedPrevious.isNotBlank()) "PRÉC. (RÉV. ${event.revisedPrevious})" else "PRÉCÉDENT",
                        value = event.previous.ifBlank { "N/D" },
                        valueColor = MaterialTheme.colorScheme.onSurfaceVariant,
                        accentBorder = if (event.revisedPrevious.isNotBlank()) marketColors.warning.copy(alpha = 0.45f) else null,
                        modifier = Modifier.weight(1f)
                    )
                    HeroMetricCell(
                        label = "PRÉVISION",
                        value = event.forecast.ifBlank { "N/D" },
                        valueColor = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.weight(1f)
                    )
                }

                // Instant quantitative verdict strip
                if (surprise != null) {
                    val vColor = when (surprise.biasForXau) {
                        DirectionalBias.HAUSSIER -> marketColors.bullish
                        DirectionalBias.BAISSIER -> marketColors.bearish
                        DirectionalBias.NEUTRE -> marketColors.goldAccent
                    }
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = vColor.copy(alpha = 0.12f),
                        border = BorderStroke(1.dp, vColor.copy(alpha = 0.45f))
                    ) {
                        Column(
                            modifier = Modifier.fillMaxWidth().padding(10.dp),
                            verticalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            Text(
                                text = "SURPRISE MACRO : ${surprise.verdictShortFr}",
                                style = MaterialTheme.typography.labelSmall.copy(
                                    fontWeight = FontWeight.Bold,
                                    letterSpacing = 0.5.sp
                                ),
                                color = vColor
                            )
                            Text(
                                text = surprise.explanationFr,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }
                }

                // Trading Economics metadata card (period, official source, description)
                if (event.period.isNotBlank() || event.source.isNotBlank() || event.description.isNotBlank() || event.feedProvider.isNotBlank()) {
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = MaterialTheme.colorScheme.surface,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                    ) {
                        Column(
                            modifier = Modifier.fillMaxWidth().padding(10.dp),
                            verticalArrangement = Arrangement.spacedBy(5.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "FICHE INDICATEUR",
                                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                if (event.feedProvider.isNotBlank()) {
                                    Text(
                                        text = event.feedProvider,
                                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.sp),
                                        color = marketColors.bullish
                                    )
                                }
                            }
                            if (event.period.isNotBlank()) {
                                Text(
                                    text = "Période : ${event.period}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                            }
                            if (event.revisedPrevious.isNotBlank()) {
                                Text(
                                    text = "Révision du précédent : ${event.previous.ifBlank { "N/D" }} → ${event.revisedPrevious}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = marketColors.warning
                                )
                            }
                            if (event.source.isNotBlank()) {
                                val canOpen = event.sourceUrl.startsWith("http://") || event.sourceUrl.startsWith("https://")
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .then(
                                            if (canOpen) {
                                                Modifier
                                                    .clip(RoundedCornerShape(4.dp))
                                                    .clickable { runCatching { uriHandler.openUri(event.sourceUrl) } }
                                                    .padding(vertical = 2.dp)
                                            } else {
                                                Modifier
                                            }
                                        ),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Text(
                                        text = "Source : ${event.source}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = if (canOpen) marketColors.goldAccent else MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.weight(1f, fill = false),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    if (canOpen) {
                                        Icon(
                                            imageVector = Icons.Default.OpenInNew,
                                            contentDescription = "Ouvrir la source officielle",
                                            tint = marketColors.goldAccent,
                                            modifier = Modifier.size(12.dp)
                                        )
                                    }
                                }
                            }
                            if (event.description.isNotBlank()) {
                                Text(
                                    text = event.description,
                                    style = MaterialTheme.typography.bodySmall.copy(fontSize = 11.sp, lineHeight = 15.sp),
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 5,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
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
                        text = "Analyse IA disponible dès la prochaine synchronisation complète des annonces majeures.",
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
    val upper = code.uppercase(Locale.US)
    val isUsd = upper == "USD"
    Surface(
        shape = RoundedCornerShape(4.dp),
        color = if (isUsd) marketColors.bullishContainer else MaterialTheme.colorScheme.surfaceVariant,
        border = BorderStroke(
            width = 1.dp,
            color = if (isUsd) marketColors.bullish.copy(alpha = 0.45f) else MaterialTheme.colorScheme.outlineVariant
        )
    ) {
        Text(
            text = upper,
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

private fun evaluateActualColorForXau(
    actual: String,
    forecast: String,
    title: String,
    bullish: Color,
    bearish: Color,
    neutral: Color
): Color {
    return when (MacroSurpriseEvaluator.evaluateBias(actual, forecast, title)) {
        DirectionalBias.HAUSSIER -> bullish
        DirectionalBias.BAISSIER -> bearish
        DirectionalBias.NEUTRE, null -> neutral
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
        .take(8)

    if (surprises.isEmpty()) return

    var bullCount = 0
    var bearCount = 0
    var inlineCount = 0
    surprises.forEach { ev ->
        when (MacroSurpriseEvaluator.evaluateBias(ev.actual, ev.forecast, ev.title)) {
            DirectionalBias.HAUSSIER -> bullCount++
            DirectionalBias.BAISSIER -> bearCount++
            else -> inlineCount++
        }
    }
    val total = surprises.size.toFloat().coerceAtLeast(1f)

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
            Text(
                text = "HISTORIQUE DES SURPRISES (ACTUEL VS PRÉVISION)",
                style = MaterialTheme.typography.labelSmall.copy(
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 0.6.sp
                ),
                color = marketColors.goldAccent
            )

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

            // Proportional balance bar
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(6.dp)
                    .clip(RoundedCornerShape(3.dp))
                    .background(MaterialTheme.colorScheme.surfaceVariant)
            ) {
                if (bullCount > 0) {
                    Box(
                        modifier = Modifier
                            .weight(bullCount / total)
                            .fillMaxHeight()
                            .background(marketColors.bullish)
                    )
                }
                if (inlineCount > 0) {
                    Box(
                        modifier = Modifier
                            .weight(inlineCount / total)
                            .fillMaxHeight()
                            .background(marketColors.neutral.copy(alpha = 0.6f))
                    )
                }
                if (bearCount > 0) {
                    Box(
                        modifier = Modifier
                            .weight(bearCount / total)
                            .fillMaxHeight()
                            .background(marketColors.bearish)
                    )
                }
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

            surprises.forEachIndexed { index, ev ->
                val assessment = MacroSurpriseEvaluator.assess(ev)
                val bias = assessment?.biasForXau
                val verdictColor = when (bias) {
                    DirectionalBias.HAUSSIER -> marketColors.bullish
                    DirectionalBias.BAISSIER -> marketColors.bearish
                    else -> marketColors.goldAccent
                }
                val verdictText = assessment?.verdictShortFr ?: "EN LIGNE"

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
                            text = "${TimeFormatters.formatFullDateTime(ev.scheduledAtEpochMs)} • Préc. ${ev.previous.ifBlank { "—" }}",
                            style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.5.sp),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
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
