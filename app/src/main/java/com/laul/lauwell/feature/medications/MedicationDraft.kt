package com.laul.lauwell.feature.medications

import com.laul.lauwell.core.medication.MedicationCourse
import com.laul.lauwell.core.medication.Schedule
import com.laul.lauwell.core.medication.ScheduledDose
import com.laul.lauwell.core.medication.TakeWith
import com.laul.lauwell.core.record.RecordId
import com.laul.lauwell.core.thing.Medication
import com.laul.lauwell.core.thing.ThingId
import com.laul.lauwell.core.ui.components.PillColor
import com.laul.lauwell.core.ui.components.PillShape
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime

/** "Repeats" in the add flow (design board 11). */
enum class Repeat(val label: String) {
    Daily("Daily"),
    Days("Days"),
    Every("Every X"),
    AsNeeded("As needed"),
}

/**
 * What the add flow holds (design boards 10 to 12), from step 1 to "Add medication". Every field but the name and,
 * scheduled, one time is optional. [medication] is the catalogue entry it starts from, null for a new one.
 *
 * @param forDays how long the course lasts, its first day included; null: no end ("Ends · Never").
 */
data class MedicationDraft(
    val medication: Medication? = null,
    val name: String = "",
    val strength: String = "",
    val form: String = "",
    val repeat: Repeat = Repeat.Daily,
    val days: Set<DayOfWeek> = emptySet(),
    val everyDays: Int = 2,
    val doses: List<ScheduledDose> = listOf(ScheduledDose(LocalTime.of(8, 0), 1.0)),
    val maxPerDay: Int? = null,
    val takeWith: TakeWith = TakeWith.AnyTime,
    val shape: PillShape? = null,
    val color: PillColor? = null,
    val start: LocalDate,
    val forDays: Int? = null,
    val indication: String = "",
    val note: String? = null,
) {
    /** Step 1 is done: a name. */
    val hasMedication: Boolean get() = name.isNotBlank()

    /** Step 2 is done: as needed, or one time at least, and for "Days" one day at least. */
    val hasSchedule: Boolean
        get() = when (repeat) {
            Repeat.AsNeeded -> true
            Repeat.Days -> days.isNotEmpty() && doses.isNotEmpty()
            else -> doses.isNotEmpty()
        }

    val schedule: Schedule
        get() {
            val sorted = doses.sortedBy { it.time }
            return when (repeat) {
                Repeat.Daily -> Schedule.Daily(sorted)
                Repeat.Days -> Schedule.OnDays(days, sorted)
                Repeat.Every -> Schedule.EveryDays(everyDays, sorted)
                Repeat.AsNeeded -> Schedule.AsNeeded
            }
        }

    /** "Pantoprazole 40 mg". */
    val label: String get() = listOf(name.trim(), strength.trim()).filter { it.isNotEmpty() }.joinToString(" ")

    /** The last day, from [start] and [forDays]. */
    val lastDay: LocalDate? get() = forDays?.let { start.plusDays(it - 1L) }

    /** The next time to offer for "+ Add a time": 4 hours after the last one, or 8:00 AM. */
    fun nextTime(): LocalTime = doses.maxOfOrNull { it.time }?.let { last ->
        if (last.hour >= 20) LocalTime.of(8, 0) else last.plusHours(4)
    } ?: LocalTime.of(8, 0)

    /** The medication to save: [medication] edited, or a new one with [id] created at [now]. */
    fun toMedication(id: ThingId, now: Instant): Medication {
        val base = medication ?: Medication(id = id, name = "", createdAt = now)
        return base.copy(
            name = name.trim(),
            strength = strength.trim().ifEmpty { null },
            form = form.trim().ifEmpty { null },
            pillShape = shape?.key,
            pillColor = color?.key,
        )
    }

    /** The course to save, [id] pointing at [medicationId]; the dose unit comes from the form. */
    fun toCourse(id: RecordId, medicationId: ThingId, previous: MedicationCourse? = null): MedicationCourse = MedicationCourse(
        id = id,
        medication = medicationId,
        start = start,
        lastDay = lastDay,
        schedule = schedule,
        doseUnit = unitFor(form) ?: previous?.doseUnit,
        takeWith = takeWith,
        indication = indication.trim().ifEmpty { null },
        reorderLeadDays = previous?.reorderLeadDays,
        maxPerDay = if (repeat == Repeat.AsNeeded) maxPerDay else null,
        endReason = null,
        note = note,
    )

    companion object {
        /** A draft from [medication] and the [course] it follows (editing, a dose change, taking it again), from [start]. */
        fun from(medication: Medication, course: MedicationCourse?, start: LocalDate, keepEnd: Boolean): MedicationDraft {
            val schedule = course?.schedule
            return MedicationDraft(
                medication = medication,
                name = medication.name,
                strength = medication.strength.orEmpty(),
                form = medication.form.orEmpty(),
                repeat = when (schedule) {
                    is Schedule.OnDays -> Repeat.Days
                    is Schedule.EveryDays -> Repeat.Every
                    Schedule.AsNeeded -> Repeat.AsNeeded
                    else -> Repeat.Daily
                },
                days = (schedule as? Schedule.OnDays)?.days.orEmpty(),
                everyDays = (schedule as? Schedule.EveryDays)?.interval ?: 2,
                doses = schedule?.doses?.takeIf { it.isNotEmpty() } ?: listOf(ScheduledDose(LocalTime.of(8, 0), 1.0)),
                maxPerDay = course?.maxPerDay,
                takeWith = course?.takeWith ?: TakeWith.AnyTime,
                shape = PillShape.fromKey(medication.pillShape),
                color = PillColor.fromKey(medication.pillColor),
                start = start,
                forDays = if (keepEnd) course?.lastDay?.let { (it.toEpochDay() - start.toEpochDay() + 1).toInt().coerceAtLeast(1) } else null,
                indication = course?.indication.orEmpty(),
                note = if (keepEnd) course?.note else null,
            )
        }
    }
}

/** The smallest step of an amount per take: half a tablet. */
const val AmountStep = 0.5
