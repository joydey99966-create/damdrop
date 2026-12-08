package com.damdrop.app.util

import com.damdrop.app.data.Product

/**
 * Feature 13: snooze alerts. A pure, offline helper - no Android, no IO, no
 * Room. Kept out of AlertDecider on purpose: the decider decides PRICES,
 * this decides whether a decided alert may be DELIVERED right now.
 */
object SnoozeUtils {

    /** True if [product] is snoozed at [now] (snoozedUntil is in the future). */
    fun isSnoozed(product: Product, now: Long = System.currentTimeMillis()): Boolean {
        val until = product.snoozedUntil ?: return false
        return now < until
    }

    /**
     * Price alerts (DROP / RISE / TARGET / OUT_OF_STOCK) are muted while a
     * product is snoozed. Checks, history, chart, widget and stats are NOT
     * affected - only delivery of a price notification is suppressed.
     */
    fun allowPriceAlert(product: Product, now: Long = System.currentTimeMillis()): Boolean =
        !isSnoozed(product, now)

    /**
     * Tracker-health notices (re-select needed, check failed) always post:
     * they are about the tracker working, not about the price. A snooze never
     * mutes them.
     */
    fun allowTrackerNotice(product: Product, now: Long = System.currentTimeMillis()): Boolean = true
}
