package com.damdrop.app.data

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

/**
 * A single shop link saved for a product (feature 09, auto cross-shop
 * search). Search results are NEVER stored — only the ONE link the user
 * picks (the best match, or a manual link) becomes an Offer row.
 *
 * - shop: display name of the shop ("Daraz", "Star Tech", "Dazzle").
 * - url: the product page on that shop.
 * - title / price / currency: the listing as it was when linked.
 * - lastCheckedAt: last time the offer's price was checked (epoch ms);
 *   null when never checked since linking.
 * - source: how the link was found — "auto" (best match) or "manual"
 *   (user pasted / picked it). Kept for debugging only; never shown
 *   in the UI (feature-09 §2).
 *
 * The unique index on (productId, url) makes re-linking the same URL
 * replace the row instead of duplicating it (see OfferDao.linkOffer
 * with OnConflictStrategy.REPLACE). Deleting the product deletes its
 * offers (CASCADE).
 *
 * MIGRATION NOTE: this entity is created inside MIGRATION_3_4, not in
 * a new MIGRATION_4_5 — v4 has not shipped yet, so the v4 schema
 * (AppDatabase version 4) simply gains the offers table. The CREATE
 * TABLE in MIGRATION_3_4 must use defaults that match this entity
 * exactly: only [source] carries a DEFAULT ('manual'). Do NOT repeat
 * the sale_events mistake (CREATE TABLE without defaults) — see the
 * Phase D punch list, blocker #2.
 *
 * NOT implemented here: per-offer price history. PricePoint references
 * products only (productId); tracking an offer's price over time needs
 * a PricePoint.offerId column. Flagged for wiring / Phase D — the
 * CrossShop screen does not show offer history.
 */
@Entity(
    tableName = "offers",
    foreignKeys = [
        ForeignKey(
            entity = Product::class,
            parentColumns = ["id"],
            childColumns = ["productId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [
        Index(value = ["productId"]),
        Index(value = ["productId", "url"], unique = true),
    ],
)
data class Offer(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0L,
    val productId: Long,
    val shop: String,
    val url: String,
    val title: String,
    val price: Double?,
    val currency: String,
    val lastCheckedAt: Long?,
    val source: String = "manual",
)
