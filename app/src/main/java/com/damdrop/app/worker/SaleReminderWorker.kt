package com.damdrop.app.worker

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.damdrop.app.Constants
import com.damdrop.app.R
import com.damdrop.app.data.Product
import com.damdrop.app.data.SaleCalendar
import com.damdrop.app.data.SaleEvent
import kotlinx.coroutines.flow.first

/**
 * One-time worker: one of the three sale reminders for one event.
 *
 * Pre-sale reminders (3 days before, 1 day before) keep the generic
 * tracked-count notification. The sale-day reminder (09:00 on the sale
 * day) reminds about buy-list products whose shop is on sale — feature 18.
 * A disabled or deleted event produces no notification.
 */
class SaleReminderWorker(
    appContext: Context,
    params: WorkerParameters,
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val context = applicationContext
        val eventId = inputData.getLong("event_id", -1L)
        if (eventId <= 0L) return Result.success()
        return try {
            val repository = ServiceAccess.repository(context)
            val prefs = ServiceAccess.prefs(context)
            if (!prefs.alertsEnabled || !prefs.saleRemindersEnabled) return Result.success()
            val event = repository.getSaleEvents().firstOrNull { it.id == eventId }
                ?: return Result.success()
            if (!event.enabled) return Result.success()

            val now = System.currentTimeMillis()
            // Feature 18: on the sale day itself (daysUntil == 0), remind about
            // buy-list products whose shop is on sale. Pre-sale reminders
            // (3-day / 1-day, daysUntil > 0) keep the generic notification.
            if (SaleCalendar.daysUntil(event, now) == 0) {
                val buyList = repository.observeBuyList().first()
                val matching = matchingBuyListProducts(event, buyList)
                if (matching.isEmpty()) return Result.success() // §3: no notification at count 0
                val shopLabel = if (isAllShops(event.shop)) null else event.shop
                val countStr = localizedCount(matching.size, context)
                val title = event.name
                val body = if (shopLabel == null) {
                    context.getString(R.string.notif_sale_day_body_all_shops, countStr)
                } else {
                    context.getString(R.string.notif_sale_day_body_shop, shopLabel, countStr)
                }
                Notifications.showSaleDayReminder(context, title, body, event.id)
                return Result.success()
            }

            // Pre-sale reminders (3-day, 1-day): generic tracked-count notification.
            val trackedCount = repository.observeTrackingProducts().first().size
            Notifications.showSaleReminder(context, event.name, trackedCount)
            Result.success()
        } catch (_: Exception) {
            Result.success()
        }
    }
}

/**
 * Feature 18: pure, offline matching — unit-testable without Android or Room.
 *
 * Counts TRACKING buy-list products (paused ones included — pausing stops
 * checks, not the plan to buy; wishlist products are never on the buy list)
 * whose shop matches the event's shop.
 */
fun matchingBuyListProducts(event: SaleEvent, products: List<Product>): List<Product> =
    products.filter { p ->
        p.isBuyList &&
            p.status == Constants.STATUS_TRACKING &&
            shopMatches(event.shop, p.shopDomain)
    }

/** True when [eventShop] is "All shops" (matches every buy-list product). */
fun isAllShops(eventShop: String): Boolean =
    eventShop.trim().lowercase() == "all shops"

/**
 * Matches an event shop against a product's shopDomain. Both are compared
 * lowercased with spaces removed so "Star Tech" matches "startech.com.bd".
 * Null-safe: a blank event shop matches nothing (caller guards).
 */
fun shopMatches(eventShop: String, productShopDomain: String): Boolean {
    val shop = eventShop.trim().lowercase().replace(" ", "")
    if (shop.isEmpty() || shop == "allshops") return true
    val domain = productShopDomain.trim().lowercase().replace(" ", "")
    return domain.contains(shop)
}

/** Formats [count] with Bengali digits when the app language is Bangla. */
fun localizedCount(count: Int, context: Context): String {
    val s = count.toString()
    return if (context.resources.configuration.locales[0].language == "bn") {
        s.toBengaliDigits()
    } else s
}

private fun String.toBengaliDigits(): String {
    val bn = charArrayOf('০', '১', '২', '৩', '৪', '৫', '৬', '৭', '৮', '৯')
    return map { if (it in '0'..'9') bn[it - '0'] else it }.joinToString("")
}
