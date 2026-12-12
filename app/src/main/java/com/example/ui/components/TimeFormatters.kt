package com.example.ui.components

import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

object TimeFormatters {
    fun formatClockTime(epochMs: Long): String {
        val sdf = SimpleDateFormat("HH:mm", Locale.FRANCE)
        return sdf.format(Date(epochMs))
    }

    fun formatFullDateTime(epochMs: Long): String {
        val sdf = SimpleDateFormat("dd MMM • HH:mm", Locale.FRANCE)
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
