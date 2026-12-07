package com.laul.lauwell.core.medication

import com.laul.lauwell.core.record.RecordId
import com.laul.lauwell.core.thing.Medication
import com.laul.lauwell.core.thing.ThingId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.DayOfWeek.FRIDAY
import java.time.DayOfWeek.MONDAY
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime

class MedicationCourseTest {

    private val start = LocalDate.of(2026, 12, 1) // a Tuesday
    private val twice = listOf(ScheduledDose(LocalTime.of(8, 0), 1.0), ScheduledDose(LocalTime.of(20, 0), 1.0))

    private fun course(id: String, start: LocalDate, lastDay: LocalDate? = null) =
        MedicationCourse(RecordId(id), ThingId("m1"), start, lastDay, Schedule.Daily(twice))

    @Test
    fun `each repeat says which days are due`() {
        assertTrue(Schedule.Daily(twice).isDue(start.plusDays(5), start))
        val monFri = Schedule.OnDays(setOf(MONDAY, FRIDAY), twice)
        assertEquals(listOf(3L, 6L), (0L..7L).filter { monFri.isDue(start.plusDays(it), start) })
        val every3 = Schedule.EveryDays(3, twice)
        assertEquals(listOf(0L, 3L, 6L), (0L..7L).filter { every3.isDue(start.plusDays(it), start) })
        assertFalse(every3.isDue(start.minusDays(3), start))
        assertFalse(Schedule.AsNeeded.isDue(start, start))
        assertEquals(emptyList<ScheduledDose>(), Schedule.AsNeeded.doses)
    }

    @Test
    fun `a schedule refuses what makes no sense`() {
        assertThrows(IllegalArgumentException::class.java) { Schedule.OnDays(emptySet(), twice) }
        assertThrows(IllegalArgumentException::class.java) { Schedule.EveryDays(1, twice) }
        assertThrows(IllegalArgumentException::class.java) { ScheduledDose(LocalTime.NOON, 0.0) }
        assertThrows(IllegalArgumentException::class.java) { course("c", start, start.minusDays(1)) }
    }

    @Test
    fun `the current course is the one taken today, or the next to start, ended ones are earlier`() {
        val first = course("c1", LocalDate.of(2026, 10, 3), LocalDate.of(2026, 11, 12))
        val now = course("c2", LocalDate.of(2026, 11, 13))
        val iron = MedicationWithCourses(Medication(ThingId("m1"), "Iron", "300 mg", createdAt = Instant.EPOCH), listOf(now, first))
        val today = LocalDate.of(2026, 12, 6)
        assertEquals(now, iron.current(today))
        assertEquals(listOf(first), iron.earlier(today))
        assertTrue(first.covers(LocalDate.of(2026, 11, 12)))
        assertFalse(first.covers(LocalDate.of(2026, 11, 13)))
        assertEquals("Iron 300 mg", iron.medication.label)

        val changedToday = MedicationWithCourses(iron.medication, listOf(course("c3", today.plusDays(1)), course("c2", start, today)))
        assertEquals(RecordId("c2"), changedToday.current(today)?.id)
        assertEquals(RecordId("c3"), changedToday.current(today.plusDays(1))?.id)
    }
}
