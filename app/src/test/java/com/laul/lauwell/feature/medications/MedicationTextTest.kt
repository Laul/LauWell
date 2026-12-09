package com.laul.lauwell.feature.medications

import com.laul.lauwell.core.medication.DoseOutcome
import com.laul.lauwell.core.medication.DoseTaken
import com.laul.lauwell.core.medication.EndReason
import com.laul.lauwell.core.medication.MedicationCourse
import com.laul.lauwell.core.medication.MedicationWithCourses
import com.laul.lauwell.core.medication.Schedule
import com.laul.lauwell.core.medication.ScheduledDose
import com.laul.lauwell.core.medication.planDays
import com.laul.lauwell.core.record.RecordId
import com.laul.lauwell.core.thing.Medication
import com.laul.lauwell.core.thing.ThingId
import com.laul.lauwell.feature.care.medicationsCard
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime

class MedicationTextTest {

    private val today = LocalDate.of(2026, 12, 5)
    private val created = Instant.parse("2026-11-01T12:00:00Z")

    private fun med(id: String, name: String, strength: String? = null) = Medication(ThingId(id), name, strength, createdAt = created)

    private fun course(id: String, medication: Medication, schedule: Schedule, start: LocalDate = today.minusDays(10)) =
        MedicationCourse(RecordId(id), medication.id, start, schedule = schedule)

    private fun at(vararg hours: Int, amount: Double? = 1.0) = hours.map { ScheduledDose(LocalTime.of(it, 0), amount) }

    @Test
    fun `a list row says the times then how often, or the most a day as needed`() {
        val iron = med("m1", "Iron")
        assertEquals("{8:00 AM} · {2:00 PM} · {8:00 PM} · daily", scheduleLine(course("c", iron, Schedule.Daily(at(8, 14, 20)))))
        assertEquals("{8:00 PM} · Mon · Thu", scheduleLine(course("c", iron, Schedule.OnDays(setOf(DayOfWeek.THURSDAY, DayOfWeek.MONDAY), at(20)))))
        assertEquals("{8:00 AM} · every {3} days", scheduleLine(course("c", iron, Schedule.EveryDays(3, at(8)))))
        assertEquals("Up to {4} a day", scheduleLine(course("c", iron, Schedule.AsNeeded).copy(maxPerDay = 4)))
        assertEquals("As needed", scheduleLine(course("c", iron, Schedule.AsNeeded)))
    }

    @Test
    fun `the Takes row counts the takes, with their amount when it is the same`() {
        val iron = med("m1", "Iron")
        assertEquals("{1} × {3} a day", takesText(course("c", iron, Schedule.Daily(at(8, 14, 20)))))
        assertEquals("{1} + {0.5} a day", takesText(course("c", iron, Schedule.Daily(at(8) + ScheduledDose(LocalTime.of(20, 0), 0.5)))))
        assertEquals("{2} a day", takesText(course("c", iron, Schedule.Daily(at(8, 20, amount = null)))))
        assertEquals(listOf("1", "0.5", "1.5", "12"), listOf(1.0, 0.5, 1.5, 12.0).map(::amountText))
    }

    @Test
    fun `the list splits scheduled, as needed and ended, scheduled by first time`() {
        val d = med("m1", "Vitamin D")
        val panto = med("m2", "Pantoprazole")
        val mag = med("m3", "Magnesium")
        val para = med("m4", "Paracetamol")
        val amox = med("m5", "Amoxicillin")
        val lists = medicationLists(
            listOf(
                MedicationWithCourses(mag, listOf(course("c3", mag, Schedule.Daily(at(20))))),
                MedicationWithCourses(panto, listOf(course("c2", panto, Schedule.Daily(at(8, 20))))),
                MedicationWithCourses(d, listOf(course("c1", d, Schedule.Daily(at(8))))),
                MedicationWithCourses(para, listOf(course("c4", para, Schedule.AsNeeded))),
                MedicationWithCourses(amox, listOf(course("c5", amox, Schedule.Daily(at(8))).copy(lastDay = today.minusDays(1), endReason = EndReason.Finished))),
            ),
            today,
        )
        assertEquals(listOf("Pantoprazole", "Vitamin D", "Magnesium"), lists.scheduled.map { it.medication.name })
        assertEquals(listOf("Paracetamol"), lists.asNeeded.map { it.medication.name })
        assertEquals(listOf("Amoxicillin"), lists.ended.map { it.medication.name })
    }

    @Test
    fun `an earlier course reads its dose and times, then its dates and why it ended`() {
        val iron = med("m1", "Iron")
        val earlier = course("c", iron, Schedule.Daily(at(20)), start = LocalDate.of(2026, 10, 3)).copy(
            lastDay = LocalDate.of(2026, 11, 11), endReason = EndReason.DoseChanged, doseUnit = "capsule",
        )
        assertEquals("{1} capsule · {8:00 PM}" to "3 Oct to 11 Nov · dose changed", earlierLines(earlier, today))
        assertEquals("12 Nov 2025", dayText(LocalDate.of(2025, 11, 12), today))
        assertEquals("tablet", unitFor("Tablet, delayed release"))
        assertNull(unitFor(" "))
        assertEquals("300 mg · capsule", strengthLine(iron.copy(strength = "300 mg", form = "Capsule"), null))
    }

    @Test
    fun `an ended course still running says when and why, a planned end does not`() {
        val iron = med("m1", "Iron")
        val c = course("c1", iron, Schedule.Daily(at(20)))
        assertNull(endingText(c, today))
        assertNull("a planned end can still be ended early", endingText(c.copy(lastDay = today.plusDays(3)), today))
        val ended = c.copy(lastDay = today, endReason = EndReason.SideEffects)
        assertEquals("Ends {today} · ${EndReason.SideEffects.label.lowercase()}", endingText(ended, today))
        assertEquals("{8:00 PM} · daily · ends {today}", listLine(Listed(iron, ended), today))
        assertEquals("{8:00 PM} · daily", listLine(Listed(iron, c.copy(lastDay = today.plusDays(3))), today))
    }

    @Test
    fun `a day's dot is teal all on time, amber with a late take, empty with a miss, open while doses are due`() {
        val iron = med("m1", "Iron")
        val c = course("c1", iron, Schedule.Daily(at(8, 20)))
        val entries = listOf(MedicationWithCourses(iron, listOf(c)))
        fun take(id: String, day: LocalDate, hour: Int, atHour: Int?, outcome: DoseOutcome = DoseOutcome.Taken) =
            DoseTaken(RecordId(id), c.id, iron.id, day.atTime(hour, 0), outcome, atHour?.let { day.atTime(it, 0) })
        val d1 = today.minusDays(3)
        val d2 = today.minusDays(2)
        val d3 = today.minusDays(1)
        val doses = listOf(
            take("a", d1, 8, 8), take("b", d1, 20, 20),
            take("c", d2, 8, 8), take("d", d2, 20, 22),
            take("e", d3, 8, 8), take("f", d3, 20, null, DoseOutcome.Skipped),
            take("g", today, 8, 8),
        )
        val days = planDays(d1, today, entries, doses)
        val now = today.atTime(12, 0)
        assertEquals(listOf(DayMark.OnTime, DayMark.Late, DayMark.Missed, DayMark.Open), days.map { dayMark(it, iron.id, now) })
        assertEquals(DayMark.None, dayMark(days[0], ThingId("other"), now))
        assertEquals(DayMark.Missed, dayMark(days[3], iron.id, today.atTime(21, 30)))
    }

    @Test
    fun `the Care card counts today's takes and names the next one`() {
        val iron = med("m1", "Iron", "300 mg")
        val c = course("c1", iron, Schedule.Daily(at(8, 20)))
        val taken = DoseTaken(RecordId("a"), c.id, iron.id, today.atTime(8, 0), DoseOutcome.Taken, today.atTime(8, 5))
        val day = planDays(today, today, listOf(MedicationWithCourses(iron, listOf(c))), listOf(taken)).single()
        val card = medicationsCard(day, today.atTime(12, 0))
        assertEquals("{1} of {2} taken today", card.summary)
        assertEquals(0.5f, card.progress)
        assertEquals("Next · Iron 300 mg · {8:00 PM}", card.footer)
        val none = planDays(today, today, emptyList(), emptyList()).single()
        assertEquals("Nothing due today", medicationsCard(none, today.atTime(12, 0)).summary)
    }
}
