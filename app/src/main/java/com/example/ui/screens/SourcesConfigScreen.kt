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
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DataUsage
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.RssFeed
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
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
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.notifications.XauCustomSoundPlayer
import com.example.notifications.XauNotificationHelper
import com.example.ui.AurumUiState
import com.example.ui.screens.settings.SettingsAiKeySection
import com.example.ui.screens.settings.SettingsAlertSection
import com.example.ui.screens.settings.SettingsDataSection
import com.example.ui.screens.settings.SettingsSourcesSection
import com.example.ui.theme.LocalMarketColors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Locale

enum class SettingsSubTab(
    val label: String,
    val icon: ImageVector,
    val testTag: String
) {
    ALERTS("Alertes", Icons.Default.NotificationsActive, "settings_tab_alerts"),
    DATA("Data", Icons.Default.DataUsage, "settings_tab_data"),
    SOURCES("Flux", Icons.Default.RssFeed, "settings_tab_sources"),
    AI_KEY("Clé IA", Icons.Default.Key, "settings_tab_ai")
}

@Composable
fun SourcesConfigScreen(
    uiState: AurumUiState,
    initialSubTab: SettingsSubTab? = null,
    onConsumeInitialSubTab: () -> Unit = {},
    onSaveGeminiApiKey: (String) -> Unit,
    onToggleDarkTheme: (Boolean) -> Unit,
    onToggleKeepScreenOn: (Boolean) -> Unit,
    onSelectAutoRefreshMinutes: (Int) -> Unit,
    onSelectSpotPollingSeconds: (Int) -> Unit,
    onToggleMacroAlerts: (Boolean) -> Unit,
    onToggleHighImpactNewsAlerts: (Boolean) -> Unit,
    onToggleSessionBriefingAlerts: (Boolean) -> Unit,
    onToggleLevelBreakAlerts: (Boolean) -> Unit,
    onToggleSpikeAlerts: (Boolean) -> Unit,
    onSelectSpikeThreshold: (Double) -> Unit,
    onToggleSpreadAlerts: (Boolean) -> Unit,
    onSelectSpreadThreshold: (Double) -> Unit,
    onToggleReopenAlerts: (Boolean) -> Unit,
    onToggleEcoMobileData: (Boolean) -> Unit,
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
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()

    var selectedTab by rememberSaveable { mutableStateOf(initialSubTab ?: SettingsSubTab.ALERTS) }
    LaunchedEffect(initialSubTab) {
        if (initialSubTab != null) {
            selectedTab = initialSubTab
            onConsumeInitialSubTab()
        }
    }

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
        if (pickedUri != null) savePickedAudioUri(pickedUri)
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
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "RÉGLAGES & SOURCES",
                    style = MaterialTheme.typography.labelLarge,
                    color = marketColors.goldAccent
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    SettingsSubTab.entries.forEach { tab ->
                        val selected = selectedTab == tab
                        Surface(
                            onClick = { selectedTab = tab },
                            modifier = Modifier
                                .weight(1f)
                                .minimumInteractiveComponentSize()
                                .testTag(tab.testTag),
                            shape = RoundedCornerShape(10.dp),
                            color = if (selected) {
                                marketColors.bullishContainer
                            } else {
                                MaterialTheme.colorScheme.surface
                            },
                            border = BorderStroke(
                                width = 1.dp,
                                color = if (selected) {
                                    marketColors.bullish.copy(alpha = 0.65f)
                                } else {
                                    MaterialTheme.colorScheme.outlineVariant
                                }
                            )
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 4.dp, vertical = 9.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(3.dp)
                            ) {
                                Icon(
                                    imageVector = tab.icon,
                                    contentDescription = tab.label,
                                    tint = if (selected) marketColors.bullish else MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(18.dp)
                                )
                                Text(
                                    text = tab.label,
                                    style = MaterialTheme.typography.labelSmall.copy(
                                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
                                    ),
                                    color = if (selected) marketColors.bullish else MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }
            }
        }

        item(key = "settings_section_${selectedTab.name}") {
            when (selectedTab) {
                SettingsSubTab.ALERTS -> SettingsAlertSection(
                    uiState = uiState,
                    hasNotifPermission = hasNotifPermission,
                    draftAlertPrice = draftAlertPrice,
                    onDraftAlertPriceChange = { draftAlertPrice = it },
                    draftAlertAbove = draftAlertAbove,
                    onDraftAlertAboveChange = { draftAlertAbove = it },
                    alertFeedback = alertFeedback,
                    onAlertFeedbackChange = { alertFeedback = it },
                    draftVolume = draftVolume,
                    onDraftVolumeChange = { draftVolume = it },
                    soundFeedback = soundFeedback,
                    onSoundFeedbackChange = { soundFeedback = it },
                    requestThenRun = ::requestThenRun,
                    onToggleMacroAlerts = onToggleMacroAlerts,
                    onToggleHighImpactNewsAlerts = onToggleHighImpactNewsAlerts,
                    onToggleSessionBriefingAlerts = onToggleSessionBriefingAlerts,
                    onToggleLevelBreakAlerts = onToggleLevelBreakAlerts,
                    onToggleSpikeAlerts = onToggleSpikeAlerts,
                    onSelectSpikeThreshold = onSelectSpikeThreshold,
                    onToggleSpreadAlerts = onToggleSpreadAlerts,
                    onSelectSpreadThreshold = onSelectSpreadThreshold,
                    onToggleReopenAlerts = onToggleReopenAlerts,
                    onSaveCustomPriceAlert = onSaveCustomPriceAlert,
                    onSetNotificationSound = onSetNotificationSound,
                    onSetNotificationVolume = onSetNotificationVolume,
                    onPickAudioFile = {
                        runCatching { audioFilePickerLauncher.launch(arrayOf("audio/*")) }
                            .onFailure { openSoundPicker() }
                    },
                    onOpenSoundPicker = ::openSoundPicker,
                    onOpenAndroidNotificationSettings = ::openAndroidNotificationSettings
                )
                SettingsSubTab.DATA -> SettingsDataSection(
                    uiState = uiState,
                    onToggleDarkTheme = onToggleDarkTheme,
                    onToggleKeepScreenOn = onToggleKeepScreenOn,
                    onToggleWidgetAutoRefresh = onToggleWidgetAutoRefresh,
                    onToggleEcoMobileData = onToggleEcoMobileData,
                    onSelectAutoRefreshMinutes = onSelectAutoRefreshMinutes,
                    onSelectSpotPollingSeconds = onSelectSpotPollingSeconds,
                    onResetDataUsage = onResetDataUsage,
                    onClearCacheAndRefresh = onClearCacheAndRefresh
                )
                SettingsSubTab.SOURCES -> SettingsSourcesSection(
                    uiState = uiState,
                    onToggleSource = onToggleSource
                )
                SettingsSubTab.AI_KEY -> SettingsAiKeySection(
                    uiState = uiState,
                    draftApiKey = draftApiKey,
                    onDraftApiKeyChange = { draftApiKey = it },
                    showApiKey = showApiKey,
                    onToggleShowApiKey = { showApiKey = !showApiKey },
                    savedFeedback = savedFeedback,
                    onSavedFeedbackChange = { savedFeedback = it },
                    onSaveGeminiApiKey = onSaveGeminiApiKey
                )
            }
        }
    }
}
