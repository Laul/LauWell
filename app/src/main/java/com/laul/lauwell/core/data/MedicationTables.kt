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
import com.laul.lauwell.core.catalog.MetricId
import com.laul.lauwell.core.catalog.StorageShape
import com.laul.lauwell.core.medication.DoseOutcome
import com.laul.lauwell.core.medication.DoseTaken
import com.laul.lauwell.core.medication.EndReason
import com.laul.lauwell.core.medication.MedicationCourse
import com.laul.lauwell.core.medication.Schedule
import com.laul.lauwell.core.medication.ScheduledDose
import com.laul.lauwell.core.medication.TakeWith
import com.laul.lauwell.core.record.RecordId
import com.laul.lauwell.core.record.Source
import com.laul.lauwell.core.thing.Medication
import com.laul.lauwell.core.thing.ThingId
import com.laul.lauwell.core.thing.ThingSource
import kotlinx.coroutines.flow.Flow
import org.json.JSONArray
import org.json.JSONObject
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZoneOffset

// Medication (db-schema/schema-tables.md → 4 and 5; Postgres: backend/db/migrations/0004_medication.sql for the
// catalogue, 0005_medication_details.sql for the details). As the decision "Catalogue + occurrence" asks:
// - `medication`, a Products catalogue: the drug. Synced like the other things (thing_outbox).
// - `medication_course`, the detail table of a course: the course itself is a `record` (metric `medication_course`,
//   an Interval from its first day to the day after its last), this row holds its own fields. It travels with its
//   record ([RecordRows.course]): saved, queued, sent and pulled as one.
// - `dose_taken`, the detail table of a dose taken or skipped: an Event record (metric `medication_dose_taken`) at the
//   take's time, or for a skip at the scheduled time; this row says which course and scheduled dose it answers
//   ([RecordRows.dose]). Same sync as the courses.

@Entity(tableName = "medication")
data class MedicationEntity(
    @PrimaryKey val id: String,
    @Embedded val thing: ThingColumns,
    @Embedded val product: ProductColumns,
    val strength: String? = null,
    val route: String? = null,
    @ColumnInfo(name = "active_ingredient") val activeIngredient: String? = null,
    @ColumnInfo(name = "atc_code") val atcCode: String? = null,
    @ColumnInfo(name = "pill_shape") val pillShape: String? = null,
    @ColumnInfo(name = "pill_color") val pillColor: String? = null,
    /** [ThingSource.key]. */
    @ColumnInfo(defaultValue = "manual") val source: String = ThingSource.Manual.key,
    @ColumnInfo(name = "looked_up_at") val lookedUpAt: Long? = null,
)

/**
 * A course's own fields; [recordId] is its `record`'s id. The schedule: [repeat] (`daily`, `days`, `every`,
 * `as_needed`), [daysOfWeek] for `days` (ISO numbers, Monday 1: "1,3,5"), [everyDays] for `every`, and [doses], one
 * take per scheduled time as JSON (`[{"time":"08:00","amount":1}]`, amount optional; `[]` as needed; `"day":4`, ISO
 * Thursday, for a take on that weekday only). [takeWith] and
 * [endReason] store their enum's key.
 */
@Entity(
    tableName = "medication_course",
    foreignKeys = [
        ForeignKey(RecordEntity::class, ["id"], ["record_id"], onDelete = ForeignKey.CASCADE),
        // A medication is never deleted once a course points at it: no cascade.
        ForeignKey(MedicationEntity::class, ["id"], ["medication_id"]),
    ],
    indices = [Index("medication_id")],
)
data class MedicationCourseEntity(
    @PrimaryKey @ColumnInfo(name = "record_id") val recordId: String,
    @ColumnInfo(name = "medication_id") val medicationId: String,
    val repeat: String,
    @ColumnInfo(name = "days_of_week") val daysOfWeek: String? = null,
    @ColumnInfo(name = "every_days") val everyDays: Int? = null,
    val doses: String,
    @ColumnInfo(name = "dose_unit") val doseUnit: String? = null,
    @ColumnInfo(name = "take_with") val takeWith: String,
    val indication: String? = null,
    @ColumnInfo(name = "reorder_lead_days") val reorderLeadDays: Int? = null,
    @ColumnInfo(name = "end_reason") val endReason: String? = null,
    /** As needed: the most takes a day. Version 10. */
    @ColumnInfo(name = "max_per_day") val maxPerDay: Int? = null,
)

/**
 * A dose taken or skipped; [recordId] is its `record`'s id. [scheduledFor] is the scheduled dose it answers, local
 * date and time as text ("2026-12-06T08:00", sorts as it reads); null for an as-needed take. [takenOrSkipped] stores
 * the [DoseOutcome.key], [endReason] why it was skipped (not asked yet).
 */
@Entity(
    tableName = "dose_taken",
    foreignKeys = [
        ForeignKey(RecordEntity::class, ["id"], ["record_id"], onDelete = ForeignKey.CASCADE),
        ForeignKey(RecordEntity::class, ["id"], ["course_id"], onDelete = ForeignKey.CASCADE),
        ForeignKey(MedicationEntity::class, ["id"], ["medication_id"]),
    ],
    indices = [Index("course_id", "scheduled_for"), Index("medication_id")],
)
data class DoseTakenEntity(
    @PrimaryKey @ColumnInfo(name = "record_id") val recordId: String,
    @ColumnInfo(name = "course_id") val courseId: String,
    @ColumnInfo(name = "medication_id") val medicationId: String,
    @ColumnInfo(name = "taken_or_skipped") val takenOrSkipped: String,
    @ColumnInfo(name = "scheduled_for") val scheduledFor: String? = null,
    val amount: Double? = null,
    val unit: String? = null,
    @ColumnInfo(name = "end_reason") val endReason: String? = null,
)

/** A dose: its record and its own fields. */
data class DoseRows(
    @Embedded val record: RecordEntity,
    @Embedded val dose: DoseTakenEntity,
)

/** The metric id of a dose's record. */
val MedicationDoseMetric = MetricId("medication_dose_taken")

/** A course: its record and its own fields. */
data class CourseRows(
    @Embedded val record: RecordEntity,
    @Embedded val course: MedicationCourseEntity,
)

/** The metric id of a course's record. */
val MedicationCourseMetric = MetricId("medication_course")

/**
 * The medication catalogue and the courses. Lists leave out what was deleted. Courses and doses are written with their
 * record by [RecordDao.save] (its outbox), inside the repository's transaction.
 */
@Dao
abstract class MedicationDao {

    @Query("SELECT * FROM medication WHERE deleted_at IS NULL ORDER BY name COLLATE NOCASE")
    abstract fun medications(): Flow<List<MedicationEntity>>

    @Query("SELECT * FROM medication WHERE id = :id")
    abstract suspend fun medication(id: String): MedicationEntity?

    /** Every course not deleted, newest first. */
    @Query(
        "SELECT * FROM record JOIN medication_course ON medication_course.record_id = record.id " +
            "WHERE record.deleted_at IS NULL ORDER BY record.time_utc DESC",
    )
    abstract fun courses(): Flow<List<CourseRows>>

    @Query(
        "SELECT * FROM record JOIN medication_course ON medication_course.record_id = record.id " +
            "WHERE record.deleted_at IS NULL AND medication_course.medication_id = :medicationId",
    )
    abstract suspend fun coursesOf(medicationId: String): List<CourseRows>

    /**
     * The doses of the local days [fromLocal] to [toLocal] ("2026-12-06T00:00", end excluded): scheduled ones by the
     * dose they answer, as-needed ones by their record's time, [fromUtc] to [toUtc] (epoch ms, end excluded).
     */
    @Query(
        "SELECT * FROM record JOIN dose_taken ON dose_taken.record_id = record.id WHERE record.deleted_at IS NULL AND (" +
            "(dose_taken.scheduled_for >= :fromLocal AND dose_taken.scheduled_for < :toLocal) OR " +
            "(dose_taken.scheduled_for IS NULL AND record.time_utc >= :fromUtc AND record.time_utc < :toUtc))",
    )
    abstract fun doses(fromLocal: String, toLocal: String, fromUtc: Long, toUtc: Long): Flow<List<DoseRows>>

    /** The id of what was recorded for the scheduled dose of [courseId] at [scheduledFor], if anything. */
    @Query(
        "SELECT record.id FROM record JOIN dose_taken ON dose_taken.record_id = record.id " +
            "WHERE record.deleted_at IS NULL AND dose_taken.course_id = :courseId AND dose_taken.scheduled_for = :scheduledFor",
    )
    abstract suspend fun doseFor(courseId: String, scheduledFor: String): String?

    @Query("SELECT recorded_at FROM record WHERE id = :id")
    abstract suspend fun recordedAt(id: String): Long?

    /** The ids of every dose recorded for [medicationId], deleted ones left out. */
    @Query(
        "SELECT record.id FROM record JOIN dose_taken ON dose_taken.record_id = record.id " +
            "WHERE record.deleted_at IS NULL AND dose_taken.medication_id = :medicationId",
    )
    abstract suspend fun doseIdsOf(medicationId: String): List<String>

    /** Marks the medication deleted at [at] (epoch ms), keeping the row so the deletion syncs. */
    @Transaction
    open suspend fun markDeleted(id: String, at: Long) {
        setDeleted(id, at)
        addToOutbox(id, ThingKind.Medication.table)
        bumpOutbox(id)
    }

    @Query("UPDATE medication SET deleted_at = :at, edited_at = :at WHERE id = :id")
    protected abstract suspend fun setDeleted(id: String, at: Long)

    /** Creates or replaces it and queues it for the sync, in one transaction. */
    @Transaction
    open suspend fun save(medication: MedicationEntity) {
        upsert(medication)
        addToOutbox(medication.id, ThingKind.Medication.table)
        bumpOutbox(medication.id)
    }

    @Upsert
    protected abstract suspend fun upsert(medication: MedicationEntity)

    @Query("INSERT OR IGNORE INTO thing_outbox (thing_id, kind, version) VALUES (:id, :kind, 0)")
    protected abstract suspend fun addToOutbox(id: String, kind: String)

    // Two statements, not an UPSERT: Android 8-10 ship SQLite older than 3.24 (as RecordDao's outbox).
    @Query("UPDATE thing_outbox SET version = version + 1, refused = NULL WHERE thing_id = :id")
    protected abstract suspend fun bumpOutbox(id: String)
}

// Conversions ---------------------------------------------------------------------------------------------------

internal fun Medication.toEntity() = MedicationEntity(
    id = id.value,
    thing = thingColumns(this),
    product = productColumns(this),
    strength = strength,
    route = route,
    activeIngredient = activeIngredient,
    atcCode = atcCode,
    pillShape = pillShape,
    pillColor = pillColor,
    source = source.key,
    lookedUpAt = lookedUpAt?.toEpochMilli(),
)

internal fun MedicationEntity.toMedication() = Medication(
    id = ThingId(id),
    name = thing.name,
    strength = strength,
    form = product.form,
    route = route,
    activeIngredient = activeIngredient,
    brand = product.brand,
    referenceCode = product.referenceCode,
    atcCode = atcCode,
    pillShape = pillShape,
    pillColor = pillColor,
    source = ThingSource.fromKey(source),
    lookedUpAt = lookedUpAt?.let(Instant::ofEpochMilli),
    note = thing.note,
    createdAt = Instant.ofEpochMilli(thing.createdAt),
    editedAt = thing.editedAt?.let(Instant::ofEpochMilli),
    notUsedSince = thing.notUsedSince?.let(Instant::ofEpochMilli),
)

/**
 * The record and detail row of [course]: an Interval from 00:00 of its first day to 00:00 of the day after its last
 * (none while ongoing), in [zone], without a time of day. [recordedAt] and [editedAt] as for any entry.
 */
internal fun MedicationCourse.toRows(zone: ZoneId, recordedAt: Instant, editedAt: Instant?): RecordRows {
    val startAt = start.atStartOfDay(zone).toInstant()
    val record = RecordEntity(
        id = id.value,
        metricId = MedicationCourseMetric.value,
        shape = StorageShape.Interval.name,
        timeUtc = startAt.toEpochMilli(),
        timeSet = false,
        endTimeUtc = lastDay?.plusDays(1)?.atStartOfDay(zone)?.toInstant()?.toEpochMilli(),
        zoneOffsetS = zone.rules.getOffset(startAt).totalSeconds,
        source = Source.Manual.key,
        recordedAt = recordedAt.toEpochMilli(),
        editedAt = editedAt?.toEpochMilli(),
        note = note,
        schemaVersion = 1,
    )
    val (repeat, days, every) = when (val s = schedule) {
        is Schedule.Daily -> Triple("daily", null, null)
        is Schedule.OnDays -> Triple("days", s.days.sorted().joinToString(",") { it.value.toString() }, null)
        is Schedule.EveryDays -> Triple("every", null, s.interval)
        Schedule.AsNeeded -> Triple("as_needed", null, null)
    }
    val detail = MedicationCourseEntity(
        recordId = id.value,
        medicationId = medication.value,
        repeat = repeat,
        daysOfWeek = days,
        everyDays = every,
        doses = dosesToJson(schedule.doses),
        doseUnit = doseUnit,
        takeWith = takeWith.key,
        indication = indication,
        reorderLeadDays = reorderLeadDays,
        endReason = endReason?.key,
        maxPerDay = maxPerDay,
    )
    return RecordRows(record, emptyList(), emptyList(), course = detail)
}

/** The course of [rows]; null for one this version can't read (a schedule kind from a later version). */
internal fun CourseRows.toCourse(): MedicationCourse? {
    val offset = ZoneOffset.ofTotalSeconds(record.zoneOffsetS ?: 0)
    val doses = dosesFromJson(course.doses) ?: return null
    val schedule = when (course.repeat) {
        "daily" -> Schedule.Daily(doses)
        "days" -> Schedule.OnDays(
            course.daysOfWeek.orEmpty().split(",").mapNotNull { it.trim().toIntOrNull()?.takeIf { d -> d in 1..7 } }
                .map(DayOfWeek::of).toSet().ifEmpty { return null },
            doses,
        )
        "every" -> Schedule.EveryDays(course.everyDays?.takeIf { it >= 2 } ?: return null, doses)
        "as_needed" -> Schedule.AsNeeded
        else -> return null
    }
    val start = Instant.ofEpochMilli(record.timeUtc).atOffset(offset).toLocalDate()
    return MedicationCourse(
        id = RecordId(record.id),
        medication = ThingId(course.medicationId),
        start = start,
        lastDay = record.endTimeUtc?.let { lastDayBefore(it, offset) }?.let { if (it.isBefore(start)) start else it },
        schedule = schedule,
        doseUnit = course.doseUnit,
        takeWith = TakeWith.fromKey(course.takeWith),
        indication = course.indication,
        reorderLeadDays = course.reorderLeadDays,
        maxPerDay = course.maxPerDay?.takeIf { it > 0 },
        endReason = EndReason.fromKey(course.endReason),
        note = record.note,
    )
}

/**
 * The last day of a course ending at [endUtc], 00:00 of the day after it in the course's zone. Read with the offset of
 * its first day, so a clock change in between moves that midnight by an hour: rounded to the nearest midnight.
 */
private fun lastDayBefore(endUtc: Long, offset: ZoneOffset): LocalDate =
    Instant.ofEpochMilli(endUtc).atOffset(offset).plusHours(12).toLocalDate().minusDays(1)

internal fun dosesToJson(doses: List<ScheduledDose>): String =
    JSONArray(
        doses.sortedWith(compareBy<ScheduledDose> { it.day }.thenBy { it.time }).map { dose ->
            JSONObject().put("time", dose.time.toString()).apply {
                dose.amount?.let { put("amount", it) }
                dose.day?.let { put("day", it.value) }
            }
        },
    ).toString()

/** Null when malformed. */
internal fun dosesFromJson(json: String): List<ScheduledDose>? = runCatching {
    val array = JSONArray(json)
    (0 until array.length()).map { i ->
        val dose = array.getJSONObject(i)
        ScheduledDose(
            LocalTime.parse(dose.getString("time")),
            if (dose.isNull("amount")) null else dose.getDouble("amount"),
            if (dose.isNull("day")) null else java.time.DayOfWeek.of(dose.getInt("day")),
        )
    }
}.getOrNull()

// Doses -----------------------------------------------------------------------------------------------------------

private val LocalMinute = java.time.format.DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm")

/** A local date and time as stored in `scheduled_for`: to the minute, so text order is time order. */
internal fun LocalDateTime.toStored(): String = format(LocalMinute)

/**
 * The record and detail row of [dose]: an Event at its [DoseTaken.time] in [zone], with a time of day. [recordedAt]
 * and [editedAt] as for any entry.
 */
internal fun DoseTaken.toRows(zone: ZoneId, recordedAt: Instant, editedAt: Instant?): RecordRows {
    val at = time.atZone(zone)
    val record = RecordEntity(
        id = id.value,
        metricId = MedicationDoseMetric.value,
        shape = StorageShape.Event.name,
        timeUtc = at.toInstant().toEpochMilli(),
        zoneOffsetS = at.offset.totalSeconds,
        source = Source.Manual.key,
        recordedAt = recordedAt.toEpochMilli(),
        editedAt = editedAt?.toEpochMilli(),
        note = note,
        schemaVersion = 1,
    )
    val detail = DoseTakenEntity(
        recordId = id.value,
        courseId = course.value,
        medicationId = medication.value,
        takenOrSkipped = outcome.key,
        scheduledFor = scheduledFor?.toStored(),
        amount = amount,
        unit = unit,
    )
    return RecordRows(record, emptyList(), emptyList(), dose = detail)
}

/** The dose of [this]; null for one this version can't read. A take's local time is read with its own offset. */
internal fun DoseRows.toDose(): DoseTaken? = runCatching {
    val outcome = DoseOutcome.fromKey(dose.takenOrSkipped) ?: return null
    val local = Instant.ofEpochMilli(record.timeUtc).atOffset(ZoneOffset.ofTotalSeconds(record.zoneOffsetS ?: 0)).toLocalDateTime()
    val scheduledFor = dose.scheduledFor?.let { LocalDateTime.parse(it) }
    DoseTaken(
        id = RecordId(record.id),
        course = RecordId(dose.courseId),
        medication = ThingId(dose.medicationId),
        scheduledFor = scheduledFor,
        outcome = outcome,
        at = if (outcome == DoseOutcome.Taken) local else null,
        amount = dose.amount,
        unit = dose.unit,
        note = record.note,
    )
}.getOrNull()
