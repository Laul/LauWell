package com.laul.lauwell.core.sync

import com.laul.lauwell.core.data.CareFacilityEntity
import com.laul.lauwell.core.data.CareProviderEntity
import com.laul.lauwell.core.data.DoseTakenEntity
import com.laul.lauwell.core.data.MedicationCourseEntity
import com.laul.lauwell.core.data.MedicationEntity
import com.laul.lauwell.core.data.ProductColumns
import com.laul.lauwell.core.data.RecordEntity
import com.laul.lauwell.core.data.RecordLinkEntity
import com.laul.lauwell.core.data.RecordRows
import com.laul.lauwell.core.data.RecordValueEntity
import com.laul.lauwell.core.data.ResourceColumns
import com.laul.lauwell.core.data.SupplierEntity
import com.laul.lauwell.core.data.ThingColumns
import com.laul.lauwell.core.data.ThingKind
import com.laul.lauwell.core.data.ThingRow
import org.json.JSONArray
import org.json.JSONObject

// The sync API's wire format (backend/api/sync.js): a record with the Room / Postgres column names, times in
// epoch milliseconds, its numbers as { quantity_key: value }, its links as [{ to_id, relation }] and its detail row
// as `detail`. A record pulled without time_set (none should be) counts as timed.

internal fun RecordRows.toWire(): JSONObject = JSONObject()
    .put("id", record.id)
    .put("metric_id", record.metricId)
    .put("shape", record.shape)
    .put("time_utc", record.timeUtc)
    .put("time_set", record.timeSet)
    .put("end_time_utc", record.endTimeUtc ?: JSONObject.NULL)
    .put("zone_offset_s", record.zoneOffsetS ?: JSONObject.NULL)
    .put("source", record.source)
    .put("recorded_at", record.recordedAt)
    .put("edited_at", record.editedAt ?: JSONObject.NULL)
    .put("deleted_at", record.deletedAt ?: JSONObject.NULL)
    .put("note", record.note ?: JSONObject.NULL)
    .put("schema_version", record.schemaVersion)
    .put("values", JSONObject().apply { values.forEach { put(it.quantityKey, it.value) } })
    .put("links", JSONArray(links.map { JSONObject().put("to_id", it.toId).put("relation", it.relation) }))
    .put("detail", detailToWire())

// A record's detail row: { kind: its table, ...its columns but record_id }, null when it has none. A course's doses go
// as a JSON list (Room keeps the text); a dose's scheduled_for as Room's text, "2026-12-06T08:00".

private fun RecordRows.detailToWire(): Any {
    course?.let { c ->
        return JSONObject().put("kind", "medication_course")
            .put("medication_id", c.medicationId)
            .put("repeat", c.repeat)
            .put("days_of_week", c.daysOfWeek.orNull())
            .put("every_days", c.everyDays.orNull())
            .put("doses", JSONArray(c.doses))
            .put("dose_unit", c.doseUnit.orNull())
            .put("take_with", c.takeWith)
            .put("indication", c.indication.orNull())
            .put("reorder_lead_days", c.reorderLeadDays.orNull())
            .put("max_per_day", c.maxPerDay.orNull())
            .put("end_reason", c.endReason.orNull())
    }
    dose?.let { d ->
        return JSONObject().put("kind", "dose_taken")
            .put("course_id", d.courseId)
            .put("medication_id", d.medicationId)
            .put("taken_or_skipped", d.takenOrSkipped)
            .put("scheduled_for", d.scheduledFor.orNull())
            .put("amount", d.amount.orNull())
            .put("unit", d.unit.orNull())
            .put("end_reason", d.endReason.orNull())
    }
    return JSONObject.NULL
}

/** A pulled record's detail row: its course, its dose, or neither (none, or a kind this app doesn't know). */
private fun detailFromWire(id: String, json: JSONObject?): Pair<MedicationCourseEntity?, DoseTakenEntity?> =
    when (json?.optString("kind")) {
        "medication_course" -> MedicationCourseEntity(
            recordId = id,
            medicationId = json.getString("medication_id"),
            repeat = json.getString("repeat"),
            daysOfWeek = json.stringOrNull("days_of_week"),
            everyDays = json.longOrNull("every_days")?.toInt(),
            doses = json.getJSONArray("doses").toString(),
            doseUnit = json.stringOrNull("dose_unit"),
            takeWith = json.getString("take_with"),
            indication = json.stringOrNull("indication"),
            reorderLeadDays = json.longOrNull("reorder_lead_days")?.toInt(),
            endReason = json.stringOrNull("end_reason"),
            maxPerDay = json.longOrNull("max_per_day")?.toInt(),
        ) to null
        "dose_taken" -> null to DoseTakenEntity(
            recordId = id,
            courseId = json.getString("course_id"),
            medicationId = json.getString("medication_id"),
            takenOrSkipped = json.getString("taken_or_skipped"),
            scheduledFor = json.stringOrNull("scheduled_for"),
            amount = if (json.isNull("amount")) null else json.getDouble("amount"),
            unit = json.stringOrNull("unit"),
            endReason = json.stringOrNull("end_reason"),
        )
        else -> null to null
    }

/** A pulled record as rows. Throws [org.json.JSONException] on a malformed one. */
internal fun recordRowsFromWire(json: JSONObject): RecordRows {
    val id = json.getString("id")
    val values = json.optJSONObject("values") ?: JSONObject()
    val links = json.optJSONArray("links") ?: JSONArray()
    // A server from before the details sends none.
    val (course, dose) = detailFromWire(id, json.optJSONObject("detail"))
    return RecordRows(
        record = RecordEntity(
            id = id,
            metricId = json.getString("metric_id"),
            shape = json.getString("shape"),
            timeUtc = json.getLong("time_utc"),
            timeSet = json.optBoolean("time_set", true),
            endTimeUtc = json.longOrNull("end_time_utc"),
            zoneOffsetS = json.longOrNull("zone_offset_s")?.toInt(),
            source = json.getString("source"),
            recordedAt = json.getLong("recorded_at"),
            editedAt = json.longOrNull("edited_at"),
            deletedAt = json.longOrNull("deleted_at"),
            note = if (json.isNull("note")) null else json.getString("note"),
            schemaVersion = json.getInt("schema_version"),
        ),
        values = values.keys().asSequence().map { RecordValueEntity(id, it, values.getDouble(it)) }.toList(),
        links = (0 until links.length()).map {
            val link = links.getJSONObject(it)
            RecordLinkEntity(id, link.getString("to_id"), link.getString("relation"))
        },
        course = course,
        dose = dose,
    )
}

private fun JSONObject.longOrNull(name: String): Long? = if (isNull(name)) null else getLong(name)

// A thing: its table as `kind`, its columns by name (every thing's, then its family's, then its own), times in epoch
// milliseconds, a supplier's supplies as a list of keys (Room keeps them comma-separated, Postgres as text[]).

internal fun ThingRow.toWire(): JSONObject {
    val json = JSONObject().put("kind", kind.table).put("id", id)
    val thing = when (this) {
        is ThingRow.Facility -> entity.thing
        is ThingRow.Provider -> entity.thing
        is ThingRow.Supply -> entity.thing
        is ThingRow.Medicine -> entity.thing
    }
    json.put("name", thing.name)
        .put("note", thing.note.orNull())
        .put("created_at", thing.createdAt)
        .put("edited_at", thing.editedAt.orNull())
        .put("not_used_since", thing.notUsedSince.orNull())
        .put("deleted_at", thing.deletedAt.orNull())
    when (this) {
        is ThingRow.Facility -> json.putResource(entity.resource).put("department", entity.department.orNull())
        is ThingRow.Provider -> json.putResource(entity.resource)
            .put("specialty", entity.specialty.orNull()).put("works_at_id", entity.worksAtId.orNull())
        is ThingRow.Supply -> json.putResource(entity.resource)
            .put("supplies", JSONArray(entity.supplies.split(",").filter { it.isNotBlank() }))
        is ThingRow.Medicine -> json.putProduct(entity.product)
            .put("strength", entity.strength.orNull())
            .put("route", entity.route.orNull())
            .put("active_ingredient", entity.activeIngredient.orNull())
            .put("atc_code", entity.atcCode.orNull())
            .put("pill_shape", entity.pillShape.orNull())
            .put("pill_color", entity.pillColor.orNull())
            .put("source", entity.source)
            .put("looked_up_at", entity.lookedUpAt.orNull())
    }
    return json
}

private fun JSONObject.putResource(resource: ResourceColumns): JSONObject = put("type", resource.type.orNull())
    .put("address", resource.address.orNull())
    .put("phone", resource.phone.orNull())
    .put("website", resource.website.orNull())
    .put("contact_person", resource.contactPerson.orNull())

private fun JSONObject.putProduct(product: ProductColumns): JSONObject = put("brand", product.brand.orNull())
    .put("reference_code", product.referenceCode.orNull())
    .put("form", product.form.orNull())

/** A pulled thing as a row, or null for a kind this app doesn't know. Throws [org.json.JSONException] on a malformed one. */
internal fun thingRowFromWire(json: JSONObject): ThingRow? {
    val kind = ThingKind.fromTable(json.getString("kind")) ?: return null
    val id = json.getString("id")
    val thing = ThingColumns(
        name = json.getString("name"),
        note = json.stringOrNull("note"),
        createdAt = json.getLong("created_at"),
        editedAt = json.longOrNull("edited_at"),
        notUsedSince = json.longOrNull("not_used_since"),
        deletedAt = json.longOrNull("deleted_at"),
    )
    val resource = ResourceColumns(
        type = json.stringOrNull("type"),
        address = json.stringOrNull("address"),
        phone = json.stringOrNull("phone"),
        website = json.stringOrNull("website"),
        contactPerson = json.stringOrNull("contact_person"),
    )
    return when (kind) {
        ThingKind.CareFacility -> ThingRow.Facility(CareFacilityEntity(id, thing, resource, json.stringOrNull("department")))
        ThingKind.CareProvider -> ThingRow.Provider(
            CareProviderEntity(id, thing, resource, json.stringOrNull("specialty"), json.stringOrNull("works_at_id")),
        )
        ThingKind.Supplier -> {
            val supplies = json.optJSONArray("supplies") ?: JSONArray()
            ThingRow.Supply(SupplierEntity(id, thing, resource, (0 until supplies.length()).joinToString(",") { supplies.getString(it) }))
        }
        ThingKind.Medication -> ThingRow.Medicine(
            MedicationEntity(
                id = id,
                thing = thing,
                product = ProductColumns(json.stringOrNull("brand"), json.stringOrNull("reference_code"), json.stringOrNull("form")),
                strength = json.stringOrNull("strength"),
                route = json.stringOrNull("route"),
                activeIngredient = json.stringOrNull("active_ingredient"),
                atcCode = json.stringOrNull("atc_code"),
                pillShape = json.stringOrNull("pill_shape"),
                pillColor = json.stringOrNull("pill_color"),
                source = json.stringOrNull("source") ?: "manual",
                lookedUpAt = json.longOrNull("looked_up_at"),
            ),
        )
    }
}

private fun JSONObject.stringOrNull(name: String): String? = if (isNull(name)) null else getString(name)

private fun Any?.orNull(): Any = this ?: JSONObject.NULL
