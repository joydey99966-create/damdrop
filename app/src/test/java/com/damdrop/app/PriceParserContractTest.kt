package com.damdrop.app

import com.damdrop.app.data.PriceParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * PriceParser contract cases (fresh — the v1 PriceParserTest covers the same parser
 * with other examples; these are the exact amounts from the test brief).
 * ParsedPrice carries (amount, currency); the parser never invents a price.
 */
class PriceParserContractTest {

    @Test fun `taka symbol with comma thousands parses to 26990`() {
        val p = PriceParser.parse("৳26,990")!!
        assertEquals(26_990.0, p.amount, 0.001)
        assertEquals("৳", p.currency)
    }

    @Test fun `Tk code with decimals parses to 1250-50 taka`() {
        val p = PriceParser.parse("Tk 1,250.50")!!
        assertEquals(1_250.50, p.amount, 0.001)
        assertEquals("৳", p.currency)
    }

    @Test fun `dollar amount parses`() {
        val p = PriceParser.parse("$45.99")!!
        assertEquals(45.99, p.amount, 0.001)
        assertEquals("$", p.currency)
    }

    @Test fun `Bengali digits parse to 26990`() {
        val p = PriceParser.parse("৳২৬,৯৯০")!!
        assertEquals(26_990.0, p.amount, 0.001)
        assertEquals("৳", p.currency)
    }

    @Test fun `plain amount with no currency still parses with empty currency`() {
        val p = PriceParser.parse("Price: 15,400")!!
        assertEquals(15_400.0, p.amount, 0.001)
        assertEquals("", p.currency)
    }

    @Test fun `garbage with no number returns null`() {
        assertNull(PriceParser.parse("no price here"))
        assertNull(PriceParser.parse("Out of stock"))
        assertNull(PriceParser.parse(""))
    }
}
