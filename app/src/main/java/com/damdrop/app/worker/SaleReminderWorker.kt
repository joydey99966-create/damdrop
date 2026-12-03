package com.damdrop.app.worker

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import kotlinx.coroutines.flow.first

/**
 * One-time worker: one of the three sale reminders for one event.
 * Reads the event (by id) and the current TRACKING count when it fires,
 * so the notification always carries the real number, then shows it.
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
            val trackedCount = repository.observeTrackingProducts().first().size
            Notifications.showSaleReminder(context, event.name, trackedCount)
            Result.success()
        } catch (_: Exception) {
            Result.success()
        }
    }
}
