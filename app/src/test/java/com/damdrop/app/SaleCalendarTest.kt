package com.damdrop.app

import com.damdrop.app.data.SaleCalendar
import com.damdrop.app.data.SaleEvent
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneId

/**
 * Sale calendar (feature 01 acceptance cases a-e), against the data-layer agent's
 * SaleCalendar API: `now` is epoch millis (device timezone), [SaleCalendar.daysUntil]
 * returns [Int.MAX_VALUE] for a fixed-year event that already passed (never negative),
 * and Black Friday is recognised by name and recomputed every year.
 * NOTE: [SaleEvent] itself is a Room entity owned by the data-layer agent and is not
 * in this tree yet; this test constructs it exactly as SaleCalendar.defaultEvents() does.
 */
class SaleCalendarTest {

    private val zone = ZoneId.systemDefault()
    private val nowDate = LocalDate.of(2026, 12, 3)
    private val now = nowDate.atStartOfDay(zone).toInstant().toEpochMilli()

    private fun event(
        name: String, month: Int, day: Int, year: Int? = null, enabled: Boolean = true,
    ) = SaleEvent(
        id = 0, name = name, month = month, day = day, year = year,
        shop = "Daraz", isBuiltIn = true, enabled = enabled,
    )

    @Test fun `a sale 3 days away counts down 3`() {
        val e = event("Daraz 12.12", 12, 6)
        assertEquals(3, SaleCalendar.daysUntil(e, now))
        val next = SaleCalendar.nextEvent(listOf(e), now)
        assertNotNull(next)
        assertEquals(3, next!!.second)
        assertEquals("Daraz 12.12", next.first.name)
    }

    @Test fun `b sale today is 0 days away`() {
        val e = event("Daraz 12.12", 12, 3)
        assertEquals(0, SaleCalendar.daysUntil(e, now))
        assertEquals(0, SaleCalendar.nextEvent(listOf(e), now)!!.second)
    }

    @Test fun `c sale that passed yesterday rolls to next year and never goes negative`() {
        val e = event("Daraz 12.12", 12, 2)
        assertEquals(364, SaleCalendar.daysUntil(e, now))
        val next = SaleCalendar.nextEvent(listOf(e), now)!!
        assertEquals(364, next.second)
        assertTrue(next.second >= 0)
    }

    @Test fun `c nextEvent picks the nearest of several events`() {
        val events = listOf(
            event("Daraz 12.12", 12, 12),
            event("Pohela Boishakh Sale", 4, 14),
            event("Daraz 9.9", 9, 9),
        )
        val next = SaleCalendar.nextEvent(events, now)!!
        assertEquals("Daraz 12.12", next.first.name)
        assertEquals(9, next.second)
    }

    @Test fun `c disabled events are skipped by nextEvent`() {
        val events = listOf(
            event("Daraz 12.12", 12, 12, enabled = false),
            event("Pohela Boishakh Sale", 4, 14),
        )
        val next = SaleCalendar.nextEvent(events, now)!!
        assertEquals("Pohela Boishakh Sale", next.first.name)
    }

    @Test fun `d Black Friday 2026 is 27 Nov 2026`() {
        assertEquals(LocalDate.of(2026, 11, 27), SaleCalendar.blackFriday(2026))
        assertEquals(LocalDate.of(2027, 11, 26), SaleCalendar.blackFriday(2027))
    }

    @Test fun `e 29 Feb event in a non-leap year does not crash and never goes negative`() {
        val e = event("Leap Sale", 2, 29)
        val march2026 = LocalDate.of(2026, 3, 1).atStartOfDay(zone).toInstant().toEpochMilli()
        val days = SaleCalendar.daysUntil(e, march2026)
        assertTrue(days >= 0)
        assertNotNull(SaleCalendar.nextEvent(listOf(e), march2026))
    }

    @Test fun `e fixed-year Eid event that already passed has no next occurrence`() {
        val e = event("Eid-ul-Fitr Sale", 3, 21, year = 2026)
        assertEquals(Int.MAX_VALUE, SaleCalendar.daysUntil(e, now))
        assertNull(SaleCalendar.nextEvent(listOf(e), now))
    }

    @Test fun `default events contain the Daraz sales Black Friday and both Eids`() {
        val events = SaleCalendar.defaultEvents()
        assertTrue(events.any { it.name == "Daraz 9.9" && it.month == 9 && it.day == 9 })
        assertTrue(events.any { it.name == "Daraz 10.10" && it.month == 10 && it.day == 10 })
        assertTrue(events.any { it.name == "Daraz 11.11" && it.month == 11 && it.day == 11 })
        assertTrue(events.any { it.name == "Daraz 12.12" && it.month == 12 && it.day == 12 })
        assertTrue(events.any { it.name == "Pohela Boishakh Sale" && it.month == 4 && it.day == 14 })
        assertTrue(events.any { it.name == "Black Friday" })
        assertTrue(events.any { it.name == "Eid-ul-Fitr Sale" && it.year == 2026 && it.month == 3 && it.day == 21 })
        assertTrue(events.any { it.name == "Eid-ul-Fitr Sale" && it.year == 2027 && it.month == 3 && it.day == 10 })
        assertTrue(events.any { it.name == "Eid-ul-Adha Sale" && it.year == 2026 && it.month == 5 && it.day == 28 })
        assertTrue(events.any { it.name == "Eid-ul-Adha Sale" && it.year == 2027 && it.month == 5 && it.day == 16 })
    }

    @Test fun `upgrade corrects old seeded Eid 2026 dates but leaves user edits and other rows untouched`() {
        val oldFitr = event("Eid-ul-Fitr Sale", 3, 20, year = 2026)
        val oldAdha = event("Eid-ul-Adha Sale", 5, 27, year = 2026)
        val userEdited = event("Eid-ul-Fitr Sale", 3, 19, year = 2026).copy(isBuiltIn = false)
        val other = event("Daraz 9.9", 9, 9)
        val fixed = SaleCalendar.correctOldEidDates(listOf(oldFitr, oldAdha, userEdited, other))
        assertEquals(21, fixed[0].day)
        assertEquals(28, fixed[1].day)
        assertEquals(19, fixed[2].day) // user-edited row untouched
        assertEquals(9, fixed[3].day)  // unrelated row untouched
    }

    @Test fun `already-correct built-in Eid 2026 rows are unchanged`() {
        val fitr = event("Eid-ul-Fitr Sale", 3, 21, year = 2026)
        val adha = event("Eid-ul-Adha Sale", 5, 28, year = 2026)
        val fixed = SaleCalendar.correctOldEidDates(listOf(fitr, adha))
        assertEquals(fitr, fixed[0])
        assertEquals(adha, fixed[1])
    }
}
