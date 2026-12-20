package com.laul.lauwell.core.medication

import com.laul.lauwell.core.common.AppResult
import com.laul.lauwell.core.reminder.ReminderKind
import com.laul.lauwell.core.record.RecordId
import com.laul.lauwell.core.settings.ReminderPreferences
import com.laul.lauwell.core.thing.Medication
import com.laul.lauwell.core.thing.ThingId
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Clock
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId

// Dose reminders: one per take, only while switched on, gone once recorded; "Taken" records the open doses.
class DoseRemindersTest {

    private val zone: ZoneId = ZoneId.of("America/Montreal")
    private val today = LocalDate.of(2026, 12, 18)
    private var now: LocalDateTime = today.atTime(18, 0)
    private val clock: Clock = object : Clock() {
        override fun getZone(): ZoneId = this@DoseRemindersTest.zone
        override fun withZone(zone: ZoneId?): Clock = this
        override fun instant(): Instant = now.atZone(zone).toInstant()
    }
    private fun instant(time: LocalDateTime): Instant = time.atZone(zone).toInstant()

    private val created = Instant.parse("2026-11-01T12:00:00Z")
    private fun entry(id: String, name: String, vararg hours: Int): MedicationWithCourses {
        val medication = Medication(ThingId(id), name, "300 mg", createdAt = created)
        val course = MedicationCourse(
            RecordId("c$id"), medication.id, today.minusDays(30),
            schedule = Schedule.Daily(hours.map { ScheduledDose(LocalTime.of(it, 0), 1.0) }),
        )
        return MedicationWithCourses(medication, listOf(course))
    }

    private val iron = entry("1", "Iron", 8, 20)
    private val melatonin = entry("2", "Melatonin", 20)

    private inner class Repository : MedicationRepository {
        val doses = MutableStateFlow<List<DoseTaken>>(emptyList())
        private var ids = 0
        override fun newMedicationId() = ThingId("m")
        override fun newCourseId() = RecordId("c")
        override fun medications(): Flow<AppResult<List<MedicationWithCourses>>> = MutableStateFlow(AppResult.Success(listOf(iron, melatonin)))
        override fun start(medication: Medication, course: MedicationCourse) = AppResult.Success(Unit)
        override fun saveMedication(medication: Medication) = AppResult.Success(Unit)
        override fun saveCourse(course: MedicationCourse) = AppResult.Success(Unit)
        override fun end(course: MedicationCourse, lastDay: LocalDate, reason: EndReason) = AppResult.Success(Unit)
        override fun changeDose(course: MedicationCourse, next: MedicationCourse) = AppResult.Success(Unit)
        override fun deleteCourse(id: RecordId) = AppResult.Success(Unit)
        override fun deleteMedication(id: ThingId) = AppResult.Success(Unit)
        override fun newDoseId() = RecordId("d${ids++}")
        override fun days(from: LocalDate, to: LocalDate): Flow<AppResult<List<MedicationDay>>> =
            doses.map { AppResult.Success(planDays(from, to, listOf(iron, melatonin), it)) }
        override fun record(dose: DoseTaken) = AppResult.Success(Unit).also { doses.value = doses.value + dose }
        override fun deleteDose(id: RecordId) = AppResult.Success(Unit)
    }

    private class Preferences(on: Boolean) : ReminderPreferences {
        override val doseReminders = MutableStateFlow(on)
        override suspend fun setDoseReminders(on: Boolean) { doseReminders.value = on }
    }

    private val repository = Repository()
    private val preferences = Preferences(on = true)
    private val reminders = DoseReminders(repository, preferences, clock)

    private val evening = today.atTime(20, 0)

    @Test
    fun `one reminder per take, in the next two days, with the doses due then`() = runBlocking {
        val planned = reminders.planned(instant(now), instant(now).plusSeconds(48 * 3600))
        assertEquals(
            listOf(evening, today.plusDays(1).atTime(8, 0), today.plusDays(1).atTime(20, 0), today.plusDays(2).atTime(8, 0)),
            planned.map { LocalDateTime.ofInstant(it.at, zone) },
        )
        val first = planned.first()
        assertEquals(ReminderKind.MedicationDose, first.kind)
        assertEquals("2026-12-18T20:00", first.key)
        assertEquals("2 medications at 8:00 PM", first.title)
        assertEquals("Iron 300 mg · Melatonin 300 mg", first.text)
        assertEquals(listOf("Taken"), first.actions.map { it.label })
        assertEquals("Iron 300 mg", planned[1].title)
        assertEquals("8:00 AM dose", planned[1].text)
    }

    @Test
    fun `nothing while dose reminders are off`() = runBlocking {
        preferences.doseReminders.value = false
        assertTrue(reminders.planned(instant(now), instant(now).plusSeconds(48 * 3600)).isEmpty())
        now = evening
        assertNull(reminders.current("2026-12-18T20:00", instant(now)))
    }

    @Test
    fun `when it goes off, only the doses still open are shown`() = runBlocking {
        repository.record(DoseTaken(RecordId("x"), iron.courses[0].id, iron.medication.id, evening, DoseOutcome.Taken, evening))
        now = evening
        val shown = reminders.current("2026-12-18T20:00", instant(now))!!
        assertEquals("Melatonin 300 mg", shown.title)

        repository.record(DoseTaken(RecordId("y"), melatonin.courses[0].id, melatonin.medication.id, evening, DoseOutcome.Skipped, null))
        assertNull("all recorded: no reminder", reminders.current("2026-12-18T20:00", instant(now)))
    }

    @Test
    fun `a take is no longer reminded three hours after its time`() = runBlocking {
        now = evening.plusHours(2).plusMinutes(59)
        assertEquals("2 medications at 8:00 PM", reminders.current("2026-12-18T20:00", instant(now))?.title)
        now = evening.plusHours(3)
        assertNull(reminders.current("2026-12-18T20:00", instant(now)))
    }

    @Test
    fun `Taken records the open doses, at the scheduled time inside the window`() = runBlocking {
        now = evening.plusMinutes(20)
        reminders.onAction("2026-12-18T20:00", "taken")
        val recorded = repository.doses.value
        assertEquals(setOf(iron.courses[0].id, melatonin.courses[0].id), recorded.map { it.course }.toSet())
        assertTrue(recorded.all { it.outcome == DoseOutcome.Taken && it.at == evening && it.scheduledFor == evening })
    }

    @Test
    fun `Taken later than the window records the time pressed, and never twice`() = runBlocking {
        now = evening.plusMinutes(95)
        reminders.onAction("2026-12-18T20:00", "taken")
        reminders.onAction("2026-12-18T20:00", "taken")
        val recorded = repository.doses.value
        assertEquals(2, recorded.size)
        assertTrue(recorded.all { it.at == evening.plusMinutes(95) && it.state == DoseState.Late })
    }

    @Test
    fun `the plan follows the switch and recorded doses`() = runBlocking {
        var seen = 0
        val job = CoroutineScope(Dispatchers.Unconfined).launch { reminders.changes.collect { seen++ } }
        repository.record(DoseTaken(RecordId("x"), iron.courses[0].id, iron.medication.id, evening, DoseOutcome.Taken, evening))
        preferences.doseReminders.value = false
        job.cancel()
        assertEquals("on, a dose recorded, off", 3, seen)
    }
}
