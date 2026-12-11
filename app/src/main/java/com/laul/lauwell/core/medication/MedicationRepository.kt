package com.laul.lauwell.core.medication

import com.laul.lauwell.core.common.AppResult
import com.laul.lauwell.core.record.RecordId
import com.laul.lauwell.core.thing.Medication
import com.laul.lauwell.core.thing.ThingId
import kotlinx.coroutines.flow.Flow
import java.time.LocalDate

/**
 * The medications you take and their courses (Care › Medications). Writes return at once: they land on the phone
 * and reach Postgres with the sync. A medication is never deleted: when its last course ends it gets the "Not used
 * anymore" tag, and starting it again clears the tag, so its history stays in one place. Implementation:
 * `RoomMedicationRepository` (core.data).
 */
interface MedicationRepository {

    fun newMedicationId(): ThingId

    fun newCourseId(): RecordId

    /** Every medication, by name, with its courses (newest first), live; empty while signed out. */
    fun medications(): Flow<AppResult<List<MedicationWithCourses>>>

    /**
     * Starts [course] of [medication]: a new medication, or one already in the list (edited, or taken again: its
     * "Not used anymore" tag goes). [course] must point at [medication].
     */
    fun start(medication: Medication, course: MedicationCourse): AppResult<Unit>

    /** Saves the medication's facts (name, strength, look…). */
    fun saveMedication(medication: Medication): AppResult<Unit>

    /** Saves a correction to [course] (a wrong time, a typo); a dose change is [changeDose] instead. */
    fun saveCourse(course: MedicationCourse): AppResult<Unit>

    /**
     * Ends [course] on [lastDay] (included) for [reason]. When no other course of the medication goes on after it,
     * the medication gets the "Not used anymore" tag, since the day after [lastDay].
     */
    fun end(course: MedicationCourse, lastDay: LocalDate, reason: EndReason): AppResult<Unit>

    /**
     * A new dose or new times: [course] ends the day before [next] starts ([EndReason.DoseChanged]), and [next]
     * starts; the screens start it tomorrow. Both point at the same medication.
     */
    fun changeDose(course: MedicationCourse, next: MedicationCourse): AppResult<Unit>

    /** Deletes a course entered by mistake; its record stays as a tombstone so the deletion syncs. */
    fun deleteCourse(id: RecordId): AppResult<Unit>

    /**
     * Deletes the medication for good: it, every course of it and every dose logged for it leave the lists, History
     * and Today, on every device. The rows stay as tombstones so the deletion syncs.
     */
    fun deleteMedication(id: ThingId): AppResult<Unit>

    fun newDoseId(): RecordId

    /**
     * The days [from] to [to] (included), each with its scheduled doses and what was recorded for them, and its
     * as-needed takes ([planDays]); live, empty while signed out.
     */
    fun days(from: LocalDate, to: LocalDate): Flow<AppResult<List<MedicationDay>>>

    /**
     * Records [dose]. A scheduled dose holds one recording: when one is already there, [dose] replaces it (the
     * other's id is kept). An as-needed take is added.
     */
    fun record(dose: DoseTaken): AppResult<Unit>

    /** Deletes a recording (undo); the scheduled dose is open again, or missed once its window is over. */
    fun deleteDose(id: RecordId): AppResult<Unit>
}
