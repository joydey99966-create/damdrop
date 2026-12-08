package com.damdrop.app.data

import android.content.Context
import kotlinx.coroutines.flow.Flow

/**
 * Thin DAO wrapper used by the background workers (DailyWorker, ReminderWorker,
 * SaleReminderWorker, WeeklyDigestWorker) and by the Phase C ViewModels.
 * The v1 ViewModels keep using the DAOs directly.
 *
 * SOURCE: exact copy of the branch file
 * (engine/damdrop-2026-12-03, commit c766b52) PLUS the additions marked
 * "ADDED BY THE SCREENS-FIX PACK" below. Nothing else was changed:
 * the constructor stays a private singleton (DAOs are taken from the
 * AppDatabase, never injected), and every pre-existing method keeps
 * its exact name and signature.
 *
 * ADDED BY THE SCREENS-FIX PACK (each delegation verified against the
 * real DAO files on the same branch):
 * - observeByStatus(status): Flow<List<Product>> — ProductDao
 *   .observeByStatus(status) EXISTS (used by StatsViewModel and
 *   WishlistViewModel; the branch repository only exposed
 *   observeTrackingProducts(), which hard-codes 'TRACKING' + paused=0).
 * - deleteSaleEvent(event) — SaleEventDao.delete(event) EXISTS.
 * - clearCoupons() — CouponDao.deleteAll() EXISTS.
 * - linkOffer(...) / getOffersForProduct(productId) / deleteOffer(offer)
 *   — NEW Offer table (feature 09). Offer + OfferDao are new files in
 *   this pack; the DAO is wired through AppDatabase.offerDao().
 *
 * NOT added (no matching DAO method exists — the screens pack assumed
 * them, the branch does not have them, and no delegation was invented):
 * - insertSaleEvent (use saveSaleEvent), observeSaleEvents,
 *   observeCoupons, insertCoupons, observeBlockedCoupons. The
 *   SaleEventsViewModel loads those tables one-shot instead (see its
 *   KDoc). There is also no SettingsDao / CheckEvent access here —
 *   the branch repository never had it.
 */
class ProductRepository private constructor(private val db: AppDatabase) {

    private val productDao = db.productDao()
    private val pricePointDao = db.pricePointDao()
    private val saleEventDao = db.saleEventDao()
    private val couponDao = db.couponDao()
    private val offerDao = db.offerDao()

    fun observeAllProducts(): Flow<List<Product>> = productDao.observeAll()

    fun observeTrackingProducts(): Flow<List<Product>> = productDao.observeTrackingProducts()

    fun observeBuyList(): Flow<List<Product>> = productDao.observeBuyList()

    /** ADDED BY THE SCREENS-FIX PACK — see the class KDoc. */
    fun observeByStatus(status: String): Flow<List<Product>> =
        productDao.observeByStatus(status)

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

    /** ADDED BY THE SCREENS-FIX PACK — see the class KDoc. */
    suspend fun deleteSaleEvent(event: SaleEvent) = saleEventDao.delete(event)

    suspend fun getCoupons(): List<Coupon> = couponDao.getAll()

    suspend fun replaceCoupons(coupons: List<Coupon>) {
        couponDao.deleteAll()
        couponDao.insertAll(coupons)
    }

    /** ADDED BY THE SCREENS-FIX PACK — see the class KDoc. */
    suspend fun clearCoupons() = couponDao.deleteAll()

    suspend fun getBlockedCouponCodes(): List<BlockedCouponCode> = couponDao.getBlocked()

    suspend fun blockCouponCode(shop: String, code: String) =
        couponDao.insertBlocked(BlockedCouponCode(shop, code))

    suspend fun unblockCouponCode(shop: String, code: String) =
        couponDao.deleteBlocked(shop, code)

    // ---- Offers (feature 09, auto cross-shop search) ----
    // Search results are NEVER stored — only the link the user picks.
    // ADDED BY THE SCREENS-FIX PACK — see the class KDoc.
    // FIX (audit #2, L10): the source parameter below — the old code
    // hardcoded "manual", so auto links from linkBestMatch were
    // mislabelled. "auto" = best match, "manual" = user pick.

    suspend fun linkOffer(
        productId: Long,
        shop: String,
        url: String,
        title: String,
        price: Double?,
        currency: String,
        source: String = "manual",
    ): Long = offerDao.linkOffer(
        Offer(
            productId = productId,
            shop = shop,
            url = url,
            title = title,
            price = price,
            currency = currency,
            lastCheckedAt = null,
            source = source,
        ),
    )

    suspend fun getOffersForProduct(productId: Long): List<Offer> =
        offerDao.getForProduct(productId)

    suspend fun deleteOffer(offer: Offer) = offerDao.delete(offer)

    companion object {
        @Volatile
        private var INSTANCE: ProductRepository? = null

        fun getInstance(context: Context): ProductRepository =
            INSTANCE ?: synchronized(this) {
                INSTANCE ?: ProductRepository(AppDatabase.getInstance(context)).also { INSTANCE = it }
            }
    }
}
