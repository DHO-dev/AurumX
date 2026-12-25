package com.example.model

import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale
import java.util.TimeZone

enum class GoldClosureKind {
    OPEN,
    EARLY_CLOSE_WARNING,
    WEEKEND,
    HOLIDAY
}

data class GoldMarketStatus(
    val isClosed: Boolean,
    val closureKind: GoldClosureKind,
    val shortReasonFr: String,
    val detailFr: String,
    val reopenEpochMs: Long? = null,
    val reopenLabelEat: String = "",
    val closureDayKeyEat: String = ""
) {
    val isHoliday: Boolean get() = closureKind == GoldClosureKind.HOLIDAY
    val isEarlyCloseWarning: Boolean get() = closureKind == GoldClosureKind.EARLY_CLOSE_WARNING
}

/**
 * Year-independent Spot Gold (XAUUSD) / COMEX market schedule & holiday engine.
 * Evaluates everything in America/New_York (handles US DST automatically)
 * and formats reopening times in Madagascar time (Indian/Antananarivo / EAT).
 */
object GoldMarketHours {
    private val NY_TZ: TimeZone = TimeZone.getTimeZone("America/New_York")
    private val EAT_TZ: TimeZone = TimeZone.getTimeZone("Indian/Antananarivo")

    fun isMarketClosed(
        nowMs: Long = System.currentTimeMillis(),
        calendarEvents: List<EconomicEvent> = emptyList()
    ): Boolean = status(nowMs, calendarEvents).isClosed

    fun status(
        nowMs: Long = System.currentTimeMillis(),
        calendarEvents: List<EconomicEvent> = emptyList()
    ): GoldMarketStatus {
        val eatDayKey = dayKey(nowMs, EAT_TZ)
        val liveHolidayName = findLiveUsdHolidayName(nowMs, calendarEvents)

        val directClosure = evaluateClosedReason(nowMs, liveHolidayName)
        if (directClosure != null) {
            val (kind, reasonShort, detail) = directClosure
            val reopenMs = findNextOpenEpochMs(nowMs, calendarEvents)
            val reopenEat = formatReopenEat(reopenMs)
            return GoldMarketStatus(
                isClosed = true,
                closureKind = kind,
                shortReasonFr = reasonShort,
                detailFr = "$detail Réouverture estimée : $reopenEat.",
                reopenEpochMs = reopenMs,
                reopenLabelEat = reopenEat,
                closureDayKeyEat = eatDayKey
            )
        }

        val nyCal = Calendar.getInstance(NY_TZ).apply { timeInMillis = nowMs }
        val earlyClose = usEarlyCloseHolidayName(nyCal)
        if (earlyClose != null) {
            return GoldMarketStatus(
                isClosed = false,
                closureKind = GoldClosureKind.EARLY_CLOSE_WARNING,
                shortReasonFr = "$earlyClose (clôture anticipée)",
                detailFr = "Jour férié US ($earlyClose) : liquidité réduite et clôture anticipée sur l'or. Prudence sur les spreads.",
                closureDayKeyEat = eatDayKey
            )
        }

        return GoldMarketStatus(
            isClosed = false,
            closureKind = GoldClosureKind.OPEN,
            shortReasonFr = "Marché ouvert",
            detailFr = "",
            closureDayKeyEat = eatDayKey
        )
    }

    /**
     * Returns (kind, shortLabelFr, detailFr) if XAUUSD is closed at [epochMs], or null if open.
     */
    private fun evaluateClosedReason(
        epochMs: Long,
        liveUsdHolidayName: String? = null
    ): Triple<GoldClosureKind, String, String>? {
        val nyCal = Calendar.getInstance(NY_TZ).apply { timeInMillis = epochMs }
        val dow = nyCal.get(Calendar.DAY_OF_WEEK)
        val hour = nyCal.get(Calendar.HOUR_OF_DAY)
        val minute = nyCal.get(Calendar.MINUTE)
        val month = nyCal.get(Calendar.MONTH) + 1 // 1..12
        val day = nyCal.get(Calendar.DAY_OF_MONTH)
        val year = nyCal.get(Calendar.YEAR)
        val minutesOfDay = hour * 60 + minute

        // 1. Standard weekend close: Friday 17:00 NY -> Sunday 18:00 NY
        val isWeekend = (dow == Calendar.FRIDAY && minutesOfDay >= 17 * 60) ||
            dow == Calendar.SATURDAY ||
            (dow == Calendar.SUNDAY && minutesOfDay < 18 * 60)

        // Check if today is a full-close holiday too so we give the richest reason
        val fullHoliday = fullCloseHolidayName(year, month, day)

        // Christmas Eve early close: Dec 24 closes at 13:45 NY (21:45 EAT in winter)
        if (month == 12 && day == 24 && minutesOfDay >= 13 * 60 + 45) {
            return Triple(
                GoldClosureKind.HOLIDAY,
                "Veille de Noël",
                "Le marché de l'or (XAUUSD) est fermé suite à la clôture anticipée du 24 décembre (Noël)."
            )
        }

        // Christmas Day full close (all day NY until 18:00 NY; if Friday/Saturday, flows into weekend)
        if (month == 12 && day == 25 && minutesOfDay < 18 * 60) {
            return Triple(
                GoldClosureKind.HOLIDAY,
                "Noël",
                "Le marché de l'or (XAUUSD) est fermé pour le jour férié de Noël."
            )
        }

        // Dec 31 after 17:00 NY -> stays closed into New Year's Day
        if (month == 12 && day == 31 && minutesOfDay >= 17 * 60) {
            return Triple(
                GoldClosureKind.HOLIDAY,
                "Jour de l'An",
                "Le marché de l'or (XAUUSD) est fermé pour le réveillon et le Jour de l'An."
            )
        }

        // Jan 1 full close until 18:00 NY
        if (month == 1 && day == 1 && minutesOfDay < 18 * 60) {
            return Triple(
                GoldClosureKind.HOLIDAY,
                "Jour de l'An",
                "Le marché de l'or (XAUUSD) est fermé pour le Jour de l'An."
            )
        }

        // Good Friday full close (Thursday 17:00 NY -> flows straight into weekend)
        if (isGoodFriday(year, month, day)) {
            return Triple(
                GoldClosureKind.HOLIDAY,
                "Vendredi Saint",
                "Le marché de l'or (XAUUSD) est fermé pour le Vendredi Saint."
            )
        }
        val tomorrow = (nyCal.clone() as Calendar).apply { add(Calendar.DAY_OF_YEAR, 1) }
        if (isGoodFriday(
                tomorrow.get(Calendar.YEAR),
                tomorrow.get(Calendar.MONTH) + 1,
                tomorrow.get(Calendar.DAY_OF_MONTH)
            ) && minutesOfDay >= 17 * 60
        ) {
            return Triple(
                GoldClosureKind.HOLIDAY,
                "Vendredi Saint",
                "Le marché de l'or (XAUUSD) est fermé pour le Vendredi Saint."
            )
        }

        // Live calendar-reported full USD Bank Holiday after COMEX early close (13:30 NY)
        if (liveUsdHolidayName != null && minutesOfDay >= 13 * 60 + 30) {
            return Triple(
                GoldClosureKind.HOLIDAY,
                liveUsdHolidayName,
                "Marché US en jour férié ($liveUsdHolidayName) : sessions or fermées ou arrêtées tôt."
            )
        }

        // Standard weekend close
        if (isWeekend) {
            if (fullHoliday != null) {
                return Triple(
                    GoldClosureKind.HOLIDAY,
                    "$fullHoliday (week-end)",
                    "Le marché de l'or (XAUUSD) est fermé ($fullHoliday et week-end)."
                )
            }
            return Triple(
                GoldClosureKind.WEEKEND,
                "Week-end",
                "Le marché de l'or (XAUUSD) est fermé pour le week-end."
            )
        }

        // US holidays where COMEX Gold halts early (13:00–14:30 NY)
        val earlyHoliday = usEarlyCloseHolidayName(nyCal)
        if (earlyHoliday != null && minutesOfDay >= 14 * 60 + 30) {
            return Triple(
                GoldClosureKind.HOLIDAY,
                "$earlyHoliday (fermeture tôt)",
                "Jour férié US ($earlyHoliday) : séance or clôturée tôt pour la journée."
            )
        }

        return null
    }

    private fun fullCloseHolidayName(year: Int, month: Int, day: Int): String? = when {
        month == 12 && day == 25 -> "Noël"
        month == 1 && day == 1 -> "Jour de l'An"
        isGoodFriday(year, month, day) -> "Vendredi Saint"
        else -> null
    }

    /**
     * Major US federal holidays where gold futures/liquidity halt early (~13:00–14:30 NY).
     */
    private fun usEarlyCloseHolidayName(nyCal: Calendar): String? {
        val month = nyCal.get(Calendar.MONTH) + 1
        val day = nyCal.get(Calendar.DAY_OF_MONTH)
        val dow = nyCal.get(Calendar.DAY_OF_WEEK)
        val dowInMonth = nyCal.get(Calendar.DAY_OF_WEEK_IN_MONTH)

        return when {
            // Christmas Eve (before early close)
            month == 12 && day == 24 && dow != Calendar.SATURDAY && dow != Calendar.SUNDAY -> "Veille de Noël"
            // MLK Day: 3rd Monday of January
            month == 1 && dow == Calendar.MONDAY && dowInMonth == 3 -> "MLK Day (US)"
            // Presidents' Day: 3rd Monday of February
            month == 2 && dow == Calendar.MONDAY && dowInMonth == 3 -> "Presidents' Day (US)"
            // Memorial Day: last Monday of May
            month == 5 && dow == Calendar.MONDAY && isLastWeekdayOfMonth(nyCal) -> "Memorial Day (US)"
            // Juneteenth: June 19 (observed Fri/Mon if weekend)
            month == 6 && ((day == 19 && dow in Calendar.MONDAY..Calendar.FRIDAY) ||
                (day == 18 && dow == Calendar.FRIDAY) ||
                (day == 20 && dow == Calendar.MONDAY)) -> "Juneteenth (US)"
            // US Independence Day: July 4 (observed)
            month == 7 && ((day == 4 && dow in Calendar.MONDAY..Calendar.FRIDAY) ||
                (day == 3 && dow == Calendar.FRIDAY) ||
                (day == 5 && dow == Calendar.MONDAY)) -> "4 juillet (US)"
            // Labor Day: 1st Monday of September
            month == 9 && dow == Calendar.MONDAY && dowInMonth == 1 -> "Labor Day (US)"
            // Thanksgiving: 4th Thursday of November
            month == 11 && dow == Calendar.THURSDAY && dowInMonth == 4 -> "Thanksgiving (US)"
            else -> null
        }
    }

    private fun isLastWeekdayOfMonth(cal: Calendar): Boolean {
        val probe = cal.clone() as Calendar
        probe.add(Calendar.DAY_OF_MONTH, 7)
        return probe.get(Calendar.MONTH) != cal.get(Calendar.MONTH)
    }

    /**
     * Exact Anonymous Gregorian (Meeus/Jones/Butcher) algorithm for Easter Sunday minus 2 days.
     */
    private fun isGoodFriday(year: Int, month: Int, day: Int): Boolean {
        val a = year % 19
        val b = year / 100
        val c = year % 100
        val d = b / 4
        val e = b % 4
        val f = (b + 8) / 25
        val g = (b - f + 1) / 3
        val h = (19 * a + b - d - g + 15) % 30
        val i = c / 4
        val k = c % 4
        val l = (32 + 2 * e + 2 * i - h - k) % 7
        val m = (a + 11 * h + 22 * l) / 451
        val easterMonth = (h + l - 7 * m + 114) / 31
        val easterDay = ((h + l - 7 * m + 114) % 31) + 1

        val cal = Calendar.getInstance(NY_TZ).apply {
            clear()
            set(year, easterMonth - 1, easterDay)
            add(Calendar.DAY_OF_YEAR, -2)
        }
        return (cal.get(Calendar.MONTH) + 1) == month &&
            cal.get(Calendar.DAY_OF_MONTH) == day
    }

    private fun findLiveUsdHolidayName(nowMs: Long, events: List<EconomicEvent>): String? {
        if (events.isEmpty()) return null
        val todayNyKey = dayKey(nowMs, NY_TZ)
        val match = events.firstOrNull { ev ->
            ev.country.equals("USD", ignoreCase = true) &&
                dayKey(ev.scheduledAtEpochMs, NY_TZ) == todayNyKey &&
                HOLIDAY_REGEX.containsMatchIn(ev.title)
        }
        return match?.title?.take(36)
    }

    private fun findNextOpenEpochMs(
        startMs: Long,
        calendarEvents: List<EconomicEvent>
    ): Long {
        // Step forward in 15-minute increments up to 7 days to find exact reopening
        var probe = ((startMs / 900_000L) + 1L) * 900_000L
        val maxProbe = startMs + 7 * 24 * 3_600_000L
        while (probe <= maxProbe) {
            val liveHoliday = findLiveUsdHolidayName(probe, calendarEvents)
            if (evaluateClosedReason(probe, liveHoliday) == null) {
                return probe
            }
            probe += 900_000L
        }
        return startMs + 24 * 3_600_000L
    }

    fun formatReopenEat(reopenMs: Long): String {
        val fmt = SimpleDateFormat("EEE d MMM 'à' HH'h'mm 'EAT'", Locale.FRANCE)
        fmt.timeZone = EAT_TZ
        return fmt.format(reopenMs)
    }

    fun formatReopenShortEat(reopenMs: Long): String {
        val fmt = SimpleDateFormat("EEE d MMM HH'h'mm", Locale.FRANCE)
        fmt.timeZone = EAT_TZ
        return fmt.format(reopenMs)
    }

    /**
     * Lists upcoming Gold holidays & US early-close sessions (excluding regular weekends)
     * in the next 365 days, sorted chronologically.
     */
    fun upcomingHolidays(
        fromMs: Long = System.currentTimeMillis(),
        limit: Int = 6
    ): List<UpcomingGoldHoliday> {
        val result = mutableListOf<UpcomingGoldHoliday>()
        val probe = Calendar.getInstance(NY_TZ).apply {
            timeInMillis = fromMs
            set(Calendar.HOUR_OF_DAY, 12)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
        val dateFmt = SimpleDateFormat("EEE d MMM yyyy", Locale.FRANCE).apply {
            timeZone = EAT_TZ
        }
        val shortFmt = SimpleDateFormat("d MMM", Locale.FRANCE).apply {
            timeZone = EAT_TZ
        }
        val seen = mutableSetOf<String>()

        repeat(370) {
            if (result.size >= limit) return result
            val y = probe.get(Calendar.YEAR)
            val m = probe.get(Calendar.MONTH) + 1
            val d = probe.get(Calendar.DAY_OF_MONTH)
            val fullName = fullCloseHolidayName(y, m, d)
            val earlyName = usEarlyCloseHolidayName(probe)
            val name = fullName ?: earlyName
            if (name != null) {
                val key = "$y-$m-$d"
                if (seen.add(key)) {
                    val ms = probe.timeInMillis
                    val isFull = fullName != null
                    val hoursFr = when {
                        m == 12 && d == 24 -> "Clôture tôt ~21h45 EAT"
                        isFull -> "Marché fermé toute la journée"
                        else -> "Liquidité réduite • clôture tôt ~22h30 EAT"
                    }
                    result.add(
                        UpcomingGoldHoliday(
                            epochMs = ms,
                            nameFr = name,
                            dateLabelEat = dateFmt.format(ms),
                            shortDateEat = shortFmt.format(ms),
                            isFullClose = isFull,
                            hoursNoteFr = hoursFr
                        )
                    )
                }
            }
            probe.add(Calendar.DAY_OF_YEAR, 1)
        }
        return result
    }

    /**
     * Compact label for the home screen widget when a holiday/early close is within 72h.
     */
    fun upcomingHolidayWidgetHint(nowMs: Long = System.currentTimeMillis()): String? {
        val next = upcomingHolidays(nowMs, limit = 1).firstOrNull() ?: return null
        val deltaMs = next.epochMs - nowMs
        if (deltaMs < -12 * 3_600_000L || deltaMs > 72 * 3_600_000L) return null
        val tag = if (next.isFullClose) "Fermé" else "Clôt. tôt"
        return "$tag ${next.nameFr} (${next.shortDateEat})"
    }

    private fun dayKey(epochMs: Long, tz: TimeZone): String {
        val cal = Calendar.getInstance(tz).apply { timeInMillis = epochMs }
        return "${cal.get(Calendar.YEAR)}-${cal.get(Calendar.MONTH) + 1}-${cal.get(Calendar.DAY_OF_MONTH)}"
    }

    private val HOLIDAY_REGEX = Regex(
        pattern = "\\b(bank holiday|market holiday|market closed|christmas|new year|good friday|independence day|thanksgiving|memorial day|labor day|juneteenth|mlk|martin luther|presidents'? day)\\b",
        options = setOf(RegexOption.IGNORE_CASE)
    )
}

data class UpcomingGoldHoliday(
    val epochMs: Long,
    val nameFr: String,
    val dateLabelEat: String,
    val shortDateEat: String,
    val isFullClose: Boolean,
    val hoursNoteFr: String
)
