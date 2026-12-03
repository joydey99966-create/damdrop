package com.damdrop.app.data

import com.damdrop.app.Constants

/** One product's drop today: baseline (last point before today, or earliest point today) vs latest. */
data class ProductDrop(
    val productId: Long,
    val name: String = "",
    val baseline: Double,
    val current: Double,
    val dropAmount: Double,
    val dropPercent: Double,
)

/**
 * "Biggest drop today" (feature 03), computed on the fly from Room price points.
 *
 * "Today" starts at [todayStartMillis] (start of the current calendar day in the device
 * timezone — the caller computes it; never hardcoded here). A product counts only if it
 * has a point today AND its price really fell (dropAmount > 0). Baseline is the last
 * point before today 00:00, or the earliest point today when the product was added today.
 * Ranked by drop % (highest first); on a tie the larger ৳ amount wins. Never estimates.
 */
object BiggestDropCalculator {

    fun rankToday(
        pointsByProduct: Map<Long, List<PricePoint>>,
        todayStartMillis: Long,
    ): List<ProductDrop> {
        val drops = mutableListOf<ProductDrop>()
        for ((productId, points) in pointsByProduct) {
            val sorted = points.sortedBy { it.recordedAt }
            if (sorted.isEmpty()) continue
            val todayPoints = sorted.filter { it.recordedAt >= todayStartMillis }
            if (todayPoints.isEmpty()) continue // not checked today: never compare stale data
            val current = sorted.last().price
            val baselinePoint = sorted.lastOrNull { it.recordedAt < todayStartMillis }
                ?: todayPoints.first()
            val baseline = baselinePoint.price
            if (baseline <= 0.0) continue
            val dropAmount = baseline - current
            if (dropAmount <= 0.0) continue // rose or flat: excluded
            drops += ProductDrop(
                productId = productId,
                baseline = baseline,
                current = current,
                dropAmount = dropAmount,
                dropPercent = dropAmount / baseline * 100.0,
            )
        }
        return drops.sortedWith(
            compareByDescending<ProductDrop> { it.dropPercent }.thenByDescending { it.dropAmount },
        )
    }

    fun find(
        pointsByProduct: Map<Long, List<PricePoint>>,
        todayStartMillis: Long,
    ): ProductDrop? = rankToday(pointsByProduct, todayStartMillis).firstOrNull()

    /**
     * Weekly-digest variant (used by WeeklyDigestWorker): the same ranking, but
     * since [todayStartMillis] (the caller passes the week start) and with the
     * product [ProductDrop.name] attached for the notification text.
     *
     * TRACKING-only (audit #10 L15): a wishlist product with points in the
     * window never ranks. The digest caller already passes tracking
     * products; this is the guarantee, not a caller convention.
     */
    fun rankToday(
        pointsByProduct: Map<Long, List<PricePoint>>,
        products: List<Product>,
        todayStartMillis: Long,
    ): List<ProductDrop> {
        val names = products.associate { it.id to it.name }
        val trackingIds = products.filter { it.status == Constants.STATUS_TRACKING }.map { it.id }.toSet()
        return rankToday(pointsByProduct, todayStartMillis)
            .filter { it.productId in trackingIds }
            .map { drop ->
                drop.copy(name = names[drop.productId].orEmpty())
            }
    }
}
