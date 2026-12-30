package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.TrendingDown
import androidx.compose.material.icons.automirrored.filled.TrendingFlat
import androidx.compose.material.icons.automirrored.filled.TrendingUp
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.repository.SyncProgress
import com.example.model.DirectionalBias
import com.example.model.EconomicEvent
import com.example.model.EventImpact
import com.example.model.GoldSpotQuote
import com.example.model.KeyMarketLevels
import com.example.model.MacroDriverStatus
import com.example.model.NewsArticle
import com.example.model.SessionSynthesis
import com.example.model.SourceAvailability
import com.example.model.SourceHealth
import com.example.ui.theme.LocalMarketColors
import com.example.ui.theme.MonoFontFamily
import java.util.Locale
import kotlin.math.abs
import kotlinx.coroutines.delay

@Composable
fun RiskDisclaimerBanner(modifier: Modifier = Modifier) {
    val marketColors = LocalMarketColors.current
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.small,
        color = marketColors.warningContainer.copy(alpha = 0.65f),
        border = BorderStroke(1.dp, marketColors.warning.copy(alpha = 0.35f))
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Icon(
                imageVector = Icons.Default.Shield,
                contentDescription = "Avertissement risque trading",
                tint = marketColors.warning,
                modifier = Modifier.size(16.dp)
            )
            Text(
                text = stringResource(R.string.disclaimer_compact),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurface
            )
        }
    }
}

@Composable
fun BiasBadge(
    bias: DirectionalBias,
    conviction: Int? = null,
    modifier: Modifier = Modifier
) {
    val marketColors = LocalMarketColors.current
    val targetTextColor: Color
    val targetBgColor: Color
    val icon = when (bias) {
        DirectionalBias.HAUSSIER -> {
            targetTextColor = marketColors.bullish
            targetBgColor = marketColors.bullishContainer
            Icons.AutoMirrored.Filled.TrendingUp
        }
        DirectionalBias.BAISSIER -> {
            targetTextColor = marketColors.bearish
            targetBgColor = marketColors.bearishContainer
            Icons.AutoMirrored.Filled.TrendingDown
        }
        DirectionalBias.NEUTRE -> {
            targetTextColor = marketColors.neutral
            targetBgColor = marketColors.neutralContainer
            Icons.AutoMirrored.Filled.TrendingFlat
        }
    }
    val textColor by animateColorAsState(targetTextColor, label = "biasInk")
    val bgColor by animateColorAsState(targetBgColor, label = "biasBg")

    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(8.dp),
        color = bgColor,
        border = BorderStroke(1.dp, textColor.copy(alpha = 0.45f))
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = bias.labelFr,
                tint = textColor,
                modifier = Modifier.size(15.dp)
            )
            Text(
                text = if (conviction != null) "${bias.shortFr} • $conviction%" else bias.shortFr,
                style = MaterialTheme.typography.labelLarge,
                color = textColor
            )
        }
    }
}

@Composable
fun SyncProgressBar(
    syncProgress: SyncProgress,
    errorMessage: String?,
    onDismissError: () -> Unit,
    onRetry: () -> Unit,
    onOpenSources: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val marketColors = LocalMarketColors.current
    Column(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        AnimatedVisibility(visible = syncProgress != SyncProgress.Idle) {
            Surface(
                shape = MaterialTheme.shapes.small,
                color = marketColors.goldContainer,
                border = BorderStroke(1.dp, marketColors.goldAccent.copy(alpha = 0.4f))
            ) {
                Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)) {
                    val label = when (syncProgress) {
                        SyncProgress.FetchingFeeds -> stringResource(R.string.status_fetching)
                        is SyncProgress.AnalyzingAi -> "Analyse fondamentale IA (${syncProgress.count} dépêches)…"
                        is SyncProgress.AnalyzingCalendar -> "Analyse IA des annonces majeures (${syncProgress.count})…"
                        SyncProgress.SynthesizingSession -> "Synthèse globale XAUUSD en cours…"
                        SyncProgress.Idle -> ""
                    }
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Bolt,
                            contentDescription = null,
                            tint = marketColors.goldAccent,
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            text = label,
                            style = MaterialTheme.typography.labelMedium,
                            color = marketColors.goldAccent
                        )
                    }
                    Spacer(Modifier.height(6.dp))
                    LinearProgressIndicator(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(3.dp)
                            .clip(CircleShape),
                        color = marketColors.goldAccent,
                        trackColor = MaterialTheme.colorScheme.surfaceVariant
                    )
                }
            }
        }

        AnimatedVisibility(visible = !errorMessage.isNullOrBlank()) {
            val msg = errorMessage.orEmpty()
            val isKeyRelated = "clé api" in msg.lowercase() || "sources" in msg.lowercase()
            Surface(
                shape = MaterialTheme.shapes.small,
                color = marketColors.bearishContainer,
                border = BorderStroke(1.dp, marketColors.bearish.copy(alpha = 0.45f))
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Default.ErrorOutline,
                            contentDescription = "Erreur flux ou IA",
                            tint = marketColors.bearish,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = msg,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.weight(1f)
                        )
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.End,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        if (isKeyRelated && onOpenSources != null) {
                            TextButton(
                                onClick = onOpenSources,
                                modifier = Modifier.testTag("error_open_sources_button")
                            ) {
                                Text("Configurer clé", color = marketColors.goldAccent)
                            }
                        }
                        TextButton(
                            onClick = {
                                onDismissError()
                                onRetry()
                            },
                            modifier = Modifier.testTag("retry_error_button")
                        ) {
                            Text("Réessayer", color = marketColors.goldAccent)
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun SourceHealthAlertStrip(
    sourceHealth: List<SourceHealth>,
    onOpenSources: () -> Unit,
    modifier: Modifier = Modifier
) {
    if (sourceHealth.isEmpty()) return
    val marketColors = LocalMarketColors.current
    val onlineCount = sourceHealth.count { it.availability == SourceAvailability.ONLINE }
    val unavailable = sourceHealth.filter { it.availability == SourceAvailability.UNAVAILABLE }

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .testTag("source_health_strip")
            .clickable(onClick = onOpenSources),
        shape = MaterialTheme.shapes.small,
        color = if (unavailable.isNotEmpty()) {
            marketColors.warningContainer.copy(alpha = 0.55f)
        } else {
            MaterialTheme.colorScheme.surface
        },
        border = BorderStroke(
            1.dp,
            if (unavailable.isNotEmpty()) marketColors.warning.copy(alpha = 0.5f)
            else MaterialTheme.colorScheme.outlineVariant
        )
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 48.dp)
                .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.weight(1f)
            ) {
                Box(
                    modifier = Modifier
                        .size(8.dp)
                        .clip(CircleShape)
                        .background(
                            if (unavailable.isEmpty()) marketColors.bullish else marketColors.warning
                        )
                )
                val statusText = if (unavailable.isEmpty()) {
                    "$onlineCount/${sourceHealth.size} sources live actives (aucune donnée fictive)"
                } else {
                    "${unavailable.size} source(s) indisponible(s) : ${
                        unavailable.joinToString(", ") { it.domain }
                    }"
                }
                Text(
                    text = statusText,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Text(
                text = "Sources →",
                style = MaterialTheme.typography.labelMedium,
                color = marketColors.goldAccent
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun GlobalBiasHeroCard(
    synthesis: SessionSynthesis?,
    goldQuote: GoldSpotQuote?,
    isBusy: Boolean,
    onForceReanalyze: () -> Unit,
    modifier: Modifier = Modifier,
    isSpotPollingActive: Boolean = false,
    isMarketClosed: Boolean = false,
    levels: KeyMarketLevels? = null
) {
    val marketColors = LocalMarketColors.current
    @Suppress("DEPRECATION")
    val clipboard = LocalClipboardManager.current
    var priceCopied by remember { mutableStateOf(false) }

    LaunchedEffect(priceCopied) {
        if (priceCopied) {
            delay(1600L)
            priceCopied = false
        }
    }

    val heroAccentColor = when (synthesis?.globalBias) {
        DirectionalBias.HAUSSIER -> marketColors.bullish
        DirectionalBias.BAISSIER -> marketColors.bearish
        DirectionalBias.NEUTRE, null -> MaterialTheme.colorScheme.outline
    }

    Card(
        modifier = modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(
            width = 1.dp,
            color = if (synthesis != null && synthesis.globalBias != DirectionalBias.NEUTRE) {
                heroAccentColor.copy(alpha = 0.52f)
            } else {
                MaterialTheme.colorScheme.outline
            }
        )
    ) {
        Box(modifier = Modifier.fillMaxWidth()) {
            Image(
                painter = painterResource(id = R.drawable.img_gold_banner_1797050300465),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .matchParentSize()
                    .alpha(if (marketColors.isDark) 0.045f else 0.02f)
            )
            Box(
                modifier = Modifier
                    .matchParentSize()
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(
                                if (marketColors.isDark) heroAccentColor.copy(alpha = 0.14f) else heroAccentColor.copy(alpha = 0.06f),
                                MaterialTheme.colorScheme.surface.copy(alpha = 0.96f)
                            )
                        )
                    )
            )

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.Top
                ) {
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text(
                                text = "BIAIS GLOBAL XAUUSD",
                                style = MaterialTheme.typography.labelMedium,
                                color = marketColors.goldAccent
                            )
                            if (isSpotPollingActive && goldQuote != null) {
                                Box(
                                    modifier = Modifier
                                        .size(6.dp)
                                        .clip(CircleShape)
                                        .background(marketColors.bullish)
                                )
                                Text(
                                    text = "LIVE",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = marketColors.bullish
                                )
                            }
                        }
                        if (goldQuote != null) {
                            val hasMove = abs(goldQuote.changePercent) > 0.001
                            val sign = if (goldQuote.changePercent >= 0) "+" else ""
                            val quoteColor = when {
                                goldQuote.changePercent > 0.001 -> marketColors.bullish
                                goldQuote.changePercent < -0.001 -> marketColors.bearish
                                else -> MaterialTheme.colorScheme.onSurfaceVariant
                            }
                            val dollarDelta = if (hasMove) {
                                val prevClose = goldQuote.price / (1.0 + goldQuote.changePercent / 100.0)
                                goldQuote.price - prevClose
                            } else {
                                0.0
                            }
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(2.dp)
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    modifier = Modifier
                                        .minimumInteractiveComponentSize()
                                        .clip(RoundedCornerShape(8.dp))
                                        .clickable {
                                            clipboard.setText(
                                                AnnotatedString(String.format(Locale.US, "%.2f", goldQuote.price))
                                            )
                                            priceCopied = true
                                        }
                                        .padding(end = 6.dp)
                                        .testTag("copy_spot_price_button")
                                ) {
                                    Text(
                                        text = String.format(Locale.US, "%,.2f $", goldQuote.price),
                                        style = MaterialTheme.typography.headlineMedium,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                    Icon(
                                        imageVector = if (priceCopied) Icons.Default.Check else Icons.Default.ContentCopy,
                                        contentDescription = if (priceCopied) "Prix copié" else "Copier le prix XAUUSD",
                                        tint = if (priceCopied) marketColors.bullish else MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.size(15.dp)
                                    )
                                    if (priceCopied) {
                                        Text(
                                            text = "Copié !",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = marketColors.bullish
                                        )
                                    }
                                }
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    modifier = Modifier.align(Alignment.CenterVertically)
                                ) {
                                    val deltaText = if (hasMove) {
                                        String.format(
                                            Locale.US,
                                            "%s%.2f $ (%s%.2f%%)",
                                            sign,
                                            dollarDelta,
                                            sign,
                                            goldQuote.changePercent
                                        )
                                    } else {
                                        String.format(Locale.US, "%s%.2f%%", sign, goldQuote.changePercent)
                                    }
                                    Text(
                                        text = deltaText,
                                        style = MaterialTheme.typography.labelMedium.copy(
                                            fontFamily = MonoFontFamily,
                                            fontWeight = FontWeight.SemiBold
                                        ),
                                        color = quoteColor
                                    )
                                }
                            }
                            Text(
                                text = "${goldQuote.sourceName} • vs clôture NY 17h • toucher le prix pour copier",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        } else {
                            Text(
                                text = "Cotation XAUUSD Spot indisponible",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }

                    IconButton(
                        onClick = onForceReanalyze,
                        enabled = !isBusy,
                        modifier = Modifier.testTag("force_reanalyze_button")
                    ) {
                        Icon(
                            imageVector = Icons.Default.Refresh,
                            contentDescription = stringResource(R.string.action_reanalyze),
                            tint = marketColors.goldAccent
                        )
                    }
                }

                if (goldQuote != null) {
                    BidAskSpreadStrip(
                        goldQuote = goldQuote,
                        isMarketClosed = isMarketClosed
                    )
                    val low = levels?.todayLow
                    val high = levels?.todayHigh
                    if (low != null && high != null && high > low) {
                        val pos = ((goldQuote.price - low) / (high - low)).toFloat().coerceIn(0f, 1f)
                        val posPct = (pos * 100f).toInt()
                        Column(
                            modifier = Modifier.fillMaxWidth(),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = String.format(Locale.US, "Bas jour %,.2f", low),
                                    style = MaterialTheme.typography.labelSmall.copy(fontFamily = MonoFontFamily),
                                    color = marketColors.bearish
                                )
                                Text(
                                    text = "Range : $posPct%",
                                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Medium),
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Text(
                                    text = String.format(Locale.US, "Haut jour %,.2f", high),
                                    style = MaterialTheme.typography.labelSmall.copy(fontFamily = MonoFontFamily),
                                    color = marketColors.bullish
                                )
                            }
                            LinearProgressIndicator(
                                progress = { pos },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(4.dp)
                                    .clip(RoundedCornerShape(4.dp)),
                                color = marketColors.goldAccent,
                                trackColor = MaterialTheme.colorScheme.surfaceVariant
                            )
                        }
                    }
                }

                if (synthesis == null) {
                    Text(
                        text = "En attente d'analyse IA sur les dépêches collectées…",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                } else {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        BiasBadge(
                            bias = synthesis.globalBias,
                            conviction = synthesis.globalConviction
                        )
                        Text(
                            text = "${synthesis.analyzedArticleCount} news • ${TimeFormatters.formatClockTime(synthesis.generatedAtEpochMs)} EAT",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }

                    DualHorizonBiasSection(synthesis = synthesis)

                    Text(
                        text = synthesis.sessionHeadlineFr,
                        style = MaterialTheme.typography.headlineSmall,
                        color = MaterialTheme.colorScheme.onSurface
                    )

                    Text(
                        text = synthesis.sessionBriefFr,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )

                    if (synthesis.scalpingRiskAlertFr.isNotBlank()) {
                        Surface(
                            shape = MaterialTheme.shapes.small,
                            color = marketColors.warningContainer.copy(alpha = 0.7f),
                            border = BorderStroke(1.dp, marketColors.warning.copy(alpha = 0.4f))
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(10.dp),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    imageVector = Icons.Default.WarningAmber,
                                    contentDescription = "Alerte volatilité scalping",
                                    tint = marketColors.warning,
                                    modifier = Modifier.size(16.dp)
                                )
                                Text(
                                    text = synthesis.scalpingRiskAlertFr,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                            }
                        }
                    }

                    if (synthesis.drivers.isNotEmpty()) {
                        FlowRow(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            synthesis.drivers.forEach { driver ->
                                MacroDriverChip(driver = driver)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun MacroDriverChip(driver: MacroDriverStatus) {
    val marketColors = LocalMarketColors.current
    val color = when (driver.bias) {
        DirectionalBias.HAUSSIER -> marketColors.bullish
        DirectionalBias.BAISSIER -> marketColors.bearish
        DirectionalBias.NEUTRE -> marketColors.neutral
    }
    Surface(
        shape = MaterialTheme.shapes.small,
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.75f),
        border = BorderStroke(1.dp, color.copy(alpha = 0.4f))
    ) {
        Column(
            modifier = Modifier
                .width(156.dp)
                .padding(horizontal = 10.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(3.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(7.dp)
                        .clip(CircleShape)
                        .background(color)
                )
                Text(
                    text = driver.factor.shortTag,
                    style = MaterialTheme.typography.labelMedium,
                    color = color,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Text(
                text = driver.noteFr,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun NewsScalpCard(
    article: NewsArticle,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val marketColors = LocalMarketColors.current
    val accentColor = when {
        !article.isAnalyzed -> marketColors.neutral
        article.bias == DirectionalBias.HAUSSIER -> marketColors.bullish
        article.bias == DirectionalBias.BAISSIER -> marketColors.bearish
        else -> marketColors.neutral
    }

    Card(
        modifier = modifier
            .fillMaxWidth()
            .testTag("news_card_${article.id}")
            .clickable(onClick = onClick),
        shape = MaterialTheme.shapes.medium,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(
            width = 1.dp,
            color = if (article.impactScore >= 8 && article.isAnalyzed) {
                accentColor.copy(alpha = 0.55f)
            } else {
                MaterialTheme.colorScheme.outlineVariant
            }
        )
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            // Top bar: Source + Timestamps + Impact badge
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
                    Text(
                        text = article.sourceName,
                        style = MaterialTheme.typography.labelMedium,
                        color = marketColors.goldAccent,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = "• ${TimeFormatters.formatRelativeFr(article.publishedAtEpochMs)} (${TimeFormatters.formatClockTimeEat(article.publishedAtEpochMs)})",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1
                    )
                }

                if (article.isAnalyzed) {
                    Surface(
                        shape = RoundedCornerShape(6.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant
                    ) {
                        Text(
                            text = "IMP ${article.impactScore}/10",
                            style = MaterialTheme.typography.labelSmall,
                            color = if (article.impactScore >= 7) marketColors.goldAccent else MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 3.dp)
                        )
                    }
                }
            }

            // Bias + Horizon row
            if (article.isAnalyzed) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    BiasBadge(bias = article.bias, conviction = article.conviction)
                    Surface(
                        shape = RoundedCornerShape(6.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Schedule,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(12.dp)
                            )
                            Text(
                                text = article.horizon.labelFr,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }
                }
            } else {
                Text(
                    text = article.analysisError?.let { "Analyse IA requise ($it)" }
                        ?: "En attente d'analyse IA",
                    style = MaterialTheme.typography.labelMedium,
                    color = marketColors.warning
                )
            }

            // Headline / French 3-sec summary
            Text(
                text = if (article.isAnalyzed) article.summaryFr else article.title,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface
            )

            // Economic reason
            if (article.isAnalyzed && article.economicReasonFr.isNotBlank()) {
                Text(
                    text = article.economicReasonFr,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis
                )
            }

            // Macro tags
            if (article.macroFactors.isNotEmpty()) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    article.macroFactors.forEach { factor ->
                        Box(
                            modifier = Modifier
                                .border(
                                    1.dp,
                                    MaterialTheme.colorScheme.outlineVariant,
                                    RoundedCornerShape(6.dp)
                                )
                                .padding(horizontal = 7.dp, vertical = 3.dp)
                        ) {
                            Text(
                                text = factor.shortTag,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun CalendarEventRow(
    event: EconomicEvent,
    modifier: Modifier = Modifier
) {
    val marketColors = LocalMarketColors.current
    val impactColor = when (event.impact) {
        EventImpact.HIGH -> marketColors.bearish
        EventImpact.MEDIUM -> marketColors.warning
        EventImpact.LOW -> marketColors.neutral
    }

    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(
            width = 1.dp,
            color = if (event.isAiAnalyzed && event.impact == EventImpact.HIGH) {
                marketColors.goldAccent.copy(alpha = 0.4f)
            } else {
                MaterialTheme.colorScheme.outlineVariant
            }
        )
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier.width(68.dp)
                ) {
                    Text(
                        text = "${TimeFormatters.formatClockTime(event.scheduledAtEpochMs)} EAT",
                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = TimeFormatters.formatRelativeFr(event.scheduledAtEpochMs),
                        style = MaterialTheme.typography.labelSmall,
                        color = marketColors.goldAccent,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                Box(
                    modifier = Modifier
                        .width(3.dp)
                        .height(38.dp)
                        .clip(CircleShape)
                        .background(impactColor)
                )

                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Surface(
                                shape = RoundedCornerShape(4.dp),
                                color = MaterialTheme.colorScheme.surfaceVariant
                            ) {
                                Text(
                                    text = event.country,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = marketColors.goldAccent,
                                    modifier = Modifier.padding(horizontal = 5.dp, vertical = 2.dp)
                                )
                            }
                            Text(
                                text = event.impact.labelFr.uppercase(Locale.FRANCE),
                                style = MaterialTheme.typography.labelSmall,
                                color = impactColor
                            )
                        }

                        if (event.isAiAnalyzed && event.aiBias != null) {
                            BiasBadge(
                                bias = event.aiBias,
                                conviction = event.aiConviction
                            )
                        }
                    }

                    Text(
                        text = event.title,
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )

                    if (event.forecast.isNotBlank() || event.previous.isNotBlank() || event.actual.isNotBlank()) {
                        val details = buildList {
                            if (event.actual.isNotBlank()) add("Réel: ${event.actual}")
                            if (event.forecast.isNotBlank()) add("Prév: ${event.forecast}")
                            if (event.previous.isNotBlank()) add("Préc: ${event.previous}")
                        }.joinToString("  •  ")
                        Text(
                            text = details,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            if (event.isAiAnalyzed && (event.aiSummaryFr.isNotBlank() || event.aiScenarioFr.isNotBlank())) {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(8.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f)
                ) {
                    Column(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        if (event.aiSummaryFr.isNotBlank()) {
                            Text(
                                text = event.aiSummaryFr,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                        if (event.aiScenarioFr.isNotBlank()) {
                            Text(
                                text = "Scénario scalping : ${event.aiScenarioFr}",
                                style = MaterialTheme.typography.labelSmall,
                                color = marketColors.goldAccent
                            )
                        }
                    }
                }
            }
        }
    }
}
