package com.damdrop.app.data

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

/** One recorded check result. Nothing is recorded for a failed check — only for a real reading. */
@Entity(
    tableName = "price_points",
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
data class PricePoint(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val productId: Long,
    val price: Double,
    val currency: String,
    val priceText: String? = null,
    val recordedAt: Long,
    /** "ok" | "out_of_stock" ... later phases extend; Phase 1 records "ok". */
    val status: String = "ok",
)
