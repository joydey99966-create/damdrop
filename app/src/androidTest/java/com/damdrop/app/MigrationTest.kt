package com.damdrop.app

import androidx.room.testing.MigrationTestHelper
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.damdrop.app.data.AppDatabase
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Instrumented migration test (needs a device/emulator: `./gradlew connectedDebugAndroidTest`).
 * It cannot run as a JVM unit test — MigrationTestHelper needs real Android SQLite — so it
 * lives in src/androidTest, not src/test. Room-testing is added as androidTestImplementation
 * (and testImplementation, per the brief) in gradle/libs.versions.toml + app/build.gradle.kts.
 *
 * Builds a v3 database by hand (the exact v3 schema: base table + MIGRATION_1_2 columns +
 * check_events from MIGRATION_2_3), inserts one product + one price point, migrates to v4
 * with MIGRATION_3_4, and asserts the new columns exist with their defaults and the old
 * rows survived untouched.
 */
@RunWith(AndroidJUnit4::class)
class MigrationTest {

    private val dbName = "migration-test.db"

    @get:Rule
    val helper = MigrationTestHelper(
        InstrumentationRegistry.getInstrumentation(),
        AppDatabase::class.java,
    )

    @Test
    fun migrate3To4_addsStatusBuyListNoteReminderAndCrossShopColumnsWithDefaults() {
        val db = helper.createDatabase(dbName, 3)
        // Punch-list blocker 3: the hand-built v3 table must carry the real v3
        // defaults — currency DEFAULT '' (Product.currency = "") — and keep
        // alertRiseEnabled DEFAULT 1, which is what a real MIGRATION_1_2-built
        // DB has; MIGRATION_3_4's table recreation fixes it to 0.
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS products (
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
                alertRiseEnabled INTEGER NOT NULL DEFAULT 1,
                alertTargetEnabled INTEGER NOT NULL DEFAULT 1,
                targetPrice REAL,
                targetNotified INTEGER NOT NULL DEFAULT 0,
                thresholdPercent REAL NOT NULL DEFAULT 3.0,
                thresholdAbsolute REAL NOT NULL DEFAULT 50.0
            )
            """.trimIndent(),
        )
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS price_points (
                id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                productId INTEGER NOT NULL,
                price REAL NOT NULL,
                currency TEXT NOT NULL,
                priceText TEXT,
                recordedAt INTEGER NOT NULL,
                status TEXT NOT NULL DEFAULT 'ok',
                FOREIGN KEY(productId) REFERENCES products(id) ON DELETE CASCADE
            )
            """.trimIndent(),
        )
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS check_events (
                id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                productId INTEGER NOT NULL,
                type TEXT NOT NULL,
                recordedAt INTEGER NOT NULL,
                FOREIGN KEY(productId) REFERENCES products(id) ON DELETE CASCADE
            )
            """.trimIndent(),
        )
        db.execSQL(
            "INSERT INTO products (id, url, shopDomain, name, selectedPriceText, selector, xpath, " +
                "elementTextFallback, currency, createdAt) VALUES " +
                "(1, 'https://www.daraz.com.bd/p', 'Daraz', 'Phone', '৳100', '', '', '', '৳', 1000)",
        )
        db.execSQL(
            "INSERT INTO price_points (id, productId, price, currency, recordedAt) " +
                "VALUES (1, 1, 26990.0, '৳', 2000)",
        )
        // v3 Room schema also carries these indices; the migration validator compares them.
        db.execSQL("CREATE INDEX IF NOT EXISTS index_price_points_productId ON price_points(productId)")
        db.execSQL("CREATE INDEX IF NOT EXISTS index_check_events_productId ON check_events(productId)")
        db.close()

        val migrated = helper.runMigrationsAndValidate(dbName, 4, true, AppDatabase.MIGRATION_3_4)
        assertNewColumns(migrated)
        migrated.query(
            "SELECT status, isBuyList, note, reminderAt, lastCrossShopSearchAt, paused, " +
                "priceAtAdd, originalShownPrice, fakeVerdict, fakeBaseline, fakeRealDiscount, " +
                "dealScore, dealBand, dealComputedAt FROM products WHERE id = 1",
        ).use { cursor ->
            assertTrue(cursor.moveToFirst())
            assertEquals("TRACKING", cursor.getString(0))
            assertEquals(0, cursor.getInt(1))
            assertTrue(cursor.isNull(2))
            assertTrue(cursor.isNull(3))
            assertTrue(cursor.isNull(4))
            assertEquals(0, cursor.getInt(5)) // paused
            assertTrue(cursor.isNull(6)) // priceAtAdd
            assertTrue(cursor.isNull(7)) // originalShownPrice
            assertTrue(cursor.isNull(8)) // fakeVerdict
            assertTrue(cursor.isNull(9)) // fakeBaseline
            assertTrue(cursor.isNull(10)) // fakeRealDiscount
            assertTrue(cursor.isNull(11)) // dealScore
            assertTrue(cursor.isNull(12)) // dealBand
            assertTrue(cursor.isNull(13)) // dealComputedAt
        }
        migrated.query("SELECT price, currency FROM price_points WHERE id = 1").use { cursor ->
            assertTrue(cursor.moveToFirst())
            assertEquals(26990.0, cursor.getDouble(0), 0.001)
            assertEquals("৳", cursor.getString(1))
        }
        migrated.close()
    }

    private fun assertNewColumns(db: SupportSQLiteDatabase) {
        val columns = mutableMapOf<String, String?>()
        db.query("PRAGMA table_info(products)").use { cursor ->
            while (cursor.moveToNext()) {
                columns[cursor.getString(1)] = if (cursor.isNull(4)) null else cursor.getString(4)
            }
        }
        assertEquals("'TRACKING'", columns["status"])
        assertEquals("0", columns["isBuyList"])
        assertTrue(columns.containsKey("note"))
        assertNull(columns["note"])
        assertTrue(columns.containsKey("reminderAt"))
        assertNull(columns["reminderAt"])
        assertTrue(columns.containsKey("lastCrossShopSearchAt"))
        assertNull(columns["lastCrossShopSearchAt"])
        // v4 columns the price-check pipeline writes (PriceCheckWorker):
        // paused + the stored fake-discount / deal-score results.
        assertEquals("0", columns["paused"])
        assertTrue(columns.containsKey("priceAtAdd"))
        assertNull(columns["priceAtAdd"])
        assertTrue(columns.containsKey("originalShownPrice"))
        assertNull(columns["originalShownPrice"])
        assertTrue(columns.containsKey("fakeVerdict"))
        assertNull(columns["fakeVerdict"])
        assertTrue(columns.containsKey("fakeBaseline"))
        assertNull(columns["fakeBaseline"])
        assertTrue(columns.containsKey("fakeRealDiscount"))
        assertNull(columns["fakeRealDiscount"])
        assertTrue(columns.containsKey("dealScore"))
        assertNull(columns["dealScore"])
        assertTrue(columns.containsKey("dealBand"))
        assertNull(columns["dealBand"])
        assertTrue(columns.containsKey("dealComputedAt"))
        assertNull(columns["dealComputedAt"])
    }
}
