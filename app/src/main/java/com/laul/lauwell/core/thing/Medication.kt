package com.laul.lauwell.core.thing

import java.time.Instant

// The first kind of the Products family (docs/architecture/backend/shared-foundation.md → 1; db-schema/schema-tables.md
// → 4): the drug itself, a catalogue entry, never an event. Only facts that are always true of it; how much, when and for
// how long live on its courses (core.medication.MedicationCourse). Data map row: Medication (Treatments).

/**
 * A medication or a supplement, typed by hand or filled from Health Canada's Drug Product Database ([source]).
 * [name] is the drug ("Pantoprazole"), [strength] its amount as written ("40 mg", "875 mg / 125 mg"): a drug with
 * several active ingredients is not split. The look ([pillShape], [pillColor]) is how the user described the pill,
 * keys of `core.ui.components.MedicationForm` / `PillColor`; both null draws the medication icon.
 *
 * @param referenceCode the DIN (Health Canada's drug identification number), when known.
 * @param atcCode the WHO ATC code (A02BC02); the drug class is derived from it, never stored.
 */
data class Medication(
    override val id: ThingId,
    override val name: String,
    val strength: String? = null,
    override val form: String? = null,
    val route: String? = null,
    val activeIngredient: String? = null,
    override val brand: String? = null,
    override val referenceCode: String? = null,
    val atcCode: String? = null,
    val pillShape: String? = null,
    val pillColor: String? = null,
    val source: ThingSource = ThingSource.Manual,
    /** When the facts were read from [source]; null when typed by hand. */
    val lookedUpAt: Instant? = null,
    override val note: String? = null,
    override val createdAt: Instant,
    override val editedAt: Instant? = null,
    override val notUsedSince: Instant? = null,
) : Product {
    /** "Pantoprazole 40 mg", as lists show it. */
    val label: String get() = listOfNotNull(name, strength?.takeIf { it.isNotBlank() }).joinToString(" ")
}

/** Where a thing's facts came from. [key] is stored (Room and Postgres): never rename it once shipped. */
enum class ThingSource(val key: String) {
    /** Typed by the user. */
    Manual("manual"),

    /** Filled from a reference list (Health Canada's Drug Product Database for a medication). */
    Lookup("lookup"),
    ;

    companion object {
        fun fromKey(key: String): ThingSource = entries.firstOrNull { it.key == key } ?: Manual
    }
}
