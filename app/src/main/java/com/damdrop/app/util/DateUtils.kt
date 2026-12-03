package com.damdrop.app.util

import java.text.DateFormat
import java.time.DayOfWeek
import java.time.ZoneId
import java.time.ZonedDateTime
import java.util.Date
import java.util.Locale

/**
 * Day / month / week boundaries and display formatting.
 *
 * All boundaries use the supplied [ZoneId] (callers pass the device zone,
 * [ZoneId.systemDefault]); no timezone is ever hardcoded, so "today" means
 * the user's calendar day. The week starts on Monday (ISO).
 */
object DateUtils {

    /** Start of the current calendar day (00:00) in [zone], as epoch millis. */
    fun startOfTodayMillis(zone: ZoneId = ZoneId.systemDefault()): Long =
        ZonedDateTime.now(zone).toLocalDate().atStartOfDay(zone).toInstant().toEpochMilli()

    /** Start of the current calendar month (1st, 00:00) in [zone]. */
    fun startOfMonthMillis(zone: ZoneId = ZoneId.systemDefault()): Long {
        val today = ZonedDateTime.now(zone).toLocalDate()
        return today.withDayOfMonth(1).atStartOfDay(zone).toInstant().toEpochMilli()
    }

    /** Start of the current week (Monday, 00:00) in [zone]. */
    fun startOfWeekMillis(zone: ZoneId = ZoneId.systemDefault()): Long {
        val monday = ZonedDateTime.now(zone).toLocalDate().with(DayOfWeek.MONDAY)
        return monday.atStartOfDay(zone).toInstant().toEpochMilli()
    }

    /** Medium date, e.g. "3 Dec 2026" / "৩ ডিসে, ২০২৬" for a bn locale. */
    fun formatDate(millis: Long, locale: Locale = Locale.getDefault()): String =
        DateFormat.getDateInstance(DateFormat.MEDIUM, locale).format(Date(millis))

    /** Short time, e.g. "10:49 AM" / "১০:৪৯ AM" for a bn locale. */
    fun formatTime(millis: Long, locale: Locale = Locale.getDefault()): String =
        DateFormat.getTimeInstance(DateFormat.SHORT, locale).format(Date(millis))

    /** Date + time together, e.g. "3 Dec 2026, 10:49 AM". */
    fun formatDateTime(millis: Long, locale: Locale = Locale.getDefault()): String =
        DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT, locale)
            .format(Date(millis))
}
