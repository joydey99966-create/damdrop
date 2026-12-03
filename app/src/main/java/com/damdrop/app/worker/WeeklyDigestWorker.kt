package com.damdrop.app.worker

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.damdrop.app.data.BiggestDropCalculator
import com.damdrop.app.util.DateUtils
import kotlinx.coroutines.flow.first
import java.time.ZoneId

/**
 * Runs Sundays at 10:00. Shows the weekly digest ONLY when at least one
 * tracked product's price dropped this week AND the weekly digest is
 * enabled (and global alerts are on). The digest names the drop count
 * and the best deal of the week (biggest % drop, same ranking as
 * [BiggestDropCalculator]). Otherwise it stays silent. Records the run
 * in Prefs so the UI can show when the last digest went out.
 */
class WeeklyDigestWorker(
    appContext: Context,
    params: WorkerParameters,
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val context = applicationContext
        return try {
            val repository = ServiceAccess.repository(context)
            val prefs = ServiceAccess.prefs(context)
            val now = System.currentTimeMillis()
            if (prefs.alertsEnabled && prefs.weeklyDigestEnabled) {
                val weekStart = DateUtils.startOfWeekMillis(ZoneId.systemDefault())
                val products = repository.observeTrackingProducts().first()
                val pointsByProduct = products.associate { product ->
                    product.id to repository.getPoints(product.id)
                }
                val drops = BiggestDropCalculator.rankToday(pointsByProduct, products, weekStart)
                if (drops.isNotEmpty()) {
                    Notifications.showWeeklyDigest(context, drops.size, drops.first().name)
                }
            }
            ServiceAccess.markWeeklyDigestShown(context, now)
            Result.success()
        } catch (_: Exception) {
            Result.success()
        }
    }
}
