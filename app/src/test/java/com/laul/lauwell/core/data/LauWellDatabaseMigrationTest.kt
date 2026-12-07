package com.laul.lauwell.core.data

import androidx.room.testing.MigrationTestHelper
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

// Each migration, run on a database built from the exported schema of the version before
// (app/schemas). Room then checks the result matches the new version's schema exactly.
@RunWith(AndroidJUnit4::class)
class LauWellDatabaseMigrationTest {

    @get:Rule
    val helper = MigrationTestHelper(InstrumentationRegistry.getInstrumentation(), LauWellDatabase::class.java)

    @Test
    fun `2 to 3 adds the record tables and keeps the cache`() {
        helper.createDatabase(DB, 2).use { db ->
            db.execSQL("INSERT INTO sync_state (metric, changesToken, syncedAt, withHistory) VALUES ('heart_rate', 'token', 1, 1)")
        }
        helper.runMigrationsAndValidate(DB, 3, true).use { db ->
            db.query("SELECT changesToken FROM sync_state WHERE metric = 'heart_rate'").use {
                it.moveToFirst()
                assertEquals("token", it.getString(0))
            }
            db.query("SELECT count(*) FROM record").use {
                it.moveToFirst()
                assertEquals(0, it.getInt(0))
            }
        }
    }

    @Test
    fun `3 to 4 adds the sync tables and keeps the records`() {
        helper.createDatabase(DB, 3).use { db ->
            db.execSQL(
                "INSERT INTO record (id, metric_id, shape, time_utc, source, recorded_at, schema_version) " +
                    "VALUES ('r1', 'mood', 'Measurement', 1, 'manual', 1, 1)",
            )
        }
        helper.runMigrationsAndValidate(DB, 4, true).use { db ->
            db.query("SELECT count(*) FROM record").use {
                it.moveToFirst()
                assertEquals(1, it.getInt(0))
            }
            db.query("SELECT count(*) FROM outbox").use {
                it.moveToFirst()
                assertEquals(0, it.getInt(0))
            }
        }
    }

    @Test
    fun `4 to 5 adds the last sync time and keeps the cursor`() {
        helper.createDatabase(DB, 4).use { db ->
            db.execSQL("INSERT INTO sync_cursor (name, uid, change_seq) VALUES ('record', 'alice', 14)")
        }
        helper.runMigrationsAndValidate(DB, 5, true).use { db ->
            db.query("SELECT change_seq, synced_at FROM sync_cursor WHERE name = 'record'").use {
                it.moveToFirst()
                assertEquals(14, it.getInt(0))
                assertEquals(true, it.isNull(1))
            }
        }
    }

    @Test
    fun `5 to 6 adds time_set, true on the records already there`() {
        helper.createDatabase(DB, 5).use { db ->
            db.execSQL(
                "INSERT INTO record (id, metric_id, shape, time_utc, source, recorded_at, schema_version) " +
                    "VALUES ('r1', 'mood', 'Measurement', 1, 'manual', 1, 1)",
            )
        }
        helper.runMigrationsAndValidate(DB, 6, true).use { db ->
            db.query("SELECT time_set FROM record WHERE id = 'r1'").use {
                it.moveToFirst()
                assertEquals(1, it.getInt(0))
            }
        }
    }

    @Test
    fun `6 to 7 adds the Resources catalogues and keeps the records`() {
        helper.createDatabase(DB, 6).use { db ->
            db.execSQL(
                "INSERT INTO record (id, metric_id, shape, time_utc, source, recorded_at, schema_version) " +
                    "VALUES ('r1', 'mood', 'Measurement', 1, 'manual', 1, 1)",
            )
        }
        helper.runMigrationsAndValidate(DB, 7, true).use { db ->
            db.query("SELECT count(*) FROM record").use {
                it.moveToFirst()
                assertEquals(1, it.getInt(0))
            }
            db.query("SELECT (SELECT count(*) FROM care_facility) + (SELECT count(*) FROM care_provider) + (SELECT count(*) FROM supplier)").use {
                it.moveToFirst()
                assertEquals(0, it.getInt(0))
            }
        }
    }

    @Test
    fun `7 to 8 adds the things outbox and queues the things already typed, facilities first`() {
        helper.createDatabase(DB, 7).use { db ->
            db.execSQL("INSERT INTO supplier (id, name, created_at, supplies) VALUES ('s1', 'Pharmaprix', 1, 'medication')")
            db.execSQL("INSERT INTO care_facility (id, name, created_at) VALUES ('f1', 'CHUM', 1)")
            db.execSQL("INSERT INTO care_provider (id, name, created_at, works_at_id) VALUES ('p1', 'Dr Tremblay', 1, 'f1')")
        }
        helper.runMigrationsAndValidate(DB, 8, true, LauWellDatabase_AutoMigration_7_8_Impl()).use { db ->
            db.query("SELECT thing_id, kind, version, refused FROM thing_outbox ORDER BY rowid").use {
                val rows = generateSequence { if (it.moveToNext()) listOf(it.getString(0), it.getString(1), it.getInt(2), it.isNull(3)) else null }.toList()
                assertEquals(
                    listOf(listOf("f1", "care_facility", 0, true), listOf("p1", "care_provider", 0, true), listOf("s1", "supplier", 0, true)),
                    rows,
                )
            }
        }
    }

    @Test
    fun `8 to 9 adds medication and its courses, and keeps what was there`() {
        helper.createDatabase(DB, 8).use { db ->
            db.execSQL("INSERT INTO supplier (id, name, created_at, supplies) VALUES ('s1', 'Pharmaprix', 1, 'medication')")
        }
        helper.runMigrationsAndValidate(DB, 9, true).use { db ->
            db.execSQL("INSERT INTO medication (id, name, created_at) VALUES ('m1', 'Iron', 1)")
            db.query("SELECT source FROM medication").use {
                it.moveToFirst()
                assertEquals("manual", it.getString(0))
            }
            db.query("SELECT count(*) FROM supplier").use {
                it.moveToFirst()
                assertEquals(1, it.getInt(0))
            }
        }
    }

    @Test
    fun `9 to 10 adds the doses and a course's most a day, and keeps the courses`() {
        helper.createDatabase(DB, 9).use { db ->
            db.execSQL("INSERT INTO medication (id, name, created_at) VALUES ('m1', 'Iron', 1)")
            db.execSQL("INSERT INTO record (id, metric_id, shape, time_utc, source, recorded_at, schema_version) VALUES ('c1', 'medication_course', 'Interval', 1, 'manual', 1, 1)")
            db.execSQL("INSERT INTO medication_course (record_id, medication_id, repeat, doses, take_with) VALUES ('c1', 'm1', 'daily', '[]', 'any_time')")
        }
        helper.runMigrationsAndValidate(DB, 10, true).use { db ->
            db.query("SELECT max_per_day FROM medication_course").use {
                it.moveToFirst()
                assertTrue(it.isNull(0))
            }
            db.execSQL("INSERT INTO record (id, metric_id, shape, time_utc, source, recorded_at, schema_version) VALUES ('d1', 'medication_dose_taken', 'Event', 2, 'manual', 2, 1)")
            db.execSQL("INSERT INTO dose_taken (record_id, course_id, medication_id, taken_or_skipped, scheduled_for) VALUES ('d1', 'c1', 'm1', 'taken', '2026-12-06T08:00')")
        }
    }

    private companion object {
        const val DB = "migration-test.db"
    }
}
