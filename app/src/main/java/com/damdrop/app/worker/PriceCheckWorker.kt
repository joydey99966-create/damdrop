package com.damdrop.app.worker

import android.content.Context
import android.content.Intent
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.damdrop.app.Constants
import com.damdrop.app.data.Product
import com.damdrop.app.data.ProductRepository
import kotlinx.coroutines.flow.first

/**
 * Periodic worker. One run checks all due tracking products, then asks the
 * home widget to re-read Room. Scheduling is in [WorkScheduler].
 *
 * Merged in Phase B: the repo thin-worker shape kept, the kit loop,
 * [isDue], [refreshWidget] and [runCheckPipeline] ported in. The read,
 * the recording and the alerting stay inside [PriceChecker], so this
 * worker only drives the loop.
 */
class PriceCheckWorker(
    appContext: Context,
    params: WorkerParameters,
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val context = applicationContext
        val repository = ServiceAccess.repository(context)
        return try {
            val products = repository.observeTrackingProducts().first()
            val now = System.currentTimeMillis()
            for (product in products) {
                if (product.status != Constants.STATUS_TRACKING || product.paused) continue
                if (!isDue(product, now)) continue
                runCatching { runCheckPipeline(context, repository, product) }
            }
            refreshWidget(context)
            Result.success()
        } catch (_: Exception) {
            // A single bad product must not fail the whole run; checkProduct already isolates.
            Result.success()
        }
    }

    companion object {
        /** True when a product has never been checked, or its check interval has elapsed. */
        fun isDue(product: Product, now: Long): Boolean {
            val last = product.lastCheckedAt ?: return true
            val interval = product.intervalMinutes.takeIf { it > 0 }
                ?: Constants.DEFAULT_INTERVAL_MINUTES
            return now - last >= interval.toLong() * 60_000L
        }

        /** Ask the home widget to re-read Room. The widget provider owns the action. */
        internal fun refreshWidget(context: Context) {
            val intent = Intent(Constants.WIDGET_REFRESH_ACTION)
            context.applicationContext.sendBroadcast(intent)
        }
    }
}

/**
 * Check ONE product end to end and return the outcome. The read, the
 * recording and the alerting all happen inside [PriceChecker.checkProduct];
 * this is the single entry point shared by [PriceCheckWorker] and the
 * manual "Check now" path ([WorkScheduler.runCheckNow]).
 */
internal suspend fun runCheckPipeline(
    context: Context,
    repository: ProductRepository,
    product: Product,
): CheckResult {
    val fresh = repository.getProduct(product.id)
        ?: return CheckResult(product.id, CheckOutcome.FAILED)
    // Worker-path guard (audit B2): the background worker must never check
    // a paused or wishlist product. The DAO (observeTrackingProducts:
    // status = TRACKING AND paused = 0) and the doWork loop already filter
    // those out, so this fires only on a race (paused / moved to wishlist
    // between fetch and check) — but the skip is explicit: SKIPPED, no
    // price read, nothing recorded. checkProduct itself is unguarded
    // (WishlistViewModel.startTracking relies on it for WISHLIST
    // products), so every caller that must not check paused/wishlist
    // products guards first.
    if (fresh.status != Constants.STATUS_TRACKING || fresh.paused) {
        return CheckResult(fresh.id, CheckOutcome.SKIPPED)
    }
    return PriceChecker.checkProduct(context, fresh.id)
}
