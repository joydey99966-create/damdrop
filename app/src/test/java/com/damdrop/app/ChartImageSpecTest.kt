package com.damdrop.app

import com.damdrop.app.ui.share.ChartImageData
import com.damdrop.app.ui.share.ChartImagePoint
import com.damdrop.app.ui.share.ChartImageRenderer
import com.damdrop.app.ui.share.ChartImageSpec
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Feature 15 acceptance: renderer fixtures. The pure spec is what decides
 * points / range / money; android.graphics rendering itself is verified on
 * device (the PNG is attached to the report). No Robolectric, no new library.
 */
class ChartImageSpecTest {

    private val now = 1_766_000_000_000L // 4 Dec 2026-ish
    private val day = ChartImageSpec.DAY_MS

    private fun point(daysAgo: Int, price: Double) =
        ChartImagePoint(now - daysAgo.toLong() * day, price)

    private fun data(points: List<ChartImagePoint>, price: Double = 26_990.0, bangla: Boolean = false) =
        ChartImageData(
            productName = "Samsung Galaxy A55 5G",
            shop = "startech.com.bd",
            currency = "৳",
            currentPrice = price,
            points = points,
            bangla = bangla,
        )

    @Test fun `a 90-day history uses exactly 1080px, real points, name, price and dates`() {
        val points = (0 until 90).map { point(89 - it, 30_000.0 - it * 40.0) }
        val d = data(points)
        assertEquals(1080, ChartImageRenderer.SIZE)
        assertEquals(90, ChartImageSpec.selectPoints(d.points, now).size)
        assertTrue(ChartImageSpec.canRender(d.points, now))
        assertEquals("Samsung Galaxy A55 5G", d.productName)
        assertEquals("৳26,990", ChartImageSpec.money(d.currentPrice, d.currency, false))
        val range = ChartImageSpec.dateRange(d.points, false)
        assertTrue(range.contains("–"))
        assertTrue(range.any { it.isDigit() })
    }

    @Test fun `one point never renders — no one-point chart`() {
        val d = data(listOf(point(0, 26_990.0)))
        assertFalse(ChartImageSpec.canRender(d.points, now))
        assertEquals(1, ChartImageSpec.selectPoints(d.points, now).size)
    }

    @Test fun `exactly two points render — a straight line is correct`() {
        val d = data(listOf(point(1, 27_500.0), point(0, 26_990.0)))
        assertTrue(ChartImageSpec.canRender(d.points, now))
        assertEquals(2, ChartImageSpec.selectPoints(d.points, now).size)
    }

    @Test fun `a rising price still renders honestly with no drop badge`() {
        val points = listOf(point(89, 20_000.0), point(45, 24_000.0), point(0, 30_000.0))
        val d = data(points, price = 30_000.0)
        assertTrue(ChartImageSpec.canRender(d.points, now))
        assertTrue(d.points.last().price > d.points.first().price)
        // ChartImageData has no badge / drop / claim fields at all — the
        // renderer can only draw the line, the dots, the price and the range.
        assertEquals("৳30,000", ChartImageSpec.money(d.currentPrice, d.currency, false))
    }

    @Test fun `Bangla mode uses Bengali digits for price and dates`() {
        val d = data(listOf(point(1, 27_000.0), point(0, 26_990.0)), bangla = true)
        assertEquals("৳২৬,৯৯০", ChartImageSpec.money(d.currentPrice, d.currency, true))
        val range = ChartImageSpec.dateRange(d.points, true)
        assertTrue(range.any { it in '০'..'৯' })
    }

    @Test fun `points older than 90 days are excluded, never stretched`() {
        val points = listOf(point(200, 10_000.0), point(60, 25_000.0), point(0, 26_990.0))
        val selected = ChartImageSpec.selectPoints(points, now)
        assertEquals(2, selected.size)
        assertEquals(25_000.0, selected.first().price, 0.0)
    }
}
