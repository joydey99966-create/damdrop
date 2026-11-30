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
import com.damdrop.app.data.AlertEvent
import com.damdrop.app.data.AlertType
import com.damdrop.app.data.Product

/** Notifications. Every string comes from resources (EN+BN). Never notify on unchanged price. */
object Notifications {

    fun ensureChannel(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val name = context.getString(R.string.notif_channel_name)
        val desc = context.getString(R.string.notif_channel_desc)
        val channel = NotificationChannel(
            Constants.PRICE_ALERT_CHANNEL_ID,
            name,
            NotificationManager.IMPORTANCE_DEFAULT,
        ).apply { description = desc }
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        nm.createNotificationChannel(channel)
    }

    private fun canPost(context: Context): Boolean {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            if (ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS)
                != PackageManager.PERMISSION_GRANTED
            ) return false
        }
        return NotificationManagerCompat.from(context).areNotificationsEnabled()
    }

    fun notifyAlert(context: Context, product: Product, event: AlertEvent) {
        if (!canPost(context)) return
        val (titleRes, text) = when (event.type) {
            AlertType.DROP -> R.string.notif_drop_title to context.getString(
                R.string.notif_drop_text, product.name, product.shopDomain,
                money(event.currency, event.oldPrice), money(event.currency, event.newPrice),
            )
            AlertType.RISE -> R.string.notif_rise_title to context.getString(
                R.string.notif_rise_text, product.name, product.shopDomain,
                money(event.currency, event.oldPrice), money(event.currency, event.newPrice),
            )
            AlertType.TARGET -> R.string.notif_target_title to context.getString(
                R.string.notif_target_text, product.name, product.shopDomain,
                money(event.currency, event.newPrice), money(event.currency, event.targetPrice),
            )
        }
        val id = (product.id.toInt() * 10) + event.type.ordinal
        post(context, id, product, context.getString(titleRes), text)
    }

    fun notifyOutOfStock(context: Context, product: Product) {
        if (!canPost(context)) return
        post(
            context,
            (product.id.toInt() * 10) + 7,
            product,
            context.getString(R.string.notif_out_of_stock_title),
            context.getString(R.string.notif_out_of_stock_text, product.name, product.shopDomain),
        )
    }

    fun notifyReselectNeeded(context: Context, product: Product) {
        if (!canPost(context)) return
        post(
            context,
            (product.id.toInt() * 10) + 9,
            product,
            context.getString(R.string.notif_reselect_title),
            context.getString(R.string.notif_reselect_text, product.name, product.shopDomain),
        )
    }

    private fun post(context: Context, id: Int, product: Product, title: String, text: String) {
        val intent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
            putExtra(Constants.EXTRA_PRODUCT_ID, product.id)
        }
        val flags = PendingIntent.FLAG_UPDATE_CURRENT or
            (if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) PendingIntent.FLAG_IMMUTABLE else 0)
        val pending = PendingIntent.getActivity(context, id, intent, flags)

        val builder = NotificationCompat.Builder(context, Constants.PRICE_ALERT_CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(title)
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setAutoCancel(true)
            .setGroup(Constants.NOTIFICATION_GROUP_PREFIX + product.id)
            .setContentIntent(pending)

        NotificationManagerCompat.from(context).notify(id, builder.build())
    }

    private fun money(currency: String, amount: Double?): String =
        if (amount == null) "—" else (currency + format(amount)).trim()

    private fun format(amount: Double): String {
        val r = Math.round(amount * 100.0) / 100.0
        return if (r == Math.floor(r) && !r.isInfinite()) r.toLong().toString() else r.toString()
    }
}
