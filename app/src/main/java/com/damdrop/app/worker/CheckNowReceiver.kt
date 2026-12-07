package com.damdrop.app.worker

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.damdrop.app.Constants
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/**
 * Feature 19: receives the "Check now" action from a price-alert notification
 * and re-checks exactly that product through [PriceChecker.checkProduct] —
 * the same path the ViewModels use, so the paused/wishlist guard, decision
 * and notification logic are all reused verbatim. No MainActivity intent is
 * fired, so the UI never opens. A deleted product simply no-ops.
 */
class CheckNowReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != CheckNowIntent.ACTION) return
        val productId = intent.getLongExtra(Constants.EXTRA_PRODUCT_ID, -1L)
        if (productId <= 0L) return

        val pending = goAsync()
        scope.launch {
            try {
                val app = context.applicationContext
                val product = ServiceAccess.repository(app).getProduct(productId)
                if (!CheckNowGate.canCheck(product)) return@launch
                PriceChecker.checkProduct(app, productId)
            } catch (_: Exception) {
                // A background action must never crash the app.
            } finally {
                pending.finish()
            }
        }
    }

    companion object {
        private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    }
}
