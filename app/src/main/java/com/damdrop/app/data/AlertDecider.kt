package com.damdrop.app.data

import com.damdrop.app.Constants
import kotlin.math.abs

/** What kind of alert a price change produces. */
enum class AlertType { DROP, RISE, TARGET }

data class AlertEvent(
    val type: AlertType,
    val oldPrice: Double?,
    val newPrice: Double,
    val currency: String,
    val targetPrice: Double? = null,
)

/**
 * Pure decision logic (no Android, no IO) — unit tested.
 * Never alerts on unchanged price. Honors per-product toggles + thresholds.
 */
object AlertDecider {

    /** Threshold met if EITHER pct OR absolute moved enough ("3% OR ৳50, whichever comes first"). */
    fun thresholdMet(prev: Double, new: Double, percent: Double, absolute: Double): Boolean {
        val diff = abs(new - prev)
        if (diff <= 0.0) return false
        val pctMoved = if (prev != 0.0) diff / abs(prev) * 100.0 else Double.POSITIVE_INFINITY
        return pctMoved >= percent || diff >= absolute
    }

    /**
     * @return alerts to emit. Target uses "first time reached" — caller tracks targetNotified;
     *   we emit TARGET only when [targetAlreadyNotified] is false.
     */
    fun decide(
        prevPrice: Double?,
        newPrice: Double,
        product: Product,
        currency: String,
        targetAlreadyNotified: Boolean = product.targetNotified,
    ): List<AlertEvent> {
        val events = mutableListOf<AlertEvent>()
        val percent = product.thresholdPercent.takeIf { it > 0 } ?: Constants.DEFAULT_THRESHOLD_PERCENT
        val absolute = product.thresholdAbsolute.takeIf { it >= 0 } ?: Constants.DEFAULT_THRESHOLD_ABSOLUTE

        // DROP / RISE need a previous price and a real change.
        if (prevPrice != null && prevPrice != newPrice) {
            if (product.alertDropEnabled && newPrice < prevPrice &&
                thresholdMet(prevPrice, newPrice, percent, absolute)
            ) {
                events += AlertEvent(AlertType.DROP, prevPrice, newPrice, currency)
            }
            if (product.alertRiseEnabled && newPrice > prevPrice &&
                thresholdMet(prevPrice, newPrice, percent, absolute)
            ) {
                events += AlertEvent(AlertType.RISE, prevPrice, newPrice, currency)
            }
        }

        // TARGET reached: at or below target; only first time; only if user set one.
        val target = product.targetPrice
        if (product.alertTargetEnabled && target != null && newPrice <= target && !targetAlreadyNotified) {
            events += AlertEvent(AlertType.TARGET, prevPrice, newPrice, currency, targetPrice = target)
        }

        return events
    }
}
