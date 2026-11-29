package com.laul.lauwell.core.data

import androidx.room.AutoMigration
import androidx.room.Database
import androidx.room.RoomDatabase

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
 * 6 adds `record.time_set` (existing rows had a real time: 1).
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
    ],
    version = 6,
    exportSchema = true,
    autoMigrations = [
        AutoMigration(from = 2, to = 3), AutoMigration(from = 3, to = 4), AutoMigration(from = 4, to = 5),
        AutoMigration(from = 5, to = 6),
    ],
)
abstract class LauWellDatabase : RoomDatabase() {
    abstract fun healthCacheDao(): HealthCacheDao

    abstract fun recordDao(): RecordDao
}
