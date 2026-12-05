package com.damdrop.app

import com.damdrop.app.data.AppDatabase
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * JVM-level migration definition checks (no device, no SQLite).
 * Requires the AppDatabase patch in docs/VERIFICATION.md: version 4 + MIGRATION_3_4.
 * The full migrate-and-read-back check is the instrumented MigrationTest.
 */
class MigrationDefinitionTest {

    // NOTE: the database-version assertion lives in the instrumented
    // MigrationTest (assertEquals(4, migrated.version) after
    // runMigrationsAndValidate). It cannot live here: the @Database
    // annotation is not retained on the compiled AppDatabase class
    // (javap shows only kotlin.Metadata in RuntimeVisibleAnnotations),
    // so getAnnotation and declaredAnnotations both come up empty in
    // the JVM unit-test runtime and no reflection can read the version.

    @Test fun `MIGRATION_3_4 runs from version 3 to version 4`() {
        assertEquals(3, AppDatabase.MIGRATION_3_4.startVersion)
        assertEquals(4, AppDatabase.MIGRATION_3_4.endVersion)
    }

    @Test fun `MIGRATION_4_5 runs from version 4 to version 5`() {
        assertEquals(4, AppDatabase.MIGRATION_4_5.startVersion)
        assertEquals(5, AppDatabase.MIGRATION_4_5.endVersion)
    }
}
