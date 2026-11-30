package com.damdrop.app.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface CheckEventDao {
    @Insert
    suspend fun insert(event: CheckEvent): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertRestored(event: CheckEvent): Long

    @Query("SELECT * FROM check_events")
    suspend fun getAllOnce(): List<CheckEvent>

    @Query("DELETE FROM check_events")
    suspend fun deleteAll()

    @Query("SELECT * FROM check_events WHERE productId = :productId ORDER BY recordedAt DESC")
    fun observeForProduct(productId: Long): Flow<List<CheckEvent>>
}
