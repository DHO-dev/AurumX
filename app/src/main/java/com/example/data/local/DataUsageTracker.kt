package com.example.data.local

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import okhttp3.Interceptor
import okhttp3.Response
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

/**
 * Tracks approximate mobile data usage (bytes) per Madagascar calendar day (EAT / UTC+3)
 * across all OkHttp clients so the user can monitor their megabytes directly inside Sources.
 */
object DataUsageTracker {
    private const val PREFS_NAME = "xaucore_data_usage"
    private const val KEY_DAY = "day_eat"
    private const val KEY_BYTES = "bytes_today"

    @Volatile
    private var appContext: Context? = null

    private val _todayBytes = MutableStateFlow(0L)
    val todayBytes: StateFlow<Long> = _todayBytes.asStateFlow()

    fun init(context: Context) {
        if (appContext == null) {
            appContext = context.applicationContext
            refreshDayState()
        }
    }

    private fun currentEatDay(): String {
        val sdf = SimpleDateFormat("yyyy-MM-dd", Locale.US).apply {
            timeZone = TimeZone.getTimeZone("Indian/Antananarivo")
        }
        return sdf.format(Date())
    }

    private fun refreshDayState() {
        val ctx = appContext ?: return
        val prefs = ctx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val today = currentEatDay()
        val storedDay = prefs.getString(KEY_DAY, "")
        if (storedDay != today) {
            prefs.edit().putString(KEY_DAY, today).putLong(KEY_BYTES, 0L).apply()
            _todayBytes.value = 0L
        } else {
            _todayBytes.value = prefs.getLong(KEY_BYTES, 0L)
        }
    }

    fun recordBytes(bytes: Long) {
        if (bytes <= 0L) return
        val ctx = appContext ?: return
        synchronized(this) {
            val prefs = ctx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            val today = currentEatDay()
            val prev = if (prefs.getString(KEY_DAY, "") == today) prefs.getLong(KEY_BYTES, 0L) else 0L
            val next = prev + bytes
            prefs.edit().putString(KEY_DAY, today).putLong(KEY_BYTES, next).apply()
            _todayBytes.value = next
        }
    }

    fun resetToday() {
        val ctx = appContext ?: return
        synchronized(this) {
            val prefs = ctx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            prefs.edit().putString(KEY_DAY, currentEatDay()).putLong(KEY_BYTES, 0L).apply()
            _todayBytes.value = 0L
        }
    }

    fun formatBytesFr(bytes: Long): String {
        return when {
            bytes < 1_024L -> "$bytes o"
            bytes < 1_024L * 1_024L -> String.format(Locale.FRANCE, "%.1f Ko", bytes / 1_024.0)
            else -> String.format(Locale.FRANCE, "%.2f Mo", bytes / (1_024.0 * 1_024.0))
        }
    }

    fun networkInterceptor(): Interceptor = Interceptor { chain ->
        val request = chain.request()
        // Approximate outbound header/body size
        val reqBodyLen = runCatching { request.body?.contentLength()?.coerceAtLeast(0L) ?: 0L }.getOrDefault(0L)
        val response: Response = chain.proceed(request)
        val contentLen = response.header("Content-Length")?.toLongOrNull()
        val respBytes = when {
            contentLen != null && contentLen >= 0L -> contentLen
            response.code == 304 -> 0L
            else -> runCatching {
                // Peek safely up to 256 KB without consuming body stream
                response.peekBody(256L * 1024L).bytes().size.toLong()
            }.getOrDefault(0L)
        }
        recordBytes(reqBodyLen + respBytes + 320L)
        response
    }
}
