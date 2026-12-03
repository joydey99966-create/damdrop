package com.damdrop.app.data
import com.damdrop.app.Constants

data class BestDeal(
    val productId: Long,
    val dropPercent: Double,
    val dropAmount: Double,
    val currency: String,
)

data class StatsResult(
    /** Saved this month, one total per currency (never converted, never mixed).
     * A "" key means the currency was unknown (points with no currency); the UI
     * renders it with no symbol — never default it to ৳, that would invent a currency. */
    val savedThisMonth: Map<String, Double>,
    /** Saved all time, one total per currency ("" key: currency unknown, see above). */
    val savedAllTime: Map<String, Double>,
    /** TRACKING products with >= 2 price points. */
    val productsTracked: Int,
    /** Wishlist products (shown small under "products tracked"; excluded from every other stat). */
    val wishlistCount: Int,
    /** Price points recorded today, across TRACKING products with >= 2 points. */
    val checkedToday: Int,
    /** Mean (first-current)/first*100 across dropped TRACKING products; null when none dropped. */
    val averageDiscountPercent: Double?,
    /** Shop with the most TRACKING products; ties broken alphabetically. Null when none. */
    val mostTrackedShop: String?,
    /** TRACKING product with the biggest % drop. On an exact % tie the larger saving
     * wins ONLY when both candidates share a currency; across currencies the
     * first-found candidate wins (amounts are incomparable). Null when none dropped. */
    val bestDeal: BestDeal?,
)

/**
 * Stats dashboard (feature 07), computed on the fly from Product + price points.
 * No new table, no new field. Only TRACKING products count, and only with >= 2 price
 * points (with 1 point there is no change to measure). A product whose price rose
 * contributes 0 to saved totals and is excluded from the average discount — a rise is
 * never hidden, it is just not a saving. "This month" counts only products whose FIRST
 * price point falls in the current calendar month ([monthStartMillis]).
 */
object StatsCalculator {

    fun compute(
        products: List<Product>,
        pointsByProduct: Map<Long, List<PricePoint>>,
        todayStartMillis: Long,
        monthStartMillis: Long,
    ): StatsResult {
        val tracking = products.filter { it.status == Constants.STATUS_TRACKING }
        val wishlistCount = products.count { it.status == Constants.STATUS_WISHLIST }

        val savedAllTime = mutableMapOf<String, Double>()
        val savedThisMonth = mutableMapOf<String, Double>()
        val discounts = mutableListOf<Double>()
        var bestDeal: BestDeal? = null
        var productsTracked = 0
        var checkedToday = 0

        for (product in tracking) {
            val points = (pointsByProduct[product.id] ?: emptyList()).sortedBy { it.recordedAt }
            if (points.size < 2) continue
            productsTracked++
            checkedToday += points.count { it.recordedAt >= todayStartMillis }

            val first = points.first()
            val current = points.last()
            val currency = current.currency.ifBlank { first.currency }
            val saved = first.price - current.price
            if (saved > 0 && first.price > 0) {
                savedAllTime[currency] = (savedAllTime[currency] ?: 0.0) + saved
                if (first.recordedAt >= monthStartMillis) {
                    savedThisMonth[currency] = (savedThisMonth[currency] ?: 0.0) + saved
                }
                val dropPercent = saved / first.price * 100.0
                discounts += dropPercent
                val candidate = BestDeal(product.id, dropPercent, saved, currency)
                if (bestDeal == null ||
                    candidate.dropPercent > bestDeal.dropPercent ||
                    (candidate.dropPercent == bestDeal.dropPercent &&
                        candidate.currency == bestDeal.currency &&
                        candidate.dropAmount > bestDeal.dropAmount)
                ) {
                    bestDeal = candidate
                }
            }
        }

        // Blank shopDomain ("") can never win "most tracked shop" as an empty name.
        val mostTrackedShop = tracking
            .filter { (pointsByProduct[it.id] ?: emptyList()).size >= 2 }
            .filter { it.shopDomain.isNotBlank() }
            .groupBy { it.shopDomain }
            .maxWithOrNull(
                compareBy<Map.Entry<String, List<Product>>> { it.value.size }
                    .thenByDescending { it.key },
            )?.key
        // maxWithOrNull with thenByDescending(key) picks the alphabetically FIRST shop on a tie:
        // the comparator prefers larger count, and for equal counts the "larger" key under a
        // descending comparison is the alphabetically smallest one.

        return StatsResult(
            savedThisMonth = savedThisMonth,
            savedAllTime = savedAllTime,
            productsTracked = productsTracked,
            wishlistCount = wishlistCount,
            checkedToday = checkedToday,
            averageDiscountPercent = if (discounts.isEmpty()) null else discounts.average(),
            mostTrackedShop = mostTrackedShop,
            bestDeal = bestDeal,
        )
    }
}
