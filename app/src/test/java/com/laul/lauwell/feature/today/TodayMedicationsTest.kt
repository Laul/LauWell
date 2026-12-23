package com.laul.lauwell.feature.today

import com.laul.lauwell.core.medication.DoseOutcome
import com.laul.lauwell.core.medication.DoseState
import com.laul.lauwell.core.medication.DoseTaken
import com.laul.lauwell.core.medication.MedicationCourse
import com.laul.lauwell.core.medication.MedicationWithCourses
import com.laul.lauwell.core.medication.Schedule
import com.laul.lauwell.core.medication.ScheduledDose
import com.laul.lauwell.core.medication.planDays
import com.laul.lauwell.core.record.RecordId
import com.laul.lauwell.core.thing.Medication
import com.laul.lauwell.core.thing.ThingId
import com.laul.lauwell.core.ui.components.DoseChoice
import com.laul.lauwell.feature.medications.doseFor
import com.laul.lauwell.feature.medications.takenAt
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime

// Which take Today's Medications section shows, and what each record choice writes.
class TodayMedicationsTest {

    private val today = LocalDate.of(2026, 12, 2)
    private val created = Instant.parse("2026-11-01T12:00:00Z")

    private fun entry(id: String, name: String, vararg hours: Int): MedicationWithCourses {
        val medication = Medication(ThingId(id), name, "1 mg", createdAt = created)
        val course = MedicationCourse(
            RecordId("c$id"), medication.id, today.minusDays(30),
            schedule = Schedule.Daily(hours.map { ScheduledDose(LocalTime.of(it, 0), 1.0) }),
        )
        return MedicationWithCourses(medication, listOf(course))
    }

    private val iron = entry("1", "Iron", 8, 20)
    private val melatonin = entry("2", "Melatonin", 20)

    private fun at(hour: Int, minute: Int = 0, day: LocalDate = today): LocalDateTime = day.atTime(hour, minute)

    private fun taken(entry: MedicationWithCourses, scheduled: LocalDateTime, at: LocalDateTime? = scheduled, outcome: DoseOutcome = DoseOutcome.Taken) =
        DoseTaken(RecordId("d${entry.medication.id.value}${scheduled.hour}"), entry.courses[0].id, entry.medication.id, scheduled, outcome, at)

    private fun take(now: LocalDateTime, vararg doses: DoseTaken, medications: List<MedicationWithCourses> = listOf(iron, melatonin)) =
        todayTake(planDays(today, today.plusDays(1), medications, doses.toList()), now)

    @Test
    fun `the earliest open take is shown, with every dose due then`() {
        val shown = take(at(7))!!
        assertEquals(at(8), shown.time)
        assertEquals(listOf("Iron"), shown.slots.map { it.medication.name })
        assertFalse(shown.done)

        val evening = take(at(19), taken(iron, at(8)))!!
        assertEquals(at(20), evening.time)
        assertEquals(listOf("Iron", "Melatonin"), evening.slots.map { it.medication.name })
    }

    @Test
    fun `a recorded dose stays on its row while the take still has one open`() {
        val shown = take(at(20, 10), taken(iron, at(8)), taken(iron, at(20)))!!
        assertEquals(at(20), shown.time)
        assertEquals(listOf(DoseState.OnTime, DoseState.NotTaken), shown.slots.map { it.state })
    }

    @Test
    fun `once a take is all recorded it says so and gives tomorrow's first take`() {
        val shown = take(at(21), taken(iron, at(8)), taken(iron, at(20)), taken(melatonin, at(20), outcome = DoseOutcome.Skipped, at = null))!!
        assertEquals(at(20), shown.time)
        assertTrue(shown.done)
        assertEquals(at(8, day = today.plusDays(1)), shown.next)
        assertEquals("This evening's take is done", takeDoneText(shown.time!!))
    }

    @Test
    fun `a take shows from an hour before its time, the one done until then`() {
        val early = take(at(6, 59))!!
        assertNull(early.time)
        assertTrue(early.slots.isEmpty())
        assertEquals(at(8), early.next)

        val morningDone = take(at(18, 59), taken(iron, at(8)))!!
        assertEquals(at(8), morningDone.time)
        assertTrue(morningDone.done)
        assertEquals(at(20), morningDone.next)

        assertEquals(at(20), take(at(19), taken(iron, at(8)))!!.time)
    }

    @Test
    fun `a take recorded early is done at once`() {
        val shown = take(at(7, 30), taken(iron, at(8), at = at(7, 30)))!!
        assertEquals(at(8), shown.time)
        assertTrue(shown.done)
    }

    @Test
    fun `a take partly recorded stays until the next one's hour, the missed dose still to record`() {
        val shown = take(at(21, 12), taken(iron, at(8)), taken(iron, at(20)))!!
        assertEquals(at(20), shown.time)
        assertFalse(shown.done)
        assertEquals(listOf(DoseState.OnTime, DoseState.NotTaken), shown.slots.map { it.state })
        assertEquals(at(8, day = today.plusDays(1)), shown.next)
    }

    @Test
    fun `a missed take is left to History, only the next take is given`() {
        val shown = take(at(21, 12))!!
        assertNull(shown.time)
        assertTrue(shown.slots.isEmpty())
        assertFalse(shown.done)
        assertEquals(at(8, day = today.plusDays(1)), shown.next)
    }

    @Test
    fun `no medication hides the section, one starting tomorrow gives its first take`() {
        assertNull(take(at(9), medications = emptyList()))
        val tomorrow = take(at(7), medications = listOf(MedicationWithCourses(iron.medication, listOf(iron.courses[0].copy(start = today.plusDays(1))))))!!
        assertTrue(tomorrow.slots.isEmpty())
        assertEquals(at(8, day = today.plusDays(1)), tomorrow.next)
    }

    @Test
    fun `each choice writes its recording`() {
        val slot = take(at(20, 30))!!.slots.first()
        val id = RecordId("new")
        assertEquals(at(20), doseFor(slot, DoseChoice.AsScheduled, id)!!.at)
        val now = doseFor(slot, DoseChoice.Now(at(21, 35).plusSeconds(42)), id)!!
        assertEquals(at(21, 35), now.at)
        assertEquals(DoseState.Late, now.state)
        val skip = doseFor(slot, DoseChoice.Skip, id)!!
        assertEquals(DoseOutcome.Skipped, skip.outcome)
        assertNull(skip.at)
        assertNull(doseFor(slot, DoseChoice.AnotherTime, id))
        assertEquals(DoseState.OnTime, takenAt(slot, at(20, 45), id).state)
        assertEquals(slot.course.id, skip.course)
        assertEquals(at(20), skip.scheduledFor)
    }

    @Test
    fun `a card's second line gives the amount, its unit and the scheduled time`() {
        val slot = take(at(19))!!.slots.first { it.medication.name == "Melatonin" }
        val time = "{${com.laul.lauwell.core.common.clockTime(LocalTime.of(20, 0))}}"
        // No unit on the course nor a form on the medication: "dose".
        assertEquals("{1} dose · $time", doseLine(slot))
        assertEquals("{1} tablet · $time", doseLine(slot.copy(medication = slot.medication.copy(form = "Tablet, film coated"))))
        assertEquals("{2} tablets · $time", doseLine(slot.copy(amount = 2.0, course = slot.course.copy(doseUnit = "tablet"))))
        assertEquals("{0.5} tablet · $time", doseLine(slot.copy(amount = 0.5, course = slot.course.copy(doseUnit = "tablet"))))
        assertEquals("{2} patches · $time", doseLine(slot.copy(amount = 2.0, course = slot.course.copy(doseUnit = "patch"))))
        assertEquals("{5} mL · $time", doseLine(slot.copy(amount = 5.0, course = slot.course.copy(doseUnit = "mL"))))
        assertEquals(time, doseLine(slot.copy(amount = null)))
    }
}
