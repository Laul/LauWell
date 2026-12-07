package com.laul.lauwell.core.data

import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.laul.lauwell.core.auth.Session
import com.laul.lauwell.core.common.AppResult
import com.laul.lauwell.core.medication.EndReason
import com.laul.lauwell.core.medication.MedicationCourse
import com.laul.lauwell.core.medication.MedicationWithCourses
import com.laul.lauwell.core.medication.Schedule
import com.laul.lauwell.core.medication.ScheduledDose
import com.laul.lauwell.core.medication.TakeWith
import com.laul.lauwell.core.record.RecordId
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
