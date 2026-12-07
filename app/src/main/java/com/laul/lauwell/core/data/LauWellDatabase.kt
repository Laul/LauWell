package com.laul.lauwell.core.data

import androidx.room.AutoMigration
import androidx.room.Database
import androidx.room.RoomDatabase
import androidx.room.migration.AutoMigrationSpec
import androidx.sqlite.db.SupportSQLiteDatabase

/**
 * Single Room database for the app, shared across feature modules: one physical database, so
 * cross-module queries and a single migration story stay possible.
 *
 * Holds two kinds of tables:
 * - the Health Connect cache ([HealthCacheDao]), which can be rebuilt from Health Connect;
 * - what you log ([RecordDao]), which cannot: the only copy until it reaches Postgres.
 *
 * So every version change comes with a migration (`AppContainer` no longer drops the database), tested
 * in `LauWellDatabaseMigrationTest` against the exported schemas in `app/schemas`. A change to a cache
 * table may still drop and recreate that table in its migration; never a user table.
 *
 * Versions: 1-2 the cache only (dropped on upgrade, nothing typed in it); 3 adds `record`,
 * `record_value`, `record_link`; 4 adds the sync's `outbox` and `sync_cursor`; 5 adds `sync_cursor.synced_at`;
 * 6 adds `record.time_set` (existing rows had a real time: 1); 7 adds the Resources catalogues (`care_facility`,
 * `care_provider`, `supplier`); 8 adds `thing_outbox`, the things already there queued in it; 9 adds `medication`
 * and `medication_course`; 10 adds `dose_taken` and `medication_course.max_per_day`.
 */
@Database(
    entities = [
        DailySummaryValueEntity::class,
        SyncStateEntity::class,
        RecordEntity::class,
        RecordValueEntity::class,
        RecordLinkEntity::class,
        OutboxEntity::class,
        SyncCursorEntity::class,
        CareFacilityEntity::class,
        CareProviderEntity::class,
        SupplierEntity::class,
        ThingOutboxEntity::class,
        MedicationEntity::class,
        MedicationCourseEntity::class,
        DoseTakenEntity::class,
    ],
    version = 10,
    exportSchema = true,
    autoMigrations = [
        AutoMigration(from = 2, to = 3), AutoMigration(from = 3, to = 4), AutoMigration(from = 4, to = 5),
        AutoMigration(from = 5, to = 6), AutoMigration(from = 6, to = 7),
        AutoMigration(from = 7, to = 8, spec = LauWellDatabase.QueueExistingThings::class),
        AutoMigration(from = 8, to = 9), AutoMigration(from = 9, to = 10),
    ],
)
abstract class LauWellDatabase : RoomDatabase() {
    abstract fun healthCacheDao(): HealthCacheDao

    abstract fun recordDao(): RecordDao

    abstract fun resourceDao(): ResourceDao

    abstract fun medicationDao(): MedicationDao

    /**
     * 7 to 8: the things typed before the catalogues synced were never sent; queue them, facilities first. The tables
     * of version 8, named here: a kind added later has no table yet at this step.
     */
    class QueueExistingThings : AutoMigrationSpec {
        override fun onPostMigrate(db: SupportSQLiteDatabase) {
            listOf("care_facility", "care_provider", "supplier").forEach { table ->
                db.execSQL("INSERT INTO thing_outbox (thing_id, kind, version) SELECT id, '$table', 0 FROM $table")
            }
        }
    }
}
