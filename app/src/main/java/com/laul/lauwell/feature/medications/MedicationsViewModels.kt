package com.laul.lauwell.feature.medications

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.laul.lauwell.core.common.AppResult
import com.laul.lauwell.core.medication.DrugLookup
import com.laul.lauwell.core.medication.DrugMatch
import com.laul.lauwell.core.medication.EndReason
import com.laul.lauwell.core.medication.MedicationCourse
import com.laul.lauwell.core.medication.MedicationRepository
import com.laul.lauwell.core.medication.MedicationWithCourses
import com.laul.lauwell.core.medication.Schedule
import com.laul.lauwell.core.thing.ThingId
import com.laul.lauwell.core.thing.pickerOptions
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterIsInstance
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.transformLatest
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.time.Clock
import java.time.LocalDate
import java.time.LocalDateTime

/** Care › Medications (design board 6): the three sections, live. Null while loading. */
class MedicationsViewModel(repository: MedicationRepository, private val clock: Clock) : ViewModel() {
    val lists: StateFlow<AppResult<MedicationLists>?> = repository.medications()
        .map { result ->
            when (result) {
                is AppResult.Success -> AppResult.Success(medicationLists(result.data, LocalDate.now(clock)))
                is AppResult.Error -> result
                AppResult.Loading -> null
            }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)
}

/** A day of "Last 7 days": its mark when scheduled, its count of takes when as needed. */
data class WeekDay(val date: LocalDate, val mark: DayMark, val takes: Int)

/** What the detail shows (design board 7). [current] is null once every course has ended. */
data class MedicationDetail(
    val entry: MedicationWithCourses,
    val current: MedicationCourse?,
    val earlier: List<MedicationCourse>,
    val week: List<WeekDay>,
) {
    val medication get() = entry.medication
    val asNeeded: Boolean get() = current?.schedule == Schedule.AsNeeded

    /** The course that follows [current] (a dose change starting tomorrow), or null. */
    val next: MedicationCourse? get() = current?.let { c -> entry.courses.filter { it.start.isAfter(c.start) }.minByOrNull { it.start } }

    /** [current] was ended and runs to its last day: the end can be undone unless a new course already follows. */
    val ending: Boolean get() = current?.endReason != null
    val canUndoEnd: Boolean get() = ending && next == null
}

/**
 * One medication's detail (design board 7) and ending its course (board 8). [detail] is null while loading, or
 * when the medication is gone (deleted elsewhere: [missing]).
 */
class MedicationDetailViewModel(
    private val repository: MedicationRepository,
    private val clock: Clock,
    private val id: ThingId,
) : ViewModel() {

    fun today(): LocalDate = LocalDate.now(clock)

    private val result = combine(repository.medications(), repository.days(today().minusDays(6), today())) { medications, days ->
        val entry = (medications as? AppResult.Success)?.data?.firstOrNull { it.medication.id == id } ?: return@combine null
        val today = today()
        val now = LocalDateTime.now(clock)
        val week = (days as? AppResult.Success)?.data.orEmpty().map { day ->
            WeekDay(day.date, dayMark(day, id, now), asNeededCount(day, id))
        }
        MedicationDetail(entry, entry.current(today), entry.earlier(today).sortedByDescending { it.start }, week)
    }

    val detail: StateFlow<MedicationDetail?> = result.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    /** Ends the current course on [lastDay] for [reason]; a dose change goes through the form instead. */
    fun end(lastDay: LocalDate, reason: EndReason): AppResult<Unit> {
        val course = detail.value?.current ?: return AppResult.Error(IllegalStateException("No course"), "Nothing to end")
        return repository.end(course, lastDay, reason)
    }

    /** Takes the end back: the course goes on, and the medication is in use again. */
    fun undoEnd(): AppResult<Unit> {
        val detail = detail.value ?: return AppResult.Error(IllegalStateException("No detail"), "Nothing to undo")
        val course = detail.current?.takeIf { detail.canUndoEnd }
            ?: return AppResult.Error(IllegalStateException("No end to undo"), "Nothing to undo")
        val saved = repository.saveCourse(course.copy(lastDay = null, endReason = null))
        if (saved is AppResult.Error || detail.medication.notUsedSince == null) return saved
        return repository.saveMedication(detail.medication.copy(notUsedSince = null))
    }

    /** Deletes the medication for good, with its courses and every dose logged for it. */
    fun delete(): AppResult<Unit> = repository.deleteMedication(id)
}

/** What the add flow was opened for (design flow A v3). */
sealed interface FormMode {
    /** "Add a medication": from step 1. */
    data object New : FormMode

    /** The detail's pencil: the medication and its current course, corrected in place. */
    data class Edit(val medication: ThingId) : FormMode

    /** The end sheet's "Dose changed": a new course starting the day after [lastDay], replacing [course]'s. */
    data class ChangeDose(val medication: ThingId, val lastDay: LocalDate) : FormMode

    /** An ended medication taken again: a new course from today, its history kept. */
    data class Again(val medication: ThingId) : FormMode
}

/**
 * The add flow (design flow A v3): step 1 finds the medication (your own list and Health Canada's, [found]) or takes it
 * as typed, step 2 is one form for the rest. Also edits a medication, changes a dose and starts an ended one again
 * ([FormMode]), on step 2 alone.
 *
 * @param searchDelayMs how long the search waits for the typing to pause before asking Health Canada.
 */
@OptIn(FlowPreview::class, kotlinx.coroutines.ExperimentalCoroutinesApi::class)
class MedicationFormViewModel(
    private val repository: MedicationRepository,
    private val lookup: DrugLookup,
    private val clock: Clock,
    val mode: FormMode,
    searchDelayMs: Long = 300,
) : ViewModel() {

    fun today(): LocalDate = LocalDate.now(clock)

    private val _step = MutableStateFlow(if (mode == FormMode.New) 1 else 2)
    val step: StateFlow<Int> = _step.asStateFlow()

    private val _draft = MutableStateFlow(MedicationDraft(start = today()))
    val draft: StateFlow<MedicationDraft> = _draft.asStateFlow()

    /** Step 1: the search. */
    private val _query = MutableStateFlow("")
    val query: StateFlow<String> = _query.asStateFlow()

    private val catalogue = MutableStateFlow<List<MedicationWithCourses>>(emptyList())

    /** The course the form follows: corrected (edit) or ended (dose change). */
    private var following: MedicationCourse? = null

    /** False until a non-new form has its medication; true at once for a new one. */
    private val _ready = MutableStateFlow(mode == FormMode.New)
    val ready: StateFlow<Boolean> = _ready.asStateFlow()

    /** Your medications matching the search, those taken now left out (they are already in the list). */
    val matches: StateFlow<List<MedicationWithCourses>> = combine(catalogue, _query) { all, query ->
        if (query.isBlank()) return@combine emptyList()
        val free = all.filter { it.current(today()) == null }
        val byId = free.associateBy { it.medication.id }
        pickerOptions(free.map { it.medication }, query, lastUsed = { null }, includeNotUsed = true).mapNotNull { byId[it.id] }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    /** Health Canada's results for the search, asked once the typing pauses. */
    val found: StateFlow<Found> = _query
        .map { it.trim() }
        .distinctUntilChanged()
        .debounce(searchDelayMs)
        .transformLatest { query ->
            if (query.replace(" ", "").length < MinSearch) {
                emit(Found.Idle)
                return@transformLatest
            }
            emit(Found.Searching)
            val results = try {
                Found.Results(lookup.search(query))
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Found.Unavailable
            }
            emit(results)
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), Found.Idle)

    init {
        viewModelScope.launch {
            val all = repository.medications().filterIsInstance<AppResult.Success<List<MedicationWithCourses>>>().first().data
            catalogue.value = all
            val today = today()
            when (mode) {
                FormMode.New -> Unit
                is FormMode.Edit -> all.find(mode.medication)?.let { entry ->
                    val course = entry.current(today) ?: entry.courses.firstOrNull()
                    following = course
                    _draft.value = MedicationDraft.from(entry.medication, course, course?.start ?: today, keepEnd = true)
                }
                is FormMode.ChangeDose -> all.find(mode.medication)?.let { entry ->
                    following = entry.current(today)
                    _draft.value = MedicationDraft.from(entry.medication, following, mode.lastDay.plusDays(1), keepEnd = false)
                }
                is FormMode.Again -> all.find(mode.medication)?.let { entry ->
                    _draft.value = MedicationDraft.from(entry.medication, entry.courses.firstOrNull(), today, keepEnd = false)
                }
            }
            _ready.value = true
        }
    }

    private fun List<MedicationWithCourses>.find(id: ThingId) = firstOrNull { it.medication.id == id }

    fun setQuery(query: String) = _query.update { query }

    /** Step 1: one of your medications, taken again; on to the form. */
    fun pick(entry: MedicationWithCourses) {
        _draft.value = MedicationDraft.from(entry.medication, entry.courses.firstOrNull(), today(), keepEnd = false)
        _step.value = 2
    }

    /** Step 1: a Health Canada result; on to the form, name, strength and form filled and locked. */
    fun pickFound(match: DrugMatch) {
        _draft.value = MedicationDraft.fromMatch(match, today(), clock.instant())
        _step.value = 2
    }

    /** The lock's "Choose another medication": back to step 1, the search kept. New medications only. */
    fun chooseAnother() {
        if (mode == FormMode.New) _step.value = 1
    }

    /** Step 1: "Add “…” as typed": on to the form, the name prefilled. */
    fun typeIt() {
        _draft.value = MedicationDraft(name = _query.value.trim(), start = today())
        _step.value = 2
    }

    fun edit(change: (MedicationDraft) -> MedicationDraft) = _draft.update(change)

    /** Back a step; false on the first one (the screen closes). */
    fun back(): Boolean {
        val first = if (mode == FormMode.New) 1 else 2
        if (_step.value <= first) return false
        _step.update { it - 1 }
        return true
    }

    /** "Add medication" / "Save": writes what the form was opened for. */
    fun save(): AppResult<Unit> {
        val draft = _draft.value
        if (!draft.isComplete) return AppResult.Error(IllegalStateException("Incomplete"), "Still needed: ${draft.stillNeeded.joinToString(", ")}")
        val now = clock.instant()
        val medication = draft.toMedication(draft.medication?.id ?: repository.newMedicationId(), now)
        return when (mode) {
            FormMode.New, is FormMode.Again -> repository.start(medication, draft.toCourse(repository.newCourseId(), medication.id))
            is FormMode.Edit -> {
                val saved = repository.saveMedication(medication)
                val course = following ?: return saved
                if (saved is AppResult.Error) saved
                else repository.saveCourse(draft.toCourse(course.id, medication.id, previous = course).copy(endReason = course.endReason))
            }
            is FormMode.ChangeDose -> {
                val course = following ?: return AppResult.Error(IllegalStateException("No course"), "Nothing to change")
                val next = draft.toCourse(repository.newCourseId(), medication.id, previous = course)
                if (!next.start.isAfter(course.start)) return AppResult.Error(IllegalStateException("Too early"), "The new dose starts after the old one")
                val saved = repository.saveMedication(medication)
                if (saved is AppResult.Error) saved else repository.changeDose(course, next)
            }
        }
    }


    internal companion object {
        /** The longest "For N days" offered: a year. */
        const val MaxDays = 365

        /** Letters typed before Health Canada is asked (the API answers nothing below). */
        const val MinSearch = 3
    }
}

/** Step 1's Health Canada part. */
sealed interface Found {
    /** Not asked: fewer than [MedicationFormViewModel.MinSearch] letters. */
    data object Idle : Found

    data object Searching : Found

    data class Results(val matches: List<DrugMatch>) : Found

    /** Offline, or the API failed: typing it in still works. */
    data object Unavailable : Found
}
