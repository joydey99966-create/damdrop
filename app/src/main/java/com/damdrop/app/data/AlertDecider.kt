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
/** Single outcome of one price check, used by the background price checker. */
enum class AlertDecision {
    NONE,
    DROP,
    RISE,
    TARGET_REACHED,
    SUSPICIOUS_CHANGE,
}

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
    /**
     * Single-decision form used by the background price checker.
     * Precedence: SUSPICIOUS_CHANGE > TARGET_REACHED > DROP / RISE > NONE.
     * A target fires when the price just crossed down to it, or on the first
     * check when the price is already at or below it.
     */
    fun decide(
        prevPrice: Double?,
        newPrice: Double,
        percent: Double,
        absolute: Double,
        dropEnabled: Boolean,
        riseEnabled: Boolean,
        targetEnabled: Boolean,
        targetPrice: Double?,
        targetAlreadyNotified: Boolean,
    ): AlertDecision {
        if (prevPrice != null && prevPrice != newPrice && prevPrice > 0) {
            val change = kotlin.math.abs(newPrice - prevPrice)
            if (change >= prevPrice * Constants.SUSPICIOUS_CHANGE_FACTOR) {
                return AlertDecision.SUSPICIOUS_CHANGE
            }
        }
        if (targetEnabled && targetPrice != null && newPrice <= targetPrice && !targetAlreadyNotified &&
            (prevPrice == null || prevPrice > targetPrice)
        ) {
            return AlertDecision.TARGET_REACHED
        }
        if (prevPrice != null && prevPrice != newPrice) {
            if (dropEnabled && newPrice < prevPrice && thresholdMet(prevPrice, newPrice, percent, absolute)) {
                return AlertDecision.DROP
            }
            if (riseEnabled && newPrice > prevPrice && thresholdMet(prevPrice, newPrice, percent, absolute)) {
                return AlertDecision.RISE
            }
        }
        return AlertDecision.NONE
    }
}
