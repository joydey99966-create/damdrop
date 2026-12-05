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
    entities = [Product::class, PricePoint::class, CheckEvent::class, SaleEvent::class, Coupon::class, BlockedCouponCode::class, Offer::class],
    version = 5,
    exportSchema = false,
)
@TypeConverters(Converters::class)
abstract class AppDatabase : RoomDatabase() {
    abstract fun productDao(): ProductDao
    abstract fun pricePointDao(): PricePointDao
    abstract fun checkEventDao(): CheckEventDao
    abstract fun saleEventDao(): SaleEventDao
    abstract fun couponDao(): CouponDao
    abstract fun offerDao(): OfferDao

    /**
     * All-or-nothing restore used by backup import. The sale-event / coupon /
     * blocked-code sections ride in the SAME transaction as the products, so a
     * failure anywhere rolls everything back (previously they were inserted
     * after this call returned, outside the transaction).
     * The replace* flags say whether that section was present in the backup
     * file — only then is the table wiped in REPLACE mode.
     */
    @Transaction
    suspend fun restoreBackup(
        products: List<Product>,
        points: List<PricePoint>,
        events: List<CheckEvent>,
        replaceAll: Boolean,
        saleEvents: List<SaleEvent> = emptyList(),
        coupons: List<Coupon> = emptyList(),
        blockedCodes: List<BlockedCouponCode> = emptyList(),
        replaceSaleEvents: Boolean = false,
        replaceCoupons: Boolean = false,
        replaceBlockedCodes: Boolean = false,
    ) {
        if (replaceAll) {
            checkEventDao().deleteAll()
            pricePointDao().deleteAll()
            productDao().deleteAll()
        }
        products.forEach { productDao().insertRestored(it) }
        points.forEach { pricePointDao().insertRestored(it) }
        events.forEach { checkEventDao().insertRestored(it) }
        if (replaceAll) {
            if (replaceSaleEvents) saleEventDao().deleteAll()
            if (replaceCoupons) couponDao().deleteAll()
            if (replaceBlockedCodes) couponDao().deleteAllBlocked()
        }
        if (saleEvents.isNotEmpty()) saleEventDao().insertAll(saleEvents)
        if (coupons.isNotEmpty()) couponDao().insertAll(coupons)
        blockedCodes.forEach { couponDao().insertBlocked(it) }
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
            // Punch-list blocker 1: MIGRATION_1_2 created alertRiseEnabled with
            // DEFAULT 1, but the Product entity defaults it to false (DEFAULT 0),
            // and MIGRATION_2_3 only fixed the stored data, never the column
            // default. SQLite cannot change a column default, so recreate the
            // products table with the full v4 schema (alertRiseEnabled DEFAULT 0).
            // Runs after the ALTERs above so the new columns exist to copy.
            db.execSQL(
                """
                CREATE TABLE products_new (
                    id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                    url TEXT NOT NULL,
                    shopDomain TEXT NOT NULL,
                    name TEXT NOT NULL,
                    imageUrl TEXT,
                    selectedPriceText TEXT NOT NULL,
                    selector TEXT NOT NULL,
                    xpath TEXT NOT NULL,
                    elementTextFallback TEXT NOT NULL,
                    currentPrice REAL,
                    currency TEXT NOT NULL DEFAULT '',
                    createdAt INTEGER NOT NULL,
                    lastCheckedAt INTEGER,
                    intervalMinutes INTEGER NOT NULL DEFAULT 15,
                    lastCheckStatus TEXT NOT NULL DEFAULT 'never',
                    consecutiveFailedChecks INTEGER NOT NULL DEFAULT 0,
                    reselectNotified INTEGER NOT NULL DEFAULT 0,
                    lastCheckedStatusMessage TEXT,
                    alertDropEnabled INTEGER NOT NULL DEFAULT 1,
                    alertRiseEnabled INTEGER NOT NULL DEFAULT 0,
                    alertTargetEnabled INTEGER NOT NULL DEFAULT 1,
                    targetPrice REAL,
                    targetNotified INTEGER NOT NULL DEFAULT 0,
                    thresholdPercent REAL NOT NULL DEFAULT 3.0,
                    thresholdAbsolute REAL NOT NULL DEFAULT 50.0,
                    status TEXT NOT NULL DEFAULT 'TRACKING',
                    isBuyList INTEGER NOT NULL DEFAULT 0,
                    note TEXT,
                    reminderAt INTEGER,
                    lastCrossShopSearchAt INTEGER,
                    paused INTEGER NOT NULL DEFAULT 0,
                    priceAtAdd REAL,
                    originalShownPrice REAL,
                    fakeVerdict TEXT,
                    fakeBaseline REAL,
                    fakeRealDiscount REAL,
                    dealScore INTEGER,
                    dealBand TEXT,
                    dealComputedAt INTEGER
                )
                """.trimIndent()
            )
            db.execSQL(
                "INSERT INTO products_new (id, url, shopDomain, name, imageUrl, " +
                    "selectedPriceText, selector, xpath, elementTextFallback, currentPrice, " +
                    "currency, createdAt, lastCheckedAt, intervalMinutes, lastCheckStatus, " +
                    "consecutiveFailedChecks, reselectNotified, lastCheckedStatusMessage, " +
                    "alertDropEnabled, alertRiseEnabled, alertTargetEnabled, targetPrice, " +
                    "targetNotified, thresholdPercent, thresholdAbsolute, status, isBuyList, " +
                    "note, reminderAt, lastCrossShopSearchAt, paused, priceAtAdd, " +
                    "originalShownPrice, fakeVerdict, fakeBaseline, fakeRealDiscount, " +
                    "dealScore, dealBand, dealComputedAt) SELECT id, url, shopDomain, name, " +
                    "imageUrl, selectedPriceText, selector, xpath, elementTextFallback, " +
                    "currentPrice, currency, createdAt, lastCheckedAt, intervalMinutes, " +
                    "lastCheckStatus, consecutiveFailedChecks, reselectNotified, " +
                    "lastCheckedStatusMessage, alertDropEnabled, alertRiseEnabled, " +
                    "alertTargetEnabled, targetPrice, targetNotified, thresholdPercent, " +
                    "thresholdAbsolute, status, isBuyList, note, reminderAt, " +
                    "lastCrossShopSearchAt, paused, priceAtAdd, originalShownPrice, " +
                    "fakeVerdict, fakeBaseline, fakeRealDiscount, dealScore, dealBand, " +
                    "dealComputedAt FROM products"
            )
                // NOTE: this DROP is safe only because foreign-key enforcement is OFF
                // (Room 2.7.2 never enables it and this app never calls
                // setForeignKeyConstraintsEnabled). With FK enforcement ON, DROP TABLE
                // products would cascade-delete every row of price_points and
                // check_events (both use onDelete = CASCADE). Do NOT enable FK
                // constraints without first backing up the child tables here, and do
                // NOT "fix" this with PRAGMA foreign_keys=OFF inside migrate() — the
                // pragma is a no-op inside a transaction, and Room runs migrations
                // inside one. The MigrationTest price-point assertion is the tripwire.
            db.execSQL("DROP TABLE products")
            db.execSQL("ALTER TABLE products_new RENAME TO products")
            // Punch-list blocker 2: the SaleEvent entity defaults shop to "Daraz" and
            // isBuiltIn/enabled to true, so the CREATE TABLE must carry those defaults
            // or Room's migration validation fails on every 3 -> 4 upgrade.
            db.execSQL("CREATE TABLE IF NOT EXISTS sale_events (id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, name TEXT NOT NULL, month INTEGER NOT NULL, day INTEGER NOT NULL, year INTEGER, shop TEXT NOT NULL DEFAULT 'Daraz', isBuiltIn INTEGER NOT NULL DEFAULT 1, enabled INTEGER NOT NULL DEFAULT 1)")
            db.execSQL("CREATE TABLE IF NOT EXISTS coupons (shop TEXT NOT NULL, code TEXT NOT NULL, title TEXT NOT NULL, discountText TEXT, expiry TEXT, link TEXT, minSpend TEXT, importedAt INTEGER NOT NULL, PRIMARY KEY(shop, code))")
            db.execSQL("CREATE TABLE IF NOT EXISTS blocked_coupon_codes (shop TEXT NOT NULL, code TEXT NOT NULL, blockedAt INTEGER NOT NULL, PRIMARY KEY(shop, code))")
        db.execSQL("CREATE TABLE IF NOT EXISTS offers (id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, productId INTEGER NOT NULL, shop TEXT NOT NULL, url TEXT NOT NULL, title TEXT NOT NULL, price REAL, currency TEXT NOT NULL, lastCheckedAt INTEGER, source TEXT NOT NULL DEFAULT 'manual', FOREIGN KEY(productId) REFERENCES products(id) ON DELETE CASCADE)")
        db.execSQL("CREATE INDEX IF NOT EXISTS index_offers_productId ON offers(productId)")
        db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS index_offers_productId_url ON offers(productId, url)")
        }
    }

        val MIGRATION_4_5 = object : Migration(4, 5) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE products ADD COLUMN snoozedUntil INTEGER")
            }
        }

    fun getInstance(context: Context): AppDatabase =
            INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    AppDatabase::class.java,
                    "damdrop.db",
                ).addMigrations(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4, MIGRATION_4_5).build().also { INSTANCE = it }
            }
    }
}
