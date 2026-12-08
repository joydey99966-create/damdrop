package com.damdrop.app.data

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update

/**
 * DAO for the offers table (feature 09, auto cross-shop search).
 *
 * Only ONE link per (product, url) can exist — linkOffer() uses
 * REPLACE so re-linking the same URL updates the row instead of
 * duplicating it. Search results are never stored; only the link the
 * user picks reaches this table.
 */
@Dao
interface OfferDao {

    @Query("SELECT * FROM offers WHERE productId = :productId ORDER BY id ASC")
    suspend fun getForProduct(productId: Long): List<Offer>

    @Query("SELECT * FROM offers WHERE id = :id LIMIT 1")
    suspend fun getById(id: Long): Offer?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun linkOffer(offer: Offer): Long

    @Update
    suspend fun update(offer: Offer)

    @Delete
    suspend fun delete(offer: Offer)

    @Query("DELETE FROM offers WHERE productId = :productId")
    suspend fun deleteForProduct(productId: Long)
}
