package com.damdrop.app.data

import androidx.room.Entity
import androidx.room.PrimaryKey

/** A sale event (built-in or user-added). year == null means it recurs every year. */
@Entity(tableName = "sale_events")
data class SaleEvent(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val month: Int,
    val day: Int,
    val year: Int? = null,
    val shop: String = "Daraz",
    val isBuiltIn: Boolean = true,
    val enabled: Boolean = true
)
