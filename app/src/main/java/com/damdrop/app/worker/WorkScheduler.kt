package com.damdrop.app.worker

import android.content.Context
import androidx.work.Constraints
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import com.damdrop.app.Constants
import java.util.concurrent.TimeUnit

/** Schedules the single periodic price check. WorkManager persists it across restarts/boot. */
object WorkScheduler {
    fun schedule(context: Context) {
        val constraints = Constraints.Builder()
            .setRequiredNetworkType(NetworkType.CONNECTED)
            .build()

        val request = PeriodicWorkRequestBuilder<PriceCheckWorker>(
            Constants.CHECK_INTERVAL_MINUTES, TimeUnit.MINUTES,
        ).setConstraints(constraints).build()

        WorkManager.getInstance(context).enqueueUniquePeriodicWork(
            Constants.PRICE_CHECK_WORK_NAME,
            ExistingPeriodicWorkPolicy.KEEP,   // never duplicate workers
            request,
        )
    }
}
