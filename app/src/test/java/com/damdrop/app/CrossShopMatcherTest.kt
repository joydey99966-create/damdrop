package com.damdrop.app

import com.damdrop.app.data.CrossShopMatcher
import com.damdrop.app.data.CrossShopMatcher.Candidate
import com.damdrop.app.data.CrossShopMatcher.Confidence
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Auto cross-shop matching (feature 09 acceptance cases a-f), against the data-layer
 * agent's CrossShopMatcher API: [Candidate] carries (title, shop, url, price, currency)
 * and [CrossShopMatcher.match] returns the passing candidates with similarity and
 * confidence filled in, best first.
 */
class CrossShopMatcherTest {

    private val trackedTitle = "Redmi Note 14 Pro 5G 8/128GB"
    private val trackedPrice = 26_990.0
    private val currency = "৳"

    private val good = Candidate(
        title = "Xiaomi Redmi Note 14 Pro 5G (8GB, 128GB)", shop = "Star Tech",
        url = "https://www.startech.com.bd/redmi-note-14-pro", price = 27_500.0, currency = "৳",
    )

    @Test fun `a same product spelled differently matches`() {
        val matches = CrossShopMatcher.match(trackedTitle, trackedPrice, currency, listOf(good))
        assertEquals(1, matches.size)
        assertTrue(matches[0].similarity >= 0.85)
        assertEquals(Confidence.STRONG, matches[0].confidence)
        assertEquals("Star Tech", matches[0].shop)
    }

    @Test fun `a reverse brand spelling Xiaomi Redmi tracked vs Redmi candidate matches`() {
        val matches = CrossShopMatcher.match(
            "Xiaomi Redmi Note 14 Pro 5G 8/128GB", trackedPrice, currency,
            listOf(good.copy(title = "Redmi Note 14 Pro 5G (8GB, 128GB)")),
        )
        assertEquals(1, matches.size)
    }

    @Test fun `b candidate with 256GB storage does not match`() {
        val other = Candidate("Redmi Note 14 Pro 5G 8/256GB", "Dazzle",
            "https://www.dazzle.com.bd/p", 27_500.0, "৳")
        val matches = CrossShopMatcher.match(trackedTitle, trackedPrice, currency, listOf(good, other))
        assertEquals(1, matches.size)
        assertEquals(good.title, matches[0].title)
    }

    @Test fun `c different model Redmi Note 13 Pro does not match`() {
        val other = Candidate("Redmi Note 13 Pro 5G 8/128GB", "Dazzle",
            "https://www.dazzle.com.bd/p", 24_990.0, "৳")
        val matches = CrossShopMatcher.match(trackedTitle, trackedPrice, currency, listOf(good, other))
        assertEquals(1, matches.size)
        assertEquals(good.title, matches[0].title)
    }

    @Test fun `d candidate over 200 percent of tracked price does not match`() {
        val other = Candidate("Xiaomi Redmi Note 14 Pro 5G (8GB, 128GB)", "Dazzle",
            "https://www.dazzle.com.bd/p", 89_990.0, "৳")
        val matches = CrossShopMatcher.match(trackedTitle, trackedPrice, currency, listOf(good, other))
        assertEquals(1, matches.size)
        assertEquals(good.title, matches[0].title)
    }

    @Test fun `e candidate in dollars vs taka does not match`() {
        val other = Candidate("Xiaomi Redmi Note 14 Pro 5G (8GB, 128GB)", "Dazzle",
            "https://www.dazzle.com.bd/p", 27_500.0, "$")
        val matches = CrossShopMatcher.match(trackedTitle, trackedPrice, currency, listOf(good, other))
        assertEquals(1, matches.size)
        assertEquals(good.title, matches[0].title)
    }

    @Test fun `one-sided variant with high similarity matches`() {
        // Candidate states storage only (no RAM): similarity 0.92 clears the 0.90 bar.
        val storageOnly = Candidate("Redmi Note 14 Pro 5G 128GB", "Dazzle",
            "https://www.dazzle.com.bd/p", 26_500.0, "৳")
        val matches = CrossShopMatcher.match(trackedTitle, trackedPrice, currency, listOf(storageOnly))
        assertEquals(1, matches.size)
        assertTrue(matches[0].similarity >= 0.90)
    }

    @Test fun `one-sided variant below the 0-90 bar does not match`() {
        // Candidate states no variant at all: similarity 0.83, under the 0.85 match bar.
        val noVariant = Candidate("Redmi Note 14 Pro 5G", "Dazzle",
            "https://www.dazzle.com.bd/p", 26_500.0, "৳")
        val matches = CrossShopMatcher.match(trackedTitle, trackedPrice, currency, listOf(noVariant))
        assertTrue(matches.isEmpty())
    }

    @Test fun `f jaroWinkler sanity identical is 1 and unrelated is under 0-5`() {
        assertEquals(1.0, CrossShopMatcher.jaroWinkler("redmi note 14 pro 5g", "redmi note 14 pro 5g"), 0.0)
        val unrelated = CrossShopMatcher.jaroWinkler("redmi note 14 pro 5g", "samsung galaxy s24 ultra")
        assertTrue("unrelated similarity was $unrelated", unrelated < 0.5)
        assertEquals(0.0, CrossShopMatcher.jaroWinkler("", "abc"), 0.0)
    }

    @Test fun `E9 different model with an extra token does not match`() {
        // "Galaxy Watch 6 Classic" contains "Galaxy Watch 6" but is a different
        // model (audit #9 E9: canonical F1 0.857 clears 0.85, so similarity
        // alone is not enough — the reverse model-token check must reject it).
        val classic = Candidate("Samsung Galaxy Watch 6 Classic", "Dazzle",
            "https://www.dazzle.com.bd/p", 23_000.0, "৳")
        val matches = CrossShopMatcher.match("Samsung Galaxy Watch 6", 22_400.0, currency, listOf(classic))
        assertTrue(matches.isEmpty())
        // Same for "Pro Max" vs "Pro".
        val proMax = Candidate("Redmi Note 14 Pro Max 5G 8/128GB", "Dazzle",
            "https://www.dazzle.com.bd/p", 29_990.0, "৳")
        val matches2 = CrossShopMatcher.match("Redmi Note 14 Pro 5G 8/128GB", trackedPrice, currency, listOf(proMax))
        assertTrue(matches2.isEmpty())
    }

    @Test fun `E10 decimal screen size 6-5 inch matches 6-5 and not 6-7 inch`() {
        val same = Candidate("Samsung Galaxy S24 6.5", "Dazzle",
            "https://www.dazzle.com.bd/p", 79_000.0, "৳")
        val matches = CrossShopMatcher.match("Samsung Galaxy S24 6.5 inch", 80_000.0, currency, listOf(same))
        assertEquals(1, matches.size)
        val otherSize = Candidate("Samsung Galaxy S24 6.7 inch", "Dazzle",
            "https://www.dazzle.com.bd/p", 79_000.0, "৳")
        val noMatch = CrossShopMatcher.match("Samsung Galaxy S24 6.5 inch", 80_000.0, currency, listOf(otherSize))
        assertTrue(noMatch.isEmpty())
    }

    @Test fun `E11 two-word colour Midnight Black matches Black but not Blue`() {
        val black = Candidate("Samsung Galaxy S24 Black", "Dazzle",
            "https://www.dazzle.com.bd/p", 79_000.0, "৳")
        val matches = CrossShopMatcher.match("Samsung Galaxy S24 Midnight Black", 80_000.0, currency, listOf(black))
        assertEquals(1, matches.size)
        val blue = Candidate("Samsung Galaxy S24 Blue", "Dazzle",
            "https://www.dazzle.com.bd/p", 79_000.0, "৳")
        val noMatch = CrossShopMatcher.match("Samsung Galaxy S24 Black", 80_000.0, currency, listOf(blue))
        assertTrue(noMatch.isEmpty())
    }

    @Test fun `E24 TB drive does not overwrite a GB drive`() {
        // Tracked laptop has both 512GB SSD and 1TB HDD: storage stays 512 GB,
        // so the 512GB-only candidate is the same storage and matches.
        // (Without the fix the tracked storage reads 1024 GB and this rejects.)
        val same = Candidate("HP Laptop 512GB", "Dazzle",
            "https://www.dazzle.com.bd/p", 79_000.0, "৳")
        val matches = CrossShopMatcher.match("HP Laptop 512GB 1TB", 80_000.0, currency, listOf(same))
        assertEquals(1, matches.size)
    }
}
