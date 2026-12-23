package com.example.ui.components

import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

object TimeFormatters {
    val MADAGASCAR_TZ: TimeZone = TimeZone.getTimeZone("Indian/Antananarivo")

    fun formatClockTime(epochMs: Long): String {
        val sdf = SimpleDateFormat("HH:mm", Locale.FRANCE).apply {
            timeZone = MADAGASCAR_TZ
        }
        return sdf.format(Date(epochMs))
    }

    fun formatClockTimeEat(epochMs: Long): String = "${formatClockTime(epochMs)} EAT"

    fun formatClockTimeWithSeconds(epochMs: Long): String {
        val sdf = SimpleDateFormat("HH:mm:ss", Locale.FRANCE).apply {
            timeZone = MADAGASCAR_TZ
        }
        return sdf.format(Date(epochMs))
    }

    fun formatMadagascarDateShort(epochMs: Long): String {
        val sdf = SimpleDateFormat("EEE dd MMM", Locale.FRANCE).apply {
            timeZone = MADAGASCAR_TZ
        }
        return sdf.format(Date(epochMs)).replaceFirstChar { it.titlecase(Locale.FRANCE) }
    }

    fun formatMadagascarDayHeader(epochMs: Long): String {
        val sdf = SimpleDateFormat("EEEE dd MMMM", Locale.FRANCE).apply {
            timeZone = MADAGASCAR_TZ
        }
        return sdf.format(Date(epochMs)).uppercase(Locale.FRANCE)
    }

    fun madagascarDayKey(epochMs: Long): String {
        val sdf = SimpleDateFormat("yyyy-MM-dd", Locale.US).apply {
            timeZone = MADAGASCAR_TZ
        }
        return sdf.format(Date(epochMs))
    }

    fun formatFullDateTime(epochMs: Long): String {
        val sdf = SimpleDateFormat("dd MMM • HH:mm 'EAT'", Locale.FRANCE).apply {
            timeZone = MADAGASCAR_TZ
        }
        return sdf.format(Date(epochMs))
    }

    fun formatRelativeFr(epochMs: Long, nowMs: Long = System.currentTimeMillis()): String {
        val diffMs = nowMs - epochMs
        if (diffMs < 0) {
            val aheadMin = (-diffMs / 60_000L).coerceAtLeast(1)
            return when {
                aheadMin < 60 -> "Dans ${aheadMin} min"
                aheadMin < 1440 -> "Dans ${aheadMin / 60} h ${aheadMin % 60} m"
                else -> "Dans ${aheadMin / 1440} j"
            }
        }
        val min = diffMs / 60_000L
        return when {
            min < 1 -> "À l'instant"
            min < 60 -> "Il y a ${min} min"
            min < 1440 -> "Il y a ${min / 60} h"
            else -> "Il y a ${min / 1440} j"
        }
    }
}
