package com.nomi.app.data.local

import androidx.room.testing.MigrationTestHelper
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

/** The upgrade every 3.1.0 install goes through, on a real SQLite. */
class NomiMigrationTest {
    @get:Rule
    val helper = MigrationTestHelper(InstrumentationRegistry.getInstrumentation(), NomiDatabase::class.java)

    @Test
    fun version9KeepsItsFoodAndGainsTrips() {
        helper.createDatabase(NAME, 9).use { db ->
            db.execSQL(
                "INSERT INTO foods (id, canonical_name, normalized_name, per_100g_calories_kcal, " +
                    "per_100g_protein_grams, per_100g_carbohydrate_grams, per_100g_fat_grams, " +
                    "created_at_epoch_millis, updated_at_epoch_millis) VALUES (1, 'Skyr', 'skyr', 63, 11, 4, 0.2, 1, 1)",
            )
            db.execSQL(
                "INSERT INTO weight_entries (id, weight_kg, local_date, measured_at_epoch_millis, zone_id, source, " +
                    "created_at_epoch_millis, updated_at_epoch_millis) " +
                    "VALUES (1, 80.5, '2026-08-01', 1, 'Europe/Berlin', 'manual', 1, 1)",
            )
        }
        helper.runMigrationsAndValidate(NAME, 10, true, NomiDatabase.MIGRATION_9_10).use { db ->
            db.query("SELECT canonical_name, country FROM foods").use { cursor ->
                assertTrue(cursor.moveToFirst())
                assertEquals("Skyr", cursor.getString(0))
                assertTrue(cursor.isNull(1))
            }
            db.query("SELECT weight_kg FROM weight_entries").use { cursor ->
                assertTrue(cursor.moveToFirst())
                assertEquals(80.5, cursor.getDouble(0), 0.0)
            }
            db.query("SELECT COUNT(*) FROM trips").use { cursor ->
                assertTrue(cursor.moveToFirst())
                assertEquals(0, cursor.getInt(0))
            }
        }
    }

    private companion object {
        const val NAME = "migration-test.db"
    }
}
