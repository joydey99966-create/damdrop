package com.damdrop.app.worker

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Regression test for audit B1: PriceChecker.parseRead used to read the JSON
 * keys "text" / "struckThrough", which the JS reader never sends — the JS
 * returns "priceText" / "isStruckThrough" (see ReadPriceJs.kt). The old keys
 * made read.text always "" so PriceParser.parse("") returned null and EVERY
 * background re-check and manual "Check now" returned FAILED even when the
 * page read had found a price.
 *
 * Requires the real org.json on the test classpath (backup-fix pack adds
 * testImplementation(libs.org.json)): Android's org.json stubs throw
 * RuntimeException("Stub!") in JVM tests, so without that dependency every
 * test here errors instead of failing.
 */
class PriceCheckerParseReadTest {

    private fun jsJson(
        priceText: String = "৳1,299",
        struck: Boolean = false,
        outOfStock: Boolean = false,
        matchedBy: String = "selector",
        hasNumber: Boolean = true,
    ): String = JSONObject().apply {
        put("found", true)
        put("priceText", priceText)
        put("isStruckThrough", struck)
        put("outOfStock", outOfStock)
        put("matchedBy", matchedBy)
        put("hasNumber", hasNumber)
    }.toString()

    @Test fun `reads priceText and isStruckThrough from the JS payload`() {
        val read = PriceChecker.parseRead(jsJson())
        assertTrue(read.found)
        assertEquals("৳1,299", read.text)
        assertFalse(read.struckThrough)
        assertFalse(read.outOfStock)
        assertEquals("selector", read.matchedBy)
        assertTrue(read.hasNumber)
    }

    @Test fun `struck through price comes through`() {
        val read = PriceChecker.parseRead(jsJson(priceText = "৳2,499", struck = true))
        assertEquals("৳2,499", read.text)
        assertTrue(read.struckThrough)
    }

    @Test fun `out of stock comes through`() {
        val read = PriceChecker.parseRead(jsJson(priceText = "", outOfStock = true, hasNumber = false))
        assertTrue(read.outOfStock)
        assertFalse(read.hasNumber)
    }

    @Test fun `legacy text and struckThrough keys still work as fallback`() {
        val json = JSONObject().apply {
            put("found", true)
            put("text", "$5")
            put("struckThrough", true)
            put("outOfStock", false)
            put("matchedBy", "text")
            put("hasNumber", true)
        }.toString()
        val read = PriceChecker.parseRead(json)
        assertEquals("$5", read.text)
        assertTrue(read.struckThrough)
    }

    @Test fun `priceText wins over legacy text when both present`() {
        val json = JSONObject().apply {
            put("found", true)
            put("priceText", "৳899")
            put("text", "stale")
            put("isStruckThrough", true)
            put("struckThrough", false)
            put("outOfStock", false)
            put("matchedBy", "selector")
            put("hasNumber", true)
        }.toString()
        val read = PriceChecker.parseRead(json)
        assertEquals("৳899", read.text)
        // Either struck key being true means struck (OR, mirroring Selection.fromJson).
        assertTrue(read.struckThrough)
    }

    @Test fun `evaluateJavascript string-wrapped form unwraps`() {
        // evaluateJavascript delivers the object as a JSON-encoded string.
        val wrapped = JSONObject.quote(jsJson())
        val read = PriceChecker.parseRead(wrapped)
        assertTrue(read.found)
        assertEquals("৳1,299", read.text)
    }

    @Test fun `null blank and malformed input fail closed`() {
        for (bad in listOf<String?>(null, "", "   ", "null", "{not json")) {
            val read = PriceChecker.parseRead(bad)
            assertFalse(read.found)
            assertEquals("", read.text)
        }
    }
}
