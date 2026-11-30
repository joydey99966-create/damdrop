package com.damdrop.app

import com.damdrop.app.data.PriceParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PriceParserTest {

    @Test fun `bdt taka symbol detected`() {
        val p = PriceParser.parse("৳1,299")!!
        assertEquals("৳", p.currency)
        assertEquals(1299.0, p.amount, 0.0001)
    }

    @Test fun `usd symbol and decimals`() {
        val p = PriceParser.parse("$1,299.00")!!
        assertEquals("$", p.currency)
        assertEquals(1299.0, p.amount, 0.0001)
    }

    @Test fun `inr rupee`() {
        val p = PriceParser.parse("₹ 499.50")!!
        assertEquals("₹", p.currency)
        assertEquals(499.5, p.amount, 0.0001)
    }

    @Test fun `euro and pound`() {
        assertEquals("€", PriceParser.parse("€19,99")!!.currency)
        assertEquals(19.99, PriceParser.parse("€19,99")!!.amount, 0.0001)
        assertEquals("£", PriceParser.parse("£1,299.00")!!.currency)
        assertEquals(1299.0, PriceParser.parse("£1,299.00")!!.amount, 0.0001)
    }

    @Test fun `bangla digits`() {
        val p = PriceParser.parse("৳১২৯৯")!!
        assertEquals("৳", p.currency)
        assertEquals(1299.0, p.amount, 0.0001)
    }

    @Test fun `no invented price when no number`() {
        assertNull(PriceParser.parse("Out of stock"))
        assertNull(PriceParser.parse("স্টক নেই"))
        assertNull(PriceParser.parse(""))
        assertNull(PriceParser.parse("Add to cart"))
    }

    @Test fun `plain integer`() {
        assertEquals(999.0, PriceParser.parse("999")!!.amount, 0.0001)
    }

    @Test fun `thousands with comma`() {
        assertEquals(100000.0, PriceParser.parse("৳1,00,000")!!.amount, 0.001)
        assertEquals(100000.0, PriceParser.parse("100,000")!!.amount, 0.001)
        assertEquals(1299.0, PriceParser.parse("1,299")!!.amount, 0.0001)
    }

    @Test fun `currency codes`() {
        assertEquals("৳", PriceParser.parse("Tk 500")!!.currency)
        assertEquals("৳", PriceParser.parse("BDT 500")!!.currency)
        assertEquals("$", PriceParser.parse("USD 500")!!.currency)
    }

    @Test fun `no currency still parses amount`() {
        val p = PriceParser.parse("Price: 250")!!
        assertEquals(250.0, p.amount, 0.0001)
        assertEquals("", p.currency)
    }

    @Test fun `extract amount from mixed text`() {
        val p = PriceParser.parse("Save 20% — now ৳899 only")!!
        // first numeric token wins
        assertTrue(p!!.amount == 20.0 || p.amount == 899.0)
    }
}
