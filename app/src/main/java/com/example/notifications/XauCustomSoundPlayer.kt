package com.example.notifications

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioManager
import android.media.MediaPlayer
import android.media.RingtoneManager
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.provider.OpenableColumns
import android.util.Log
import android.webkit.MimeTypeMap
import java.io.File
import java.io.FileOutputStream

data class CopiedCustomSound(
    val absolutePath: String,
    val displayName: String
)

/**
 * Copies user-selected audio files into app-private storage and plays them directly
 * using USAGE_NOTIFICATION so custom music/MP3 alert sounds work reliably across
 * Android 8-15 and Xiaomi/HyperOS (where SystemUI denies reading external picker URIs).
 */
object XauCustomSoundPlayer {
    private const val TAG = "XauCustomSoundPlayer"
    private const val MAX_AUDIO_BYTES = 15L * 1024L * 1024L // 15 MB safety cap
    private const val DEFAULT_MAX_PLAY_MS = 12_000L
    private const val SOUND_DIR = "notification_sounds"

    private val mainHandler = Handler(Looper.getMainLooper())
    private var activePlayer: MediaPlayer? = null
    private var stopRunnable: Runnable? = null

    fun isExternalContentUri(uri: Uri): Boolean {
        val raw = uri.toString()
        val isInternalSystemTone = raw.startsWith("content://settings/") ||
            raw.startsWith("content://media/internal/")
        return !isInternalSystemTone
    }

    fun resolveDisplayName(context: Context, uri: Uri): String {
        // 1. Prefer real file display name from OpenableColumns (avoids raw numeric IDs like "1002651441")
        runCatching {
            context.contentResolver.query(
                uri,
                arrayOf(OpenableColumns.DISPLAY_NAME),
                null,
                null,
                null
            )?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    if (idx >= 0) {
                        val name = cursor.getString(idx)?.trim()
                        if (!name.isNullOrBlank()) return name
                    }
                }
            }
        }
        // 2. Fallback to RingtoneManager title if readable
        runCatching {
            val rtTitle = RingtoneManager.getRingtone(context, uri)?.getTitle(context)?.trim()
            if (!rtTitle.isNullOrBlank() && !rtTitle.all { it.isDigit() }) {
                return rtTitle
            }
        }
        // 3. Last-segment fallback
        return uri.lastPathSegment
            ?.substringAfterLast('/')
            ?.substringAfterLast(':')
            ?.takeIf { it.isNotBlank() && !it.all { ch -> ch.isDigit() } }
            ?: "Musique personnalisée"
    }

    fun copyPickedAudioToInternalStorage(context: Context, sourceUri: Uri): CopiedCustomSound? {
        return try {
            val resolver = context.contentResolver
            val displayName = resolveDisplayName(context, sourceUri)
            val mime = resolver.getType(sourceUri)
            val extFromName = displayName.substringAfterLast('.', "").lowercase()
            val extFromMime = mime?.let { MimeTypeMap.getSingleton().getExtensionFromMimeType(it) }.orEmpty()
            val ext = when {
                extFromName.matches(Regex("[a-z0-9]{2,5}")) -> extFromName
                extFromMime.matches(Regex("[a-z0-9]{2,5}")) -> extFromMime
                else -> "mp3"
            }

            val dir = File(context.filesDir, SOUND_DIR).apply { mkdirs() }
            // Keep only the newest custom file to avoid wasting device storage
            val tempFile = File(dir, "custom_alert_${System.currentTimeMillis()}.$ext")

            resolver.openInputStream(sourceUri)?.use { input ->
                FileOutputStream(tempFile).use { output ->
                    val buffer = ByteArray(16 * 1024)
                    var total = 0L
                    while (true) {
                        val read = input.read(buffer)
                        if (read <= 0) break
                        total += read
                        if (total > MAX_AUDIO_BYTES) {
                            output.flush()
                            break
                        }
                        output.write(buffer, 0, read)
                    }
                    if (total == 0L) {
                        tempFile.delete()
                        return null
                    }
                }
            } ?: return null

            // Remove older copied sound files now that the new one succeeded
            dir.listFiles()?.forEach { old ->
                if (old.absolutePath != tempFile.absolutePath) {
                    runCatching { old.delete() }
                }
            }

            CopiedCustomSound(
                absolutePath = tempFile.absolutePath,
                displayName = displayName
            )
        } catch (e: Exception) {
            Log.w(TAG, "Failed copying custom notification audio", e)
            null
        }
    }

    fun clearCopiedSound(context: Context) {
        stop()
        runCatching {
            val dir = File(context.filesDir, SOUND_DIR)
            dir.listFiles()?.forEach { it.delete() }
        }
    }

    fun play(
        context: Context,
        filePath: String,
        volumePercent: Int = 100,
        maxDurationMs: Long = DEFAULT_MAX_PLAY_MS
    ) {
        val clampedVol = volumePercent.coerceIn(0, 100)
        if (clampedVol == 0) return

        val file = File(filePath)
        if (!file.exists() || !file.canRead() || file.length() == 0L) {
            Log.w(TAG, "Custom sound file missing or unreadable: $filePath")
            return
        }

        // Respect device Silent / Vibrate mode just like native Android notifications
        val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
        if (audioManager != null && audioManager.ringerMode != AudioManager.RINGER_MODE_NORMAL) {
            return
        }

        val gain = clampedVol / 100f

        mainHandler.post {
            stopInternal()
            runCatching {
                val player = MediaPlayer().apply {
                    setAudioAttributes(
                        AudioAttributes.Builder()
                            .setUsage(AudioAttributes.USAGE_NOTIFICATION)
                            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                            .build()
                    )
                    setVolume(gain, gain)
                    setDataSource(file.absolutePath)
                    isLooping = false
                    setOnPreparedListener { mp ->
                        runCatching {
                            mp.setVolume(gain, gain)
                            mp.start()
                        }
                        val stopTask = Runnable { stopInternal() }
                        stopRunnable = stopTask
                        mainHandler.postDelayed(stopTask, maxDurationMs)
                    }
                    setOnCompletionListener { stopInternal() }
                    setOnErrorListener { _, _, _ ->
                        stopInternal()
                        true
                    }
                    prepareAsync()
                }
                activePlayer = player
            }.onFailure { err ->
                Log.w(TAG, "MediaPlayer failed for custom sound", err)
                stopInternal()
            }
        }
    }

    fun stop() {
        mainHandler.post { stopInternal() }
    }

    private fun stopInternal() {
        stopRunnable?.let { mainHandler.removeCallbacks(it) }
        stopRunnable = null
        val player = activePlayer ?: return
        activePlayer = null
        runCatching {
            if (player.isPlaying) player.stop()
        }
        runCatching { player.release() }
    }
}
