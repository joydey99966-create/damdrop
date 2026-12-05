package com.damdrop.app.data

/**
 * Shop filter chips (feature 12). Pure, offline logic — the ViewModel feeds it
 * the live tracked list and the current search text; nothing here touches Room,
 * the network or navigation. The filter is session-only (never persisted).
 */
data class ShopChip(
    /** Normalised shop key used for matching; null-free. */
    val key: String,
    /** Display label (localised for the three demo shops, raw domain otherwise). */
    val label: String,
    /** Number of products this shop has under the current search text. */
    val count: Int,
)

object ShopFilter {

    /** Three shops first, in demo order; every other shop alphabetically. */
    private val PRIORITY = listOf("daraz", "startech", "dazzle")

    private fun priorityOf(key: String): Int {
        PRIORITY.forEachIndexed { index, token ->
            if (key.contains(token)) return index
        }
        return PRIORITY.size
    }

    fun key(shop: String): String = shop.trim().lowercase()

    /** Stable display label for the three demo shops; raw domain otherwise. */
    fun labelFor(shop: String): String {
        val k = key(shop)
        return when {
            k.contains("daraz") -> "Daraz"
            k.contains("startech") || k.contains("star tech") -> "Star Tech"
            k.contains("dazzle") -> "Dazzle"
            else -> shop.trim().ifBlank { k }
        }
    }

    /** Search composes with the filter: name OR shop domain, case-insensitive. */
    fun matchesQuery(name: String, shop: String, query: String): Boolean {
        if (query.isBlank()) return true
        return name.contains(query, ignoreCase = true) ||
            shop.contains(query, ignoreCase = true)
    }

    /**
     * Build chips from (key, display label) pairs. Counts are occurrences, so
     * a shop with zero visible products never gets a chip.
     */
    fun chipsFrom(shops: List<Pair<String, String>>): List<ShopChip> {
        val grouped = shops.groupBy { it.first }
        return grouped.keys
            .sortedWith(compareBy<String>({ priorityOf(it) }, { it }))
            .map { k -> ShopChip(k, grouped.getValue(k).first().second, grouped.getValue(k).size) }
    }

    /** Filter a list by shop key; null = All. Order is preserved exactly. */
    fun <T> select(items: List<T>, shopOf: (T) -> String, selectedKey: String?): List<T> {
        val wanted = selectedKey?.let { key(it) } ?: return items
        return items.filter { key(shopOf(it)) == wanted }
    }

    /**
     * A selected shop whose last product was deleted resets to All. This uses
     * the FULL live product list (not the search-filtered one), so a search
     * that temporarily hides a shop does NOT clear the filter.
     */
    fun resolveSelected(selectedKey: String?, allShops: List<String>): String? {
        if (selectedKey == null) return null
        return if (allShops.any { key(it) == selectedKey }) selectedKey else null
    }
}
