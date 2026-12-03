package com.damdrop.app.data

/** Summary derived from successful price points only. Always recomputed, never stored stale. */
data class PriceStat(val price: Double, val currency: String, val at: Long)

data class PriceStats(
    val lowest: PriceStat?,
    val highest: PriceStat?,
    val average: Double?,
    val currencies: Set<String>,
) {
    val currencyChanged: Boolean get() = currencies.size > 1
}

object PriceStatsCalculator {
    fun of(points: List<PricePoint>): PriceStats {
        if (points.isEmpty()) return PriceStats(null, null, null, emptySet())
        val sorted = points.sortedBy { it.recordedAt }
        val currencies = sorted.map { it.currency }.filter { it.isNotBlank() }.toSet()
        // Mixed currencies: lowest / highest / average would compare or average
        // incomparable numbers (৳100 + $2 -> average 51.0, "$2 beats ৳100" as
        // lowest), so report no values and let the UI show "—". currencyChanged
        // stays true and currencies stays populated, so the UI can still warn.
        if (currencies.size > 1) return PriceStats(null, null, null, currencies)
        val low = sorted.minByOrNull { it.price }
        val high = sorted.maxByOrNull { it.price }
        return PriceStats(
            lowest = low?.let { PriceStat(it.price, it.currency, it.recordedAt) },
            highest = high?.let { PriceStat(it.price, it.currency, it.recordedAt) },
            average = sorted.map { it.price }.average(),
            currencies = currencies,
        )
    }
}
