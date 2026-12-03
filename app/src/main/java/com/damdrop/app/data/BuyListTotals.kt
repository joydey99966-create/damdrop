package com.damdrop.app.data
import com.damdrop.app.Constants

/** Totals for one currency: now, before (first-tracked), and saved = before - now. */
data class BuyListTotal(val now: Double, val before: Double, val saved: Double)

/**
 * Buy-list totals (feature 08). Only TRACKING products flagged [Product.isBuyList] count.
 * "Before" is the FIRST-tracked price; a product with only 1 price point has
 * before == now (saved 0) — never invented. Saved may be negative when prices rose;
 * callers must show that honestly. One set of totals per currency, never converted.
 */
object BuyListTotals {

    fun compute(
        products: List<Product>,
        pointsByProduct: Map<Long, List<PricePoint>>,
    ): Map<String, BuyListTotal> {
        val totals = mutableMapOf<String, BuyListTotal>()
        for (product in products) {
            if (!product.isBuyList || product.status != Constants.STATUS_TRACKING) continue
            val points = (pointsByProduct[product.id] ?: emptyList()).sortedBy { it.recordedAt }
            if (points.isEmpty()) continue
            val first = points.first()
            val current = points.last()
            val currency = current.currency.ifBlank { first.currency }
            val now = current.price
            val before = first.price // 1-point product: first == current, so saved is 0
            val prev = totals[currency] ?: BuyListTotal(0.0, 0.0, 0.0)
            totals[currency] = BuyListTotal(
                now = prev.now + now,
                before = prev.before + before,
                saved = prev.saved + (before - now),
            )
        }
        return totals
    }
}
