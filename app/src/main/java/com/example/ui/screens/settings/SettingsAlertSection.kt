package com.example.ui.screens.settings

import android.os.Build
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AudioFile
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.VolumeOff
import androidx.compose.material.icons.filled.VolumeUp
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.notifications.XauCustomSoundPlayer
import com.example.notifications.XauNotificationHelper
import com.example.ui.AurumUiState
import com.example.ui.theme.LocalMarketColors
import com.example.ui.theme.MonoFontFamily
import java.util.Locale

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SettingsAlertSection(
    uiState: AurumUiState,
    hasNotifPermission: Boolean,
    draftAlertPrice: String,
    onDraftAlertPriceChange: (String) -> Unit,
    draftAlertAbove: Boolean,
    onDraftAlertAboveChange: (Boolean) -> Unit,
    alertFeedback: String?,
    onAlertFeedbackChange: (String?) -> Unit,
    draftVolume: Float,
    onDraftVolumeChange: (Float) -> Unit,
    soundFeedback: String?,
    onSoundFeedbackChange: (String?) -> Unit,
    requestThenRun: (() -> Unit) -> Unit,
    onToggleMacroAlerts: (Boolean) -> Unit,
    onToggleHighImpactNewsAlerts: (Boolean) -> Unit,
    onToggleSessionBriefingAlerts: (Boolean) -> Unit,
    onToggleLevelBreakAlerts: (Boolean) -> Unit,
    onToggleSpikeAlerts: (Boolean) -> Unit,
    onSelectSpikeThreshold: (Double) -> Unit,
    onToggleSpreadAlerts: (Boolean) -> Unit,
    onSelectSpreadThreshold: (Double) -> Unit,
    onToggleReopenAlerts: (Boolean) -> Unit,
    onSaveCustomPriceAlert: (Double?, Boolean) -> Unit,
    onSetNotificationSound: (String, String) -> Unit,
    onSetNotificationVolume: (Int) -> Unit,
    onPickAudioFile: () -> Unit,
    onOpenSoundPicker: () -> Unit,
    onOpenAndroidNotificationSettings: () -> Unit
) {
    val marketColors = LocalMarketColors.current
    val focusManager = LocalFocusManager.current
    val context = LocalContext.current
    val isCustomFile = uiState.settings.notificationSoundUri.startsWith(
        XauNotificationHelper.SOUND_FILE_PREFIX
    )

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        // Card 1: Alerts & Volatility
        Surface(
            shape = MaterialTheme.shapes.medium,
            color = MaterialTheme.colorScheme.surface,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.NotificationsActive,
                        contentDescription = null,
                        tint = marketColors.goldAccent,
                        modifier = Modifier.size(18.dp)
                    )
                    Text(
                        text = "ALERTES & BRIEFINGS LOCAUX",
                        style = MaterialTheme.typography.labelMedium,
                        color = marketColors.goldAccent
                    )
                }

                if (!hasNotifPermission && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    Text(
                        text = "L'autorisation de notification Android sera demandée lors de l'activation d'une alerte.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                AlertToggleRow(
                    title = "Annonces majeures (15 min avant + Sniper)",
                    subtitle = "Rappel avant NFP, CPI, PCE, FOMC et alerte du chiffre Actuel publié même appli fermée.",
                    checked = uiState.settings.macroAlertsEnabled,
                    testTag = "macro_alerts_switch",
                    onToggle = { enabled ->
                        if (enabled) requestThenRun { onToggleMacroAlerts(true) }
                        else onToggleMacroAlerts(false)
                    }
                )
                AlertToggleRow(
                    title = "Dépêches fort impact (≥ 8/10)",
                    subtitle = "Alerte immédiate lorsqu'une news majeure est analysée par l'IA.",
                    checked = uiState.settings.highImpactNewsAlertsEnabled,
                    testTag = "news_alerts_switch",
                    onToggle = { enabled ->
                        if (enabled) requestThenRun { onToggleHighImpactNewsAlerts(true) }
                        else onToggleHighImpactNewsAlerts(false)
                    }
                )
                AlertToggleRow(
                    title = "Briefings Londres & New York",
                    subtitle = "Rappels en semaine à 10h45 EAT (Londres) et 15h45 EAT (NY).",
                    checked = uiState.settings.sessionBriefingAlertsEnabled,
                    testTag = "briefing_alerts_switch",
                    onToggle = { enabled ->
                        if (enabled) requestThenRun { onToggleSessionBriefingAlerts(true) }
                        else onToggleSessionBriefingAlerts(false)
                    }
                )

                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                AlertToggleRow(
                    title = "Cassure PDH / PDL / Range Asie",
                    subtitle = "Alerte locale lorsqu'XAUUSD casse un niveau clé du jour (1 fois / jour).",
                    checked = uiState.settings.levelBreakAlertsEnabled,
                    testTag = "level_break_alerts_switch",
                    onToggle = { enabled ->
                        if (enabled) requestThenRun { onToggleLevelBreakAlerts(true) }
                        else onToggleLevelBreakAlerts(false)
                    }
                )

                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    AlertToggleRow(
                        title = "Alerte spike de volatilité (< 2 min)",
                        subtitle = "0 Ko extra : détecte les mouvements rapides sur les ticks reçus (pause 3 min).",
                        checked = uiState.settings.spikeAlertsEnabled,
                        testTag = "spike_alerts_switch",
                        onToggle = { enabled ->
                            if (enabled) requestThenRun { onToggleSpikeAlerts(true) }
                            else onToggleSpikeAlerts(false)
                        }
                    )
                    if (uiState.settings.spikeAlertsEnabled) {
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            listOf(3.0, 5.0, 8.0, 12.0).forEach { thr ->
                                val isSelected = kotlin.math.abs(uiState.settings.spikeAlertThresholdUsd - thr) < 0.01
                                FilterChip(
                                    selected = isSelected,
                                    onClick = { onSelectSpikeThreshold(thr) },
                                    label = { Text("${thr.toInt()} $") },
                                    modifier = Modifier.testTag("spike_threshold_${thr.toInt()}")
                                )
                            }
                        }
                    }
                }

                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    AlertToggleRow(
                        title = "Alerte spread anormal",
                        subtitle = "0 Ko extra : prévient si l'écart Bid/Ask Swissquote dépasse le seuil (pause 5 min).",
                        checked = uiState.settings.spreadAlertsEnabled,
                        testTag = "spread_alerts_switch",
                        onToggle = { enabled ->
                            if (enabled) requestThenRun { onToggleSpreadAlerts(true) }
                            else onToggleSpreadAlerts(false)
                        }
                    )
                    if (uiState.settings.spreadAlertsEnabled) {
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            listOf(0.50, 0.80, 1.20, 1.80).forEach { thr ->
                                val isSelected = kotlin.math.abs(uiState.settings.spreadAlertThresholdUsd - thr) < 0.01
                                val tagSuffix = String.format(Locale.US, "%.2f", thr).replace(".", "_")
                                FilterChip(
                                    selected = isSelected,
                                    onClick = { onSelectSpreadThreshold(thr) },
                                    label = { Text(String.format(Locale.US, "%.2f $", thr)) },
                                    modifier = Modifier.testTag("spread_threshold_$tagSuffix")
                                )
                            }
                        }
                    }
                }

                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                AlertToggleRow(
                    title = "Rappel réouverture (15 min avant)",
                    subtitle = "Alarme locale avant la reprise du marché après un week-end ou un jour férié.",
                    checked = uiState.settings.reopenAlertsEnabled,
                    testTag = "reopen_alerts_switch",
                    onToggle = { enabled ->
                        if (enabled) requestThenRun { onToggleReopenAlerts(true) }
                        else onToggleReopenAlerts(false)
                    }
                )
            }
        }

        // Card 2: Custom Price Target
        Surface(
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
                Text(
                    text = "ALERTE PRIX CIBLE XAUUSD",
                    style = MaterialTheme.typography.labelMedium,
                    color = marketColors.goldAccent
                )
                val activeTarget = uiState.settings.customAlertPrice
                if (activeTarget != null) {
                    val dir = if (uiState.settings.customAlertAbove) "≥" else "≤"
                    Text(
                        text = "Cible active : $dir ${String.format(Locale.US, "%.2f", activeTarget)} $",
                        style = MaterialTheme.typography.labelMedium.copy(
                            fontFamily = MonoFontFamily,
                            fontWeight = FontWeight.Bold
                        ),
                        color = marketColors.bullish
                    )
                }
                OutlinedTextField(
                    value = draftAlertPrice,
                    onValueChange = {
                        onDraftAlertPriceChange(it)
                        onAlertFeedbackChange(null)
                    },
                    label = { Text("Prix ($)") },
                    placeholder = {
                        Text(
                            uiState.goldQuote?.price?.let {
                                String.format(Locale.US, "%.2f", it)
                            } ?: "2950.00"
                        )
                    },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(
                        keyboardType = KeyboardType.Decimal,
                        imeAction = ImeAction.Done
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("custom_alert_price_input")
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(
                        selected = draftAlertAbove,
                        onClick = { onDraftAlertAboveChange(true) },
                        label = { Text("Au-dessus (≥)") },
                        modifier = Modifier.testTag("custom_alert_above_chip")
                    )
                    FilterChip(
                        selected = !draftAlertAbove,
                        onClick = { onDraftAlertAboveChange(false) },
                        label = { Text("En-dessous (≤)") },
                        modifier = Modifier.testTag("custom_alert_below_chip")
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Button(
                        onClick = {
                            focusManager.clearFocus()
                            val parsed = draftAlertPrice.replace(",", ".").trim().toDoubleOrNull()
                            if (parsed != null && parsed > 0.0) {
                                requestThenRun {
                                    onSaveCustomPriceAlert(parsed, draftAlertAbove)
                                    onAlertFeedbackChange("Alerte armée à ${String.format(Locale.US, "%.2f", parsed)} $")
                                }
                            } else {
                                onAlertFeedbackChange("Saisissez un prix numérique valide.")
                            }
                        },
                        modifier = Modifier
                            .weight(1f)
                            .testTag("save_custom_alert_button"),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = marketColors.goldAccent,
                            contentColor = MaterialTheme.colorScheme.onPrimary
                        )
                    ) {
                        Text("Activer", style = MaterialTheme.typography.labelMedium)
                    }
                    if (activeTarget != null || draftAlertPrice.isNotBlank()) {
                        OutlinedButton(
                            onClick = {
                                focusManager.clearFocus()
                                onDraftAlertPriceChange("")
                                onAlertFeedbackChange("Alerte cible supprimée.")
                                onSaveCustomPriceAlert(null, draftAlertAbove)
                            },
                            modifier = Modifier.testTag("clear_custom_alert_button")
                        ) {
                            Text("Effacer", style = MaterialTheme.typography.labelMedium)
                        }
                    }
                }
                alertFeedback?.let { msg ->
                    Text(
                        text = msg,
                        style = MaterialTheme.typography.labelSmall,
                        color = marketColors.goldAccent
                    )
                }
            }
        }

        // Card 3: Sound & Volume
        Surface(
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
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.MusicNote,
                        contentDescription = null,
                        tint = marketColors.goldAccent,
                        modifier = Modifier.size(18.dp)
                    )
                    Text(
                        text = "SON & VOLUME DES NOTIFICATIONS",
                        style = MaterialTheme.typography.labelMedium,
                        color = marketColors.goldAccent
                    )
                }

                Text(
                    text = "Son actuel : ${uiState.settings.notificationSoundName}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Button(
                        onClick = onPickAudioFile,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = marketColors.goldAccent,
                            contentColor = MaterialTheme.colorScheme.onPrimary
                        ),
                        modifier = Modifier.testTag("pick_audio_file_button")
                    ) {
                        Icon(
                            imageVector = Icons.Default.AudioFile,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                        Text(text = "  Musique (MP3)", style = MaterialTheme.typography.labelMedium)
                    }

                    OutlinedButton(
                        onClick = onOpenSoundPicker,
                        modifier = Modifier.testTag("pick_notification_sound_button")
                    ) {
                        Icon(
                            imageVector = Icons.Default.MusicNote,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                        Text(text = "  Sonneries", style = MaterialTheme.typography.labelMedium)
                    }

                    OutlinedButton(
                        onClick = {
                            requestThenRun {
                                XauNotificationHelper.showTestNotification(context)
                                onSoundFeedbackChange(
                                    if (isCustomFile) "Lecture du test (arrêt auto après 12 s)."
                                    else "Notification de test envoyée."
                                )
                            }
                        },
                        modifier = Modifier.testTag("test_notification_sound_button")
                    ) {
                        Icon(
                            imageVector = Icons.Default.PlayArrow,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                        Text(text = " Tester", style = MaterialTheme.typography.labelMedium)
                    }

                    if (isCustomFile) {
                        OutlinedButton(
                            onClick = {
                                XauCustomSoundPlayer.stop()
                                onSoundFeedbackChange("Lecture arrêtée.")
                            },
                            modifier = Modifier.testTag("stop_notification_sound_button")
                        ) {
                            Icon(
                                imageVector = Icons.Default.Stop,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp)
                            )
                            Text(text = " Stop", style = MaterialTheme.typography.labelMedium)
                        }
                    }

                    if (uiState.settings.notificationSoundUri.isNotBlank()) {
                        OutlinedButton(
                            onClick = {
                                XauCustomSoundPlayer.clearCopiedSound(context)
                                onSetNotificationSound("", "Son par défaut")
                                onSoundFeedbackChange("Son par défaut Android rétabli.")
                            },
                            modifier = Modifier.testTag("reset_notification_sound_button")
                        ) {
                            Text(text = "Par défaut", style = MaterialTheme.typography.labelMedium)
                        }
                    }
                }

                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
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
                                imageVector = if (draftVolume <= 0f) Icons.Default.VolumeOff else Icons.Default.VolumeUp,
                                contentDescription = "Volume des notifications",
                                tint = marketColors.goldAccent,
                                modifier = Modifier.size(18.dp)
                            )
                            Text(
                                text = "Volume des notifications",
                                style = MaterialTheme.typography.labelLarge
                            )
                        }
                        Text(
                            text = "${draftVolume.toInt()}%",
                            style = MaterialTheme.typography.labelLarge.copy(
                                fontFamily = MonoFontFamily,
                                fontWeight = FontWeight.Bold,
                                fontFeatureSettings = "tnum"
                            ),
                            color = marketColors.goldAccent
                        )
                    }

                    Slider(
                        value = draftVolume,
                        onValueChange = onDraftVolumeChange,
                        onValueChangeFinished = {
                            val pct = draftVolume.toInt().coerceIn(0, 100)
                            onSetNotificationVolume(pct)
                            onSoundFeedbackChange("Volume réglé à $pct%.")
                        },
                        valueRange = 0f..100f,
                        colors = SliderDefaults.colors(
                            thumbColor = marketColors.goldAccent,
                            activeTrackColor = marketColors.goldAccent,
                            inactiveTrackColor = MaterialTheme.colorScheme.outlineVariant
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("notification_volume_slider")
                    )

                    Text(
                        text = if (isCustomFile) {
                            "Appliqué directement à votre musique MP3 importée."
                        } else {
                            "Ajuste le volume des alertes système Android (selon le mode Ne pas déranger)."
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                OutlinedButton(
                    onClick = onOpenAndroidNotificationSettings,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("open_system_notification_settings_button")
                ) {
                    Icon(
                        imageVector = Icons.Default.Settings,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp)
                    )
                    Text(
                        text = "  Réglages système (vibreur / écran verrouillé)",
                        style = MaterialTheme.typography.labelSmall,
                        textAlign = TextAlign.Center
                    )
                }

                soundFeedback?.let { msg ->
                    Text(
                        text = msg,
                        style = MaterialTheme.typography.labelSmall,
                        color = marketColors.goldAccent
                    )
                }
            }
        }
    }
}

@Composable
private fun AlertToggleRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    testTag: String,
    onToggle: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(text = title, style = MaterialTheme.typography.titleSmall)
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Switch(
            checked = checked,
            onCheckedChange = onToggle,
            modifier = Modifier.testTag(testTag)
        )
    }
}
