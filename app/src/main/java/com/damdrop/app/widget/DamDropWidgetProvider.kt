package com.damdrop.app.widget

import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.view.View
import android.widget.RemoteViews
import com.damdrop.app.Constants
import com.damdrop.app.MainActivity
import com.damdrop.app.R
import com.damdrop.app.data.AppDatabase
import com.damdrop.app.data.PricePoint
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/**
 * AppWidgetProvider (not Glance): zero extra dependency, precise RemoteViews control for
 * 2x2 / 4x2, and explicit refresh from the check worker — no polling timer.
 */
class DamDropWidgetProvider : AppWidgetProvider() {

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action == Constants.WIDGET_REFRESH_ACTION) {
            val manager = AppWidgetManager.getInstance(context)
            val ids = manager.getAppWidgetIds(ComponentName(context, DamDropWidgetProvider::class.java))
            onUpdate(context, manager, ids)
        } else {
            super.onReceive(context, intent)
        }
    }

    override fun onUpdate(context: Context, appWidgetManager: AppWidgetManager, appWidgetIds: IntArray) {
        if (appWidgetIds.isEmpty()) return
        val pending = goAsync()
        scope.launch {
            try {
                val appContext = context.applicationContext
                val db = AppDatabase.getInstance(appContext)
                val products = db.productDao().getAllOnce()
                val rows = products.map { p ->
                    val pts = db.pricePointDao().getForProduct(p.id)
                    WidgetRow(p, changePct(pts))
                }.sortedBy { it.changePct ?: 0.0 } // biggest drop first

                for (id in appWidgetIds) {
                    val opts: Bundle? = try { appWidgetManager.getAppWidgetOptions(id) } catch (_: Exception) { null }
                    val w = opts?.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_WIDTH, 0) ?: 0
                    val h = opts?.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT, 0) ?: 0
                    val large = w >= Constants.WIDGET_LARGE_WIDTH_DP && h >= Constants.WIDGET_LARGE_HEIGHT_DP
                    appWidgetManager.updateAppWidget(
                        id,
                        buildViews(appContext, rows.take(if (large) Constants.WIDGET_LARGE_ROWS else Constants.WIDGET_SMALL_ROWS)),
                    )
                }
            } finally {
                pending.finish()
            }
        }
    }

    private fun changePct(points: List<PricePoint>): Double? {
        if (points.size < 2) return null
        val sorted = points.sortedBy { it.recordedAt }
        val prev = sorted[sorted.size - 2].price
        val cur = sorted.last().price
        return if (prev != 0.0) (cur - prev) / prev * 100.0 else null
    }

    private fun buildViews(context: Context, rows: List<WidgetRow>): RemoteViews {
        val views = RemoteViews(context.packageName, R.layout.widget)
        val home = activityPendingIntent(context) { it.putExtra(Constants.EXTRA_PRODUCT_ID, -1L) }
        views.setOnClickPendingIntent(R.id.widget_header, home)

        if (rows.isEmpty()) {
            views.setViewVisibility(R.id.widget_rows, View.GONE)
            views.setViewVisibility(R.id.widget_empty, View.VISIBLE)
            val addIntent = Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
                putExtra(Constants.EXTRA_OPEN_ADD, true)
            }
            val flags = android.app.PendingIntent.FLAG_UPDATE_CURRENT or android.app.PendingIntent.FLAG_IMMUTABLE
            views.setOnClickPendingIntent(R.id.widget_add, android.app.PendingIntent.getActivity(context, 2, addIntent, flags))
            return views
        }

        views.setViewVisibility(R.id.widget_empty, View.GONE)
        views.setViewVisibility(R.id.widget_rows, View.VISIBLE)
        views.removeAllViews(R.id.widget_rows)

        val green = androidx.core.content.ContextCompat.getColor(context, R.color.widget_green)
        val red = androidx.core.content.ContextCompat.getColor(context, R.color.widget_red)
        val secondary = androidx.core.content.ContextCompat.getColor(context, R.color.widget_secondary)
        rows.forEachIndexed { index, row ->
            val rv = RemoteViews(context.packageName, R.layout.widget_row)
            rv.setTextViewText(R.id.widget_product_name, row.product.name)
            rv.setTextViewText(R.id.widget_shop, row.product.shopDomain)
            val currency = row.product.currency
            val price = row.product.currentPrice?.let { "$currency${format(it)}" } ?: "—"
            rv.setTextViewText(R.id.widget_price, price)

            val pct = row.changePct
            if (pct == null || pct == 0.0) {
                rv.setTextViewText(R.id.widget_change, "")
            } else {
                val down = pct < 0
                rv.setTextViewText(
                    R.id.widget_change,
                    (if (down) "▼ " else "▲ ") + format(kotlin.math.abs(pct)) + "%",
                )
                rv.setInt(R.id.widget_change, "setTextColor", if (down) green else red)
            }
            val intent = Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
                putExtra(Constants.EXTRA_PRODUCT_ID, row.product.id)
            }
            val flags = android.app.PendingIntent.FLAG_UPDATE_CURRENT or android.app.PendingIntent.FLAG_IMMUTABLE
            rv.setOnClickPendingIntent(
                R.id.widget_product_name,
                android.app.PendingIntent.getActivity(context, 100 + index.toInt(), intent, flags),
            )
            views.addView(R.id.widget_rows, rv)
        }
        return views
    }

    private fun activityPendingIntent(context: Context, configure: (Intent) -> Unit): android.app.PendingIntent {
        val intent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
            configure(this)
        }
        val flags = android.app.PendingIntent.FLAG_UPDATE_CURRENT or android.app.PendingIntent.FLAG_IMMUTABLE
        return android.app.PendingIntent.getActivity(context, 1, intent, flags)
    }

    private fun format(v: Double): String {
        val r = Math.round(v * 100.0) / 100.0
        return if (r == Math.floor(r) && !r.isInfinite()) r.toLong().toString() else r.toString()
    }

    private data class WidgetRow(val product: com.damdrop.app.data.Product, val changePct: Double?)

    companion object {
        private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

        /** Called after every check (worker + manual) — never a timer. */
        fun refresh(context: Context) {
            val intent = Intent(Constants.WIDGET_REFRESH_ACTION).setClass(context, DamDropWidgetProvider::class.java)
            context.sendBroadcast(intent)
        }
    }
}

