package com.laul.lauwell.core.data

import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.laul.lauwell.core.auth.Session
import com.laul.lauwell.core.common.AppResult
import com.laul.lauwell.core.medication.DoseOutcome
import com.laul.lauwell.core.medication.DoseState
import com.laul.lauwell.core.medication.DoseTaken
import com.laul.lauwell.core.medication.EndReason
import com.laul.lauwell.core.medication.MedicationCourse
import com.laul.lauwell.core.medication.MedicationWithCourses
import com.laul.lauwell.core.medication.Schedule
import com.laul.lauwell.core.medication.ScheduledDose
import com.laul.lauwell.core.medication.TakeWith
import com.laul.lauwell.core.record.RecordId
import com.laul.lauwell.core.sync.recordRowsFromWire
import com.laul.lauwell.core.sync.toWire
import com.laul.lauwell.core.thing.Medication
import com.laul.lauwell.core.thing.ThingId
import com.laul.lauwell.core.thing.ThingSource
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.joinAll
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.time.Clock
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZoneOffset

// Medications and courses on Robolectric's SQLite: what the screens see, the rules of a course's end, the sync queue.
@RunWith(AndroidJUnit4::class)
class RoomMedicationRepositoryTest {

    private val db = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext(), LauWellDatabase::class.java)
        .allowMainThreadQueries()
        .build()
    private val session = MutableStateFlow<Session?>(Session("alice"))
    private val writes = SupervisorJob()
    private var syncRequests = 0
    private val now = Instant.parse("2026-12-06T20:00:00Z")
    private val montreal = ZoneId.of("America/Montreal")
    private val repository = RoomMedicationRepository(
        db, session, CoroutineScope(writes + Dispatchers.Unconfined), { syncRequests++ }, Clock.fixed(now, ZoneOffset.UTC), { montreal },
    )

    @After
    fun close() = db.close()

    private fun awaitWrites() = runBlocking { writes.children.toList().joinAll() }

    private fun medications(): List<MedicationWithCourses> = runBlocking {
        (repository.medications().first() as AppResult.Success).data
    }

    private val iron = Medication(ThingId("m1"), "Iron", "300 mg", form = "Capsule", createdAt = now)
    private val panto = Medication(
        ThingId("m2"), "Pantoprazole", "40 mg", form = "Tablet, delayed release", route = "Oral",
        referenceCode = "02267233", atcCode = "A02BC02", pillShape = "oval", pillColor = "yellow",
        source = ThingSource.Lookup, lookedUpAt = now, createdAt = now,
    )
    private val twice = listOf(ScheduledDose(LocalTime.of(8, 0), 1.0), ScheduledDose(LocalTime.of(20, 0), 1.0))

    private fun course(id: String, medication: Medication, start: LocalDate, schedule: Schedule = Schedule.Daily(twice)) =
        MedicationCourse(RecordId(id), medication.id, start, schedule = schedule, doseUnit = "capsule", takeWith = TakeWith.WithFood)

    private fun queuedThings() = runBlocking { db.recordDao().queuedThings().map { it.thingId to it.kind } }
    private fun queuedRecords() = runBlocking { db.recordDao().queued().map { it.recordId } }

    @Test
    fun `starting a medication saves the drug and its course, both queued for the sync`() {
        val c1 = course("c1", panto, LocalDate.of(2026, 12, 6)).copy(indication = "Reflux", reorderLeadDays = 7, note = "Before breakfast")
        repository.start(panto, c1)
        awaitWrites()

        val listed = medications().single()
        assertEquals(panto, listed.medication)
        assertEquals(listOf(c1), listed.courses)
        assertEquals(listOf("m2" to "medication"), queuedThings())
        assertEquals(listOf("c1"), queuedRecords())
        assertEquals(1, syncRequests)
        val record = runBlocking { db.recordDao().rows(listOf("c1")) }.single().record
        assertEquals("medication_course", record.metricId)
        assertEquals("Interval", record.shape)
        assertEquals(false, record.timeSet)
        assertEquals(Instant.parse("2026-12-06T05:00:00Z").toEpochMilli(), record.timeUtc)
        assertNull(record.endTimeUtc)
    }

    @Test
    fun `every kind of schedule comes back as it was saved`() {
        val start = LocalDate.of(2026, 12, 1)
        val courses = listOf(
            course("d", iron, start),
            course("w", iron, start.plusDays(1), Schedule.OnDays(setOf(DayOfWeek.MONDAY, DayOfWeek.FRIDAY), listOf(ScheduledDose(LocalTime.of(9, 30))))),
            course("e", iron, start.plusDays(2), Schedule.EveryDays(3, twice)),
            course("p", iron, start.plusDays(3), Schedule.AsNeeded),
        )
        repository.saveMedication(iron)
        courses.forEach { repository.saveCourse(it) }
        awaitWrites()
        assertEquals(courses.reversed(), medications().single().courses)
    }

    @Test
    fun `ending the last course tags the medication not used, since the day after, a dose change does not`() {
        val c1 = course("c1", iron, LocalDate.of(2026, 10, 3))
        repository.start(iron, c1)
        awaitWrites()

        val c2 = course("c2", iron, LocalDate.of(2026, 11, 13)).copy(schedule = Schedule.Daily(twice.take(1)))
        repository.changeDose(c1, c2)
        awaitWrites()
        var listed = medications().single()
        assertNull(listed.medication.notUsedSince)
        assertEquals(LocalDate.of(2026, 11, 12), listed.courses.single { it.id == c1.id }.lastDay)
        assertEquals(EndReason.DoseChanged, listed.courses.single { it.id == c1.id }.endReason)
        assertEquals(c2, listed.current(LocalDate.of(2026, 12, 6)))

        repository.end(c2, LocalDate.of(2026, 12, 5), EndReason.SideEffects)
        awaitWrites()
        listed = medications().single()
        assertEquals(LocalDate.of(2026, 12, 6).atStartOfDay(montreal).toInstant(), listed.medication.notUsedSince)
        assertEquals(now, listed.medication.editedAt)
        assertNull(listed.current(LocalDate.of(2026, 12, 6)))
        assertEquals(2, listed.earlier(LocalDate.of(2026, 12, 6)).size)

        // Taken again: same medication, its tag gone, one history.
        repository.start(listed.medication, course("c3", iron, LocalDate.of(2026, 12, 20)))
        awaitWrites()
        listed = medications().single()
        assertNull(listed.medication.notUsedSince)
        assertEquals(3, listed.courses.size)
    }

    @Test
    fun `a last day across a clock change stays the same day`() {
        val c1 = course("c1", iron, LocalDate.of(2026, 10, 3))
        repository.start(iron, c1)
        awaitWrites()
        repository.end(c1, LocalDate.of(2026, 11, 2), EndReason.Finished) // EDT start, EST end (1 Nov)
        awaitWrites()
        assertEquals(LocalDate.of(2026, 11, 2), medications().single().courses.single().lastDay)
    }

    @Test
    fun `a course entered by mistake is deleted, and sign-out clears everything`() {
        repository.start(iron, course("c1", iron, LocalDate.of(2026, 12, 1)))
        awaitWrites()
        repository.deleteCourse(RecordId("c1"))
        awaitWrites()
        assertTrue(medications().single().courses.isEmpty())

        runBlocking { db.recordDao().clearUserData() }
        assertTrue(medications().isEmpty())
        assertNull(runBlocking { db.medicationDao().medication("m1") })
    }

    @Test
    fun `deleting a medication takes its courses and doses with it, all queued so the deletion syncs`() {
        val today = LocalDate.of(2026, 12, 6)
        repository.start(iron, course("c1", iron, LocalDate.of(2026, 11, 1)).copy(lastDay = LocalDate.of(2026, 11, 30)))
        repository.start(iron, course("c2", iron, LocalDate.of(2026, 12, 1)))
        repository.start(panto, course("c3", panto, LocalDate.of(2026, 12, 1)))
        awaitWrites()
        repository.record(dose("d1", "c2", today.atTime(8, 0), DoseOutcome.Taken, today.atTime(8, 0)))
        repository.record(DoseTaken(RecordId("d2"), RecordId("c3"), panto.id, today.atTime(8, 0), DoseOutcome.Taken, today.atTime(8, 0)))
        awaitWrites()

        repository.deleteMedication(iron.id)
        awaitWrites()
        assertEquals(listOf(panto.id), medications().map { it.medication.id })
        assertEquals(listOf(RecordId("c3")), day(today).slots.map { it.course.id }.distinct())
        val dao = db.recordDao()
        val deleted = runBlocking { dao.rows(listOf("c1", "c2", "d1", "c3", "d2")) }.filter { it.record.deletedAt != null }
        assertEquals(listOf("c1", "c2", "d1"), deleted.map { it.record.id }.sorted())
        assertEquals(listOf("c1", "c2", "c3", "d1", "d2"), queuedRecords().sorted())
        val things = runBlocking { dao.thingRows(dao.queuedThings().map { it.thingId }) }
        val drug = things.filterIsInstance<ThingRow.Medicine>().single { it.entity.id == "m1" }
        assertNotNull(drug.entity.thing.deletedAt)
    }

    private fun day(date: LocalDate) = runBlocking {
        (repository.days(date, date).first() as AppResult.Success).data.single()
    }

    private fun dose(id: String, course: String, scheduled: LocalDateTime?, outcome: DoseOutcome, at: LocalDateTime?) =
        DoseTaken(RecordId(id), RecordId(course), iron.id, scheduled, outcome, at)

    @Test
    fun `a recorded dose fills its slot, a second one replaces it, undo opens it again`() {
        val today = LocalDate.of(2026, 12, 6)
        repository.start(iron, course("c1", iron, LocalDate.of(2026, 12, 1)))
        awaitWrites()
        assertEquals(2, day(today).slots.size)

        repository.record(dose("d1", "c1", today.atTime(8, 0), DoseOutcome.Taken, today.atTime(9, 30)))
        awaitWrites()
        assertEquals(listOf(DoseState.Late, DoseState.NotTaken), day(today).slots.map { it.state })
        val record = runBlocking { db.recordDao().rows(listOf("d1")) }.single().record
        assertEquals("medication_dose_taken", record.metricId)
        assertEquals("Event", record.shape)
        assertEquals(Instant.parse("2026-12-06T14:30:00Z").toEpochMilli(), record.timeUtc)

        // Corrected to "as scheduled": same recording, edited.
        repository.record(dose("d2", "c1", today.atTime(8, 0), DoseOutcome.Taken, today.atTime(8, 0)))
        awaitWrites()
        val slot = day(today).slots.first()
        assertEquals(DoseState.OnTime, slot.state)
        assertEquals(RecordId("d1"), slot.taken?.id)
        assertTrue(runBlocking { db.recordDao().rows(listOf("d2")) }.isEmpty())

        repository.record(dose("d3", "c1", today.atTime(20, 0), DoseOutcome.Skipped, null))
        awaitWrites()
        assertEquals(listOf(DoseState.OnTime, DoseState.Skipped), day(today).slots.map { it.state })
        assertTrue(day(today).isComplete)

        repository.deleteDose(RecordId("d1"))
        awaitWrites()
        assertEquals(listOf(DoseState.NotTaken, DoseState.Skipped), day(today).slots.map { it.state })
        assertEquals(listOf("c1", "d1", "d3"), queuedRecords().sorted())
    }

    @Test
    fun `as-needed takes add up on their own day`() {
        val today = LocalDate.of(2026, 12, 6)
        repository.start(iron, course("c1", iron, LocalDate.of(2026, 12, 1), Schedule.AsNeeded).copy(maxPerDay = 4))
        awaitWrites()
        repository.record(dose("a1", "c1", null, DoseOutcome.Taken, today.atTime(23, 30)))
        repository.record(dose("a2", "c1", null, DoseOutcome.Taken, today.atTime(10, 0)))
        repository.record(dose("a3", "c1", null, DoseOutcome.Taken, today.plusDays(1).atTime(0, 30)))
        awaitWrites()
        val asNeeded = day(today).asNeeded.single()
        assertEquals(4, asNeeded.course.maxPerDay)
        assertEquals(listOf("a2", "a1"), asNeeded.takes.map { it.id.value })
        assertEquals(listOf("a3"), day(today.plusDays(1)).asNeeded.single().takes.map { it.id.value })

        runBlocking { db.recordDao().clearUserData() }
        assertTrue(day(today).asNeeded.isEmpty())
    }

    @Test
    fun `courses and doses are sent with their details, and a sign-out loses nothing once sent`() {
        val today = LocalDate.of(2026, 12, 6)
        repository.start(iron, course("c1", iron, LocalDate.of(2026, 12, 1), Schedule.OnDays(setOf(DayOfWeek.SUNDAY), twice)))
        repository.start(panto, course("c2", panto, LocalDate.of(2026, 12, 1), Schedule.AsNeeded).copy(maxPerDay = 4, indication = "Reflux"))
        awaitWrites()
        repository.record(dose("d1", "c1", today.atTime(8, 0), DoseOutcome.Taken, today.atTime(9, 30)))
        repository.record(dose("d2", "c1", today.atTime(20, 0), DoseOutcome.Skipped, null))
        repository.record(DoseTaken(RecordId("a1"), RecordId("c2"), panto.id, null, DoseOutcome.Taken, today.atTime(13, 0), amount = 0.5, unit = "tablet"))
        awaitWrites()
        val medicationsBefore = medications()
        val dayBefore = day(today)

        // What the sync sends: each record with its detail row, through the wire format and back.
        val dao = db.recordDao()
        val sent = runBlocking { dao.rows(dao.queued().map { it.recordId }) }
            .map { recordRowsFromWire(it.toWire()) }
        assertEquals(listOf("c1", "c2"), sent.mapNotNull { it.course?.recordId }.sorted())
        assertEquals(listOf("a1", "d1", "d2"), sent.mapNotNull { it.dose?.recordId }.sorted())
        val things = runBlocking { dao.thingRows(dao.queuedThings().map { it.thingId }) }

        runBlocking { dao.clearUserData() }
        assertTrue(medications().isEmpty())

        // The next sign-in pulls them back, doses before their course as a page may bring them.
        runBlocking { dao.applyPulled(sent.sortedBy { it.course != null }, things, SyncCursorEntity(RecordCursor, "alice", changeSeq = 9)) }
        assertEquals(medicationsBefore, medications())
        assertEquals(dayBefore, day(today))
        assertTrue(runBlocking { dao.queued() }.isEmpty())
    }

    @Test
    fun `nothing shows or saves while signed out`() {
        repository.start(iron, course("c1", iron, LocalDate.of(2026, 12, 1)))
        awaitWrites()
        session.value = null
        assertTrue(medications().isEmpty())
        assertTrue(repository.saveMedication(iron) is AppResult.Error)
        session.value = Session("alice")
        assertNotNull(medications().singleOrNull())
    }
}
