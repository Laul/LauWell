package com.laul.lauwell.feature.medications

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.laul.lauwell.core.common.AppResult
import com.laul.lauwell.core.medication.DoseSlot
import com.laul.lauwell.core.medication.DoseState
import com.laul.lauwell.core.medication.DoseTaken
import com.laul.lauwell.core.medication.DoseWindow
import com.laul.lauwell.core.medication.MedicationDay
import com.laul.lauwell.core.medication.MedicationRepository
import com.laul.lauwell.core.thing.Medication
import com.laul.lauwell.core.ui.components.DoseChoice
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.mapNotNull
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import java.time.Clock
import java.time.LocalDate
import java.time.LocalDateTime

// Care › Medications › History (design board 9, the v2-B2 day timeline; Notion task "Care > Medications: History").
// Reads and writes the dose log only. Decisions: "Medication screens" (2026-12-05) and "Recording a dose" (2026-12-19);
// design update of 2026-12-20 (docs/designs/medication-history-v1.html): every due dose has check / clock / three dots,
// and a recorded one its outcome and the three dots (Another time, Skip, Reset); as-needed takes show only once taken,
// at their time among the scheduled doses.

/** One row of a History day: a scheduled dose, or an as-needed take. */
sealed interface HistoryRow {
    /** Where the row sits on the day: the scheduled time, or the time an as-needed dose was taken. */
    val time: LocalDateTime
    val medication: Medication

    data class Scheduled(val slot: DoseSlot) : HistoryRow {
        override val time: LocalDateTime get() = slot.scheduledFor
        override val medication: Medication get() = slot.medication
    }

    data class AsNeeded(override val medication: Medication, val take: DoseTaken) : HistoryRow {
        override val time: LocalDateTime get() = take.time
    }
}

/** A day of History: its rows by time, then name, and the count line ("3 on time · 2 late"). */
data class HistoryDay(val date: LocalDate, val rows: List<HistoryRow>) {
    private val states get() = rows.filterIsInstance<HistoryRow.Scheduled>().map { it.slot.state }
    val onTime: Int get() = states.count { it == DoseState.OnTime }
    val late: Int get() = states.count { it == DoseState.Late }

    /** Any scheduled dose that day: the count line shows. */
    val hasScheduled: Boolean get() = rows.any { it is HistoryRow.Scheduled }
}

/** What the History tab shows: [days] newest first, back to [from]; [hasMore] while older courses go further back. */
data class HistoryState(val days: List<HistoryDay>, val from: LocalDate, val hasMore: Boolean)

/**
 * [days] as History lists them: newest first, up to [today], each day's scheduled doses and as-needed takes in one
 * list by time (a scheduled dose before a take at the same minute), then by name. Days with nothing are left out.
 */
fun historyDays(days: List<MedicationDay>, today: LocalDate): List<HistoryDay> =
    days.filter { !it.date.isAfter(today) }
        .sortedByDescending { it.date }
        .map { day ->
            val scheduled = day.slots.map { HistoryRow.Scheduled(it) }
            val asNeeded = day.asNeeded.flatMap { entry -> entry.takes.map { HistoryRow.AsNeeded(entry.medication, it) } }
            HistoryDay(
                day.date,
                (scheduled + asNeeded).sortedWith(
                    compareBy<HistoryRow> { it.time }.thenBy { it is HistoryRow.AsNeeded }.thenBy { it.medication.name.lowercase() },
                ),
            )
        }
        .filter { it.rows.isNotEmpty() }

/**
 * The dose control shows on a recorded dose (to change or reset it), and on one not recorded once its window has
 * opened ([DoseWindow] before); not on later ones.
 */
fun canRecord(slot: DoseSlot, now: LocalDateTime): Boolean =
    slot.taken != null || !now.isBefore(slot.scheduledFor.minus(DoseWindow))

/**
 * The clock ("taken now") shows only on a dose of today (Lauranne, 2026-12-21): on a past day's dose one tap would
 * record a take days late without the date in view. There the history icon takes its place and opens the day and time
 * sheet.
 */
fun canRecordNow(slot: DoseSlot, now: LocalDateTime): Boolean = slot.scheduledFor.toLocalDate() == now.toLocalDate()

/** The first day of the week holding [day] (Monday), for the week strip. */
fun weekStart(day: LocalDate): LocalDate = day.minusDays((day.dayOfWeek.value - 1).toLong())

/**
 * The History tab: [WeeksPerPage] weeks back from today at first, [loadMore] adds as many, down to the first course's
 * start. Null while loading.
 */
class MedicationHistoryViewModel(private val repository: MedicationRepository, private val clock: Clock) : ViewModel() {

    private val weeks = MutableStateFlow(WeeksPerPage)

    /** The oldest course start: History goes no further back. Null with no course. */
    private val firstDay = repository.medications()
        .mapNotNull { (it as? AppResult.Success)?.data }
        .map { entries -> entries.flatMap { it.courses }.minOfOrNull { it.start } }
        .distinctUntilChanged()

    @OptIn(ExperimentalCoroutinesApi::class)
    val history: StateFlow<AppResult<HistoryState>?> = combine(weeks, firstDay) { weeks, first -> weeks to first }
        .flatMapLatest { (weeks, first) ->
            val today = LocalDate.now(clock)
            if (first == null || first.isAfter(today)) return@flatMapLatest flowOf(AppResult.Success(HistoryState(emptyList(), today, hasMore = false)))
            val from = maxOf(today.minusWeeks(weeks.toLong()).plusDays(1), first)
            repository.days(from, today).mapNotNull { result ->
                when (result) {
                    is AppResult.Success -> AppResult.Success(HistoryState(historyDays(result.data, today), from, hasMore = from.isAfter(first)))
                    is AppResult.Error -> result
                    AppResult.Loading -> null
                }
            }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    fun now(): LocalDateTime = LocalDateTime.now(clock)

    /** Older weeks, once the list nears its end. */
    fun loadMore() {
        val state = (history.value as? AppResult.Success)?.data ?: return
        if (state.hasMore) weeks.update { it + WeeksPerPage }
    }

    /**
     * Records [choice] for [slot], replacing any earlier recording; [DoseChoice.Reset] deletes it instead.
     * [DoseChoice.AnotherTime] goes through [recordAt] once picked.
     */
    fun record(slot: DoseSlot, choice: DoseChoice) = repository.recordChoice(slot, choice)

    /** Records [slot] taken at [at] (the "Another time" sheet). */
    fun recordAt(slot: DoseSlot, at: LocalDateTime) {
        repository.record(takenAt(slot, at, repository.newDoseId()))
    }

    companion object {
        const val WeeksPerPage = 4
    }
}
