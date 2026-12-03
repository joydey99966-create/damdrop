package com.damdrop.app.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query

@Dao
interface CouponDao {
    @Query("SELECT * FROM coupons ORDER BY shop, code")
    suspend fun getAll(): List<Coupon>

    @Query("SELECT * FROM coupons WHERE shop = :shop AND code = :code")
    suspend fun getByShopAndCode(shop: String, code: String): Coupon?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(coupons: List<Coupon>)

    @Query("DELETE FROM coupons")
    suspend fun deleteAll()

    @Query("SELECT * FROM blocked_coupon_codes ORDER BY shop, code")
    suspend fun getBlocked(): List<BlockedCouponCode>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertBlocked(blocked: BlockedCouponCode)

    @Query("DELETE FROM blocked_coupon_codes WHERE shop = :shop AND code = :code")
    suspend fun deleteBlocked(shop: String, code: String)

    @Query("DELETE FROM blocked_coupon_codes")
    suspend fun deleteAllBlocked()
}
