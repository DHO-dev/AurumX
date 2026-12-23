package com.example.ui.screens

import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.model.NewsSourceCatalog
import com.example.model.SourceAvailability
import com.example.notifications.XauNotificationHelper
import com.example.ui.AurumUiState
import com.example.ui.components.TimeFormatters
import com.example.ui.theme.LocalMarketColors

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SourcesConfigScreen(
    uiState: AurumUiState,
    onSaveGeminiApiKey: (String) -> Unit,
    onToggleDarkTheme: (Boolean) -> Unit,
    onSelectAutoRefreshMinutes: (Int) -> Unit,
    onSelectSpotPollingSeconds: (Int) -> Unit,
    onToggleMacroAlerts: (Boolean) -> Unit,
    onToggleHighImpactNewsAlerts: (Boolean) -> Unit,
    onToggleSessionBriefingAlerts: (Boolean) -> Unit,
    onToggleSource: (String, Boolean) -> Unit,
    onClearCacheAndRefresh: () -> Unit,
    modifier: Modifier = Modifier
) {
    val marketColors = LocalMarketColors.current
    val healthById = uiState.sourceHealth.associateBy { it.sourceId }
    val focusManager = LocalFocusManager.current
    val context = LocalContext.current

    var draftApiKey by rememberSaveable { mutableStateOf(uiState.settings.geminiApiKey) }
    var showApiKey by rememberSaveable { mutableStateOf(false) }
    var savedFeedback by remember { mutableStateOf(false) }
    var hasNotifPermission by remember {
        mutableStateOf(XauNotificationHelper.hasNotificationPermission(context))
    }
    var pendingPermissionAction by remember { mutableStateOf<(() -> Unit)?>(null) }

    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        hasNotifPermission = granted
        if (granted) {
            pendingPermissionAction?.invoke()
        }
        pendingPermissionAction = null
    }

    fun requestThenRun(action: () -> Unit) {
        if (XauNotificationHelper.hasNotificationPermission(context)) {
            hasNotifPermission = true
            action()
        } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            pendingPermissionAction = action
            notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        } else {
            action()
        }
    }

    LaunchedEffect(uiState.settings.geminiApiKey) {
        if (uiState.settings.geminiApiKey != draftApiKey && draftApiKey.isEmpty()) {
            draftApiKey = uiState.settings.geminiApiKey
        }
    }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            Text(
                text = "SOURCES DE DONNÉES & CONFIGURATION",
                style = MaterialTheme.typography.labelLarge,
                color = marketColors.goldAccent
            )
            Text(
                text = "Transparence complète des flux financiers connectés à XauCore. Toute source inaccessible est signalée explicitement sans jamais générer d'information fictive.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 4.dp)
            )
        }

        // Gemini Developer API Key (No App Check / No token expiration)
        item {
            val hasAppKey = uiState.settings.geminiApiKey.isNotBlank()
            val statusColor = when {
                hasAppKey -> marketColors.bullish
                uiState.isUsingBuildConfigKey -> marketColors.goldAccent
                else -> marketColors.bearish
            }
            val statusLabel = when {
                hasAppKey -> "Clé personnelle active (stockée sur l'appareil)"
                uiState.isUsingBuildConfigKey -> "Clé intégrée au build active"
                else -> "Aucune clé configurée — analyse IA désactivée"
            }

            Surface(
                shape = MaterialTheme.shapes.medium,
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(
                    width = 1.dp,
                    color = if (uiState.isGeminiKeyConfigured) {
                        marketColors.goldAccent.copy(alpha = 0.4f)
                    } else {
                        marketColors.bearish.copy(alpha = 0.55f)
                    }
                )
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
                            imageVector = Icons.Default.Key,
                            contentDescription = "Clé API Gemini",
                            tint = marketColors.goldAccent,
                            modifier = Modifier.size(18.dp)
                        )
                        Text(
                            text = "CLÉ API GEMINI (SANS EXPIRATION)",
                            style = MaterialTheme.typography.labelMedium,
                            color = marketColors.goldAccent
                        )
                    }

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(8.dp)
                                .clip(CircleShape)
                                .background(statusColor)
                        )
                        Text(
                            text = statusLabel,
                            style = MaterialTheme.typography.labelMedium,
                            color = statusColor
                        )
                    }

                    Text(
                        text = "Créez votre clé gratuite sur aistudio.google.com/apikey et collez-la ci-dessous. Elle reste stockée localement sur votre téléphone sans jeton App Check expirant.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )

                    OutlinedTextField(
                        value = draftApiKey,
                        onValueChange = {
                            draftApiKey = it
                            savedFeedback = false
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("gemini_api_key_input"),
                        label = { Text("Clé API Gemini (AIza...)") },
                        placeholder = { Text("AIzaSy...") },
                        singleLine = true,
                        visualTransformation = if (showApiKey) {
                            VisualTransformation.None
                        } else {
                            PasswordVisualTransformation()
                        },
                        keyboardOptions = KeyboardOptions(
                            keyboardType = KeyboardType.Password,
                            imeAction = ImeAction.Done
                        ),
                        keyboardActions = KeyboardActions(
                            onDone = {
                                focusManager.clearFocus()
                                onSaveGeminiApiKey(draftApiKey)
                                savedFeedback = true
                            }
                        ),
                        trailingIcon = {
                            IconButton(
                                onClick = { showApiKey = !showApiKey },
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .testTag("toggle_api_key_visibility_button")
                            ) {
                                Icon(
                                    imageVector = if (showApiKey) Icons.Default.VisibilityOff else Icons.Default.Visibility,
                                    contentDescription = if (showApiKey) "Masquer la clé API" else "Afficher la clé API"
                                )
                            }
                        }
                    )

                    if (savedFeedback) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.CheckCircle,
                                contentDescription = null,
                                tint = marketColors.bullish,
                                modifier = Modifier.size(16.dp)
                            )
                            Text(
                                text = "Clé enregistrée. Synchronisation et analyse IA lancées.",
                                style = MaterialTheme.typography.labelSmall,
                                color = marketColors.bullish
                            )
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Button(
                            onClick = {
                                focusManager.clearFocus()
                                onSaveGeminiApiKey(draftApiKey)
                                savedFeedback = draftApiKey.trim().isNotEmpty()
                            },
                            enabled = draftApiKey.trim().isNotEmpty(),
                            modifier = Modifier
                                .weight(1f)
                                .testTag("save_gemini_api_key_button"),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = marketColors.goldAccent,
                                contentColor = MaterialTheme.colorScheme.onPrimary
                            )
                        ) {
                            Text(
                                text = "Enregistrer & Analyser",
                                style = MaterialTheme.typography.labelMedium
                            )
                        }

                        if (draftApiKey.isNotEmpty() || hasAppKey) {
                            OutlinedButton(
                                onClick = {
                                    focusManager.clearFocus()
                                    draftApiKey = ""
                                    savedFeedback = false
                                    onSaveGeminiApiKey("")
                                },
                                modifier = Modifier.testTag("clear_gemini_api_key_button")
                            ) {
                                Text(
                                    text = "Effacer",
                                    style = MaterialTheme.typography.labelMedium
                                )
                            }
                        }
                    }
                }
            }
        }

        // Session preferences
        item {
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
                    Text(
                        text = "SESSION SCALPING",
                        style = MaterialTheme.typography.labelMedium,
                        color = marketColors.goldAccent
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Thème Pro Noir / Vert / Rouge",
                                style = MaterialTheme.typography.titleSmall
                            )
                            Text(
                                text = "Palette terminal contrastée optimisée pour le scalping.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Switch(
                            checked = uiState.settings.darkTheme,
                            onCheckedChange = onToggleDarkTheme,
                            modifier = Modifier.testTag("theme_switch")
                        )
                    }

                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            text = "Actualisation complète (news + IA)",
                            style = MaterialTheme.typography.titleSmall
                        )
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            listOf(0 to "Manuel", 2 to "2 min", 5 to "5 min", 10 to "10 min").forEach { (mins, label) ->
                                FilterChip(
                                    selected = uiState.settings.autoRefreshMinutes == mins,
                                    onClick = { onSelectAutoRefreshMinutes(mins) },
                                    label = { Text(label) },
                                    modifier = Modifier.testTag("refresh_interval_$mins")
                                )
                            }
                        }
                    }

                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            text = "Prix Spot en direct (0 quota IA)",
                            style = MaterialTheme.typography.titleSmall
                        )
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            listOf(0 to "Off", 15 to "15 s", 20 to "20 s", 30 to "30 s", 60 to "60 s").forEach { (sec, label) ->
                                FilterChip(
                                    selected = uiState.settings.spotPollingSeconds == sec,
                                    onClick = { onSelectSpotPollingSeconds(sec) },
                                    label = { Text(label) },
                                    modifier = Modifier.testTag("spot_polling_$sec")
                                )
                            }
                        }
                        Text(
                            text = if (uiState.isEcoWeekendPaused) {
                                "Mode Éco Data : pause automatique active (marché fermé le week-end)."
                            } else {
                                "Mode Éco Data actif : pause week-end, écran éteint, niveaux mis en cache 10 min et Sniper activé uniquement autour des annonces rouges."
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = marketColors.goldAccent
                        )
                    }

                    OutlinedButton(
                        onClick = onClearCacheAndRefresh,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("clear_cache_button"),
                        colors = ButtonDefaults.outlinedButtonColors(
                            contentColor = marketColors.goldAccent
                        )
                    ) {
                        Icon(Icons.Default.DeleteSweep, contentDescription = null)
                        Text(
                            text = "  Purger le cache local et réanalyser",
                            style = MaterialTheme.typography.labelMedium
                        )
                    }
                }
            }
        }

        // Local notifications for volatility & briefings
        item {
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

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Annonces majeures (15 min avant)",
                                style = MaterialTheme.typography.titleSmall
                            )
                            Text(
                                text = "Rappel avant NFP, CPI, PCE, FOMC et décisions de taux.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Switch(
                            checked = uiState.settings.macroAlertsEnabled,
                            onCheckedChange = { enabled ->
                                if (enabled) requestThenRun { onToggleMacroAlerts(true) }
                                else onToggleMacroAlerts(false)
                            },
                            modifier = Modifier.testTag("macro_alerts_switch")
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Dépêches fort impact (≥ 8/10)",
                                style = MaterialTheme.typography.titleSmall
                            )
                            Text(
                                text = "Alerte immédiate lorsqu'une news majeure est analysée par l'IA.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Switch(
                            checked = uiState.settings.highImpactNewsAlertsEnabled,
                            onCheckedChange = { enabled ->
                                if (enabled) requestThenRun { onToggleHighImpactNewsAlerts(true) }
                                else onToggleHighImpactNewsAlerts(false)
                            },
                            modifier = Modifier.testTag("news_alerts_switch")
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Briefings Londres & New York",
                                style = MaterialTheme.typography.titleSmall
                            )
                            Text(
                                text = "Rappels en semaine à 10h45 EAT (Londres) et 15h45 EAT (NY).",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Switch(
                            checked = uiState.settings.sessionBriefingAlertsEnabled,
                            onCheckedChange = { enabled ->
                                if (enabled) requestThenRun { onToggleSessionBriefingAlerts(true) }
                                else onToggleSessionBriefingAlerts(false)
                            },
                            modifier = Modifier.testTag("briefing_alerts_switch")
                        )
                    }
                }
            }
        }

        item {
            Text(
                text = "FLUX FINANCIERS ACTIFS (${NewsSourceCatalog.allSources.size})",
                style = MaterialTheme.typography.labelMedium,
                color = marketColors.goldAccent
            )
        }

        items(NewsSourceCatalog.allSources, key = { it.id }) { def ->
            val health = healthById[def.id]
            val enabled = def.id !in uiState.settings.disabledSourceIds
            val statusColor = when (health?.availability) {
                SourceAvailability.ONLINE -> marketColors.bullish
                SourceAvailability.UNAVAILABLE -> marketColors.bearish
                SourceAvailability.DISABLED, null -> marketColors.neutral
            }

            Surface(
                shape = MaterialTheme.shapes.medium,
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = def.name,
                                style = MaterialTheme.typography.titleSmall
                            )
                            Text(
                                text = "${def.category.labelFr} • ${def.domain}",
                                style = MaterialTheme.typography.labelSmall,
                                color = marketColors.goldAccent
                            )
                        }
                        Switch(
                            checked = enabled,
                            onCheckedChange = { onToggleSource(def.id, it) },
                            modifier = Modifier.testTag("source_toggle_${def.id}")
                        )
                    }

                    Text(
                        text = def.descriptionFr,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )

                    if (health != null) {
                        val statusLine = when (health.availability) {
                            SourceAvailability.ONLINE ->
                                "Statut : ${health.availability.labelFr} • ${health.itemCount} éléments • ${TimeFormatters.formatClockTimeEat(health.lastCheckedEpochMs)}"
                            SourceAvailability.UNAVAILABLE ->
                                "Statut : Indisponible (${health.errorMessage ?: "erreur"}) • ${TimeFormatters.formatClockTimeEat(health.lastCheckedEpochMs)}"
                            SourceAvailability.DISABLED ->
                                "Statut : Désactivée"
                        }
                        Text(
                            text = statusLine,
                            style = MaterialTheme.typography.labelSmall,
                            color = statusColor
                        )
                    }
                }
            }
        }

        // Legal & Risk disclaimer
        item {
            Surface(
                shape = MaterialTheme.shapes.medium,
                color = marketColors.warningContainer.copy(alpha = 0.65f),
                border = BorderStroke(1.dp, marketColors.warning.copy(alpha = 0.45f))
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(14.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.Top
                ) {
                    Icon(
                        imageVector = Icons.Default.Shield,
                        contentDescription = null,
                        tint = marketColors.warning
                    )
                    Text(
                        text = stringResource(R.string.disclaimer_full),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }
            }
        }
    }
}
