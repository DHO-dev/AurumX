package com.example.desktop.data

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import okhttp3.Interceptor
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.Properties
import java.util.TimeZone

data class DesktopSettings(
    val darkTheme: Boolean = true,
    val autoRefreshMinutes: Int = 5,
    val spotPollingSeconds: Int = 20,
    val geminiApiKey: String = System.getenv("GEMINI_API_KEY")?.trim().orEmpty(),
    val disabledSourceIds: Set<String> = emptySet(),
    val macroAlertsEnabled: Boolean = true,
    val highImpactNewsAlertsEnabled: Boolean = true,
    val levelBreakAlertsEnabled: Boolean = false,
    val spikeAlertsEnabled: Boolean = false,
    val spikeAlertThresholdUsd: Double = 5.0,
    val spreadAlertsEnabled: Boolean = false,
    val spreadAlertThresholdUsd: Double = 0.80,
    val reopenAlertsEnabled: Boolean = true,
    val customAlertPrice: Double? = null,
    val customAlertAbove: Boolean = true,
    val soundEnabled: Boolean = true,
    val ecoMode4G: Boolean = false,
    val minimizeToTray: Boolean = false,
    val sessionBriefingsEnabled: Boolean = true,
    val windowWidthDp: Int = 1260,
    val windowHeightDp: Int = 800,
    val windowMaximized: Boolean = false
) {
    val effectiveSpotSeconds: Int
        get() = if (ecoMode4G) {
            if (spotPollingSeconds == 0) 0 else maxOf(spotPollingSeconds, 60)
        } else spotPollingSeconds

    val effectiveRefreshMinutes: Int
        get() = if (ecoMode4G) {
            if (autoRefreshMinutes == 0) 0 else maxOf(autoRefreshMinutes, 30)
        } else autoRefreshMinutes
}

/**
 * Lightweight local persistence stored in %USERPROFILE%/.xaucore/ (no database dependency).
 */
class DesktopStorage {
    private val appDir: File = File(System.getProperty("user.home"), ".xaucore").apply { runCatching { mkdirs() } }
    private val settingsFile = File(appDir, "settings.properties")
    private val usageFile = File(appDir, "data_usage.properties")
    private val etagsFile = File(appDir, "http_cache.properties")
    private val snapshotFile = File(appDir, "snapshot.json")
    private val crashLogFile = File(appDir, "crash.log")

    private val _settings = MutableStateFlow(loadSettings())
    val settings: StateFlow<DesktopSettings> = _settings.asStateFlow()

    private val etagsProps = Properties().apply {
        if (etagsFile.exists()) {
            runCatching { etagsFile.inputStream().use { load(it) } }
        }
    }

    private fun loadSettings(): DesktopSettings {
        val props = Properties()
        if (settingsFile.exists()) {
            runCatching { settingsFile.inputStream().use { props.load(it) } }
        }
        val envKey = System.getenv("GEMINI_API_KEY")?.trim().orEmpty()
        return DesktopSettings(
            darkTheme = props.getProperty("darkTheme", "true").toBooleanStrictOrNull() ?: true,
            autoRefreshMinutes = props.getProperty("autoRefreshMinutes", "5").toIntOrNull()?.coerceAtLeast(0) ?: 5,
            spotPollingSeconds = props.getProperty("spotPollingSeconds", "20").toIntOrNull()?.coerceAtLeast(0) ?: 20,
            geminiApiKey = props.getProperty("geminiApiKey", "").ifBlank { envKey },
            disabledSourceIds = props.getProperty("disabledSourceIds", "")
                .split(',')
                .map { it.trim() }
                .filter { it.isNotEmpty() }
                .toSet(),
            macroAlertsEnabled = props.getProperty("macroAlertsEnabled", "true").toBooleanStrictOrNull() ?: true,
            highImpactNewsAlertsEnabled = props.getProperty("highImpactNewsAlertsEnabled", "true").toBooleanStrictOrNull() ?: true,
            levelBreakAlertsEnabled = props.getProperty("levelBreakAlertsEnabled", "false").toBooleanStrictOrNull() ?: false,
            spikeAlertsEnabled = props.getProperty("spikeAlertsEnabled", "false").toBooleanStrictOrNull() ?: false,
            spikeAlertThresholdUsd = props.getProperty("spikeAlertThresholdUsd", "5.0").toDoubleOrNull()?.coerceIn(2.0, 50.0) ?: 5.0,
            spreadAlertsEnabled = props.getProperty("spreadAlertsEnabled", "false").toBooleanStrictOrNull() ?: false,
            spreadAlertThresholdUsd = props.getProperty("spreadAlertThresholdUsd", "0.80").toDoubleOrNull()?.coerceIn(0.30, 5.0) ?: 0.80,
            reopenAlertsEnabled = props.getProperty("reopenAlertsEnabled", "true").toBooleanStrictOrNull() ?: true,
            customAlertPrice = props.getProperty("customAlertPrice", "").toDoubleOrNull()?.takeIf { it > 0.0 },
            customAlertAbove = props.getProperty("customAlertAbove", "true").toBooleanStrictOrNull() ?: true,
            soundEnabled = props.getProperty("soundEnabled", "true").toBooleanStrictOrNull() ?: true,
            ecoMode4G = props.getProperty("ecoMode4G", "false").toBooleanStrictOrNull() ?: false,
            minimizeToTray = props.getProperty("minimizeToTray", "false").toBooleanStrictOrNull() ?: false,
            sessionBriefingsEnabled = props.getProperty("sessionBriefingsEnabled", "true").toBooleanStrictOrNull() ?: true,
            windowWidthDp = props.getProperty("windowWidthDp", "1260").toIntOrNull()?.coerceIn(880, 3840) ?: 1260,
            windowHeightDp = props.getProperty("windowHeightDp", "800").toIntOrNull()?.coerceIn(620, 2160) ?: 800,
            windowMaximized = props.getProperty("windowMaximized", "false").toBooleanStrictOrNull() ?: false
        )
    }

    @Synchronized
    fun updateSettings(transform: (DesktopSettings) -> DesktopSettings) {
        val next = transform(_settings.value)
        _settings.value = next
        val props = Properties().apply {
            setProperty("darkTheme", next.darkTheme.toString())
            setProperty("autoRefreshMinutes", next.autoRefreshMinutes.toString())
            setProperty("spotPollingSeconds", next.spotPollingSeconds.toString())
            setProperty("geminiApiKey", next.geminiApiKey.trim())
            setProperty("disabledSourceIds", next.disabledSourceIds.joinToString(","))
            setProperty("macroAlertsEnabled", next.macroAlertsEnabled.toString())
            setProperty("highImpactNewsAlertsEnabled", next.highImpactNewsAlertsEnabled.toString())
            setProperty("levelBreakAlertsEnabled", next.levelBreakAlertsEnabled.toString())
            setProperty("spikeAlertsEnabled", next.spikeAlertsEnabled.toString())
            setProperty("spikeAlertThresholdUsd", next.spikeAlertThresholdUsd.toString())
            setProperty("spreadAlertsEnabled", next.spreadAlertsEnabled.toString())
            setProperty("spreadAlertThresholdUsd", next.spreadAlertThresholdUsd.toString())
            setProperty("reopenAlertsEnabled", next.reopenAlertsEnabled.toString())
            next.customAlertPrice?.let { setProperty("customAlertPrice", it.toString()) }
            setProperty("customAlertAbove", next.customAlertAbove.toString())
            setProperty("soundEnabled", next.soundEnabled.toString())
            setProperty("ecoMode4G", next.ecoMode4G.toString())
            setProperty("minimizeToTray", next.minimizeToTray.toString())
            setProperty("sessionBriefingsEnabled", next.sessionBriefingsEnabled.toString())
            setProperty("windowWidthDp", next.windowWidthDp.toString())
            setProperty("windowHeightDp", next.windowHeightDp.toString())
            setProperty("windowMaximized", next.windowMaximized.toString())
        }
        runCatching {
            settingsFile.outputStream().use { props.store(it, "XauCore Desktop Settings") }
        }
    }

    @Synchronized
    fun getEtag(sourceId: String): String? = etagsProps.getProperty("etag.$sourceId")?.takeIf { it.isNotBlank() }

    @Synchronized
    fun getLastModified(sourceId: String): String? = etagsProps.getProperty("lm.$sourceId")?.takeIf { it.isNotBlank() }

    @Synchronized
    fun saveHttpValidators(sourceId: String, etag: String?, lastModified: String?) {
        var changed = false
        if (!etag.isNullOrBlank()) {
            etagsProps.setProperty("etag.$sourceId", etag)
            changed = true
        }
        if (!lastModified.isNullOrBlank()) {
            etagsProps.setProperty("lm.$sourceId", lastModified)
            changed = true
        }
        if (changed) {
            runCatching { etagsFile.outputStream().use { etagsProps.store(it, "XauCore HTTP Cache") } }
        }
    }

    @Synchronized
    fun clearHttpValidators() {
        etagsProps.clear()
        runCatching { etagsFile.delete() }
    }

    fun getUsageFile(): File = usageFile
    fun getSnapshotFile(): File = snapshotFile
    fun getCrashLogFile(): File = crashLogFile
    fun getDataDir(): File = appDir

    fun clearSnapshot() {
        runCatching { snapshotFile.delete() }
    }
}

object DesktopDataUsageTracker {
    private val _todayBytes = MutableStateFlow(0L)
    val todayBytes: StateFlow<Long> = _todayBytes.asStateFlow()

    @Volatile
    private var currentDayKey: String = todayKey()
    private var usageFile: File? = null

    private fun todayKey(): String = SimpleDateFormat("yyyy-MM-dd", Locale.US).apply {
        timeZone = TimeZone.getTimeZone("Indian/Antananarivo")
    }.format(Date())

    @Synchronized
    fun init(file: File) {
        usageFile = file
        currentDayKey = todayKey()
        if (file.exists()) {
            runCatching {
                val props = Properties()
                file.inputStream().use { props.load(it) }
                if (props.getProperty("day") == currentDayKey) {
                    _todayBytes.value = props.getProperty("bytes", "0").toLongOrNull() ?: 0L
                }
            }
        }
    }

    @Synchronized
    fun addBytes(bytes: Long) {
        if (bytes <= 0L) return
        val key = todayKey()
        if (key != currentDayKey) {
            currentDayKey = key
            _todayBytes.value = 0L
        }
        val next = _todayBytes.value + bytes
        _todayBytes.value = next
        persist(key, next)
    }

    @Synchronized
    fun reset() {
        currentDayKey = todayKey()
        _todayBytes.value = 0L
        persist(currentDayKey, 0L)
    }

    private fun persist(day: String, bytes: Long) {
        val f = usageFile ?: return
        runCatching {
            val props = Properties()
            props.setProperty("day", day)
            props.setProperty("bytes", bytes.toString())
            f.outputStream().use { props.store(it, "XauCore Daily Data Usage") }
        }
    }

    fun networkInterceptor(): Interceptor = Interceptor { chain ->
        val request = chain.request()
        val reqHeaderBytes = request.headers.byteCount()
        val reqBytes = request.body?.contentLength()?.coerceAtLeast(0L) ?: 0L
        val response = chain.proceed(request)
        val respHeaderBytes = response.headers.byteCount()
        val respBytes = response.body?.contentLength()?.takeIf { it > 0L } ?: 0L
        addBytes(reqHeaderBytes + reqBytes + respHeaderBytes + respBytes)
        response
    }

    fun formatBytes(bytes: Long): String {
        if (bytes < 1024L) return "$bytes o"
        val kb = bytes / 1024.0
        if (kb < 1024.0) return String.format(Locale.US, "%.1f Ko", kb)
        val mb = kb / 1024.0
        return String.format(Locale.US, "%.2f Mo", mb)
    }
}
