package com.laul.lauwell.feature.medications

import com.laul.lauwell.core.common.AppResult
import com.laul.lauwell.core.common.dayClockTime
import com.laul.lauwell.core.medication.DoseOutcome
import com.laul.lauwell.core.medication.DoseTaken
import com.laul.lauwell.core.medication.EndReason
import com.laul.lauwell.core.medication.MedicationCourse
import com.laul.lauwell.core.medication.MedicationDay
import com.laul.lauwell.core.medication.MedicationRepository
import com.laul.lauwell.core.medication.MedicationWithCourses
import com.laul.lauwell.core.medication.Schedule
import com.laul.lauwell.core.medication.ScheduledDose
import com.laul.lauwell.core.medication.planDays
import com.laul.lauwell.core.record.RecordId
import com.laul.lauwell.core.thing.Medication
import com.laul.lauwell.core.thing.ThingId
import com.laul.lauwell.core.ui.components.DoseChoice
import com.laul.lauwell.core.ui.components.sheetFirstDay
import com.laul.lauwell.core.ui.components.takenText
import androidx.test.ext.junit.runners.AndroidJUnit4
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.time.Clock
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneOffset

// History's days (newest first, as-needed takes among the scheduled doses), its counts, when the dose control shows,
// Reset, and the time a take recorded on another day shows. Robolectric for the view model's main thread.
@RunWith(AndroidJUnit4::class)
class MedicationHistoryTest {

    private val today = LocalDate.of(2026, 12, 5) // a Saturday
    private val created = Instant.parse("2026-11-01T12:00:00Z")

    private fun entry(id: String, name: String, vararg hours: Int, start: LocalDate = today.minusDays(30)): MedicationWithCourses {
        val medication = Medication(ThingId(id), name, "1 mg", createdAt = created)
        val schedule = if (hours.isEmpty()) Schedule.AsNeeded else Schedule.Daily(hours.map { ScheduledDose(LocalTime.of(it, 0), 1.0) })
        return MedicationWithCourses(medication, listOf(MedicationCourse(RecordId("c$id"), medication.id, start, schedule = schedule)))
    }

    private val iron = entry("1", "Iron", 8, 20)
    private val melatonin = entry("2", "Melatonin", 20)
    private val paracetamol = entry("3", "Paracetamol")

    private fun at(hour: Int, minute: Int = 0, day: LocalDate = today): LocalDateTime = day.atTime(hour, minute)

    private fun taken(entry: MedicationWithCourses, scheduled: LocalDateTime?, at: LocalDateTime?, outcome: DoseOutcome = DoseOutcome.Taken) =
        DoseTaken(RecordId("d${entry.medication.id.value}$scheduled$at"), entry.courses[0].id, entry.medication.id, scheduled, outcome, at)

    private fun history(vararg doses: DoseTaken, from: LocalDate = today.minusDays(2), to: LocalDate = today) =
        historyDays(planDays(from, to, listOf(iron, melatonin, paracetamol), doses.toList()), today)

    @Test
    fun `days come newest first, each by time with as-needed takes in between`() {
        val days = history(taken(paracetamol, null, at(14, 10)))
        assertEquals(listOf(today, today.minusDays(1), today.minusDays(2)), days.map { it.date })
        val names = days[0].rows.map { it.medication.name to it.time.toLocalTime() }
        assertEquals(
            listOf("Iron" to LocalTime.of(8, 0), "Paracetamol" to LocalTime.of(14, 10), "Iron" to LocalTime.of(20, 0), "Melatonin" to LocalTime.of(20, 0)),
            names,
        )
    }

    @Test
    fun `a scheduled dose comes before an as-needed take at the same minute`() {
        val rows = history(taken(paracetamol, null, at(20))).first().rows
        assertEquals(listOf("Iron", "Iron", "Melatonin", "Paracetamol"), rows.map { it.medication.name })
        assertTrue(rows.last() is HistoryRow.AsNeeded)
    }

    @Test
    fun `days after today and days with nothing are left out`() {
        val late = entry("4", "Late start", 9, start = today.minusDays(1))
        val days = historyDays(planDays(today.minusDays(3), today.plusDays(2), listOf(late), emptyList()), today)
        assertEquals(listOf(today, today.minusDays(1)), days.map { it.date })
    }

    @Test
    fun `the count line counts scheduled doses on time and late`() {
        val day = history(
            taken(iron, at(8), at(8, 30)),
            taken(iron, at(20), at(21, 30)),
            taken(melatonin, at(20), null, DoseOutcome.Skipped),
            taken(paracetamol, null, at(12)),
        ).first()
        assertEquals(1, day.onTime)
        assertEquals(1, day.late)
        assertTrue(day.hasScheduled)
    }

    @Test
    fun `the control shows once a dose's window opens, and stays once recorded`() {
        val slots = planDays(today, today, listOf(iron), emptyList()).single().slots
        val evening = slots.last()
        assertFalse(canRecord(evening, at(18, 59)))
        assertTrue(canRecord(evening, at(19)))
        assertTrue(canRecord(slots.first(), at(21)))
        val recorded = planDays(today, today, listOf(iron), listOf(taken(iron, at(8), at(8)))).single().slots.first()
        assertTrue(canRecord(recorded, at(21)))
    }

    @Test
    fun `the clock shows on today's doses only`() {
        val yesterday = planDays(today.minusDays(1), today.minusDays(1), listOf(iron), emptyList()).single().slots.last()
        val tonight = planDays(today, today, listOf(iron), emptyList()).single().slots.last()
        assertFalse(canRecordNow(yesterday, at(0, 30)))
        assertTrue(canRecordNow(tonight, at(20, 15)))
    }

    @Test
    fun `Reset deletes the recording, the other choices replace it`() {
        val skipped = taken(iron, at(8), null, DoseOutcome.Skipped)
        val slot = planDays(today, today, listOf(iron), listOf(skipped)).single().slots.first()
        val repository = Recorder()
        val viewModel = MedicationHistoryViewModel(repository, Clock.fixed(Instant.parse("2026-12-05T21:00:00Z"), ZoneOffset.UTC))
        viewModel.record(slot, DoseChoice.Reset)
        assertEquals(listOf(skipped.id), repository.deleted)
        assertTrue(repository.recorded.isEmpty())
        viewModel.record(slot, DoseChoice.AsScheduled)
        assertEquals(at(8), repository.recorded.single().at)
        assertNull(doseFor(slot, DoseChoice.Reset, RecordId("x")))
        // Reset on a dose not recorded does nothing.
        viewModel.record(planDays(today, today, listOf(iron), emptyList()).single().slots.first(), DoseChoice.Reset)
        assertEquals(1, repository.deleted.size)
    }

    /** Keeps what History writes. */
    private class Recorder : MedicationRepository {
        val recorded = mutableListOf<DoseTaken>()
        val deleted = mutableListOf<RecordId>()
        override fun newMedicationId() = ThingId("m")
        override fun newCourseId() = RecordId("c")
        override fun medications(): Flow<AppResult<List<MedicationWithCourses>>> = emptyFlow()
        override fun start(medication: Medication, course: MedicationCourse) = AppResult.Success(Unit)
        override fun saveMedication(medication: Medication) = AppResult.Success(Unit)
        override fun saveCourse(course: MedicationCourse) = AppResult.Success(Unit)
        override fun end(course: MedicationCourse, lastDay: LocalDate, reason: EndReason) = AppResult.Success(Unit)
        override fun changeDose(course: MedicationCourse, next: MedicationCourse) = AppResult.Success(Unit)
        override fun deleteCourse(id: RecordId) = AppResult.Success(Unit)
        override fun deleteMedication(id: ThingId) = AppResult.Success(Unit)
        override fun newDoseId() = RecordId("new")
        override fun days(from: LocalDate, to: LocalDate): Flow<AppResult<List<MedicationDay>>> = emptyFlow()
        override fun record(dose: DoseTaken) = AppResult.Success(Unit).also { recorded += dose }
        override fun deleteDose(id: RecordId) = AppResult.Success(Unit).also { deleted += id }
    }

    @Test
    fun `a take on another day shows its weekday, the same day only the time`() {
        assertEquals("9:20 AM", taken(iron, at(8), at(9, 20)).takenText())
        assertEquals("Sun 10:15 AM", taken(iron, at(20), at(10, 15, today.plusDays(1))).takenText())
        assertNull(taken(iron, at(20), null, DoseOutcome.Skipped).takenText())
        assertEquals("Sat 8:00 PM", dayClockTime(at(20)))
    }

    @Test
    fun `a dose logged days later keeps its scheduled time and is late`() {
        val slot = planDays(today.minusDays(2), today.minusDays(2), listOf(iron), emptyList()).single().slots.last()
        val dose = takenAt(slot, at(10, 15), RecordId("x"))
        assertEquals(at(20, day = today.minusDays(2)), dose.scheduledFor)
        assertEquals(com.laul.lauwell.core.medication.DoseState.Late, dose.state)
    }

    @Test
    fun `the week strip starts on Monday, the time sheet goes back 90 days or to the day before the dose`() {
        assertEquals(LocalDate.of(2026, 11, 30), weekStart(today))
        assertEquals(LocalDate.of(2026, 11, 30), weekStart(LocalDate.of(2026, 11, 30)))
        assertEquals(today.minusDays(90), sheetFirstDay(at(8), today))
        val old = today.minusDays(120)
        assertEquals(old.minusDays(1), sheetFirstDay(old.atTime(8, 0), today))
    }
}
