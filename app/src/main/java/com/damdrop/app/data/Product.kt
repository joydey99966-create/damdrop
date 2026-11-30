package com.damdrop.app.data

import androidx.room.Entity
import androidx.room.PrimaryKey
import com.damdrop.app.Constants

/** A tracked product. Phase 2 adds background-check + alert fields. */
@Entity(tableName = "products")
data class Product(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val url: String,
    val shopDomain: String,
    val name: String,
    val imageUrl: String? = null,
    val selectedPriceText: String,
    val selector: String,
    val xpath: String,
    val elementTextFallback: String,
    val currentPrice: Double? = null,
    val currency: String = "",
    val createdAt: Long,
    val lastCheckedAt: Long? = null,

    // ---- Phase 2: checking + alerts ----
    val intervalMinutes: Int = Constants.DEFAULT_INTERVAL_MINUTES,   // 15 / 60 / 360
    val lastCheckStatus: String = Constants.STATUS_NEVER,            // never/ok/failed/out_of_stock
    val consecutiveFailedChecks: Int = 0,
    val reselectNotified: Boolean = false,
    val lastCheckedStatusMessage: String? = null,

    // alerts (Phase 3 exposes UI; Phase 2 honors the values)
    val alertDropEnabled: Boolean = true,
    val alertRiseEnabled: Boolean = false,   // Phase 3: default off (most users only care about drops)
    val alertTargetEnabled: Boolean = true,
    val targetPrice: Double? = null,
    val targetNotified: Boolean = false,
    val thresholdPercent: Double = Constants.DEFAULT_THRESHOLD_PERCENT,
    val thresholdAbsolute: Double = Constants.DEFAULT_THRESHOLD_ABSOLUTE,
)
