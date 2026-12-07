package com.damdrop.app.worker

import android.content.Context
import android.content.Intent
import com.damdrop.app.Constants
import com.damdrop.app.data.Product

/**
 * Feature 19: "Check now" notification action.
 *
 * The spec is pure (action string, extra key, product id, request code) so
 * it is unit-testable; [build] only wraps that spec into an Intent. The
 * action is delivered to [CheckNowReceiver], never to MainActivity — the
 * re-check must run without opening the app UI.
 */
data class CheckNowIntentSpec(
    val action: String,
    val productIdExtraKey: String,
    val productId: Long,
    val requestCode: Int,
)

object CheckNowIntent {
    const val ACTION = Constants.ACTION_CHECK_NOW

    fun spec(productId: Long): CheckNowIntentSpec = CheckNowIntentSpec(
        action = ACTION,
        productIdExtraKey = Constants.EXTRA_PRODUCT_ID,
        productId = productId,
        requestCode = requestCode(productId),
    )

    /** Unique per product; never collides with another product's action. */
    fun requestCode(productId: Long): Int =
        Constants.NOTIFICATION_REQUEST_CODE + 100_000 + (productId % 100_000).toInt()

    fun build(context: Context, productId: Long): Intent {
        val s = spec(productId)
        return Intent(s.action)
            .setClass(context, CheckNowReceiver::class.java)
            .putExtra(s.productIdExtraKey, productId)
    }
}

/** The same paused / wishlist guard the Home and Detail "Check now" paths use. */
object CheckNowGate {
    fun canCheck(product: Product?): Boolean =
        product != null && !product.paused && product.status == Constants.STATUS_TRACKING
}
