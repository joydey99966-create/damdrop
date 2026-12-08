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
import com.damdrop.app.data.BiggestDropCalculator
import com.damdrop.app.data.PricePoint
import com.damdrop.app.data.Product
import com.damdrop.app.data.ProductDrop
import com.damdrop.app.data.StatsCalculator
import com.damdrop.app.util.DateUtils
import com.damdrop.app.util.MoneyFormatter
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/**
 * AppWidgetProvider, v4 (not Glance): zero extra dependency, precise
 * RemoteViews control for 2x2 / 4x2, explicit refresh from the check
 * worker — no polling timer.
 *
 * v4 changes vs v1:
 * - Only TRACKING, unpaused products (wishlist and paused items never
 *   appear; the worker never checks them either).
 * - Header shows the total saved this month (StatsCalculator, ৳ first),
 *   honest and recomputed from Room on every update.
 * - Rows carry the lowest-ever gold marker (current <= recorded lowest)
 *   and keep the biggest-drop-first ordering.
 * - Vibrant colours from the widget colour set (deep purple header,
 *   cream background, drop green / rise red).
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
                    .filter { it.status == Constants.STATUS_TRACKING && !it.paused }
                val byProduct = products.associate { p ->
                    p.id to db.pricePointDao().getForProduct(p.id)
                }
                val rows = products.map { p ->
                    val pts = byProduct[p.id].orEmpty()
                    WidgetRow(p, changePct(pts), lowestSeen(pts))
                }.sortedBy { it.changePct ?: 0.0 } // biggest drop first

                val stats = StatsCalculator.compute(
                    products = products,
                    pointsByProduct = byProduct,
                    todayStartMillis = DateUtils.startOfTodayMillis(),
                    monthStartMillis = DateUtils.startOfMonthMillis(),
                )
                // Hero total: the ৳ total first; other currencies are never
                // converted into it.
                val savedEntry = stats.savedThisMonth.entries.firstOrNull { it.key == "৳" }
                    ?: stats.savedThisMonth.entries.firstOrNull()
                val savedText = savedEntry?.let {
                    MoneyFormatter.format(it.value, it.key)
                }

                // Feature 17: reuse the feature-03 calculation EXACTLY —
                // same function the Home screen and weekly digest call.
                // Only TRACKING products rank (the calculator guarantees
                // this), and a product must have a point from today.
                val todayStart = DateUtils.startOfTodayMillis()
                val topDrop = BiggestDropCalculator.rankToday(byProduct, products, todayStart).firstOrNull()
                val topDropProduct = topDrop?.let { d -> products.firstOrNull { it.id == d.productId } }

                for (id in appWidgetIds) {
                    val opts: Bundle? = try { appWidgetManager.getAppWidgetOptions(id) } catch (_: Exception) { null }
                    val w = opts?.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_WIDTH, 0) ?: 0
                    val h = opts?.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT, 0) ?: 0
                    val large = w >= Constants.WIDGET_LARGE_WIDTH_DP && h >= Constants.WIDGET_LARGE_HEIGHT_DP
                    appWidgetManager.updateAppWidget(
                        id,
                        buildViews(
                            appContext,
                            // Section is shown whenever products exist (drop or
                            // no-drops), so show one fewer row to keep height.
                            rows.take(
                                (if (large) Constants.WIDGET_LARGE_ROWS else Constants.WIDGET_SMALL_ROWS) - 1
                            ),
                            savedText,
                            topDrop,
                            topDropProduct,
                        ),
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

    private fun lowestSeen(points: List<PricePoint>): Double? =
        points.minOfOrNull { it.price }

    private fun buildViews(
        context: Context,
        rows: List<WidgetRow>,
        savedText: String?,
        topDrop: ProductDrop?,
        topDropProduct: Product?,
    ): RemoteViews {
        val views = RemoteViews(context.packageName, R.layout.widget)
        val home = activityPendingIntent(context) { it.putExtra(Constants.EXTRA_PRODUCT_ID, -1L) }
        views.setOnClickPendingIntent(R.id.widget_header, home)

        if (savedText != null) {
            views.setViewVisibility(R.id.widget_saved, View.VISIBLE)
            views.setTextViewText(
                R.id.widget_saved,
                "${context.getString(R.string.v4_total_saved_this_month)}: $savedText",
            )
        } else {
            views.setViewVisibility(R.id.widget_saved, View.GONE)
        }

        if (rows.isEmpty()) {
            // Zero products: keep the existing empty state exactly; no section.
            views.setViewVisibility(R.id.widget_drop_section, View.GONE)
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

        buildDropSection(views, context, topDrop, topDropProduct)

        val green = androidx.core.content.ContextCompat.getColor(context, R.color.widget_green)
        val red = androidx.core.content.ContextCompat.getColor(context, R.color.widget_red)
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

            // Gold marker: current price at or below the recorded lowest.
            val current = row.product.currentPrice
            val lowest = row.lowestSeen
            if (current != null && lowest != null && current <= lowest) {
                rv.setViewVisibility(R.id.widget_lowest, View.VISIBLE)
                rv.setTextViewText(
                    R.id.widget_lowest,
                    "★ ${context.getString(R.string.summary_lowest)}",
                )
            } else {
                rv.setViewVisibility(R.id.widget_lowest, View.GONE)
            }

            val intent = Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
                putExtra(Constants.EXTRA_PRODUCT_ID, row.product.id)
            }
            val flags = android.app.PendingIntent.FLAG_UPDATE_CURRENT or android.app.PendingIntent.FLAG_IMMUTABLE
            rv.setOnClickPendingIntent(
                R.id.widget_product_name,
                android.app.PendingIntent.getActivity(context, 100 + index, intent, flags),
            )
            views.addView(R.id.widget_rows, rv)
        }
        return views
    }

    /**
     * Feature 17: the section is always present when products exist. With a
     * real drop it is tappable and shows name, green badge and own-currency
     * price; otherwise it shows the muted "no drops today" line and is NOT
     * clickable. Strings come from resources; digits follow the widget locale.
     */
    private fun buildDropSection(
        views: RemoteViews,
        context: Context,
        drop: ProductDrop?,
        product: Product?,
    ) {
        views.setViewVisibility(R.id.widget_drop_section, View.VISIBLE)
        if (drop == null || product == null) {
            views.setViewVisibility(R.id.widget_drop_name, View.GONE)
            views.setViewVisibility(R.id.widget_drop_badge, View.GONE)
            views.setViewVisibility(R.id.widget_drop_price, View.GONE)
            views.setViewVisibility(R.id.widget_no_drops, View.VISIBLE)
            return
        }

        views.setViewVisibility(R.id.widget_no_drops, View.GONE)
        views.setViewVisibility(R.id.widget_drop_name, View.VISIBLE)
        views.setViewVisibility(R.id.widget_drop_badge, View.VISIBLE)
        views.setViewVisibility(R.id.widget_drop_price, View.VISIBLE)
        views.setTextViewText(R.id.widget_drop_name, product.name)
        views.setTextViewText(
            R.id.widget_drop_badge,
            context.getString(R.string.widget_drop_badge, widgetPercent(context, drop.dropPercent)),
        )
        val locale = context.resources.configuration.locales[0]
        val price = product.currentPrice ?: drop.current
        views.setTextViewText(
            R.id.widget_drop_price,
            MoneyFormatter.format(price, product.currency, locale),
        )

        val intent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or
                Intent.FLAG_ACTIVITY_SINGLE_TOP
            putExtra(Constants.EXTRA_PRODUCT_ID, product.id)
        }
        val flags = android.app.PendingIntent.FLAG_UPDATE_CURRENT or android.app.PendingIntent.FLAG_IMMUTABLE
        views.setOnClickPendingIntent(
            R.id.widget_drop_section,
            android.app.PendingIntent.getActivity(context, 50, intent, flags),
        )
    }

    private fun widgetPercent(context: Context, value: Double): String {
        val out = "${Math.round(value)}%"
        return if (context.resources.configuration.locales[0].language == "bn") {
            out.toBengaliDigits()
        } else out
    }

    private fun String.toBengaliDigits(): String {
        val bn = charArrayOf('০', '১', '২', '৩', '৪', '৫', '৬', '৭', '৮', '৯')
        return map { if (it in '0'..'9') bn[it - '0'] else it }.joinToString("")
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

    private data class WidgetRow(
        val product: Product,
        val changePct: Double?,
        val lowestSeen: Double?,
    )

    companion object {
        private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

        /** Called after every check (worker + manual) — never a timer. */
        fun refresh(context: Context) {
            val intent = Intent(Constants.WIDGET_REFRESH_ACTION).setClass(context, DamDropWidgetProvider::class.java)
            context.sendBroadcast(intent)
        }
    }
}
