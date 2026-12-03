package com.damdrop.app

import androidx.room.Database
import com.damdrop.app.data.AppDatabase
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * JVM-level migration definition checks (no device, no SQLite).
 * Requires the AppDatabase patch in docs/VERIFICATION.md: version 4 + MIGRATION_3_4.
 * The full migrate-and-read-back check is the instrumented MigrationTest.
 */
class MigrationDefinitionTest {

    @Test fun `database version is 4`() {
        val version = AppDatabase::class.java.getAnnotation(Database::class.java)!!.version
        assertEquals(4, version)
    }

    @Test fun `MIGRATION_3_4 runs from version 3 to version 4`() {
        assertEquals(3, AppDatabase.MIGRATION_3_4.startVersion)
        assertEquals(4, AppDatabase.MIGRATION_3_4.endVersion)
    }
}
