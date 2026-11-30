package com.damdrop.app.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface PricePointDao {
    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insert(point: PricePoint): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertRestored(point: PricePoint): Long

    @Query("DELETE FROM price_points")
    suspend fun deleteAll()

    @Query("SELECT * FROM price_points")
    suspend fun getAllOnce(): List<PricePoint>

    @Query("SELECT * FROM price_points WHERE productId = :productId ORDER BY recordedAt ASC")
    fun observeForProduct(productId: Long): Flow<List<PricePoint>>

    @Query("SELECT * FROM price_points WHERE productId = :productId ORDER BY recordedAt ASC")
    suspend fun getForProduct(productId: Long): List<PricePoint>

    @Query("SELECT * FROM price_points ORDER BY recordedAt ASC")
    fun observeAll(): Flow<List<PricePoint>>

    /** Latest successful reading for a product. */
    @Query("SELECT * FROM price_points WHERE productId = :productId ORDER BY recordedAt DESC LIMIT 1")
    suspend fun latest(productId: Long): PricePoint?

    /** Prune only data older than 1 year (kept every check otherwise). */
    @Query("DELETE FROM price_points WHERE recordedAt < :cutoff")
    suspend fun deleteOlderThan(cutoff: Long)
}
