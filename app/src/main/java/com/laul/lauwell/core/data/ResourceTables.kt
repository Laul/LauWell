package com.laul.lauwell.core.data

import androidx.room.ColumnInfo
import androidx.room.Dao
import androidx.room.Embedded
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import androidx.room.Query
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
interface ResourceDao {

    @Query("SELECT * FROM care_facility WHERE deleted_at IS NULL ORDER BY name COLLATE NOCASE")
    fun facilities(): Flow<List<CareFacilityEntity>>

    @Query("SELECT * FROM care_provider WHERE deleted_at IS NULL ORDER BY name COLLATE NOCASE")
    fun providers(): Flow<List<CareProviderEntity>>

    @Query("SELECT * FROM supplier WHERE deleted_at IS NULL ORDER BY name COLLATE NOCASE")
    fun suppliers(): Flow<List<SupplierEntity>>

    @Upsert
    suspend fun save(facility: CareFacilityEntity)

    @Upsert
    suspend fun save(provider: CareProviderEntity)

    @Upsert
    suspend fun save(supplier: SupplierEntity)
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
