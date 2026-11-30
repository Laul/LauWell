package com.laul.lauwell.feature.add

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.laul.lauwell.core.catalog.Category
import com.laul.lauwell.core.catalog.MetricDefinition
import com.laul.lauwell.core.catalog.MetricId
import com.laul.lauwell.core.catalog.MetricRegistry
import com.laul.lauwell.core.catalog.ToggleRepository
import com.laul.lauwell.core.common.AppResult
import com.laul.lauwell.core.entry.PreviousValue
import com.laul.lauwell.core.entry.entryRecord
import com.laul.lauwell.core.entry.entryTime
import com.laul.lauwell.core.entry.isComplete
import com.laul.lauwell.core.entry.previousEntry
import com.laul.lauwell.core.entry.suggestedTime
import com.laul.lauwell.core.record.RecordRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import java.time.Clock
import java.time.LocalDate
import java.time.LocalTime
import java.time.temporal.ChronoUnit

/** A square of the open Fold's week table (boards N, I): a metric on a day; it counts the cards there. */
data class Cell(val metric: MetricId, val day: LocalDate)

/**
 * One card of Add records (boards H and I): a metric, the day it is for and, optionally, its time of
 * day. A card's [id] stays while its day or time change; several cards can share a metric and a day
 * (blood pressure taken 3 to 6 times a day). While [timeSuggested], its time follows its day
 * ([suggestedTime]: now on today, none on an earlier day); setting or clearing it ends that.
 */
data class Card(
    val id: Int,
    val metric: MetricId,
    val day: LocalDate,
    val time: LocalTime? = null,
    val timeSuggested: Boolean = true,
) {
    val cell: Cell get() = Cell(metric, day)
}

/**
 * Add records (design board K on the phone, boards N and I on the open Fold): the cards added, each
 * with its day and optional time, then "Save N entries". One ViewModel for the route, shared by both
 * layouts, so what was added and entered survives Back from the cards, folding and unfolding.
 */
class AddRecordsViewModel(
    toggleRepository: ToggleRepository,
    private val records: RecordRepository,
    private val clock: Clock,
    from: AddFrom,
) : ViewModel() {

    enum class Step { Pick, Enter }

    /** What can be logged, visible metrics only; empty until the switched-off set is read. */
    val loggable: StateFlow<List<MetricDefinition>> = toggleRepository.switchedOff
        .map { loggable(MetricRegistry.visible(it)) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    private val _step = MutableStateFlow(Step.Pick)
    val step: StateFlow<Step> = _step.asStateFlow()

    private val _query = MutableStateFlow("")
    val query: StateFlow<String> = _query.asStateFlow()

    private val _expanded = MutableStateFlow(from.open)
    val expanded: StateFlow<Set<Category>> = _expanded.asStateFlow()

    /** The cards, in the order they were added ([cardOrder] gives the order shown). */
    private val _cards = MutableStateFlow<List<Card>>(emptyList())
    val cards: StateFlow<List<Card>> = _cards.asStateFlow()

    /** Each card's values by card id, then by `Quantity.key`; a card is absent until something is entered. */
    private val _values = MutableStateFlow<Map<Int, Map<String, Double>>>(emptyMap())
    val values: StateFlow<Map<Int, Map<String, Double>>> = _values.asStateFlow()

    private var nextId = 0

    /** Whether [preselect] already ran: the detail's metric is added once, not again after it was removed. */
    private var preselected = false

    fun today(): LocalDate = LocalDate.now(clock)

    private fun now(): LocalTime = LocalTime.now(clock).truncatedTo(ChronoUnit.MINUTES)

    fun setQuery(query: String) = _query.update { query }

    fun toggleExpanded(category: Category) = _expanded.update { if (category in it) it - category else it + category }

    /** The picker: adds a card for [id] on today, or removes every card of [id] with what they held. */
    fun toggleSelected(id: MetricId) {
        if (_cards.value.any { it.metric == id }) dropAll { it.metric == id } else add(Cell(id, today()))
    }

    /** The week table's "+" on [cell] (board I): always another card, on that day (3 blood pressures a day). */
    fun addCard(cell: Cell) = add(cell)

    /** The week table's × or long-press on [cell]: removes every card there, with what they held. */
    fun removeCell(cell: Cell) = dropAll { it.cell == cell }

    private fun add(cell: Cell) = _cards.update { it + Card(nextId++, cell.metric, cell.day, suggestedTime(cell.day, today(), now())) }

    /**
     * A card's day, picked in its strip; a time the user set stays, a suggested one follows the day.
     * The week table's counts follow ([count]).
     */
    fun setDay(id: Int, day: LocalDate) = _cards.update { cards ->
        cards.map { card ->
            when {
                card.id != id -> card
                card.timeSuggested -> card.copy(day = day, time = suggestedTime(day, today(), now()))
                else -> card.copy(day = day)
            }
        }
    }

    /** A card's time of day, or null for none (the entry is then saved untimed); from now on its own. */
    fun setTime(id: Int, time: LocalTime?) =
        _cards.update { cards -> cards.map { if (it.id == id) it.copy(time = time, timeSuggested = false) else it } }

    /**
     * Opened from a metric's detail (Fold open, board O): that metric is added on today (another
     * entry when it already has one), unless it can't be logged by hand. Once per screen.
     */
    fun preselect(id: MetricId) {
        if (preselected) return
        preselected = true
        val metric = MetricRegistry[id] ?: return
        if (metric.canLog && _cards.value.isEmpty()) add(Cell(id, today()))
    }

    /** "Log N metrics": on to the cards. */
    fun startEntry() {
        if (_cards.value.isNotEmpty()) _step.value = Step.Enter
    }

    /** Back from the cards, keeping the selection; [discard] also clears what was entered. */
    fun backToPicker(discard: Boolean) {
        if (discard) _values.value = emptyMap()
        _step.value = Step.Pick
    }

    fun setValues(id: Int, values: Map<String, Double>) =
        _values.update { if (values.isEmpty()) it - id else it + (id to values) }

    /** The × on a card: it leaves with its values; with none left, back to the picker. */
    fun drop(id: Int) = dropAll { it.id == id }

    private fun dropAll(which: (Card) -> Boolean) {
        val gone = _cards.value.filter(which).map { it.id }.toSet()
        _cards.update { cards -> cards.filterNot { it.id in gone } }
        _values.update { it - gone }
        if (_cards.value.isEmpty()) _step.value = Step.Pick
    }

    /** "Clear" (Fold open): every cell and what its card held. */
    fun clear() {
        _cards.value = emptyList()
        _values.value = emptyMap()
        _step.value = Step.Pick
    }

    /** Back to an empty screen (add mode closed or saved on the Tracker week board). */
    fun restart() {
        _query.value = ""
        clear()
    }

    fun previous(metric: MetricDefinition): Flow<PreviousValue?> = previousEntry(records, metric, editing = null, clock)

    /**
     * "Save N entries": every card with all its values becomes an entry on its day, at its time or
     * untimed ([entryTime]); cards with nothing (or part of a pair) are skipped, never blocking the
     * others. Stops at the first failure, with what was saved before it kept.
     */
    fun save(): AppResult<Int> {
        val toSave = filled(cardOrder(_cards.value), _values.value)
        toSave.forEach { (card, metric, values) ->
            val time = entryTime(card.day, card.time, clock.zone)
            val result = records.save(entryRecord(records.newId(), metric, values, time.at, clock, timeSet = time.timeSet))
            if (result is AppResult.Error) return result
        }
        return AppResult.Success(toSave.size)
    }
}

/** How many of [cards] are on [cell]: the count in the week table's cell (board I). */
internal fun count(cards: List<Card>, cell: Cell): Int = cards.count { it.cell == cell }

/** A card ready to save: the card, its metric and its values. */
internal data class FilledCard(val card: Card, val metric: MetricDefinition, val values: Map<String, Double>)

/** The cards that are complete, in the given order, with their values. */
internal fun filled(cards: List<Card>, values: Map<Int, Map<String, Double>>): List<FilledCard> =
    cards.mapNotNull { card ->
        val metric = MetricRegistry[card.metric] ?: return@mapNotNull null
        val entered = values[card.id] ?: return@mapNotNull null
        FilledCard(card, metric, entered).takeIf { isComplete(metric, entered) }
    }

/** The cards' order, phone and open Fold (boards H, I): newest day first, then registry order, then as added. */
internal fun cardOrder(cards: List<Card>): List<Card> {
    val rank = MetricRegistry.all.withIndex().associate { (index, metric) -> metric.id to index }
    return cards.sortedWith(compareByDescending<Card> { it.day }.thenBy { rank[it.metric] ?: Int.MAX_VALUE }.thenBy { it.id })
}
