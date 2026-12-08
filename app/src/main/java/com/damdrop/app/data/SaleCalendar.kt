package com.damdrop.app.data

import java.time.DateTimeException
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.ChronoUnit
import java.time.temporal.TemporalAdjusters

/**
 * Sale calendar math. Pure Kotlin, no I/O.
 *
 * A [SaleEvent] with `year == null` recurs yearly; one with a set year
 * occurs once (Eid dates are approximate and user-editable, so they ship
 * as fixed-year entries). Black Friday is never a fixed date: its
 * occurrence is always recomputed as the last Friday of November for the
 * year in question. Countdowns never go negative — an event that passed
 * rolls to its next occurrence, and a past fixed-year event has no next
 * occurrence at all. All dates use the device timezone.
 */
object SaleCalendar {

    /** Last Friday of November for [year] (e.g. 27 Nov 2026). */
    fun blackFriday(year: Int): LocalDate =
        LocalDate.of(year, 11, 30).with(TemporalAdjusters.previousOrSame(DayOfWeek.FRIDAY))

    private fun isBlackFriday(event: SaleEvent): Boolean =
        event.name.contains("black friday", ignoreCase = true)

    /** The event's date in [year], or 28 Feb when it falls on 29 Feb of a non-leap year. */
    private fun occurrenceInYear(event: SaleEvent, year: Int): LocalDate {
        if (isBlackFriday(event)) return blackFriday(year)
        return try {
            LocalDate.of(year, event.month, event.day)
        } catch (_: DateTimeException) {
            // 29 Feb in a non-leap year: fall back to 28 Feb, never crash.
            LocalDate.of(year, event.month, 28)
        }
    }

    /** Today's date in the device timezone, from the supplied `now` (testable). */
    private fun todayOf(now: Long): LocalDate =
        Instant.ofEpochMilli(now).atZone(ZoneId.systemDefault()).toLocalDate()

    /**
     * The next date this event occurs on/after today, or null when a
     * fixed-year event already passed.
     */
    fun nextOccurrence(event: SaleEvent, now: Long): LocalDate? {
        val today = todayOf(now)
        val fixedYear = event.year
        if (fixedYear != null) {
            val occurrence = occurrenceInYear(event, fixedYear)
            return if (occurrence.isBefore(today)) null else occurrence
        }
        val thisYear = occurrenceInYear(event, today.year)
        return if (thisYear.isBefore(today)) {
            occurrenceInYear(event, today.year + 1)
        } else {
            thisYear
        }
    }

    /**
     * Whole days until the event's next occurrence (0 when it is today).
     * Returns [Int.MAX_VALUE] when a fixed-year event already passed and
     * therefore has no next occurrence.
     */
    fun daysUntil(event: SaleEvent, now: Long): Int {
        val today = todayOf(now)
        val occurrence = nextOccurrence(event, now) ?: return Int.MAX_VALUE
        return ChronoUnit.DAYS.between(today, occurrence).toInt().coerceAtLeast(0)
    }

    /** The next enabled event and the days until it, or null when none is upcoming. */
    fun nextEvent(events: List<SaleEvent>, now: Long): Pair<SaleEvent, Int>? =
        events.filter { it.enabled }
            .mapNotNull { event ->
                val days = daysUntil(event, now)
                if (days == Int.MAX_VALUE) null else event to days
            }
            .sortedWith(compareBy<Pair<SaleEvent, Int>> { it.second }.thenBy { it.first.name })
            .firstOrNull()

    /**
     * Built-in events. Daraz 9.9 / 10.10 / 11.11 / 12.12, Pohela Boishakh
     * (14 Apr), Black Friday (computed per year), and the Eid sale dates
     * for 2026 (verified) and 2027 (tentative) (fixed-year, user-editable). All
     * `isBuiltIn = true`, enabled. Stable ids 1–10.
     */
    fun defaultEvents(): List<SaleEvent> {
        val thisYear = LocalDate.now(ZoneId.systemDefault()).year
        return listOf(
            SaleEvent(id = 1, name = "Daraz 9.9", month = 9, day = 9, year = null, shop = "Daraz", isBuiltIn = true, enabled = true),
            SaleEvent(id = 2, name = "Daraz 10.10", month = 10, day = 10, year = null, shop = "Daraz", isBuiltIn = true, enabled = true),
            SaleEvent(id = 3, name = "Daraz 11.11", month = 11, day = 11, year = null, shop = "Daraz", isBuiltIn = true, enabled = true),
            SaleEvent(id = 4, name = "Daraz 12.12", month = 12, day = 12, year = null, shop = "Daraz", isBuiltIn = true, enabled = true),
            SaleEvent(id = 5, name = "Pohela Boishakh Sale", month = 4, day = 14, year = null, shop = "All shops", isBuiltIn = true, enabled = true),
            SaleEvent(id = 6, name = "Black Friday", month = 11, day = blackFriday(thisYear).dayOfMonth, year = null, shop = "All shops", isBuiltIn = true, enabled = true),
            SaleEvent(id = 7, name = "Eid-ul-Fitr Sale", month = 3, day = 21, year = 2026, shop = "All shops", isBuiltIn = true, enabled = true),
            SaleEvent(id = 8, name = "Eid-ul-Fitr Sale", month = 3, day = 10, year = 2027, shop = "All shops", isBuiltIn = true, enabled = true),
            SaleEvent(id = 9, name = "Eid-ul-Adha Sale", month = 5, day = 28, year = 2026, shop = "All shops", isBuiltIn = true, enabled = true),
            SaleEvent(id = 10, name = "Eid-ul-Adha Sale", month = 5, day = 16, year = 2027, shop = "All shops", isBuiltIn = true, enabled = true),
        )
    }

    /**
     * Fix built-in rows seeded by an older app with the old Eid 2026 dates.
     * Only a built-in Eid 2026 row still carrying the OLD day is corrected;
     * user-edited rows and all other events are returned untouched. Pure,
     * so the upgrade rule is unit-testable without Room.
     */
    fun correctOldEidDates(events: List<SaleEvent>): List<SaleEvent> = events.map { event ->
        if (!event.isBuiltIn || event.year != 2026) return@map event
        when {
            event.name.equals("Eid-ul-Fitr Sale", ignoreCase = true) &&
                event.month == 3 && event.day == 20 -> event.copy(day = 21)
            event.name.equals("Eid-ul-Adha Sale", ignoreCase = true) &&
                event.month == 5 && event.day == 27 -> event.copy(day = 28)
            else -> event
        }
    }
}
