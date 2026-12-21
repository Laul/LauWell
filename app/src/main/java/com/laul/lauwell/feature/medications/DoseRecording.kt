package com.laul.lauwell.feature.medications

import com.laul.lauwell.core.medication.DoseOutcome
import com.laul.lauwell.core.medication.DoseSlot
import com.laul.lauwell.core.medication.DoseTaken
import com.laul.lauwell.core.medication.MedicationRepository
import com.laul.lauwell.core.record.RecordId
import com.laul.lauwell.core.ui.components.DoseChoice
import java.time.LocalDateTime
import java.time.temporal.ChronoUnit

// What a line of the record menu writes, the same on Today and in History (decision "Recording a dose", 2026-12-19).

/**
 * What [choice] records for [slot], as a new recording with [id] (the repository keeps an earlier one's id), or null
 * for [DoseChoice.AnotherTime], which asks for the day and time first ([takenAt]), and for [DoseChoice.Reset], which
 * deletes the recording instead. Times are kept to the minute.
 */
fun doseFor(slot: DoseSlot, choice: DoseChoice, id: RecordId): DoseTaken? = when (choice) {
    DoseChoice.AsScheduled -> takenAt(slot, slot.scheduledFor, id)
    is DoseChoice.Now -> takenAt(slot, choice.at, id)
    DoseChoice.AnotherTime, DoseChoice.Reset -> null
    DoseChoice.Skip -> DoseTaken(id, slot.course.id, slot.medication.id, slot.scheduledFor, DoseOutcome.Skipped, at = null)
}

/**
 * Writes [choice] for [slot], Today and History alike: a new recording replaces any earlier one; [DoseChoice.Reset]
 * deletes it (nothing to do on a dose not recorded); [DoseChoice.AnotherTime] writes nothing (the caller opens the
 * sheet, then [takenAt]).
 */
fun MedicationRepository.recordChoice(slot: DoseSlot, choice: DoseChoice) {
    if (choice == DoseChoice.Reset) {
        slot.taken?.let { deleteDose(it.id) }
        return
    }
    doseFor(slot, choice, newDoseId())?.let(::record)
}

/** [slot] taken at [at]: on time inside the window, late outside it ([DoseTaken.state]), whatever the day. */
fun takenAt(slot: DoseSlot, at: LocalDateTime, id: RecordId): DoseTaken =
    DoseTaken(id, slot.course.id, slot.medication.id, slot.scheduledFor, DoseOutcome.Taken, at.truncatedTo(ChronoUnit.MINUTES))
