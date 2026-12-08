package com.damdrop.app

import com.damdrop.app.data.PriceParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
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
        // The token nearest a currency mark wins — never the "20" of "20%".
        val p = PriceParser.parse("Save 20% — now ৳899 only")!!
        assertEquals(899.0, p.amount, 0.0001)
        assertEquals("৳", p.currency)
        // Promo quantity is not a price: "Buy 2" never wins over the marked ৳500.
        val q = PriceParser.parse("Buy 2, get ৳500 off")!!
        assertEquals(500.0, q.amount, 0.0001)
        assertEquals("৳", q.currency)
    }

    @Test fun `amount and currency chosen together by proximity`() {
        // Audit N2: "Save $10, now ৳899" must be (899, ৳) — not (10, ৳) and not (10, $).
        val p = PriceParser.parse("Save $10, now ৳899")!!
        assertEquals(899.0, p.amount, 0.0001)
        assertEquals("৳", p.currency)
        val q = PriceParser.parse("Save ৳899, now $10")!!
        assertEquals(10.0, q.amount, 0.0001)
        assertEquals("$", q.currency)
    }

    @Test fun `zero price is never a price`() {
        assertNull(PriceParser.parse("৳0"))
        assertNull(PriceParser.parse("0"))
        assertNull(PriceParser.parse("৳0.00"))
        assertNull(PriceParser.parse("$0.00"))
    }

    @Test fun `currency codes need word boundaries`() {
        // "RS" inside "first"/"worst"/"person" is not rupees.
        assertEquals("", PriceParser.parse("First price 1,299")!!.currency)
        assertEquals(1299.0, PriceParser.parse("First price 1,299")!!.amount, 0.0001)
        assertEquals("", PriceParser.parse("worst price 999")!!.currency)
        // Real codes still work.
        assertEquals("₹", PriceParser.parse("Rs 500")!!.currency)
        assertEquals(500.0, PriceParser.parse("Rs 500")!!.amount, 0.0001)
        assertEquals("₹", PriceParser.parse("RS. 500")!!.currency)
    }

    @Test fun `single dot three digits is decimal except taka rupee`() {
        assertEquals(1.5, PriceParser.parse("$1.500")!!.amount, 0.0001)
        assertEquals(2.499, PriceParser.parse("$2.499")!!.amount, 0.0001)
        assertEquals(1.299, PriceParser.parse("1.299")!!.amount, 0.0001)
        assertEquals(1299.0, PriceParser.parse("৳1.299")!!.amount, 0.0001)
        assertEquals(1299.0, PriceParser.parse("₹1.299")!!.amount, 0.0001)
    }

    @Test fun `comma grouping is currency aware and malformed is rejected`() {
        // Indian 2-digit tail: thousands in ৳/₹ text, decimal otherwise.
        assertEquals(100.0, PriceParser.parse("৳1,00")!!.amount, 0.0001)
        assertEquals(100.0, PriceParser.parse("₹1,00")!!.amount, 0.0001)
        assertEquals(1.00, PriceParser.parse("$1,00")!!.amount, 0.0001)
        assertEquals(1.29, PriceParser.parse("1,29")!!.amount, 0.0001)
        // Malformed grouping is never guessed.
        assertNull(PriceParser.parse("12,3456"))
        assertNull(PriceParser.parse("৳12,3456"))
        assertNull(PriceParser.parse("1234,567"))
    }

    @Test fun `space separated numbers are not glued`() {
        // "4.5 899" used to glue into 4.5899; now two tokens, first wins (no mark).
        assertEquals(4.5, PriceParser.parse("4.5 899")!!.amount, 0.0001)
        // Genuine space thousands still work.
        assertEquals(1299.0, PriceParser.parse("৳1 299")!!.amount, 0.0001)
        assertEquals(1299.5, PriceParser.parse("৳1 299.50")!!.amount, 0.0001)
    }

    @Test fun `devanagari and arabic indic digits parse`() {
        assertEquals(500.0, PriceParser.parse("₹५००")!!.amount, 0.0001)
        assertEquals("₹", PriceParser.parse("₹५००")!!.currency)
        assertEquals(500.0, PriceParser.parse("₹٥٠٠")!!.amount, 0.0001)
    }

    @Test fun `attached minus is a discount not a price`() {
        assertNull(PriceParser.parse("−৳500 off"))
        assertNull(PriceParser.parse("-৳500 off"))
        // A spaced dash is a separator, not a minus: still a price.
        assertEquals(1299.0, PriceParser.parse("Total - ৳1,299")!!.amount, 0.0001)
    }
}
