package com.laul.lauwell.core.medication

import com.laul.lauwell.core.record.RecordId
import com.laul.lauwell.core.thing.Medication
import com.laul.lauwell.core.thing.ThingId
import java.time.Duration
import java.time.LocalDate
import java.time.LocalDateTime

// Doses (data map rows: Medication Dose Scheduled, computed; Medication Dose Taken or Skipped, an Event). A scheduled
// dose is never stored: each day's are computed from the courses ([planDays]). What happened is a [DoseTaken], one per
// scheduled dose at most, or any number for an as-needed medication. The on-time rule is here, shared by the screens
// (core.ui.components.Dose) and the counts (decision "Medication screens", 2026-12-05).

/** How a scheduled dose went. */
enum class DoseState {
    /** Taken within [DoseWindow] of its scheduled time: teal, filled. */
    OnTime,

    /** Taken more than [DoseWindow] from its scheduled time, either way: amber, filled. */
    Late,

    /** Skipped on purpose: red outline. */
    Skipped,

    /** Not recorded yet: grey outline. */
    NotTaken,
}

/** How far from the scheduled time a take still counts as on time, either way. */
val DoseWindow: Duration = Duration.ofHours(1)

/** Whether [at] is within [DoseWindow] of [scheduled]: then the check alone records the dose, at its scheduled time. */
fun isInDoseWindow(scheduled: LocalDateTime, at: LocalDateTime): Boolean =
    Duration.between(scheduled, at).abs() <= DoseWindow

/** A take at [takenAt] of the dose scheduled at [scheduled]: on time inside the window, late outside it. */
fun doseTiming(scheduled: LocalDateTime, takenAt: LocalDateTime): DoseState =
    if (isInDoseWindow(scheduled, takenAt)) DoseState.OnTime else DoseState.Late

/** Taken or skipped. [key] is stored (`taken_or_skipped`): never rename it once shipped. */
enum class DoseOutcome(val key: String) {
    Taken("taken"),
    Skipped("skipped"),
    ;

    companion object {
        fun fromKey(key: String): DoseOutcome? = entries.firstOrNull { it.key == key }
    }
}

/**
 * What happened to a dose of [course]: taken at [at], or skipped. [scheduledFor] is the scheduled dose it answers
 * (local date and time); null for an as-needed take. Recorded "as scheduled", [at] is [scheduledFor]; "now" or
 * "another time", the real time, which may make it late. A skip has no reason yet (task notes, 2026-12-05).
 *
 * @param amount how much was taken, in [unit]; null when it was the planned amount or not said.
 */
data class DoseTaken(
    val id: RecordId,
    val course: RecordId,
    val medication: ThingId,
    val scheduledFor: LocalDateTime?,
    val outcome: DoseOutcome,
    val at: LocalDateTime?,
    val amount: Double? = null,
    val unit: String? = null,
    val note: String? = null,
) {
    init {
        require(outcome == DoseOutcome.Skipped || at != null) { "a take has a time" }
        require(outcome == DoseOutcome.Taken || scheduledFor != null) { "only a scheduled dose can be skipped" }
        require(amount == null || amount > 0) { "an amount is more than 0" }
    }

    /** When it happened: the take's time, or for a skip the scheduled time it answers. */
    val time: LocalDateTime get() = at ?: scheduledFor!!

    /** Its state against [scheduledFor]; an as-needed take is always on time. */
    val state: DoseState
        get() = when {
            outcome == DoseOutcome.Skipped -> DoseState.Skipped
            scheduledFor == null -> DoseState.OnTime
            else -> doseTiming(scheduledFor, at!!)
        }
}

/** One scheduled dose of a day: [medication]'s [course] at [scheduledFor], and what was recorded for it, if anything. */
data class DoseSlot(
    val medication: Medication,
    val course: MedicationCourse,
    val scheduledFor: LocalDateTime,
    /** The planned amount, in the course's unit; null when not said. */
    val amount: Double?,
    val taken: DoseTaken?,
) {
    val state: DoseState get() = taken?.state ?: DoseState.NotTaken

    /**
     * Still to take at [now]: nothing recorded and its window not over. Once over, it is missed (grey on History,
     * check, clock and three dots there); it can still be recorded.
     */
    fun isOpen(now: LocalDateTime): Boolean = taken == null && !now.isAfter(scheduledFor.plus(DoseWindow))
}

/** An as-needed medication on a day: its course and the takes logged that day. */
data class AsNeededDay(val medication: Medication, val course: MedicationCourse, val takes: List<DoseTaken>)

/** A day of medication: the scheduled doses by time, then by name, and the as-needed ones. */
data class MedicationDay(val date: LocalDate, val slots: List<DoseSlot>, val asNeeded: List<AsNeededDay>) {
    /** Scheduled doses taken, on time or late: "2 of 5 taken today". */
    val takenCount: Int get() = slots.count { it.taken?.outcome == DoseOutcome.Taken }

    /** The next doses to take at [now]: every open one at the earliest open time (Today's card: up to 4). */
    fun next(now: LocalDateTime): List<DoseSlot> {
        val open = slots.filter { it.isOpen(now) }
        val first = open.minOfOrNull { it.scheduledFor } ?: return emptyList()
        return open.filter { it.scheduledFor == first }
    }

    /** Every scheduled dose recorded, taken or skipped: the day's dot is drawn. */
    val isComplete: Boolean get() = slots.isNotEmpty() && slots.all { it.taken != null }
}

/**
 * The days [from] to [to] (included) of [medications]: for each day, every course that covers it and is due that day
 * gives one slot per scheduled time, matched with [doses] by course and scheduled time; as-needed courses list that
 * day's takes. A dose whose course or slot no longer exists (a schedule changed afterwards) stays in History through
 * its record, not here.
 */
fun planDays(
    from: LocalDate,
    to: LocalDate,
    medications: List<MedicationWithCourses>,
    doses: List<DoseTaken>,
): List<MedicationDay> {
    val bySlot = doses.filter { it.scheduledFor != null }.associateBy { it.course to it.scheduledFor }
    val asNeededTakes = doses.filter { it.scheduledFor == null }.groupBy { it.course }
    return generateSequence(from) { it.plusDays(1) }.takeWhile { !it.isAfter(to) }.map { day ->
        val slots = mutableListOf<DoseSlot>()
        val asNeeded = mutableListOf<AsNeededDay>()
        for (entry in medications) {
            for (course in entry.courses.filter { it.covers(day) }) {
                if (course.schedule == Schedule.AsNeeded) {
                    val takes = asNeededTakes[course.id].orEmpty().filter { it.time.toLocalDate() == day }.sortedBy { it.time }
                    asNeeded += AsNeededDay(entry.medication, course, takes)
                } else if (course.schedule.isDue(day, course.start)) {
                    course.schedule.dosesOn(day).forEach { dose ->
                        val at = day.atTime(dose.time)
                        slots += DoseSlot(entry.medication, course, at, dose.amount, bySlot[course.id to at])
                    }
                }
            }
        }
        MedicationDay(
            day,
            slots.sortedWith(compareBy<DoseSlot> { it.scheduledFor }.thenBy { it.medication.name.lowercase() }),
            asNeeded.sortedBy { it.medication.name.lowercase() },
        )
    }.toList()
}
