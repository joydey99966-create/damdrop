package com.damdrop.app.data

import androidx.room.TypeConverter
import java.time.LocalDate

/** Room converters. Coupon.expiry is stored as TEXT (ISO date YYYY-MM-DD). */
class Converters {
    @TypeConverter
    fun fromLocalDate(date: LocalDate?): String? = date?.toString()

    @TypeConverter
    fun toLocalDate(value: String?): LocalDate? = value?.let { LocalDate.parse(it) }
}
