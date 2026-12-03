package com.damdrop.app.data

import android.content.Context
import kotlinx.coroutines.flow.Flow

/**
 * Thin DAO wrapper used by the background workers (DailyWorker, ReminderWorker,
 * SaleReminderWorker, WeeklyDigestWorker) and by the Phase C ViewModels.
 * The v1 ViewModels keep using the DAOs directly.
 */
class ProductRepository private constructor(private val db: AppDatabase) {

    private val productDao = db.productDao()
    private val pricePointDao = db.pricePointDao()
    private val saleEventDao = db.saleEventDao()
    private val couponDao = db.couponDao()

    fun observeAllProducts(): Flow<List<Product>> = productDao.observeAll()

    fun observeTrackingProducts(): Flow<List<Product>> = productDao.observeTrackingProducts()

    fun observeBuyList(): Flow<List<Product>> = productDao.observeBuyList()

    suspend fun getProduct(id: Long): Product? = productDao.getById(id)

    suspend fun getAllProductsOnce(): List<Product> = productDao.getAllOnce()

    suspend fun insertProduct(product: Product): Long = productDao.insert(product)

    suspend fun updateProduct(product: Product) = productDao.update(product)

    suspend fun deleteProduct(product: Product) = productDao.delete(product)

    suspend fun getPoints(productId: Long): List<PricePoint> = pricePointDao.getForProduct(productId)

    suspend fun latestPoint(productId: Long): PricePoint? = pricePointDao.latest(productId)

    suspend fun addPoint(point: PricePoint): Long = pricePointDao.insert(point)

    suspend fun pruneOldPoints(cutoff: Long) = pricePointDao.deleteOlderThan(cutoff)

    suspend fun getSaleEvents(): List<SaleEvent> = saleEventDao.getAll()

    suspend fun getEnabledSaleEvents(): List<SaleEvent> = saleEventDao.getEnabled()

    suspend fun saveSaleEvent(event: SaleEvent): Long = saleEventDao.insert(event)

    suspend fun updateSaleEvent(event: SaleEvent) = saleEventDao.update(event)

    suspend fun getCoupons(): List<Coupon> = couponDao.getAll()

    suspend fun replaceCoupons(coupons: List<Coupon>) {
        couponDao.deleteAll()
        couponDao.insertAll(coupons)
    }

    suspend fun getBlockedCouponCodes(): List<BlockedCouponCode> = couponDao.getBlocked()

    suspend fun blockCouponCode(shop: String, code: String) =
        couponDao.insertBlocked(BlockedCouponCode(shop, code))

    suspend fun unblockCouponCode(shop: String, code: String) = couponDao.deleteBlocked(shop, code)

    companion object {
        @Volatile
        private var INSTANCE: ProductRepository? = null

        fun getInstance(context: Context): ProductRepository =
            INSTANCE ?: synchronized(this) {
                INSTANCE ?: ProductRepository(AppDatabase.getInstance(context)).also { INSTANCE = it }
            }
    }
}
