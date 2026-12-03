package com.damdrop.app.data

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface ProductDao {
    @Query("SELECT * FROM products ORDER BY createdAt DESC")
    fun observeAll(): Flow<List<Product>>

    @Query("SELECT * FROM products WHERE id = :id")
    fun observeById(id: Long): Flow<Product?>

    @Query("SELECT * FROM products WHERE id = :id")
    suspend fun getById(id: Long): Product?

    @Query("SELECT * FROM products")
    suspend fun getAllOnce(): List<Product>

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insert(product: Product): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertRestored(product: Product): Long

    @Update
    suspend fun update(product: Product)

    @Delete
    suspend fun delete(product: Product)

    @Query("DELETE FROM products WHERE id = :id")
    suspend fun deleteById(id: Long)

    @Query("DELETE FROM products")
    suspend fun deleteAll()

    @Query("SELECT * FROM products WHERE status = :status ORDER BY createdAt DESC")
    fun observeByStatus(status: String): Flow<List<Product>>

    @Query("SELECT * FROM products WHERE status = 'TRACKING' AND paused = 0 ORDER BY createdAt DESC")
    fun observeTrackingProducts(): Flow<List<Product>>

    // Audit #2, L11: the buy list must hold TRACKING products only
    // (BuyListViewModel's KDoc states the invariant, nothing enforced
    // it — Detail lets the user flip a buy-list product to WISHLIST
    // and it kept showing). The status filter enforces it at the source.
    @Query("SELECT * FROM products WHERE isBuyList = 1 AND status = 'TRACKING' ORDER BY createdAt DESC")
    fun observeBuyList(): Flow<List<Product>>

    @Query("SELECT * FROM products WHERE reminderAt IS NOT NULL AND reminderAt <= :now ORDER BY reminderAt ASC")
    suspend fun getRemindersDue(now: Long): List<Product>
}
