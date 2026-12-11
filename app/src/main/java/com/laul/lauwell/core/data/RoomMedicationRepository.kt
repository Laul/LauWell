package com.laul.lauwell.core.data

import androidx.room.withTransaction
import com.laul.lauwell.core.auth.Session
import com.laul.lauwell.core.common.AppResult
import com.laul.lauwell.core.medication.DoseTaken
import com.laul.lauwell.core.medication.EndReason
import com.laul.lauwell.core.medication.MedicationDay
import com.laul.lauwell.core.medication.planDays
import com.laul.lauwell.core.medication.MedicationCourse
import com.laul.lauwell.core.medication.MedicationRepository
import com.laul.lauwell.core.medication.MedicationWithCourses
import com.laul.lauwell.core.record.RecordId
import com.laul.lauwell.core.sync.EntrySyncSchedule
import com.laul.lauwell.core.thing.Medication
import com.laul.lauwell.core.thing.ThingId
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import java.time.Clock
import java.time.LocalDate
import java.time.ZoneId
import java.util.UUID

/**
 * [MedicationRepository] on the app's Room database. Like the records ([RoomRecordRepository]): writes return at
 * once and run on [scope], each in one transaction, then ask the sync for a run; lists show only to the account the
 * local tables belong to. A course's days are placed in [zone] (the phone's). Never logs contents.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class RoomMedicationRepository(
    private val db: LauWellDatabase,
    private val session: StateFlow<Session?>,
    private val scope: CoroutineScope,
    private val sync: EntrySyncSchedule,
    private val clock: Clock,
    private val zone: () -> ZoneId = ZoneId::systemDefault,
) : MedicationRepository {

    private val dao = db.medicationDao()
    private val records = db.recordDao()

    override fun newMedicationId() = ThingId(UUID.randomUUID().toString())

    override fun newCourseId() = RecordId(UUID.randomUUID().toString())

    override fun medications(): Flow<AppResult<List<MedicationWithCourses>>> =
        localOwner(session, records).flatMapLatest { owner ->
            if (owner == null) flowOf(AppResult.Success(emptyList()))
            else combine(dao.medications(), dao.courses()) { medications, courses ->
                val byMedication = courses.mapNotNull { it.toCourse() }.groupBy { it.medication }
                medications.map { row ->
                    val medication = row.toMedication()
                    MedicationWithCourses(medication, byMedication[medication.id].orEmpty().sortedByDescending { it.start })
                }
            }
                .map<List<MedicationWithCourses>, AppResult<List<MedicationWithCourses>>> { AppResult.Success(it) }
                .catch { emit(AppResult.Error(it, "Couldn't read your medications")) }
        }

    override fun start(medication: Medication, course: MedicationCourse): AppResult<Unit> {
        require(course.medication == medication.id) { "the course points at another medication" }
        return write {
            saveMedicationRow(medication.copy(notUsedSince = null))
            saveCourseRows(course)
        }
    }

    override fun saveMedication(medication: Medication) = write { saveMedicationRow(medication) }

    override fun saveCourse(course: MedicationCourse) = write { saveCourseRows(course) }

    override fun end(course: MedicationCourse, lastDay: LocalDate, reason: EndReason) = write {
        val ended = course.copy(lastDay = lastDay, endReason = reason)
        saveCourseRows(ended)
        val after = lastDay.plusDays(1)
        val goesOn = dao.coursesOf(course.medication.value).mapNotNull { it.toCourse() }
            .any { it.id != course.id && it.isOngoing(after) }
        val medication = dao.medication(course.medication.value)?.toMedication()
        if (!goesOn && medication != null) {
            saveMedicationRow(medication.copy(notUsedSince = after.atStartOfDay(zone()).toInstant()))
        }
    }

    override fun changeDose(course: MedicationCourse, next: MedicationCourse): AppResult<Unit> {
        require(next.medication == course.medication) { "a dose change keeps the medication" }
        require(next.start.isAfter(course.start)) { "the next course starts after this one" }
        return write {
            saveCourseRows(course.copy(lastDay = next.start.minusDays(1), endReason = EndReason.DoseChanged))
            saveCourseRows(next)
        }
    }

    override fun deleteCourse(id: RecordId) = write { records.markDeleted(id.value, clock.millis()) }

    override fun deleteMedication(id: ThingId) = write {
        val at = clock.millis()
        dao.doseIdsOf(id.value).forEach { records.markDeleted(it, at) }
        dao.coursesOf(id.value).forEach { records.markDeleted(it.record.id, at) }
        dao.markDeleted(id.value, at)
    }

    override fun newDoseId() = RecordId(UUID.randomUUID().toString())

    override fun days(from: LocalDate, to: LocalDate): Flow<AppResult<List<MedicationDay>>> {
        require(!to.isBefore(from)) { "from comes first" }
        val z = zone()
        val end = to.plusDays(1)
        // As-needed takes by their time: a day wider either side, then kept by their own local date (planDays).
        val doses = dao.doses(
            from.atStartOfDay().toStored(), end.atStartOfDay().toStored(),
            from.minusDays(1).atStartOfDay(z).toInstant().toEpochMilli(), end.plusDays(1).atStartOfDay(z).toInstant().toEpochMilli(),
        )
        return medications().combine(doses) { medications, rows ->
            when (medications) {
                is AppResult.Success -> AppResult.Success(planDays(from, to, medications.data, rows.mapNotNull { it.toDose() }))
                is AppResult.Error -> medications
                AppResult.Loading -> AppResult.Loading
            }
        }.catch { emit(AppResult.Error(it, "Couldn't read your doses")) }
    }

    override fun record(dose: DoseTaken) = write {
        val existing = dose.scheduledFor?.let { dao.doseFor(dose.course.value, it.toStored()) }
        val replacing = existing?.takeIf { it != dose.id.value }
        val id = replacing?.let(::RecordId) ?: dose.id
        val recordedAt = dao.recordedAt(id.value)
        val now = clock.instant()
        val rows = dose.copy(id = id).toRows(
            zone = zone(),
            recordedAt = recordedAt?.let(java.time.Instant::ofEpochMilli) ?: now,
            editedAt = if (recordedAt != null) now else null,
        )
        records.save(rows)
    }

    override fun deleteDose(id: RecordId) = write { records.markDeleted(id.value, clock.millis()) }

    /** Saves it as given, stamped edited now when it was already there. */
    private suspend fun saveMedicationRow(medication: Medication) {
        val known = dao.medication(medication.id.value) != null
        dao.save((if (known) medication.copy(editedAt = clock.instant()) else medication).toEntity())
    }

    /** The course's record with its detail row, queued for the sync; first recorded kept on an edit. */
    private suspend fun saveCourseRows(course: MedicationCourse) {
        val recordedAt = dao.recordedAt(course.id.value)
        val now = clock.instant()
        val rows = course.toRows(
            zone = zone(),
            recordedAt = recordedAt?.let(java.time.Instant::ofEpochMilli) ?: now,
            editedAt = if (recordedAt != null) now else null,
        )
        records.save(rows)
    }

    private fun write(change: suspend () -> Unit): AppResult<Unit> {
        if (session.value == null) return AppResult.Error(IllegalStateException("Signed out"), "You're signed out")
        scope.launch {
            db.withTransaction { change() }
            sync.request()
        }
        return AppResult.Success(Unit)
    }
}
