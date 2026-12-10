package com.laul.lauwell.feature.medications

import com.laul.lauwell.R
import com.laul.lauwell.core.medication.MedicationCourse
import com.laul.lauwell.core.medication.MedicationWithCourses
import com.laul.lauwell.core.medication.Schedule
import com.laul.lauwell.core.medication.ScheduledDose
import com.laul.lauwell.core.medication.planDays
import com.laul.lauwell.core.record.RecordId
import com.laul.lauwell.core.thing.Medication
import com.laul.lauwell.core.thing.ThingId
import com.laul.lauwell.core.ui.components.MedicationForm
import com.laul.lauwell.core.ui.components.PillColor
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.DayOfWeek.MONDAY
import java.time.DayOfWeek.THURSDAY
import java.time.DayOfWeek.WEDNESDAY
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime

class MedicationDraftTest {

    private val today = LocalDate.of(2026, 12, 9) // a Wednesday
    private fun at(hour: Int, amount: Double = 1.0, day: java.time.DayOfWeek? = null) = ScheduledDose(LocalTime.of(hour, 0), amount, day)
    private val draft = MedicationDraft(name = "Calcium", amount = "500", form = MedicationForm.Tablet, start = today)

    @Test
    fun `On each gives every new day the first day's takes, and Copy to all days spreads one day's`() {
        val d = draft.copy(doses = listOf(at(8), at(20))).withRepeat(Repeat.OnEach).toggleDay(MONDAY).toggleDay(THURSDAY)
        assertEquals(listOf(at(8, day = MONDAY), at(20, day = MONDAY)), d.dosesFor(MONDAY))
        assertEquals(listOf(at(8, day = THURSDAY), at(20, day = THURSDAY)), d.dosesFor(THURSDAY))

        val monday = d.remove(d.dosesFor(MONDAY).last())
        assertEquals(listOf(at(8, day = MONDAY)), monday.dosesFor(MONDAY))
        assertEquals(listOf(at(8, day = THURSDAY)), monday.copyToAllDays(MONDAY).dosesFor(THURSDAY))
        assertEquals("a day turned off loses its takes", emptyList<ScheduledDose>(), d.toggleDay(MONDAY).dosesFor(MONDAY))
    }

    @Test
    fun `the same takes on every chosen day are stored once, different ones per day`() {
        val same = draft.withRepeat(Repeat.OnEach).toggleDay(MONDAY).toggleDay(THURSDAY)
        assertEquals(Schedule.OnDays(setOf(MONDAY, THURSDAY), listOf(at(8))), same.schedule)
        val thursday = same.dosesFor(THURSDAY).single()
        val different = same.replace(thursday, at(20, 2.0, THURSDAY))
        assertEquals(Schedule.OnDays(setOf(MONDAY, THURSDAY), listOf(at(8, day = MONDAY), at(20, 2.0, THURSDAY))), different.schedule)
        assertEquals("back to Daily with the first day's takes", listOf(at(8)), different.withRepeat(Repeat.Daily).doses)
    }

    @Test
    fun `a day only gets its own takes, and the text says each day's`() {
        val iron = Medication(ThingId("m1"), "Iron", createdAt = Instant.parse("2026-11-01T12:00:00Z"))
        val schedule = Schedule.OnDays(setOf(MONDAY, THURSDAY), listOf(at(8, day = MONDAY), at(20, 2.0, THURSDAY)))
        val course = MedicationCourse(RecordId("c1"), iron.id, LocalDate.of(2026, 12, 7), schedule = schedule)
        val days = planDays(LocalDate.of(2026, 12, 7), LocalDate.of(2026, 12, 10), listOf(MedicationWithCourses(iron, listOf(course))), emptyList())
        assertEquals(listOf(listOf(LocalTime.of(8, 0)), emptyList(), emptyList(), listOf(LocalTime.of(20, 0))), days.map { d -> d.slots.map { it.scheduledFor.toLocalTime() } })
        assertEquals("Mon {8:00 AM} · Thu {8:00 PM}", scheduleLine(course))
        assertEquals("Mon {1} · Thu {2}", takesText(course))
    }

    @Test
    fun `a saved On each course reads back into the form day by day`() {
        val medication = Medication(ThingId("m1"), "Iron", "300 mg", form = "Capsule", createdAt = Instant.parse("2026-11-01T12:00:00Z"))
        val shared = MedicationCourse(RecordId("c1"), medication.id, today, schedule = Schedule.OnDays(setOf(MONDAY, THURSDAY), listOf(at(8))))
        val d = MedicationDraft.from(medication, shared, today, keepEnd = true)
        assertEquals(Repeat.OnEach, d.repeat)
        assertEquals(listOf(at(8, day = MONDAY)), d.dosesFor(MONDAY))
        assertEquals(listOf(at(8, day = THURSDAY)), d.dosesFor(THURSDAY))
        assertEquals(shared.schedule, d.schedule)
    }

    @Test
    fun `strength splits into amount and unit, anything else stays whole`() {
        assertEquals("500" to "mg", MedicationDraft.splitStrength("500 mg"))
        assertEquals("1000" to "IU", MedicationDraft.splitStrength("1000IU"))
        assertEquals("40 mg/5 mL" to "", MedicationDraft.splitStrength("40 mg/5 mL"))
        assertEquals("" to "mg", MedicationDraft.splitStrength(null))
        assertEquals("40 mg/5 mL", draft.copy(amount = "40 mg/5 mL", unit = "").strength)
    }

    @Test
    fun `stored keys of the first add flow still draw, unknown ones fall back`() {
        assertEquals(MedicationForm.Tablet, MedicationForm.fromKey("oval"))
        assertEquals(MedicationForm.Inhaler, MedicationForm.fromKey("inhaler"))
        assertEquals(null, MedicationForm.fromKey("lozenge"))
        assertEquals(PillColor.Tan, PillColor.fromKey("cream"))
        assertEquals(PillColor.White, PillColor.fromKey("grey"))
        assertEquals(MedicationForm.Capsule, MedicationForm.fromLabel(" capsule "))
    }

    @Test
    fun `every few days starts on the chosen weekday, and each time has its time-of-day icon`() {
        assertEquals(today, draft.firstOn(WEDNESDAY, today).start)
        assertEquals(LocalDate.of(2026, 12, 14), draft.firstOn(MONDAY, today).start)
        assertEquals(
            listOf(R.drawable.ic_time_moon, R.drawable.ic_time_sunrise, R.drawable.ic_time_sun, R.drawable.ic_time_sunset, R.drawable.ic_time_moon),
            listOf(4, 5, 12, 17, 21).map { timeOfDayIcon(LocalTime.of(it, 0)) },
        )
    }
}
