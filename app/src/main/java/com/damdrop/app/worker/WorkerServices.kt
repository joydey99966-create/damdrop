package com.damdrop.app.worker

import android.content.Context
import com.damdrop.app.Prefs
import com.damdrop.app.data.ProductRepository

/**
 * The single place where workers reach the data layer. The task contract
 * names the pieces but not their access shape, so the two assumptions
 * below live here and nowhere else:
 *
 * - [ProductRepository] is obtained with `ProductRepository.getInstance(context)`.
 * - [Prefs] is an object with Context-taking functions; [WorkerPrefs]
 *   adapts it to the property shape the workers expect (`alertsEnabled`,
 *   `saleRemindersEnabled`, `weeklyDigestEnabled`, `defaultThresholdPercent`,
 *   `defaultThresholdAbsolute`, `lastWeeklyDigestAt`).
 *
 * If the data-layer agent ships a different shape (e.g. an object with
 * `fun alertsEnabled(context)`), only this file needs to change.
 */
/**
 * Property-style view over the [Prefs] object, for the background workers.
 * The repo Prefs is an object with Context-taking functions; this adapter
 * keeps the workers prefs.alertsEnabled shape working without touching any worker.
 */
class WorkerPrefs(private val context: Context) {
    val alertsEnabled: Boolean get() = Prefs.alertsEnabled(context)
    val saleRemindersEnabled: Boolean get() = Prefs.saleRemindersEnabled(context)
    val weeklyDigestEnabled: Boolean get() = Prefs.weeklyDigestEnabled(context)
    val defaultThresholdPercent: Double get() = Prefs.defaultThresholdPercent(context)
    val defaultThresholdAbsolute: Double get() = Prefs.defaultThresholdAbsolute(context)
    var lastWeeklyDigestAt: Long
        get() = Prefs.lastWeeklyDigestAt(context)
        set(value) { Prefs.setLastWeeklyDigestAt(context, value) }
}


internal object ServiceAccess {

    fun repository(context: Context): ProductRepository =
        ProductRepository.getInstance(context.applicationContext)

    fun prefs(context: Context): WorkerPrefs = WorkerPrefs(context.applicationContext)

    fun markWeeklyDigestShown(context: Context, atMillis: Long) {
        prefs(context).lastWeeklyDigestAt = atMillis
    }
}
