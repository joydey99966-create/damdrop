package com.damdrop.app.data

import androidx.room.Entity

/** A code the user banned (feature 10). Never offered again. */
@Entity(tableName = "blocked_coupon_codes", primaryKeys = ["shop", "code"])
data class BlockedCouponCode(
    val shop: String,
    val code: String,
    val blockedAt: Long = System.currentTimeMillis(),
)
