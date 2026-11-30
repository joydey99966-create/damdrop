package com.damdrop.app.data

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.Transaction
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import com.damdrop.app.Constants

@Database(
    entities = [Product::class, PricePoint::class, CheckEvent::class],
    version = 3,
    exportSchema = false,
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun productDao(): ProductDao
    abstract fun pricePointDao(): PricePointDao
    abstract fun checkEventDao(): CheckEventDao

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

        fun getInstance(context: Context): AppDatabase =
            INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    AppDatabase::class.java,
                    "damdrop.db",
                ).addMigrations(MIGRATION_1_2, MIGRATION_2_3).build().also { INSTANCE = it }
            }
    }
}
