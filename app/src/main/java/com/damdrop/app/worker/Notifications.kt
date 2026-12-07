package com.damdrop.app.worker

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.damdrop.app.Constants
import com.damdrop.app.MainActivity
import com.damdrop.app.R
import com.damdrop.app.data.Product
import com.damdrop.app.data.AlertEvent
import com.damdrop.app.data.AlertType
import com.damdrop.app.util.MoneyFormatter
import java.util.Locale

/**
 * All local notifications. Every string comes from resources (EN + BN);
 * no text is hardcoded here. One notification per alert event, grouped
 * per product; never a notification when the price is unchanged.
 *
 * Channels: "damdrop_alerts" (price alerts, HIGH), "damdrop_reminders"
 * (product reminders, DEFAULT), "damdrop_sales" (sale reminders and the
 * weekly digest, DEFAULT). Small icon is the wallet mark
 * [R.drawable.ic_notification], accent is vibrant teal. Tapping a
 * product notification opens MainActivity with the
 * `Constants.EXTRA_PRODUCT_ID` extra — the same key MainActivity reads
 * and the widget uses; sale/digest notifications open MainActivity on
 * the home screen.
 * The string keys used here are listed in the price-engine report so the
 * UI agent can add them to `strings.xml` (EN + BN); this file does not
 * write `strings.xml` itself.
 */
object Notifications {

    const val CHANNEL_ALERTS = "damdrop_alerts"
    const val CHANNEL_REMINDERS = "damdrop_reminders"
    const val CHANNEL_SALES = "damdrop_sales"

    private const val TEAL_ACCENT = 0xFF06A59D.toInt()
    // All entry points use the same product-id extra key; posting a
    // different key here meant notification taps never opened the product.
    private const val PRODUCT_ID_EXTRA = Constants.EXTRA_PRODUCT_ID

    fun createChannels(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val manager =
            context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        manager.createNotificationChannel(
            NotificationChannel(
                CHANNEL_ALERTS,
                context.getString(R.string.notif_channel_alerts_name),
                NotificationManager.IMPORTANCE_HIGH,
            ).apply { description = context.getString(R.string.notif_channel_alerts_desc) },
        )
        manager.createNotificationChannel(
            NotificationChannel(
                CHANNEL_REMINDERS,
                context.getString(R.string.notif_channel_reminders_name),
                NotificationManager.IMPORTANCE_DEFAULT,
            ).apply { description = context.getString(R.string.notif_channel_reminders_desc) },
        )
        manager.createNotificationChannel(
            NotificationChannel(
                CHANNEL_SALES,
                context.getString(R.string.notif_channel_sales_name),
                NotificationManager.IMPORTANCE_DEFAULT,
            ).apply { description = context.getString(R.string.notif_channel_sales_desc) },
        )
    }

    /** Compatibility name for the v1 call `Notifications.ensureChannel(context)`. */
    fun ensureChannel(context: Context) = createChannels(context)

    private fun canPost(context: Context): Boolean {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            if (ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS)
                != PackageManager.PERMISSION_GRANTED
            ) {
                return false
            }
        }
        return NotificationManagerCompat.from(context).areNotificationsEnabled()
    }

    fun showPriceDrop(
        context: Context,
        product: Product,
        oldPrice: Double,
        newPrice: Double,
        percent: Double,
    ) {
        if (!canPost(context)) return
        post(
            context = context,
            channelId = CHANNEL_ALERTS,
            id = notificationId(product.id, 1),
            product = product,
            title = context.getString(R.string.notif_price_drop_title),
            text = context.getString(
                R.string.notif_price_drop_body,
                product.name,
                MoneyFormatter.format(oldPrice, product.currency),
                MoneyFormatter.format(newPrice, product.currency),
                MoneyFormatter.formatPercent(percent, Locale.getDefault()),
            ),
            checkNowProductId = product.id,
        )
    }

    fun showPriceRise(
        context: Context,
        product: Product,
        oldPrice: Double,
        newPrice: Double,
        percent: Double,
    ) {
        if (!canPost(context)) return
        post(
            context = context,
            channelId = CHANNEL_ALERTS,
            id = notificationId(product.id, 2),
            product = product,
            title = context.getString(R.string.notif_price_rise_title),
            text = context.getString(
                R.string.notif_price_rise_body,
                product.name,
                MoneyFormatter.format(oldPrice, product.currency),
                MoneyFormatter.format(newPrice, product.currency),
                MoneyFormatter.formatPercent(percent, Locale.getDefault()),
            ),
            checkNowProductId = product.id,
        )
    }

    fun showTargetReached(
        context: Context,
        product: Product,
        newPrice: Double,
        targetPrice: Double,
    ) {
        if (!canPost(context)) return
        post(
            context = context,
            channelId = CHANNEL_ALERTS,
            id = notificationId(product.id, 3),
            product = product,
            title = context.getString(R.string.notif_target_reached_title),
            text = context.getString(
                R.string.notif_target_reached_body,
                product.name,
                MoneyFormatter.format(newPrice, product.currency),
                MoneyFormatter.format(targetPrice, product.currency),
            ),
            checkNowProductId = product.id,
        )
    }

    /** A check failed (used by manual "Check now"; the worker uses [showReselectNeeded]). */
    fun showCheckFailed(context: Context, product: Product) {
        if (!canPost(context)) return
        post(
            context = context,
            channelId = CHANNEL_ALERTS,
            id = notificationId(product.id, 4),
            product = product,
            title = context.getString(R.string.notif_check_failed_title),
            text = context.getString(R.string.notif_check_failed_body, product.name),
        )
    }

    /** The price can no longer be found after a streak of failed checks. Sent once per streak. */
    fun showReselectNeeded(context: Context, product: Product) {
        if (!canPost(context)) return
        post(
            context = context,
            channelId = CHANNEL_ALERTS,
            id = notificationId(product.id, 5),
            product = product,
            title = context.getString(R.string.notif_reselect_needed_title),
            text = context.getString(R.string.notif_reselect_needed_body, product.name),
        )
    }

    /** Out of stock. Sent once — only when the previous status was not already out-of-stock. */
    fun showOutOfStock(context: Context, product: Product) {
        if (!canPost(context)) return
        post(
            context = context,
            channelId = CHANNEL_ALERTS,
            id = notificationId(product.id, 6),
            product = product,
            title = context.getString(R.string.notif_out_of_stock_title),
            text = context.getString(R.string.notif_out_of_stock_body, product.name),
        )
    }

    fun showReminder(context: Context, product: Product, note: String) {
        if (!canPost(context)) return
        post(
            context = context,
            channelId = CHANNEL_REMINDERS,
            id = notificationId(product.id, 7),
            product = product,
            title = context.getString(R.string.notif_reminder_title, product.name),
            text = if (note.isBlank()) {
                context.getString(R.string.notif_reminder_body, product.name, "")
            } else {
                context.getString(R.string.notif_reminder_body, product.name, note)
            },
        )
    }

    fun showSaleReminder(context: Context, eventName: String, trackedCount: Int) {
        if (!canPost(context)) return
        post(
            context = context,
            channelId = CHANNEL_SALES,
            id = 910_001,
            product = null,
            title = context.getString(R.string.notif_sale_reminder_title, eventName),
            text = context.getString(R.string.notif_sale_reminder_body, eventName, trackedCount),
        )
    }

    /**
     * Feature 18: sale-day buy-list reminder. Posts on the same sales channel
     * as the existing sale reminder; tapping opens the Buy-list screen (not
     * Home) via [Constants.EXTRA_OPEN_BUY_LIST].
     */
    fun showSaleDayReminder(context: Context, eventName: String, body: String, eventId: Long) {
        if (!canPost(context)) return
        val intent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
            putExtra(Constants.EXTRA_OPEN_BUY_LIST, true)
        }
        val flags = PendingIntent.FLAG_UPDATE_CURRENT or
            (if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) PendingIntent.FLAG_IMMUTABLE else 0)
        val pending = PendingIntent.getActivity(context, 910_002, intent, flags)
        post(
            context = context,
            channelId = CHANNEL_SALES,
            id = 910_002,
            product = null,
            title = eventName,
            text = body,
            pendingIntent = pending,
        )
    }

    fun showWeeklyDigest(context: Context, dropCount: Int, bestDealName: String?) {
        if (!canPost(context)) return
        post(
            context = context,
            channelId = CHANNEL_SALES,
            id = 920_001,
            product = null,
            title = context.getString(R.string.notif_weekly_digest_title, dropCount),
            text = if (bestDealName.isNullOrBlank()) {
                context.getString(R.string.notif_weekly_digest_body, dropCount, "")
            } else {
                context.getString(R.string.notif_weekly_digest_body, dropCount, bestDealName)
            },
        )
    }

    private fun notificationId(productId: Long, offset: Int): Int =
        (((productId % 100_000) * 10) + offset).toInt()

    private fun post(
        context: Context,
        channelId: String,
        id: Int,
        product: Product?,
        title: String,
        text: String,
        checkNowProductId: Long? = null,
        pendingIntent: PendingIntent? = null,
    ) {
        val flags = PendingIntent.FLAG_UPDATE_CURRENT or
            (if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) PendingIntent.FLAG_IMMUTABLE else 0)
        val pending = pendingIntent ?: run {
            val intent = Intent(context, MainActivity::class.java).apply {
                addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                if (product != null) putExtra(PRODUCT_ID_EXTRA, product.id)
            }
            PendingIntent.getActivity(context, id, intent, flags)
        }

        val builder = NotificationCompat.Builder(context, channelId)
            .setSmallIcon(R.drawable.ic_notification)
            .setColor(TEAL_ACCENT)
            .setContentTitle(title)
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setAutoCancel(true)
            .setContentIntent(pending)
        if (checkNowProductId != null) {
            // Feature 19: background action — a BroadcastReceiver, never an
            // Activity intent, so the shade action does not open the UI.
            val actionPending = PendingIntent.getBroadcast(
                context,
                CheckNowIntent.requestCode(checkNowProductId),
                CheckNowIntent.build(context, checkNowProductId),
                flags,
            )
            builder.addAction(
                R.drawable.ic_notification,
                context.getString(R.string.notif_check_now),
                actionPending,
            )
        }
        if (product != null) builder.setGroup("product_${product.id}")
        NotificationManagerCompat.from(context).notify(id, builder.build())
    }

    /** v1 entry point: one alert event from the list-form [AlertDecider]. */
    fun notifyAlert(context: Context, product: Product, event: AlertEvent) {
        when (event.type) {
            AlertType.DROP -> showPriceDrop(context, product, event.oldPrice ?: event.newPrice, event.newPrice, percentChange(event.oldPrice ?: event.newPrice, event.newPrice))
            AlertType.RISE -> showPriceRise(context, product, event.oldPrice ?: event.newPrice, event.newPrice, percentChange(event.oldPrice ?: event.newPrice, event.newPrice))
            AlertType.TARGET -> showTargetReached(context, product, event.newPrice, event.targetPrice ?: event.newPrice)
        }
    }

    private fun percentChange(oldPrice: Double, newPrice: Double): Double {
        if (oldPrice == 0.0) return 0.0
        return kotlin.math.abs(newPrice - oldPrice) / kotlin.math.abs(oldPrice) * 100.0
    }

    /** v1 name for [showOutOfStock]. */
    fun notifyOutOfStock(context: Context, product: Product) = showOutOfStock(context, product)

    /** v1 name for [showReselectNeeded]. */
    fun notifyReselectNeeded(context: Context, product: Product) = showReselectNeeded(context, product)
}
