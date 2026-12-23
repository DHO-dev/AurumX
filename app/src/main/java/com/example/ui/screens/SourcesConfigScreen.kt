package com.example.ui.screens

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.media.RingtoneManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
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
import androidx.compose.material.icons.filled.DataUsage
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.AudioFile
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material.icons.filled.VolumeOff
import androidx.compose.material.icons.filled.VolumeUp
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.local.DataUsageTracker
import com.example.model.NewsSourceCatalog
import com.example.model.SourceAvailability
import com.example.notifications.XauCustomSoundPlayer
import com.example.notifications.XauNotificationHelper
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import com.example.ui.AurumUiState
import com.example.ui.components.TimeFormatters
import com.example.ui.theme.LocalMarketColors
import com.example.ui.theme.MonoFontFamily
import java.util.Locale

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SourcesConfigScreen(
    uiState: AurumUiState,
    onSaveGeminiApiKey: (String) -> Unit,
    onToggleDarkTheme: (Boolean) -> Unit,
    onToggleKeepScreenOn: (Boolean) -> Unit,
    onSelectAutoRefreshMinutes: (Int) -> Unit,
    onSelectSpotPollingSeconds: (Int) -> Unit,
    onToggleMacroAlerts: (Boolean) -> Unit,
    onToggleHighImpactNewsAlerts: (Boolean) -> Unit,
    onToggleSessionBriefingAlerts: (Boolean) -> Unit,
    onToggleLevelBreakAlerts: (Boolean) -> Unit,
    onSaveCustomPriceAlert: (Double?, Boolean) -> Unit,
    onSetNotificationSound: (String, String) -> Unit,
    onSetNotificationVolume: (Int) -> Unit,
    onToggleWidgetAutoRefresh: (Boolean) -> Unit,
    onResetDataUsage: () -> Unit,
    onToggleSource: (String, Boolean) -> Unit,
    onClearCacheAndRefresh: () -> Unit,
    modifier: Modifier = Modifier
) {
    val marketColors = LocalMarketColors.current
    val healthById = uiState.sourceHealth.associateBy { it.sourceId }
    val focusManager = LocalFocusManager.current
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()

    var draftApiKey by rememberSaveable { mutableStateOf(uiState.settings.geminiApiKey) }
    var showApiKey by rememberSaveable { mutableStateOf(false) }
    var savedFeedback by remember { mutableStateOf(false) }
    var draftAlertPrice by rememberSaveable {
        mutableStateOf(
            uiState.settings.customAlertPrice?.let { String.format(Locale.US, "%.2f", it) }.orEmpty()
        )
    }
    var draftAlertAbove by rememberSaveable { mutableStateOf(uiState.settings.customAlertAbove) }
    var alertFeedback by remember { mutableStateOf<String?>(null) }
    var soundFeedback by remember { mutableStateOf<String?>(null) }
    var draftVolume by remember { mutableFloatStateOf(uiState.settings.notificationVolumePercent.toFloat()) }
    LaunchedEffect(uiState.settings.notificationVolumePercent) {
        draftVolume = uiState.settings.notificationVolumePercent.toFloat()
    }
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

    fun openAndroidNotificationSettings() {
        val intent = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).apply {
                putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
            }
        } else {
            Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                data = Uri.fromParts("package", context.packageName, null)
            }
        }
        runCatching { context.startActivity(intent) }
    }

    fun savePickedAudioUri(pickedUri: Uri?) {
        val defaultUri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)
        when {
            pickedUri == null -> {
                XauCustomSoundPlayer.clearCopiedSound(context)
                onSetNotificationSound(XauNotificationHelper.SOUND_SILENT_SENTINEL, "Silencieux")
                soundFeedback = "Alertes réglées sur Silencieux."
            }
            pickedUri == defaultUri -> {
                XauCustomSoundPlayer.clearCopiedSound(context)
                onSetNotificationSound("", "Son par défaut")
                soundFeedback = "Son par défaut Android rétabli."
            }
            XauCustomSoundPlayer.isExternalContentUri(pickedUri) -> {
                soundFeedback = "Importation de la musique en cours..."
                coroutineScope.launch {
                    val copied = withContext(Dispatchers.IO) {
                        XauCustomSoundPlayer.copyPickedAudioToInternalStorage(context, pickedUri)
                    }
                    if (copied != null) {
                        onSetNotificationSound(
                            "${XauNotificationHelper.SOUND_FILE_PREFIX}${copied.absolutePath}",
                            copied.displayName
                        )
                        soundFeedback = "Musique enregistrée : ${copied.displayName} (appuyez sur Tester)"
                    } else {
                        soundFeedback = "Impossible de lire ce fichier audio. Essayez un autre MP3/WAV."
                    }
                }
            }
            else -> {
                XauCustomSoundPlayer.clearCopiedSound(context)
                val title = XauNotificationHelper.resolveRingtoneTitle(context, pickedUri)
                onSetNotificationSound(pickedUri.toString(), title)
                soundFeedback = "Son enregistré : $title (appuyez sur Tester)"
            }
        }
    }

    val audioFilePickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { pickedUri ->
        if (pickedUri != null) {
            savePickedAudioUri(pickedUri)
        }
    }

    val ringtonePickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            val data = result.data
            val pickedUri: Uri? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                data?.getParcelableExtra(RingtoneManager.EXTRA_RINGTONE_PICKED_URI, Uri::class.java)
            } else {
                @Suppress("DEPRECATION")
                data?.getParcelableExtra(RingtoneManager.EXTRA_RINGTONE_PICKED_URI)
            }
            savePickedAudioUri(pickedUri)
        }
    }

    fun openSoundPicker() {
        val currentRaw = uiState.settings.notificationSoundUri
        val existingUri: Uri? = when {
            currentRaw == XauNotificationHelper.SOUND_SILENT_SENTINEL -> null
            currentRaw.startsWith(XauNotificationHelper.SOUND_FILE_PREFIX) -> null
            currentRaw.isNotBlank() -> runCatching { Uri.parse(currentRaw) }.getOrNull()
            else -> RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)
        }
        val intent = Intent(RingtoneManager.ACTION_RINGTONE_PICKER).apply {
            putExtra(RingtoneManager.EXTRA_RINGTONE_TYPE, RingtoneManager.TYPE_NOTIFICATION)
            putExtra(RingtoneManager.EXTRA_RINGTONE_TITLE, "Son des alertes XauCore")
            putExtra(RingtoneManager.EXTRA_RINGTONE_SHOW_DEFAULT, true)
            putExtra(RingtoneManager.EXTRA_RINGTONE_SHOW_SILENT, true)
            putExtra(
                RingtoneManager.EXTRA_RINGTONE_DEFAULT_URI,
                RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)
            )
            putExtra(RingtoneManager.EXTRA_RINGTONE_EXISTING_URI, existingUri)
        }
        runCatching { ringtonePickerLauncher.launch(intent) }
            .onFailure { openAndroidNotificationSettings() }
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
    LaunchedEffect(uiState.settings.customAlertPrice, uiState.settings.customAlertAbove) {
        val currentTarget = uiState.settings.customAlertPrice
        if (currentTarget != null && draftAlertPrice.isEmpty()) {
            draftAlertPrice = String.format(Locale.US, "%.2f", currentTarget)
            draftAlertAbove = uiState.settings.customAlertAbove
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

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Garder l'écran allumé",
                                style = MaterialTheme.typography.titleSmall
                            )
                            Text(
                                text = "Empêche la mise en veille pendant vos sessions de scalping actives.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Switch(
                            checked = uiState.settings.keepScreenOn,
                            onCheckedChange = onToggleKeepScreenOn,
                            modifier = Modifier.testTag("keep_screen_on_switch")
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Mise à jour auto du widget (20 s)",
                                style = MaterialTheme.typography.titleSmall
                            )
                            Text(
                                text = "Actualise Spot, % et session EAT toutes les 20 s écran allumé (~1 Ko/tick, pause week-end & écran éteint).",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Switch(
                            checked = uiState.settings.widgetAutoRefreshEnabled,
                            onCheckedChange = onToggleWidgetAutoRefresh,
                            modifier = Modifier.testTag("widget_auto_refresh_switch")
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

        // Mobile data consumption meter + ETag/304 status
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
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.DataUsage,
                                contentDescription = null,
                                tint = marketColors.goldAccent,
                                modifier = Modifier.size(18.dp)
                            )
                            Text(
                                text = "DATA & CONSOMMATION (AUJOURD'HUI EAT)",
                                style = MaterialTheme.typography.labelMedium,
                                color = marketColors.goldAccent
                            )
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .padding(end = 12.dp),
                            verticalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            Text(
                                text = DataUsageTracker.formatBytesFr(uiState.todayDataBytes),
                                style = MaterialTheme.typography.headlineSmall.copy(
                                    fontFamily = MonoFontFamily,
                                    fontWeight = FontWeight.Bold,
                                    fontFeatureSettings = "tnum"
                                ),
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = "HTTP ETag / 304, cache local hors-ligne & anti-doublon news actifs.",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        OutlinedButton(
                            onClick = onResetDataUsage,
                            modifier = Modifier.testTag("reset_data_usage_button")
                        ) {
                            Text("Réinitialiser", style = MaterialTheme.typography.labelSmall)
                        }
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

                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Cassure PDH / PDL / Range Asie",
                                style = MaterialTheme.typography.titleSmall
                            )
                            Text(
                                text = "Alerte locale lorsqu'XAUUSD casse un niveau clé du jour (1 fois / jour).",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Switch(
                            checked = uiState.settings.levelBreakAlertsEnabled,
                            onCheckedChange = { enabled ->
                                if (enabled) requestThenRun { onToggleLevelBreakAlerts(true) }
                                else onToggleLevelBreakAlerts(false)
                            },
                            modifier = Modifier.testTag("level_break_alerts_switch")
                        )
                    }

                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            text = "Alerte prix cible XAUUSD",
                            style = MaterialTheme.typography.titleSmall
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
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            OutlinedTextField(
                                value = draftAlertPrice,
                                onValueChange = {
                                    draftAlertPrice = it
                                    alertFeedback = null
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
                                    .weight(1f)
                                    .testTag("custom_alert_price_input")
                            )
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            FilterChip(
                                selected = draftAlertAbove,
                                onClick = { draftAlertAbove = true },
                                label = { Text("Au-dessus (≥)") },
                                modifier = Modifier.testTag("custom_alert_above_chip")
                            )
                            FilterChip(
                                selected = !draftAlertAbove,
                                onClick = { draftAlertAbove = false },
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
                                            alertFeedback = "Alerte armée à ${String.format(Locale.US, "%.2f", parsed)} $"
                                        }
                                    } else {
                                        alertFeedback = "Saisissez un prix numérique valide."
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
                                        draftAlertPrice = ""
                                        alertFeedback = "Alerte cible supprimée."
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

                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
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
                                text = "Son des notifications",
                                style = MaterialTheme.typography.titleSmall
                            )
                        }

                        val isCustomFile = uiState.settings.notificationSoundUri.startsWith(
                            XauNotificationHelper.SOUND_FILE_PREFIX
                        )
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
                                onClick = {
                                    runCatching { audioFilePickerLauncher.launch(arrayOf("audio/*")) }
                                        .onFailure { openSoundPicker() }
                                },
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
                                Text(
                                    text = "  Musique (MP3)",
                                    style = MaterialTheme.typography.labelMedium
                                )
                            }

                            OutlinedButton(
                                onClick = { openSoundPicker() },
                                modifier = Modifier.testTag("pick_notification_sound_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Default.MusicNote,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp)
                                )
                                Text(
                                    text = "  Sonneries",
                                    style = MaterialTheme.typography.labelMedium
                                )
                            }

                            OutlinedButton(
                                onClick = {
                                    requestThenRun {
                                        XauNotificationHelper.showTestNotification(context)
                                        soundFeedback = if (isCustomFile) {
                                            "Lecture du test (arrêt auto après 12 s)."
                                        } else {
                                            "Notification de test envoyée."
                                        }
                                    }
                                },
                                modifier = Modifier.testTag("test_notification_sound_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Default.PlayArrow,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp)
                                )
                                Text(
                                    text = " Tester",
                                    style = MaterialTheme.typography.labelMedium
                                )
                            }

                            if (isCustomFile) {
                                OutlinedButton(
                                    onClick = {
                                        XauCustomSoundPlayer.stop()
                                        soundFeedback = "Lecture arrêtée."
                                    },
                                    modifier = Modifier.testTag("stop_notification_sound_button")
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Stop,
                                        contentDescription = null,
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Text(
                                        text = " Stop",
                                        style = MaterialTheme.typography.labelMedium
                                    )
                                }
                            }

                            if (uiState.settings.notificationSoundUri.isNotBlank()) {
                                OutlinedButton(
                                    onClick = {
                                        XauCustomSoundPlayer.clearCopiedSound(context)
                                        onSetNotificationSound("", "Son par défaut")
                                        soundFeedback = "Son par défaut Android rétabli."
                                    },
                                    modifier = Modifier.testTag("reset_notification_sound_button")
                                ) {
                                    Text(
                                        text = "Par défaut",
                                        style = MaterialTheme.typography.labelMedium
                                    )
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
                                onValueChange = { draftVolume = it },
                                onValueChangeFinished = {
                                    val pct = draftVolume.toInt().coerceIn(0, 100)
                                    onSetNotificationVolume(pct)
                                    soundFeedback = "Volume réglé à $pct%."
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
                            onClick = { openAndroidNotificationSettings() },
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
