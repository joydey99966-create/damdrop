package com.damdrop.app.data

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

/**
 * Non-price check outcomes (failed read / out of stock). Kept separate from price_points
 * so history never contains a fake price of 0.
 */
@Entity(
    tableName = "check_events",
    foreignKeys = [
        ForeignKey(
            entity = Product::class,
            parentColumns = ["id"],
            childColumns = ["productId"],
            onDelete = ForeignKey.CASCADE,
        )
    ],
    indices = [Index("productId")],
)
data class CheckEvent(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val productId: Long,
    val type: String, // Constants.STATUS_FAILED or Constants.STATUS_OUT_OF_STOCK
    val recordedAt: Long,
)
