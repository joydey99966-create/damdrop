package com.damdrop.app

import android.database.sqlite.SQLiteConstraintException
import androidx.room.testing.MigrationTestHelper
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.damdrop.app.data.AppDatabase
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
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
 *
 * Audit finding L4 (audit-merge-plan.md): the offers table rides in MIGRATION_3_4
 * (C16 decision — v4 has not shipped, so the v4 schema simply gains the table), so
 * this test now also asserts the offers table explicitly: its columns (names, types,
 * NOT NULL, defaults) against the Offer entity, its foreign key
 * (productId -> products(id) ON DELETE CASCADE), both of its indexes, the source
 * default ('manual'), the unique (productId, url) constraint, and the CASCADE
 * delete. Room's own runMigrationsAndValidate would fail on a missing/mismatched
 * offers table too (the Offer entity is in AppDatabase), but these assertions
 * pin the contract down and give a readable failure when the migration drifts.
 *
 * Audit #4 (audit-migration-fix.md) additions: N1 — explicit assertions for
 * the two defaults the migration-fix pack exists to fix (alertRiseEnabled
 * default 0, sale_events defaults); N2 — an old products-column value
 * (url, alertRiseEnabled = 1) survived the table recreation.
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
        // alertRiseEnabled DEFAULT 1 — the stricter case: a DB that went
        // through MIGRATION_1_2. (A fresh-install v3 DB already has DEFAULT 0
        // from the entity; MIGRATION_3_4's recreation is correct for both.)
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
        // Version assertion (moved from the JVM MigrationDefinitionTest):
        // the @Database annotation is not retained on the compiled
        // AppDatabase class - javap shows only kotlin.Metadata in
        // RuntimeVisibleAnnotations - so no JVM reflection can read the
        // version. The migrated database own version is the source of truth.
        assertEquals(4, migrated.version)
        assertNewColumns(migrated)
        assertOffersTable(migrated)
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
        // Audit N2: an OLD products-column value survived the recreation —
        // the copy preserved the row (url, and alertRiseEnabled = 1 as the
        // v3 row carries it) while the schema default changed to 0.
        migrated.query("SELECT url, alertRiseEnabled FROM products WHERE id = 1").use { cursor ->
            assertTrue(cursor.moveToFirst())
            assertEquals("https://www.daraz.com.bd/p", cursor.getString(0))
            assertEquals(1, cursor.getInt(1))
        }
        assertOffersBehavior(migrated)
        migrated.close()
    }

    /**
     * Feature 13: 4 -> 5 adds exactly one nullable column (snoozedUntil) and
     * preserves every existing row. The v4 database is produced by the real
     * MIGRATION_3_4 from a hand-built v3 schema, so no v4 schema is duplicated
     * by hand here. The final step validates against the v5 entities.
     */
    @Test
    fun migrate4To5_addsSnoozedUntilNullableAndKeepsRows() {
        val v5DbName = "migration-test-v4to5.db"
        val db = helper.createDatabase(v5DbName, 3)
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
        db.execSQL("CREATE INDEX IF NOT EXISTS index_price_points_productId ON price_points(productId)")
        db.execSQL("CREATE INDEX IF NOT EXISTS index_check_events_productId ON check_events(productId)")
        db.close()

        // v3 -> v4 (no validation here: we only need a real v4 schema to test 4 -> 5).
        val v4 = helper.runMigrationsAndValidate(v5DbName, 4, false, AppDatabase.MIGRATION_3_4)
        v4.close()

        val migrated = helper.runMigrationsAndValidate(v5DbName, 5, true, AppDatabase.MIGRATION_4_5)
        assertEquals(5, migrated.version)

        // snoozedUntil exists, is nullable, and has no default.
        val columns = mutableMapOf<String, String?>()
        migrated.query("PRAGMA table_info(products)").use { cursor ->
            while (cursor.moveToNext()) {
                columns[cursor.getString(1)] = if (cursor.isNull(4)) null else cursor.getString(4)
            }
        }
        assertTrue(columns.containsKey("snoozedUntil"))
        assertNull(columns["snoozedUntil"])

        // Existing rows survived, snoozedUntil is NULL for the old product.
        migrated.query("SELECT url, name, snoozedUntil FROM products WHERE id = 1").use { cursor ->
            assertTrue(cursor.moveToFirst())
            assertEquals("https://www.daraz.com.bd/p", cursor.getString(0))
            assertEquals("Phone", cursor.getString(1))
            assertTrue(cursor.isNull(2))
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
        // Audit N1: the two defaults this pack exists to fix — the recreated
        // alertRiseEnabled default (blocker 1) and the sale_events defaults
        // (blocker 2). Room's own validation would catch a wrong default too,
        // but with a generic schema-mismatch message, not a pinpointed one.
        assertEquals("0", columns["alertRiseEnabled"])
        val saleEventDefaults = mutableMapOf<String, String?>()
        db.query("PRAGMA table_info(sale_events)").use { cursor ->
            while (cursor.moveToNext()) {
                saleEventDefaults[cursor.getString(1)] =
                    if (cursor.isNull(4)) null else cursor.getString(4)
            }
        }
        assertEquals("'Daraz'", saleEventDefaults["shop"])
        assertEquals("1", saleEventDefaults["isBuiltIn"])
        assertEquals("1", saleEventDefaults["enabled"])
    }

    /**
     * Audit finding L4: the offers table is created inside MIGRATION_3_4, so the
     * migration test must assert it explicitly. Checks, against the Offer entity
     * (data/Offer.kt) and the CREATE TABLE in MIGRATION_3_4:
     * 1. columns — names in entity order, types, NOT NULL, defaults;
     * 2. foreign key — productId -> products(id) ON DELETE CASCADE;
     * 3. indexes — index_offers_productId (plain) and
     *    index_offers_productId_url (UNIQUE, columns in order).
     * AUTOINCREMENT on id is not asserted here: PRAGMA table_info does not
     * expose it, and Room's own runMigrationsAndValidate already checks it
     * from the CREATE TABLE sql.
     */
    private fun assertOffersTable(db: SupportSQLiteDatabase) {
        data class Col(val type: String, val notNull: Int, val default: String?, val pk: Int)

        // 1. Columns — LinkedHashMap keeps PRAGMA order, which must be the
        // entity field order (id, productId, shop, url, title, price,
        // currency, lastCheckedAt, source).
        val columns = linkedMapOf<String, Col>()
        db.query("PRAGMA table_info(offers)").use { cursor ->
            while (cursor.moveToNext()) {
                columns[cursor.getString(1)] = Col(
                    type = cursor.getString(2),
                    notNull = cursor.getInt(3),
                    default = if (cursor.isNull(4)) null else cursor.getString(4),
                    pk = cursor.getInt(5),
                )
            }
        }
        assertEquals(
            listOf(
                "id", "productId", "shop", "url", "title",
                "price", "currency", "lastCheckedAt", "source",
            ),
            columns.keys.toList(),
        )
        assertEquals(Col("INTEGER", 1, null, 1), columns["id"])
        assertEquals(Col("INTEGER", 1, null, 0), columns["productId"])
        assertEquals(Col("TEXT", 1, null, 0), columns["shop"])
        assertEquals(Col("TEXT", 1, null, 0), columns["url"])
        assertEquals(Col("TEXT", 1, null, 0), columns["title"])
        assertEquals(Col("REAL", 0, null, 0), columns["price"])
        assertEquals(Col("TEXT", 1, null, 0), columns["currency"])
        assertEquals(Col("INTEGER", 0, null, 0), columns["lastCheckedAt"])
        // The ONLY column with a default — must match Offer.source = "manual".
        // (Do not repeat the sale_events no-defaults mistake, punch-list #2.)
        assertEquals(Col("TEXT", 1, "'manual'", 0), columns["source"])

        // 2. Foreign key — exactly one, productId -> products(id), CASCADE.
        // PRAGMA foreign_key_list columns: id(0), seq(1), table(2), from(3),
        // to(4), on_update(5), on_delete(6), match(7).
        db.query("PRAGMA foreign_key_list(offers)").use { cursor ->
            assertTrue(cursor.moveToFirst())
            assertEquals("products", cursor.getString(2))
            assertEquals("productId", cursor.getString(3))
            assertEquals("id", cursor.getString(4))
            assertEquals("CASCADE", cursor.getString(6))
            assertTrue(!cursor.moveToNext())
        }

        // 3. Indexes — PRAGMA index_list columns: seq(0), name(1), unique(2).
        val indexes = mutableMapOf<String, Int>()
        db.query("PRAGMA index_list(offers)").use { cursor ->
            while (cursor.moveToNext()) {
                indexes[cursor.getString(1)] = cursor.getInt(2)
            }
        }
        assertEquals(0, indexes["index_offers_productId"] ?: -1)
        assertEquals(1, indexes["index_offers_productId_url"] ?: -1)
        assertEquals(listOf("productId"), indexColumns(db, "index_offers_productId"))
        assertEquals(listOf("productId", "url"), indexColumns(db, "index_offers_productId_url"))
    }

    /** Column names of an index, in index order (PRAGMA index_info: seqno(0), cid(1), name(2)). */
    private fun indexColumns(db: SupportSQLiteDatabase, indexName: String): List<String> {
        val cols = mutableListOf<String>()
        db.query("PRAGMA index_info($indexName)").use { cursor ->
            while (cursor.moveToNext()) {
                cols += cursor.getString(2)
            }
        }
        return cols
    }

    /**
     * Behavioural checks on the migrated offers table, using the product
     * inserted in the v3 setup (id = 1):
     * - omitting `source` stores 'manual' (Offer.source default);
     * - an explicit source is stored as given; nullable price stays NULL;
     * - a second row with the same (productId, url) is rejected by the
     *   unique index (OfferDao.linkOffer relies on REPLACE instead);
     * - deleting the product CASCADE-deletes its offers.
     */
    private fun assertOffersBehavior(db: SupportSQLiteDatabase) {
        db.execSQL(
            "INSERT INTO offers (productId, shop, url, title, price, currency, lastCheckedAt, source) " +
                "VALUES (1, 'Daraz', 'https://www.daraz.com.bd/p2', 'Phone 2', 24000.0, '৳', NULL, 'auto')",
        )
        db.execSQL(
            "INSERT INTO offers (productId, shop, url, title, price, currency) " +
                "VALUES (1, 'Star Tech', 'https://www.startech.com.bd/p2', 'Phone 2', NULL, '৳')",
        )
        db.query("SELECT source FROM offers WHERE url = 'https://www.daraz.com.bd/p2'").use { cursor ->
            assertTrue(cursor.moveToFirst())
            assertEquals("auto", cursor.getString(0))
        }
        db.query("SELECT source, price FROM offers WHERE url = 'https://www.startech.com.bd/p2'").use { cursor ->
            assertTrue(cursor.moveToFirst())
            assertEquals("manual", cursor.getString(0))
            assertTrue(cursor.isNull(1)) // price is nullable
        }
        // Unique index: the same (productId, url) pair cannot link twice,
        // even from a different shop.
        try {
            db.execSQL(
                "INSERT INTO offers (productId, shop, url, title, price, currency) " +
                    "VALUES (1, 'Dazzle', 'https://www.daraz.com.bd/p2', 'Phone 2 again', 23000.0, '৳')",
            )
            fail("Duplicate (productId, url) must violate the unique index")
        } catch (e: SQLiteConstraintException) {
            // Expected: index_offers_productId_url rejected the duplicate.
        }
        // CASCADE: deleting the product deletes its offers. Room enables
        // foreign-key enforcement, but state it explicitly so the check
        // does not silently pass with FKs off.
        db.execSQL("PRAGMA foreign_keys = ON")
        db.execSQL("DELETE FROM products WHERE id = 1")
        db.query("SELECT COUNT(*) FROM offers").use { cursor ->
            assertTrue(cursor.moveToFirst())
            assertEquals(0, cursor.getInt(0))
        }
    }
}
