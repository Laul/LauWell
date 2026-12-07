package com.laul.lauwell.core.data

import androidx.room.ColumnInfo
import androidx.room.Dao
import androidx.room.Embedded
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Upsert
import com.laul.lauwell.core.thing.CareFacility
import com.laul.lauwell.core.thing.CareProvider
import com.laul.lauwell.core.thing.Supplier
import com.laul.lauwell.core.thing.Supply
import com.laul.lauwell.core.thing.ThingId
import kotlinx.coroutines.flow.Flow
import java.time.Instant

// The Resources catalogues (db-schema/schema-tables.md → 4; Postgres: backend/db/migrations/0003_resources.sql):
// care_facility, care_provider, supplier. Each embeds the columns every thing has and the Resources family's, then
// adds its own. Same column names as Postgres; no user_id (the phone holds one person's data). Typed by the user:
// every schema change needs a migration, and sign-out clears them with the records (RecordDao.clearUserData).
// Synced like the records (EntrySync): each save queues the thing in `thing_outbox`.

@Entity(tableName = "care_facility")
data class CareFacilityEntity(
    @PrimaryKey val id: String,
    @Embedded val thing: ThingColumns,
    @Embedded val resource: ResourceColumns,
    val department: String? = null,
)

/** [worksAtId] points at a [CareFacilityEntity]; facilities are never deleted once used, so no cascade. */
@Entity(
    tableName = "care_provider",
    foreignKeys = [ForeignKey(CareFacilityEntity::class, ["id"], ["works_at_id"])],
    indices = [Index("works_at_id")],
)
data class CareProviderEntity(
    @PrimaryKey val id: String,
    @Embedded val thing: ThingColumns,
    @Embedded val resource: ResourceColumns,
    val specialty: String? = null,
    @ColumnInfo(name = "works_at_id") val worksAtId: String? = null,
)

/** [supplies]: the [Supply] keys, comma-separated ("medication,ostomy"); empty when not said (Postgres: text[]). */
@Entity(tableName = "supplier")
data class SupplierEntity(
    @PrimaryKey val id: String,
    @Embedded val thing: ThingColumns,
    @Embedded val resource: ResourceColumns,
    @ColumnInfo(defaultValue = "") val supplies: String = "",
)

/**
 * The Resources catalogues. Lists leave out what was deleted (created by mistake) and run by name; things
 * not used anymore stay in them, with their tag (pickers filter them: `pickerOptions`).
 */
@Dao
abstract class ResourceDao {

    @Query("SELECT * FROM care_facility WHERE deleted_at IS NULL ORDER BY name COLLATE NOCASE")
    abstract fun facilities(): Flow<List<CareFacilityEntity>>

    @Query("SELECT * FROM care_provider WHERE deleted_at IS NULL ORDER BY name COLLATE NOCASE")
    abstract fun providers(): Flow<List<CareProviderEntity>>

    @Query("SELECT * FROM supplier WHERE deleted_at IS NULL ORDER BY name COLLATE NOCASE")
    abstract fun suppliers(): Flow<List<SupplierEntity>>

    /** Creates or replaces it and queues it for the sync, in one transaction. */
    @Transaction
    open suspend fun save(facility: CareFacilityEntity) {
        upsert(facility)
        enqueue(facility.id, ThingKind.CareFacility)
    }

    @Transaction
    open suspend fun save(provider: CareProviderEntity) {
        upsert(provider)
        enqueue(provider.id, ThingKind.CareProvider)
    }

    @Transaction
    open suspend fun save(supplier: SupplierEntity) {
        upsert(supplier)
        enqueue(supplier.id, ThingKind.Supplier)
    }

    @Upsert
    protected abstract suspend fun upsert(facility: CareFacilityEntity)

    @Upsert
    protected abstract suspend fun upsert(provider: CareProviderEntity)

    @Upsert
    protected abstract suspend fun upsert(supplier: SupplierEntity)

    @Query("INSERT OR IGNORE INTO thing_outbox (thing_id, kind, version) VALUES (:id, :kind, 0)")
    protected abstract suspend fun addToOutbox(id: String, kind: String)

    // Two statements, not an UPSERT: Android 8-10 ship SQLite older than 3.24 (as RecordDao's outbox).
    @Query("UPDATE thing_outbox SET version = version + 1, refused = NULL WHERE thing_id = :id")
    protected abstract suspend fun bumpOutbox(id: String)

    private suspend fun enqueue(id: String, kind: ThingKind) {
        addToOutbox(id, kind.table)
        bumpOutbox(id)
    }
}

/**
 * The thing tables the sync knows, by their table name (the API's `kind`). Order: a provider points at a facility.
 * Products after Resources (MedicationTables).
 */
enum class ThingKind(val table: String) {
    CareFacility("care_facility"),
    CareProvider("care_provider"),
    Supplier("supplier"),
    Medication("medication"),
    ;

    companion object {
        fun fromTable(table: String): ThingKind? = entries.firstOrNull { it.table == table }
    }
}

/**
 * A thing waiting to be sent, like [OutboxEntity] for a record: [version] counts local changes so one made during
 * a push is not lost, [refused] holds the server's reason for a change that will never pass as it is. [kind] is
 * the [ThingKind.table] the thing lives in.
 */
@Entity(tableName = "thing_outbox")
data class ThingOutboxEntity(
    @PrimaryKey @ColumnInfo(name = "thing_id") val thingId: String,
    val kind: String,
    val version: Int,
    val refused: String? = null,
)

/** One row of a thing table, as the sync sends and receives it. */
sealed interface ThingRow {
    val id: String
    val kind: ThingKind

    data class Facility(val entity: CareFacilityEntity) : ThingRow {
        override val id get() = entity.id
        override val kind get() = ThingKind.CareFacility
    }

    data class Provider(val entity: CareProviderEntity) : ThingRow {
        override val id get() = entity.id
        override val kind get() = ThingKind.CareProvider
    }

    data class Supply(val entity: SupplierEntity) : ThingRow {
        override val id get() = entity.id
        override val kind get() = ThingKind.Supplier
    }

    data class Medicine(val entity: MedicationEntity) : ThingRow {
        override val id get() = entity.id
        override val kind get() = ThingKind.Medication
    }
}

internal fun CareFacility.toEntity() = CareFacilityEntity(id.value, thingColumns(this), resourceColumns(this), department)

internal fun CareProvider.toEntity() =
    CareProviderEntity(id.value, thingColumns(this), resourceColumns(this), specialty, worksAt?.value)

internal fun Supplier.toEntity() = SupplierEntity(
    id.value, thingColumns(this), resourceColumns(this),
    supplies = Supply.entries.filter { it in supplies }.joinToString(",") { it.key },
)

internal fun CareFacilityEntity.toFacility() = CareFacility(
    id = ThingId(id),
    name = thing.name,
    type = resource.type,
    department = department,
    address = resource.address,
    phone = resource.phone,
    website = resource.website,
    contactPerson = resource.contactPerson,
    note = thing.note,
    createdAt = Instant.ofEpochMilli(thing.createdAt),
    editedAt = thing.editedAt?.let(Instant::ofEpochMilli),
    notUsedSince = thing.notUsedSince?.let(Instant::ofEpochMilli),
)

internal fun CareProviderEntity.toProvider() = CareProvider(
    id = ThingId(id),
    name = thing.name,
    type = resource.type,
    specialty = specialty,
    worksAt = worksAtId?.let(::ThingId),
    address = resource.address,
    phone = resource.phone,
    website = resource.website,
    contactPerson = resource.contactPerson,
    note = thing.note,
    createdAt = Instant.ofEpochMilli(thing.createdAt),
    editedAt = thing.editedAt?.let(Instant::ofEpochMilli),
    notUsedSince = thing.notUsedSince?.let(Instant::ofEpochMilli),
)

/** An unknown supply key (from a newer app) is skipped, never a crash. */
internal fun SupplierEntity.toSupplier() = Supplier(
    id = ThingId(id),
    name = thing.name,
    type = resource.type,
    supplies = supplies.split(",").mapNotNull { Supply.fromKey(it.trim()) }.toSet(),
    address = resource.address,
    phone = resource.phone,
    website = resource.website,
    contactPerson = resource.contactPerson,
    note = thing.note,
    createdAt = Instant.ofEpochMilli(thing.createdAt),
    editedAt = thing.editedAt?.let(Instant::ofEpochMilli),
    notUsedSince = thing.notUsedSince?.let(Instant::ofEpochMilli),
)
