package com.damdrop.app.worker

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.damdrop.app.Constants
import com.damdrop.app.data.SaleCalendar
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId

/**
 * Runs once a day at 10:00. Two jobs:
 *
 * 1. Sale reminders: find the next enabled [SaleCalendar] event and
 *    schedule its exactly-3 reminders (3 days before at 10:00, 1 day
 *    before at 10:00, sale day at 09:00) — only when global alerts AND
 *    sale reminders are on, and only for fire times still in the future.
 * 2. Prune price points older than [Constants.HISTORY_RETENTION_DAYS].
 */
class DailyWorker(
    appContext: Context,
    params: WorkerParameters,
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val context = applicationContext
        return try {
            val repository = ServiceAccess.repository(context)
            val prefs = ServiceAccess.prefs(context)
            val now = System.currentTimeMillis()

            if (prefs.alertsEnabled && prefs.saleRemindersEnabled) {
                val events = repository.getSaleEvents()
                val (event, _) = SaleCalendar.nextEvent(events, now) ?: (null to 0)
                if (event != null) {
                    val occurrence = SaleCalendar.nextOccurrence(event, now)
                    if (occurrence != null) {
                        val zone = ZoneId.systemDefault()
                        val reminders = listOf(
                            occurrence.minusDays(3).atTime(LocalTime.of(10, 0)),
                            occurrence.minusDays(1).atTime(LocalTime.of(10, 0)),
                            occurrence.atTime(LocalTime.of(9, 0)),
                        )
                        for (at in reminders) {
                            val atMillis = at.atZone(zone).toInstant().toEpochMilli()
                            if (atMillis > now) {
                                WorkScheduler.enqueueSaleReminder(context, event.id, atMillis)
                            }
                        }
                    }
                }
            }

            repository.pruneOldPoints(now - Constants.HISTORY_RETENTION_DAYS * 24L * 60 * 60 * 1000)
            Result.success()
        } catch (_: Exception) {
            Result.success()
        }
    }
}
