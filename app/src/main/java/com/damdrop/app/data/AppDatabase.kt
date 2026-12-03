package com.damdrop.app.data

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.TypeConverters
import androidx.room.Transaction
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import com.damdrop.app.Constants

@Database(
    entities = [Product::class, PricePoint::class, CheckEvent::class, SaleEvent::class, Coupon::class, BlockedCouponCode::class],
    version = 4,
    exportSchema = false,
)
@TypeConverters(Converters::class)
abstract class AppDatabase : RoomDatabase() {
    abstract fun productDao(): ProductDao
    abstract fun pricePointDao(): PricePointDao
    abstract fun checkEventDao(): CheckEventDao
    abstract fun saleEventDao(): SaleEventDao
    abstract fun couponDao(): CouponDao

    /** All-or-nothing restore used by backup import. */
    @Transaction
    suspend fun restoreBackup(
        products: List<Product>,
        points: List<PricePoint>,
        events: List<CheckEvent>,
        replaceAll: Boolean,
    ) {
        if (replaceAll) {
            checkEventDao().deleteAll()
            pricePointDao().deleteAll()
            productDao().deleteAll()
        }
        products.forEach { productDao().insertRestored(it) }
        points.forEach { pricePointDao().insertRestored(it) }
        events.forEach { checkEventDao().insertRestored(it) }
    }

    companion object {
        @Volatile private var INSTANCE: AppDatabase? = null

        /** v1 -> v2: add background-check + alert columns. No destructive migration; keep history. */
        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                fun add(col: String, decl: String) =
                    db.execSQL("ALTER TABLE products ADD COLUMN $col $decl")
                add("intervalMinutes", "INTEGER NOT NULL DEFAULT ${Constants.DEFAULT_INTERVAL_MINUTES}")
                add("lastCheckStatus", "TEXT NOT NULL DEFAULT '${Constants.STATUS_NEVER}'")
                add("consecutiveFailedChecks", "INTEGER NOT NULL DEFAULT 0")
                add("reselectNotified", "INTEGER NOT NULL DEFAULT 0")
                add("lastCheckedStatusMessage", "TEXT")
                add("alertDropEnabled", "INTEGER NOT NULL DEFAULT 1")
                add("alertRiseEnabled", "INTEGER NOT NULL DEFAULT 1")
                add("alertTargetEnabled", "INTEGER NOT NULL DEFAULT 1")
                add("targetPrice", "REAL")
                add("targetNotified", "INTEGER NOT NULL DEFAULT 0")
                add("thresholdPercent", "REAL NOT NULL DEFAULT ${Constants.DEFAULT_THRESHOLD_PERCENT}")
                add("thresholdAbsolute", "REAL NOT NULL DEFAULT ${Constants.DEFAULT_THRESHOLD_ABSOLUTE}")
            }
        }

        /**
         * v2 -> v3: add status-event table (failed/out-of-stock rows in history), and make
         * RISE default OFF for existing products (per Phase 3: most users only care about drops).
         */
        val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS check_events (
                        id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        productId INTEGER NOT NULL,
                        type TEXT NOT NULL,
                        recordedAt INTEGER NOT NULL,
                        FOREIGN KEY(productId) REFERENCES products(id) ON DELETE CASCADE
                    )
                    """.trimIndent()
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS index_check_events_productId ON check_events(productId)")
                db.execSQL("UPDATE products SET alertRiseEnabled = 0")
            }
        }

        val MIGRATION_3_4 = object : Migration(3, 4) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL("ALTER TABLE products ADD COLUMN status TEXT NOT NULL DEFAULT 'TRACKING'")
            db.execSQL("ALTER TABLE products ADD COLUMN isBuyList INTEGER NOT NULL DEFAULT 0")
            db.execSQL("ALTER TABLE products ADD COLUMN note TEXT")
            db.execSQL("ALTER TABLE products ADD COLUMN reminderAt INTEGER")
            db.execSQL("ALTER TABLE products ADD COLUMN lastCrossShopSearchAt INTEGER")
            db.execSQL("ALTER TABLE products ADD COLUMN paused INTEGER NOT NULL DEFAULT 0")
            db.execSQL("ALTER TABLE products ADD COLUMN priceAtAdd REAL")
            db.execSQL("ALTER TABLE products ADD COLUMN originalShownPrice REAL")
            db.execSQL("ALTER TABLE products ADD COLUMN fakeVerdict TEXT")
            db.execSQL("ALTER TABLE products ADD COLUMN fakeBaseline REAL")
            db.execSQL("ALTER TABLE products ADD COLUMN fakeRealDiscount REAL")
            db.execSQL("ALTER TABLE products ADD COLUMN dealScore INTEGER")
            db.execSQL("ALTER TABLE products ADD COLUMN dealBand TEXT")
            db.execSQL("ALTER TABLE products ADD COLUMN dealComputedAt INTEGER")
            db.execSQL("CREATE TABLE IF NOT EXISTS sale_events (id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, name TEXT NOT NULL, month INTEGER NOT NULL, day INTEGER NOT NULL, year INTEGER, shop TEXT NOT NULL, isBuiltIn INTEGER NOT NULL, enabled INTEGER NOT NULL)")
            db.execSQL("CREATE TABLE IF NOT EXISTS coupons (shop TEXT NOT NULL, code TEXT NOT NULL, title TEXT NOT NULL, discountText TEXT, expiry TEXT, link TEXT, minSpend TEXT, importedAt INTEGER NOT NULL, PRIMARY KEY(shop, code))")
            db.execSQL("CREATE TABLE IF NOT EXISTS blocked_coupon_codes (shop TEXT NOT NULL, code TEXT NOT NULL, blockedAt INTEGER NOT NULL, PRIMARY KEY(shop, code))")
        }
    }

    fun getInstance(context: Context): AppDatabase =
            INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    AppDatabase::class.java,
                    "damdrop.db",
                ).addMigrations(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4).build().also { INSTANCE = it }
            }
    }
}
