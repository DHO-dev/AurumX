package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.EventBusy
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.model.GoldMarketStatus
import com.example.ui.theme.LocalMarketColors

@Composable
fun MarketStatusBanner(
    status: GoldMarketStatus,
    modifier: Modifier = Modifier
) {
    if (!status.isClosed && !status.isEarlyCloseWarning) return
    val marketColors = LocalMarketColors.current

    val accent = if (status.isClosed) marketColors.bearish else marketColors.goldAccent
    val container = if (status.isClosed) {
        marketColors.bearishContainer.copy(alpha = 0.85f)
    } else {
        marketColors.goldAccent.copy(alpha = 0.12f)
    }
    val title = when {
        status.isClosed && status.isHoliday -> "MARCHÉ OR FERMÉ • JOUR FÉRIÉ (${status.shortReasonFr.uppercase()})"
        status.isClosed -> "MARCHÉ OR FERMÉ • ${status.shortReasonFr.uppercase()}"
        else -> "JOUR FÉRIÉ US • ${status.shortReasonFr.uppercase()}"
    }
    val body = if (status.isClosed) {
        "${status.detailFr} Analyse IA et collecte auto suspendues."
    } else {
        status.detailFr
    }

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .testTag("market_status_banner"),
        shape = MaterialTheme.shapes.medium,
        color = container,
        border = BorderStroke(1.dp, accent.copy(alpha = 0.55f))
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.Top
        ) {
            Icon(
                imageVector = if (status.isClosed) Icons.Default.EventBusy else Icons.Default.WarningAmber,
                contentDescription = title,
                tint = accent,
                modifier = Modifier
                    .padding(top = 2.dp)
                    .size(20.dp)
            )
            Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                    color = accent
                )
                Text(
                    text = body,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurface
                )
            }
        }
    }
}
