package com.laul.lauwell.feature.medications

import android.os.Looper
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.laul.lauwell.core.common.AppResult
import com.laul.lauwell.core.medication.DoseTaken
import com.laul.lauwell.core.medication.DrugLookup
import com.laul.lauwell.core.medication.DrugMatch
import com.laul.lauwell.core.medication.EndReason
import com.laul.lauwell.core.medication.MedicationCourse
import com.laul.lauwell.core.medication.MedicationDay
import com.laul.lauwell.core.medication.MedicationRepository
import com.laul.lauwell.core.medication.MedicationWithCourses
import com.laul.lauwell.core.medication.Schedule
import com.laul.lauwell.core.medication.ScheduledDose
import com.laul.lauwell.core.medication.TakeWith
import com.laul.lauwell.core.record.RecordId
import com.laul.lauwell.core.thing.Medication
import com.laul.lauwell.core.thing.ThingId
import com.laul.lauwell.core.thing.ThingSource
import com.laul.lauwell.core.ui.components.PillColor
import com.laul.lauwell.core.ui.components.MedicationForm
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import java.time.Clock
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.io.IOException
import java.time.ZoneOffset

// The add flow's steps and what each mode writes, on a fake repository. Robolectric for the main thread.
@RunWith(AndroidJUnit4::class)
class MedicationFormViewModelTest {

    private val now = Instant.parse("2026-12-05T15:00:00Z")
    private val today = LocalDate.of(2026, 12, 5)
    private val clock = Clock.fixed(now, ZoneOffset.UTC)

    private val iron = Medication(ThingId("m1"), "Iron", "300 mg", form = "Capsule", createdAt = now)
    private val ironCourse = MedicationCourse(
        RecordId("c1"), iron.id, LocalDate.of(2026, 11, 12),
        schedule = Schedule.Daily(listOf(ScheduledDose(LocalTime.of(8, 0), 1.0), ScheduledDose(LocalTime.of(20, 0), 1.0))),
        doseUnit = "capsule", takeWith = TakeWith.WithFood, reorderLeadDays = 7,
    )
    private val amox = Medication(ThingId("m2"), "Amoxicillin", "500 mg", createdAt = now)
    private val amoxCourse = MedicationCourse(
        RecordId("c2"), amox.id, LocalDate.of(2026, 10, 1), LocalDate.of(2026, 10, 10),
        schedule = Schedule.Daily(listOf(ScheduledDose(LocalTime.of(8, 0), 1.0))), endReason = EndReason.Finished,
    )

    private class Fake(all: List<MedicationWithCourses>) : MedicationRepository {
        val medications = MutableStateFlow<AppResult<List<MedicationWithCourses>>>(AppResult.Success(all))
        val started = mutableListOf<Pair<Medication, MedicationCourse>>()
        val savedMedications = mutableListOf<Medication>()
        val savedCourses = mutableListOf<MedicationCourse>()
        val doseChanges = mutableListOf<Pair<MedicationCourse, MedicationCourse>>()
        private var ids = 0
        override fun newMedicationId() = ThingId("new-m${ids++}")
        override fun newCourseId() = RecordId("new-c${ids++}")
        override fun medications(): Flow<AppResult<List<MedicationWithCourses>>> = medications
        override fun start(medication: Medication, course: MedicationCourse) = AppResult.Success(Unit).also { started += medication to course }
        override fun saveMedication(medication: Medication) = AppResult.Success(Unit).also { savedMedications += medication }
        override fun saveCourse(course: MedicationCourse) = AppResult.Success(Unit).also { savedCourses += course }
        override fun end(course: MedicationCourse, lastDay: LocalDate, reason: EndReason) = AppResult.Success(Unit)
        override fun changeDose(course: MedicationCourse, next: MedicationCourse) = AppResult.Success(Unit).also { doseChanges += course to next }
        override fun deleteCourse(id: RecordId) = AppResult.Success(Unit)
        val deletedMedications = mutableListOf<ThingId>()
        override fun deleteMedication(id: ThingId) = AppResult.Success(Unit).also { deletedMedications += id }
        override fun newDoseId() = RecordId("d")
        override fun days(from: LocalDate, to: LocalDate): Flow<AppResult<List<MedicationDay>>> = flowOf(AppResult.Success(emptyList()))
        override fun record(dose: DoseTaken) = AppResult.Success(Unit)
        override fun deleteDose(id: RecordId) = AppResult.Success(Unit)
    }

    private val repository = Fake(listOf(MedicationWithCourses(iron, listOf(ironCourse)), MedicationWithCourses(amox, listOf(amoxCourse))))

    private val panto40 = DrugMatch("Pantoprazole", "40 mg", "Tablet, delayed release", "tablet", "oral", "A02BC02", "02229453", 1)
    private val amoxClav = DrugMatch("Amoxicillin / Clavulanic acid", "875 mg / 125 mg", "Tablet", "tablet", "oral", "J01CR02", null, 7)

    /** Health Canada's search: [results] for any query, or offline. Counts the queries asked. */
    private class FakeLookup(var results: List<DrugMatch> = emptyList(), var offline: Boolean = false) : DrugLookup {
        val asked = mutableListOf<String>()
        override suspend fun search(query: String): List<DrugMatch> {
            asked += query
            if (offline) throw IOException("offline")
            return results
        }
    }

    private val lookup = FakeLookup(listOf(panto40))

    private fun form(mode: FormMode) = MedicationFormViewModel(repository, lookup, clock, mode, searchDelayMs = 0)

    /** [vm]'s Health Canada part once settled. */
    private fun foundAfter(vm: MedicationFormViewModel, query: String): Found {
        val job = CoroutineScope(Dispatchers.Unconfined).launch { vm.found.collect {} }
        vm.setQuery(query)
        shadowOf(Looper.getMainLooper()).idle()
        return vm.found.value.also { job.cancel() }
    }

    @Test
    fun `Health Canada is asked from 3 letters, and says so when it can't be reached`() {
        val vm = form(FormMode.New)
        assertEquals(Found.Idle, foundAfter(vm, "pa"))
        assertTrue(lookup.asked.isEmpty())
        assertEquals(Found.Results(listOf(panto40)), foundAfter(vm, "panto"))
        assertEquals(listOf("panto"), lookup.asked)

        lookup.offline = true
        assertEquals(Found.Unavailable, foundAfter(form(FormMode.New), "pantoloc"))
    }

    @Test
    fun `a Health Canada result fills and locks name, strength and form, and is saved with its codes`() {
        val vm = form(FormMode.New)
        vm.pickFound(panto40)
        assertEquals(2, vm.step.value)
        val draft = vm.draft.value
        assertTrue(draft.locked)
        assertEquals("Pantoprazole", draft.name)
        assertEquals("40 mg", draft.strength)
        assertEquals(MedicationForm.Tablet, draft.form)
        assertEquals("Tablet · oral", draft.formLine)
        assertTrue(draft.isComplete)

        vm.edit { it.copy(color = PillColor.Yellow) }
        assertTrue(vm.save() is AppResult.Success)
        val medication = repository.started.single().first
        assertEquals(ThingSource.Lookup, medication.source)
        assertEquals("Pantoprazole", medication.name)
        assertEquals("40 mg", medication.strength)
        assertEquals("Tablet", medication.form)
        assertEquals("tablet", medication.pillShape)
        assertEquals("yellow", medication.pillColor)
        assertEquals("oral", medication.route)
        assertEquals("Pantoprazole", medication.activeIngredient)
        assertEquals("A02BC02", medication.atcCode)
        assertEquals("02229453", medication.referenceCode)
        assertEquals(now, medication.lookedUpAt)
    }

    @Test
    fun `a combination keeps its strength whole, a group of products stores no DIN, choose another goes back`() {
        val vm = form(FormMode.New)
        vm.setQuery("amox")
        vm.pickFound(amoxClav)
        assertEquals("875 mg / 125 mg", vm.draft.value.strength)
        vm.chooseAnother()
        assertEquals(1, vm.step.value)
        assertEquals("amox", vm.query.value)
        vm.pickFound(amoxClav)
        vm.save()
        val medication = repository.started.single().first
        assertEquals("875 mg / 125 mg", medication.strength)
        assertNull(medication.referenceCode)
    }

    @Test
    fun `editing a Health Canada medication keeps it locked and keeps its codes`() {
        val found = iron.copy(source = ThingSource.Lookup, route = "oral", atcCode = "B03AA07", referenceCode = "02100001", lookedUpAt = now)
        repository.medications.value = AppResult.Success(listOf(MedicationWithCourses(found, listOf(ironCourse))))
        val vm = form(FormMode.Edit(iron.id))
        shadowOf(Looper.getMainLooper()).idle()
        assertTrue(vm.draft.value.locked)
        vm.chooseAnother()
        assertEquals("an edit stays on the form", 2, vm.step.value)
        vm.save()
        val saved = repository.savedMedications.single()
        assertEquals(ThingSource.Lookup, saved.source)
        assertEquals("B03AA07", saved.atcCode)
        assertNotNull(saved.lookedUpAt)
    }

    @Test
    fun `a new medication typed in goes from find to one form, saved only once name, strength and form are there`() {
        val vm = form(FormMode.New)
        assertEquals(1, vm.step.value)
        vm.setQuery("Calcium")
        vm.typeIt()
        assertEquals(2, vm.step.value)
        assertEquals("Calcium", vm.draft.value.name)
        assertEquals(listOf("Strength", "Form"), vm.draft.value.stillNeeded)
        assertTrue(vm.save() is AppResult.Error)
        assertTrue(repository.started.isEmpty())

        vm.edit { it.copy(amount = "500", form = MedicationForm.Capsule, color = PillColor.Blue, forDays = 10, note = " At lunch ") }
        vm.edit { it.withRepeat(Repeat.OnEach) }
        assertEquals("On each needs a day", listOf("Days"), vm.draft.value.stillNeeded)
        vm.edit { it.toggleDay(DayOfWeek.MONDAY).toggleDay(DayOfWeek.THURSDAY) }
        val thursday = vm.draft.value.dosesFor(DayOfWeek.THURSDAY).single()
        vm.edit { it.replace(thursday, ScheduledDose(LocalTime.of(20, 0), 2.0, DayOfWeek.THURSDAY)) }
        assertTrue(vm.save() is AppResult.Success)

        val (medication, course) = repository.started.single()
        assertEquals("Calcium", medication.name)
        assertEquals("500 mg", medication.strength)
        assertEquals("Capsule", medication.form)
        assertEquals("capsule", medication.pillShape)
        assertEquals("blue", medication.pillColor)
        assertEquals(today, course.start)
        assertEquals(today.plusDays(9), course.lastDay)
        assertEquals(
            Schedule.OnDays(
                setOf(DayOfWeek.MONDAY, DayOfWeek.THURSDAY),
                listOf(ScheduledDose(LocalTime.of(8, 0), 1.0, DayOfWeek.MONDAY), ScheduledDose(LocalTime.of(20, 0), 2.0, DayOfWeek.THURSDAY)),
            ),
            course.schedule,
        )
        assertEquals("capsule", course.doseUnit)
        assertEquals("At lunch", course.note)
    }

    @Test
    fun `step 1 finds your ended medications, not the ones taken now, and picking one starts it again`() {
        val vm = form(FormMode.New)
        vm.setQuery("i")
        // Collected while the screen shows them.
        val job = CoroutineScope(Dispatchers.Unconfined).launch { vm.matches.collect {} }
        assertEquals(listOf("Amoxicillin"), vm.matches.value.map { it.medication.name })
        vm.pick(vm.matches.value.single())
        job.cancel()
        assertEquals(2, vm.step.value)
        assertTrue("back to the search", vm.back())
        vm.pick(MedicationWithCourses(amox, listOf(amoxCourse)))
        vm.edit { it.copy(form = MedicationForm.Tablet) }
        vm.save()
        val (medication, course) = repository.started.single()
        assertEquals(amox.id, medication.id)
        assertEquals(today, course.start)
        assertNull("the old end is not carried over", course.lastDay)
    }

    @Test
    fun `an edit corrects the medication and its course in place`() {
        val vm = form(FormMode.Edit(iron.id))
        assertEquals(2, vm.step.value)
        assertEquals(TakeWith.WithFood, vm.draft.value.takeWith)
        assertEquals("300" to "mg", vm.draft.value.amount to vm.draft.value.unit)
        assertEquals("the form text is read back as a choice", MedicationForm.Capsule, vm.draft.value.form)
        vm.edit { it.copy(amount = "325", doses = it.doses.take(1)) }
        assertFalse("step 2 is the first", vm.back())
        vm.save()
        assertEquals("325 mg", repository.savedMedications.single().strength)
        val course = repository.savedCourses.single()
        assertEquals(ironCourse.id, course.id)
        assertEquals(ironCourse.start, course.start)
        assertEquals(1, course.schedule.doses.size)
        assertEquals(7, course.reorderLeadDays)
    }

    @Test
    fun `an end can be undone until a new course follows it`() {
        val endedIron = ironCourse.copy(lastDay = today, endReason = EndReason.SideEffects)
        repository.medications.value = AppResult.Success(listOf(MedicationWithCourses(iron.copy(notUsedSince = now), listOf(endedIron))))
        val vm = MedicationDetailViewModel(repository, clock, iron.id)
        val job = CoroutineScope(Dispatchers.Unconfined).launch { vm.detail.collect {} }
        assertTrue(vm.detail.value!!.canUndoEnd)
        assertTrue(vm.undoEnd() is AppResult.Success)
        val course = repository.savedCourses.single()
        assertNull(course.lastDay)
        assertNull(course.endReason)
        assertNull(repository.savedMedications.single().notUsedSince)

        val next = MedicationCourse(RecordId("c9"), iron.id, today.plusDays(1), schedule = Schedule.Daily(listOf(ScheduledDose(LocalTime.of(8, 0), 2.0))))
        repository.medications.value = AppResult.Success(listOf(MedicationWithCourses(iron, listOf(next, endedIron.copy(endReason = EndReason.DoseChanged)))))
        shadowOf(Looper.getMainLooper()).idle()
        val detail = vm.detail.value!!
        job.cancel()
        assertTrue(detail.ending)
        assertEquals(next.id, detail.next?.id)
        assertFalse("a dose change is undone by editing the new course", detail.canUndoEnd)
        assertTrue(vm.undoEnd() is AppResult.Error)
    }

    @Test
    fun `delete on the detail deletes that medication`() {
        val vm = MedicationDetailViewModel(repository, clock, iron.id)
        assertTrue(vm.delete() is AppResult.Success)
        assertEquals(listOf(iron.id), repository.deletedMedications)
    }

    @Test
    fun `a dose change starts the new course the day after the last day, and ends the old one`() {
        val vm = form(FormMode.ChangeDose(iron.id, today))
        assertEquals(today.plusDays(1), vm.draft.value.start)
        vm.edit { it.copy(doses = listOf(ScheduledDose(LocalTime.of(8, 0), 2.0))) }
        vm.save()
        val (old, next) = repository.doseChanges.single()
        assertEquals(ironCourse.id, old.id)
        assertEquals(today.plusDays(1), next.start)
        assertEquals(2.0, next.schedule.doses.single().amount)
        assertEquals(TakeWith.WithFood, next.takeWith)
    }
}
