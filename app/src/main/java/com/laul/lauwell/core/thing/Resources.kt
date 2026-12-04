package com.laul.lauwell.core.thing

import java.time.Instant

// The Resources family's three kinds (docs/architecture/backend/shared-foundation.md → 1; db-schema/schema-tables.md
// → 4): who and where care comes from. Acts point at them as *who* or *where*: an appointment's provider and
// facility, a pharmacy pickup's supplier, a lab result's lab. Data map rows: Care Provider, Care Facility, Supplier
// (Healthcare Resources).

/** A clinic, hospital, lab, imaging centre…: [type] says which. Labs are care facilities. */
data class CareFacility(
    override val id: ThingId,
    override val name: String,
    override val type: String? = null,
    /** The service within it, e.g. "Gastroenterology". */
    val department: String? = null,
    override val address: String? = null,
    override val phone: String? = null,
    override val website: String? = null,
    override val contactPerson: String? = null,
    override val note: String? = null,
    override val createdAt: Instant,
    override val editedAt: Instant? = null,
    override val notUsedSince: Instant? = null,
) : Resource

/** A clinician (GP, nurse, stoma nurse…: [type]), who may work at a [CareFacility]. */
data class CareProvider(
    override val id: ThingId,
    override val name: String,
    override val type: String? = null,
    val specialty: String? = null,
    /** The facility they work at, if known. */
    val worksAt: ThingId? = null,
    override val address: String? = null,
    override val phone: String? = null,
    override val website: String? = null,
    override val contactPerson: String? = null,
    override val note: String? = null,
    override val createdAt: Instant,
    override val editedAt: Instant? = null,
    override val notUsedSince: Instant? = null,
) : Resource

/** A pharmacy, an ostomy store… ([type]), and what it [supplies]. */
data class Supplier(
    override val id: ThingId,
    override val name: String,
    override val type: String? = null,
    /** Empty when not said. */
    val supplies: Set<Supply> = emptySet(),
    override val address: String? = null,
    override val phone: String? = null,
    override val website: String? = null,
    override val contactPerson: String? = null,
    override val note: String? = null,
    override val createdAt: Instant,
    override val editedAt: Instant? = null,
    override val notUsedSince: Instant? = null,
) : Resource

/** What a supplier supplies. [key] is stored (Room and Postgres): never rename it once shipped. */
enum class Supply(val key: String, val label: String) {
    Medication("medication", "Medication"),
    Ostomy("ostomy", "Ostomy supplies"),
    Device("device", "Devices"),
    ;

    companion object {
        fun fromKey(key: String): Supply? = entries.firstOrNull { it.key == key }
    }
}
