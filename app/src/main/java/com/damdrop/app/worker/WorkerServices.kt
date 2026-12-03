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
 * - [Prefs] is a class constructed with a Context, exposing the named
 *   properties (`alertsEnabled`, `saleRemindersEnabled`,
 *   `weeklyDigestEnabled`, `defaultThresholdPercent`,
 *   `defaultThresholdAbsolute`, `lastWeeklyDigestAt`).
 *
 * If the data-layer agent ships a different shape (e.g. an object with
 * `fun alertsEnabled(context)`), only this file needs to change.
 */
internal object ServiceAccess {

    fun repository(context: Context): ProductRepository =
        ProductRepository.getInstance(context.applicationContext)

    fun prefs(context: Context): Prefs = Prefs(context.applicationContext)

    fun markWeeklyDigestShown(context: Context, atMillis: Long) {
        prefs(context).lastWeeklyDigestAt = atMillis
    }
}
