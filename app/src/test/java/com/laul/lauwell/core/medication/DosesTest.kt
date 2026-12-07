package com.laul.lauwell.core.medication

import com.laul.lauwell.core.record.RecordId
import com.laul.lauwell.core.thing.Medication
import com.laul.lauwell.core.thing.ThingId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime

class DosesTest {

    private val sat = LocalDate.of(2026, 12, 5)
    private fun med(id: String, name: String) = Medication(ThingId(id), name, createdAt = Instant.EPOCH)
    private fun course(id: String, med: String, schedule: Schedule, start: LocalDate = LocalDate.of(2026, 11, 1), lastDay: LocalDate? = null) =
        MedicationCourse(RecordId(id), ThingId(med), start, lastDay, schedule)
    private fun at(h: Int, m: Int = 0, day: LocalDate = sat) = day.atTime(h, m)
    private fun dose(h: Int) = ScheduledDose(LocalTime.of(h, 0), 1.0)

    private val vitaminD = MedicationWithCourses(med("d", "Vitamin D"), listOf(course("cd", "d", Schedule.Daily(listOf(dose(8))))))
    private val iron = MedicationWithCourses(med("i", "Iron"), listOf(course("ci", "i", Schedule.Daily(listOf(dose(8), dose(14), dose(20))))))
    private val b12 = MedicationWithCourses(
        med("b", "Vitamin B12"),
        listOf(course("cb", "b", Schedule.OnDays(setOf(DayOfWeek.MONDAY, DayOfWeek.THURSDAY), listOf(dose(20))))),
    )
    private val paracetamol = MedicationWithCourses(med("p", "Paracetamol"), listOf(course("cp", "p", Schedule.AsNeeded)))
    private val ended = MedicationWithCourses(
        med("e", "Amoxicillin"),
        listOf(course("ce", "e", Schedule.Daily(listOf(dose(9))), lastDay = LocalDate.of(2026, 12, 4))),
    )
    private val all = listOf(vitaminD, iron, b12, paracetamol, ended)

    private fun taken(id: String, course: String, med: String, scheduled: LocalDateTime?, at: LocalDateTime) =
        DoseTaken(RecordId(id), RecordId(course), ThingId(med), scheduled, DoseOutcome.Taken, at)

    @Test
    fun `a day lists each due dose by time then name, as-needed apart, ended courses out`() {
        val day = planDays(sat, sat, all, emptyList()).single()
        assertEquals(
            listOf("08:00 Iron", "08:00 Vitamin D", "14:00 Iron", "20:00 Iron"),
            day.slots.map { "${it.scheduledFor.toLocalTime()} ${it.medication.name}" },
        )
        assertEquals(listOf("Paracetamol"), day.asNeeded.map { it.medication.name })
        val thursday = planDays(LocalDate.of(2026, 12, 3), LocalDate.of(2026, 12, 3), all, emptyList()).single()
        assertEquals(listOf("Amoxicillin", "Iron", "Vitamin B12", "Vitamin D"), thursday.slots.map { it.medication.name }.distinct().sorted())
    }

    @Test
    fun `recorded doses are matched to their slot, with their state`() {
        val doses = listOf(
            taken("1", "cd", "d", at(8), at(8)),
            taken("2", "ci", "i", at(8), at(9, 20)),
            DoseTaken(RecordId("3"), RecordId("ci"), ThingId("i"), at(14), DoseOutcome.Skipped, null),
            taken("4", "cp", "p", null, at(11)),
            taken("5", "cp", "p", null, at(11, day = sat.plusDays(1))),
        )
        val day = planDays(sat, sat, all, doses).single()
        assertEquals(
            listOf(DoseState.Late, DoseState.OnTime, DoseState.Skipped, DoseState.NotTaken),
            day.slots.map { it.state },
        )
        assertEquals(2, day.takenCount)
        assertEquals(listOf(RecordId("4")), day.asNeeded.single().takes.map { it.id })
        assertFalse(day.isComplete)
    }

    @Test
    fun `the next doses are the open ones at the earliest time, a slot closes when its window ends`() {
        val day = planDays(sat, sat, all, listOf(taken("1", "cd", "d", at(8), at(8)))).single()
        assertEquals(listOf("Iron"), day.next(at(8, 30)).map { it.medication.name })
        assertEquals(listOf(at(14)), day.next(at(9, 1)).map { it.scheduledFor })
        assertTrue(day.slots.first().isOpen(at(9)))
        assertFalse(day.slots.first().isOpen(at(9, 1)))
        assertEquals(emptyList<DoseSlot>(), day.next(at(21, 1)))
    }

    @Test
    fun `several days at once, each with its own slots`() {
        val days = planDays(LocalDate.of(2026, 11, 30), LocalDate.of(2026, 12, 6), listOf(b12), emptyList())
        assertEquals(7, days.size)
        assertEquals(listOf(LocalDate.of(2026, 11, 30), LocalDate.of(2026, 12, 3)), days.filter { it.slots.isNotEmpty() }.map { it.date })
    }

    @Test
    fun `a dose is consistent`() {
        assertThrows(IllegalArgumentException::class.java) {
            DoseTaken(RecordId("x"), RecordId("c"), ThingId("m"), at(8), DoseOutcome.Taken, null)
        }
        assertThrows(IllegalArgumentException::class.java) {
            DoseTaken(RecordId("x"), RecordId("c"), ThingId("m"), null, DoseOutcome.Skipped, null)
        }
        assertEquals(DoseState.OnTime, taken("x", "cp", "p", null, at(3)).state)
    }
}
