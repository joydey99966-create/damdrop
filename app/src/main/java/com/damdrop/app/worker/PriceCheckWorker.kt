package com.damdrop.app.worker

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters

/** Periodic worker. One run checks ALL due products. Scheduling is in [WorkScheduler]. */
class PriceCheckWorker(
    appContext: Context,
    params: WorkerParameters,
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        return try {
            PriceChecker.checkAllDue(applicationContext)
            Result.success()
        } catch (_: Exception) {
            // A single bad product must not fail the whole run; checkProduct already isolates.
            Result.success()
        }
    }
}
