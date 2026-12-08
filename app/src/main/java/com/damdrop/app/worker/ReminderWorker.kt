package com.damdrop.app.worker

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters

/**
 * One-time worker: fires a product reminder. Shows the notification, then
 * clears `product.reminderAt` so it fires exactly once. The note itself
 * is kept — only the reminder time is cleared. Deleting the note cancels
 * the reminder instead (see [WorkScheduler.cancelReminder]).
 */
class ReminderWorker(
    appContext: Context,
    params: WorkerParameters,
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val context = applicationContext
        val productId = inputData.getLong("product_id", -1L)
        if (productId <= 0L) return Result.success()
        val note = inputData.getString("note").orEmpty()
        return try {
            val repository = ServiceAccess.repository(context)
            val product = repository.getProduct(productId) ?: return Result.success()
            Notifications.showReminder(context, product, note)
            repository.updateProduct(product.copy(reminderAt = null))
            Result.success()
        } catch (_: Exception) {
            Result.success()
        }
    }
}
