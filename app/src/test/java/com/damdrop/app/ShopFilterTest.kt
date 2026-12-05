package com.damdrop.app

import com.damdrop.app.data.ShopFilter
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** Feature 12 acceptance: pure shop-filter logic. */
class ShopFilterTest {

    private data class Item(val name: String, val shop: String)

    private val items = listOf(
        Item("Redmi Note 14", "Daraz"),
        Item("Galaxy Watch 6", "Daraz"),
        Item("Logitech G502", "Star Tech"),
        Item("Headphone X", "Dazzle"),
        Item("Mouse Y", "Amazon"),
    )

    @Test fun `all shows everything`() {
        assertEquals(items, ShopFilter.select(items, { it.shop }, null))
    }

    @Test fun `one shop shows only that shop`() {
        assertEquals(
            listOf(items[0], items[1]),
            ShopFilter.select(items, { it.shop }, "daraz"),
        )
        assertEquals(
            listOf(items[2]),
            ShopFilter.select(items, { it.shop }, "STAR TECH"),
        )
    }

    @Test fun `filter and search compose`() {
        val searched = items.filter { ShopFilter.matchesQuery(it.name, it.shop, "galaxy") }
        assertEquals(
            listOf(items[1]),
            ShopFilter.select(searched, { it.shop }, "daraz"),
        )
        val byShopSearch = items.filter { ShopFilter.matchesQuery(it.name, it.shop, "daraz") }
        assertEquals(2, byShopSearch.size)
    }

    @Test fun `filter and sort compose — order unchanged by filtering`() {
        val sorted = items.sortedBy { it.name }
        val filtered = ShopFilter.select(sorted, { it.shop }, "daraz")
        assertEquals(listOf(items[1], items[0]), filtered)
        assertEquals(sorted.filter { it.shop == "Daraz" }, filtered)
    }

    @Test fun `deleting the last product of the selected shop resets to All`() {
        val shopsAfterDelete = listOf("Star Tech", "Dazzle", "Amazon")
        assertNull(ShopFilter.resolveSelected("daraz", shopsAfterDelete))
        assertEquals("dazzle", ShopFilter.resolveSelected("dazzle", shopsAfterDelete))
        assertNull(ShopFilter.resolveSelected(null, shopsAfterDelete))
    }

    @Test fun `chips are ordered Daraz Star Tech Dazzle then alphabetical with counts`() {
        // Real shopDomain values are hostnames, not display names.
        val pairs = listOf(
            "daraz.com.bd" to "Daraz",
            "startech.com.bd" to "Star Tech",
            "dazzle.com.bd" to "Dazzle",
            "amazon.com" to "Amazon",
        )
        val chips = ShopFilter.chipsFrom(pairs + pairs.take(1))
        assertEquals(
            listOf("daraz.com.bd", "startech.com.bd", "dazzle.com.bd", "amazon.com"),
            chips.map { it.key },
        )
        assertEquals(listOf(2, 1, 1, 1), chips.map { it.count })
        assertEquals(listOf("Daraz", "Star Tech", "Dazzle", "Amazon"), chips.map { it.label })
    }

    @Test fun `zero-count shops never get a chip`() {
        val chips = ShopFilter.chipsFrom(listOf("daraz" to "Daraz"))
        assertEquals(1, chips.size)
        assertEquals("daraz", chips[0].key)
    }
}
