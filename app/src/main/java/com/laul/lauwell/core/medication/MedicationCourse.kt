package com.laul.lauwell.core.medication

import com.laul.lauwell.core.record.RecordId
import com.laul.lauwell.core.thing.Medication
import com.laul.lauwell.core.thing.ThingId
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalTime
import java.time.temporal.ChronoUnit

// What I take now (data map row: Medication Course, an Interval): which medication, how much each time, at what times
// or as needed, why, and why it stopped. Needs no prescription, so supplements and OTC drugs fit. A dose change ends one
// course and starts the next, so the history stays readable (Notion: Medication Tracking Approach). Stored as a
// `record` (its first and last day) plus a `medication_course` detail row (core.data.MedicationTables).

/**
 * One course of a [medication]: from [start] to [lastDay] included, or ongoing while [lastDay] is null.
 *
 * @param doseUnit what an amount counts: tablet, capsule, mL, puff, mg…; null when not said.
 * @param indication why you take it ("Reflux"), free text until conditions exist.
 * @param reorderLeadDays how many days before running out to be told to reorder; null for no alert.
 * @param maxPerDay as needed: the most takes a day ("Up to 4 a day"); null when not said.
 * @param endReason why it stopped; set with [lastDay].
 */
data class MedicationCourse(
    val id: RecordId,
    val medication: ThingId,
    val start: LocalDate,
    val lastDay: LocalDate? = null,
    val schedule: Schedule,
    val doseUnit: String? = null,
    val takeWith: TakeWith = TakeWith.AnyTime,
    val indication: String? = null,
    val reorderLeadDays: Int? = null,
    val maxPerDay: Int? = null,
    val endReason: EndReason? = null,
    val note: String? = null,
) {
    init {
        require(lastDay == null || !lastDay.isBefore(start)) { "a course ends on or after its first day" }
        require(maxPerDay == null || maxPerDay > 0) { "at least one a day" }
    }

    /** Taken on [day]: inside the course. Whether a dose is due that day is [Schedule.isDue]. */
    fun covers(day: LocalDate): Boolean = !day.isBefore(start) && (lastDay == null || !day.isAfter(lastDay))

    /** Still taken on [today]: started, not ended before it. A course starting later is not ongoing yet. */
    fun isOngoing(today: LocalDate): Boolean = lastDay == null || !lastDay.isBefore(today)
}

/** A medication with its courses, newest first: what Care › Medications lists. */
data class MedicationWithCourses(val medication: Medication, val courses: List<MedicationCourse>) {
    /** The course taken on [today], or the next one to start; null when every course has ended. */
    fun current(today: LocalDate): MedicationCourse? = courses.filter { it.isOngoing(today) }.minByOrNull { it.start }

    /** The courses that ended before [today]: "Earlier" on the detail screen. */
    fun earlier(today: LocalDate): List<MedicationCourse> = courses.filterNot { it.isOngoing(today) }
}

/**
 * When the doses are due (decision of 2026-11-08: a structured, Timing-style schedule, not text). Design step 2/3:
 * Repeats Daily / Days / Every X / As needed, then one time and amount per take.
 */
sealed interface Schedule {
    /** The takes of a day it is due, by time; empty when as needed. */
    val doses: List<ScheduledDose>

    /** Whether doses are due on [day] of a course that started on [start]. As needed: never scheduled. */
    fun isDue(day: LocalDate, start: LocalDate): Boolean

    /** The takes of [day] when it is due: those for every day, and those set for its weekday ("On each…"). */
    fun dosesOn(day: LocalDate): List<ScheduledDose> = doses.filter { it.day == null || it.day == day.dayOfWeek }

    data class Daily(override val doses: List<ScheduledDose>) : Schedule {
        override fun isDue(day: LocalDate, start: LocalDate) = true
    }

    /**
     * On [days] of the week only (Mon, Wed, Fri). A take with a [ScheduledDose.day] is for that day only (design flow A
     * v3, "On each…": Monday 8:00 AM, Thursday 8:00 PM), one without is for each of [days].
     */
    data class OnDays(val days: Set<DayOfWeek>, override val doses: List<ScheduledDose>) : Schedule {
        init {
            require(days.isNotEmpty()) { "at least one day" }
            require(doses.all { it.day == null || it.day in days }) { "a take's day is one of the days" }
        }

        /** Whether each day has its own takes. */
        val perDay: Boolean get() = doses.any { it.day != null }

        override fun isDue(day: LocalDate, start: LocalDate) = day.dayOfWeek in days
    }

    /** Every [interval] days, counted from the course's first day (every 2 days: day 1, 3, 5…). */
    data class EveryDays(val interval: Int, override val doses: List<ScheduledDose>) : Schedule {
        init {
            require(interval >= 2) { "every 2 days or more; every day is Daily" }
        }

        override fun isDue(day: LocalDate, start: LocalDate) =
            !day.isBefore(start) && ChronoUnit.DAYS.between(start, day) % interval == 0L
    }

    /** Taken when needed (PRN): no scheduled dose, each take logged as it happens. */
    data object AsNeeded : Schedule {
        override val doses: List<ScheduledDose> = emptyList()

        override fun isDue(day: LocalDate, start: LocalDate) = false
    }
}

/**
 * One take of a scheduled day: at local [time], [amount] of the course's unit (1 tablet), null when not said. [day]:
 * only on that weekday ("On each…" with a time per day); null: on every day the schedule is due.
 */
data class ScheduledDose(val time: LocalTime, val amount: Double? = null, val day: DayOfWeek? = null) {
    init {
        require(amount == null || amount > 0) { "an amount is more than 0" }
    }
}

/** "Take it" in the add flow. [key] is stored: never rename it once shipped. */
enum class TakeWith(val key: String, val label: String) {
    AnyTime("any_time", "Any time"),
    WithFood("with_food", "With food"),
    BeforeFood("before_food", "Before food"),
    AfterFood("after_food", "After food"),
    BeforeBed("before_bed", "Before bed"),
    ;

    companion object {
        fun fromKey(key: String?): TakeWith = entries.firstOrNull { it.key == key } ?: AnyTime
    }
}

/**
 * Why a course stopped (the "End …?" sheet, design board 8). The column is `end_reason`, the name also used for a
 * skipped dose's reason (decision of 2026-11-08). [key] is stored: never rename it once shipped.
 */
enum class EndReason(val key: String, val label: String) {
    Finished("finished", "Finished"),
    DoctorStopped("doctor_stopped", "Doctor stopped it"),
    SideEffects("side_effects", "Side effects"),

    /** The next course, with the new dose, starts the day after. */
    DoseChanged("dose_changed", "Dose changed"),
    Other("other", "Other"),
    ;

    companion object {
        fun fromKey(key: String?): EndReason? = entries.firstOrNull { it.key == key }
    }
}
