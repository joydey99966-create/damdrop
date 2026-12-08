package com.damdrop.app.data

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update

@Dao
interface SaleEventDao {
    @Query("SELECT * FROM sale_events ORDER BY month, day")
    suspend fun getAll(): List<SaleEvent>

    @Query("SELECT * FROM sale_events WHERE id = :id")
    suspend fun getById(id: Long): SaleEvent?

    @Query("SELECT * FROM sale_events WHERE enabled = 1 ORDER BY month, day")
    suspend fun getEnabled(): List<SaleEvent>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(event: SaleEvent): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(events: List<SaleEvent>)

    @Update
    suspend fun update(event: SaleEvent)

    @Delete
    suspend fun delete(event: SaleEvent)

    @Query("DELETE FROM sale_events")
    suspend fun deleteAll()
}
