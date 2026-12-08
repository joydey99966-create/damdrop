package com.damdrop.app.worker

import android.content.Context
import androidx.work.Constraints
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.workDataOf
import com.damdrop.app.Constants
import java.time.DayOfWeek
import java.time.Duration
import java.time.LocalDateTime
import java.time.temporal.TemporalAdjusters
import java.util.concurrent.TimeUnit

/**
 * All WorkManager scheduling in one place. One periodic worker checks all
 * due products; reminders and sale reminders are one-time work.
 * Everything uses `KEEP` for periodic work so re-scheduling never
 * duplicates a worker, and WorkManager persists the work across
 * restarts and reboots.
 */
object WorkScheduler {

    private const val CHECK_NOW_UNIQUE_NAME = "damdrop_check_now"
    private const val SALE_REMINDER_TAG = "damdrop_sale_reminder"

    /**
     * Price checks every 15 min (NetworkType.CONNECTED,
     * tag [Constants.WORK_TAG_PRICE_CHECK]); the daily worker at 10:00
     * (tag [Constants.WORK_TAG_DAILY]); the weekly digest on Sundays at
     * 10:00 (tag [Constants.WORK_TAG_WEEKLY_DIGEST]). All
     * [ExistingPeriodicWorkPolicy.KEEP].
     */
    fun scheduleAll(context: Context) {
        val workManager = WorkManager.getInstance(context.applicationContext)
        val constraints = Constraints.Builder()
            .setRequiredNetworkType(NetworkType.CONNECTED)
            .build()

        val priceChecks = PeriodicWorkRequestBuilder<PriceCheckWorker>(
            Constants.DEFAULT_INTERVAL_MINUTES.toLong(), TimeUnit.MINUTES,
        ).setConstraints(constraints)
            .addTag(Constants.WORK_TAG_PRICE_CHECK)
            .build()
        workManager.enqueueUniquePeriodicWork(
            Constants.WORK_TAG_PRICE_CHECK,
            ExistingPeriodicWorkPolicy.KEEP,
            priceChecks,
        )

        val daily = PeriodicWorkRequestBuilder<DailyWorker>(24, TimeUnit.HOURS)
            .setInitialDelay(delayUntilNext(10, 0).toMinutes(), TimeUnit.MINUTES)
            .addTag(Constants.WORK_TAG_DAILY)
            .build()
        workManager.enqueueUniquePeriodicWork(
            Constants.WORK_TAG_DAILY,
            ExistingPeriodicWorkPolicy.KEEP,
            daily,
        )

        val weekly = PeriodicWorkRequestBuilder<WeeklyDigestWorker>(7, TimeUnit.DAYS)
            .setInitialDelay(delayUntilNextSunday(10, 0).toMinutes(), TimeUnit.MINUTES)
            .addTag(Constants.WORK_TAG_WEEKLY_DIGEST)
            .build()
        workManager.enqueueUniquePeriodicWork(
            Constants.WORK_TAG_WEEKLY_DIGEST,
            ExistingPeriodicWorkPolicy.KEEP,
            weekly,
        )
    }

    /** Compatibility name for the v1 call `WorkScheduler.schedule(context)`. */
    fun schedule(context: Context) = scheduleAll(context)

    /** One-time reminder for a product note, at [atMillis]. Replaces any previous one. */
    fun scheduleReminder(context: Context, productId: Long, atMillis: Long, note: String) {
        val delay = (atMillis - System.currentTimeMillis()).coerceAtLeast(0L)
        val request = OneTimeWorkRequestBuilder<ReminderWorker>()
            .setInitialDelay(delay, TimeUnit.MILLISECONDS)
            .setInputData(workDataOf("product_id" to productId, "note" to note))
            .addTag(Constants.REMINDER_WORK_PREFIX + productId)
            .build()
        WorkManager.getInstance(context.applicationContext).enqueueUniqueWork(
            Constants.REMINDER_WORK_PREFIX + productId,
            ExistingWorkPolicy.REPLACE,
            request,
        )
    }

    /** Cancel a pending product reminder, if any. */
    fun cancelReminder(context: Context, productId: Long) {
        WorkManager.getInstance(context.applicationContext)
            .cancelUniqueWork(Constants.REMINDER_WORK_PREFIX + productId)
    }

    /** Run a full price check now (one-time work, not a schedule change). */
    fun runCheckNow(context: Context) {
        val request = OneTimeWorkRequestBuilder<PriceCheckWorker>()
            .addTag(Constants.WORK_TAG_PRICE_CHECK)
            .build()
        WorkManager.getInstance(context.applicationContext).enqueueUniqueWork(
            CHECK_NOW_UNIQUE_NAME,
            ExistingWorkPolicy.REPLACE,
            request,
        )
    }

    /**
     * One sale reminder for [eventId] at [atMillis]. The unique name
     * includes the fire time, so the three reminders for one event
     * (3 days before, 1 day before, sale day) coexist. The worker reads
     * the event name and tracked-product count itself when it fires.
     */
    fun enqueueSaleReminder(context: Context, eventId: Long, atMillis: Long) {
        val delay = (atMillis - System.currentTimeMillis()).coerceAtLeast(0L)
        val request = OneTimeWorkRequestBuilder<SaleReminderWorker>()
            .setInitialDelay(delay, TimeUnit.MILLISECONDS)
            .setInputData(workDataOf("event_id" to eventId))
            .addTag(SALE_REMINDER_TAG)
            .build()
        WorkManager.getInstance(context.applicationContext).enqueueUniqueWork(
            "damdrop_sale_reminder_${eventId}_$atMillis",
            ExistingWorkPolicy.KEEP,
            request,
        )
    }

    private fun delayUntilNext(hour: Int, minute: Int): Duration {
        val now = LocalDateTime.now()
        var target = now.withHour(hour).withMinute(minute).withSecond(0).withNano(0)
        if (!target.isAfter(now)) target = target.plusDays(1)
        return Duration.between(now, target)
    }

    private fun delayUntilNextSunday(hour: Int, minute: Int): Duration {
        val now = LocalDateTime.now()
        var target = now.with(TemporalAdjusters.nextOrSame(DayOfWeek.SUNDAY))
            .withHour(hour).withMinute(minute).withSecond(0).withNano(0)
        if (!target.isAfter(now)) target = target.plusWeeks(1)
        return Duration.between(now, target)
    }
}
