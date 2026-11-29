package com.laul.lauwell.feature.add

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.laul.lauwell.core.catalog.Category
import com.laul.lauwell.core.catalog.MetricDefinition
import com.laul.lauwell.core.catalog.MetricId
import com.laul.lauwell.core.catalog.MetricRegistry
import com.laul.lauwell.core.catalog.ToggleRepository
import com.laul.lauwell.core.common.AppResult
import com.laul.lauwell.core.entry.EntryTime
import com.laul.lauwell.core.entry.PreviousValue
import com.laul.lauwell.core.entry.entryRecord
import com.laul.lauwell.core.entry.entryTime
import com.laul.lauwell.core.entry.isComplete
import com.laul.lauwell.core.entry.previousEntry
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
import java.time.ZonedDateTime

/**
 * One card of Add records: a metric on a day. On the phone every card is on today; on the open Fold
 * a card is a cell of the week table (board N), so any day of the week.
 */
data class Cell(val metric: MetricId, val day: LocalDate)

/**
 * Add records (design board K on the phone, board N on the open Fold): the cells added, then one
 * card per cell. One ViewModel for the route, shared by both layouts, so what was added and entered
 * survives Back from the cards, folding and unfolding.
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

    /** The added cells, in the order they were added: the phone's card order. */
    private val _cells = MutableStateFlow<List<Cell>>(emptyList())
    val cells: StateFlow<List<Cell>> = _cells.asStateFlow()

    /** Each card's values, by `Quantity.key`; a cell is absent until something is entered. */
    private val _values = MutableStateFlow<Map<Cell, Map<String, Double>>>(emptyMap())
    val values: StateFlow<Map<Cell, Map<String, Double>>> = _values.asStateFlow()

    /** Whether [preselect] already ran: the detail's metric is added once, not again after it was removed. */
    private var preselected = false

    fun today(): LocalDate = LocalDate.now(clock)

    fun setQuery(query: String) = _query.update { query }

    fun toggleExpanded(category: Category) = _expanded.update { if (category in it) it - category else it + category }

    /** The phone picker: picks or unpicks [id] on today. */
    fun toggleSelected(id: MetricId) = toggle(Cell(id, today()))

    /** Adds [cell], or removes it with what its card held. */
    fun toggle(cell: Cell) {
        if (cell in _cells.value) drop(cell) else _cells.update { it + cell }
    }

    /**
     * Opened from a metric's detail (Fold open, board O): that metric is added on today (another
     * entry when it already has one), unless it can't be logged by hand. Once per screen.
     */
    fun preselect(id: MetricId) {
        if (preselected) return
        preselected = true
        val metric = MetricRegistry[id] ?: return
        if (metric.canLog && _cells.value.isEmpty()) _cells.value = listOf(Cell(id, today()))
    }

    /** "Log N metrics": on to the cards. */
    fun startEntry() {
        if (_cells.value.isNotEmpty()) _step.value = Step.Enter
    }

    /** Back from the cards, keeping the selection; [discard] also clears what was entered. */
    fun backToPicker(discard: Boolean) {
        if (discard) _values.value = emptyMap()
        _step.value = Step.Pick
    }

    fun setValues(cell: Cell, values: Map<String, Double>) =
        _values.update { if (values.isEmpty()) it - cell else it + (cell to values) }

    /** The × on a card, or a second tap on its cell: the cell leaves; with none left, back to the picker. */
    fun drop(cell: Cell) {
        _cells.update { it - cell }
        _values.update { it - cell }
        if (_cells.value.isEmpty()) _step.value = Step.Pick
    }

    /** "Clear" (Fold open): every cell and what its card held. */
    fun clear() {
        _cells.value = emptyList()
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
     * "Save N entries": every card with all its values becomes an entry ([entryTime]); cards with
     * nothing (or part of a pair) are skipped, never blocking the others. Stops at the first failure,
     * with what was saved before it kept.
     */
    fun save(): AppResult<Int> {
        val now = ZonedDateTime.now(clock)
        val toSave = filled(_cells.value, _values.value)
        toSave.forEach { (cell, metric, values) ->
            val time = cardTime(cell.day, now)
            val result = records.save(entryRecord(records.newId(), metric, values, time.at, clock, timeSet = time.timeSet))
            if (result is AppResult.Error) return result
        }
        return AppResult.Success(toSave.size)
    }
}

/** A card ready to save: its cell, its metric and its values. */
internal data class FilledCard(val cell: Cell, val metric: MetricDefinition, val values: Map<String, Double>)

/** The cells whose card is complete, in the given order, with their values. */
internal fun filled(cells: List<Cell>, values: Map<Cell, Map<String, Double>>): List<FilledCard> =
    cells.mapNotNull { cell ->
        val metric = MetricRegistry[cell.metric] ?: return@mapNotNull null
        val entered = values[cell] ?: return@mapNotNull null
        FilledCard(cell, metric, entered).takeIf { isComplete(metric, entered) }
    }

/**
 * When a card's entry on [day] is taken ([entryTime]): another day has no time of day (00:00, untimed).
 * Today keeps [now], the time of Save, only until the cards get their time tile (Notion: *Add records
 * cards: data first and large + date/time row*), which makes today untimed too unless a time is set.
 */
internal fun cardTime(day: LocalDate, now: ZonedDateTime): EntryTime =
    entryTime(day, now.toLocalTime().takeIf { day == now.toLocalDate() }, now.zone)

/** The cards' order on the open Fold (board N): newest day first, then registry order. */
internal fun cardOrder(cells: List<Cell>): List<Cell> {
    val rank = MetricRegistry.all.withIndex().associate { (index, metric) -> metric.id to index }
    return cells.sortedWith(compareByDescending<Cell> { it.day }.thenBy { rank[it.metric] ?: Int.MAX_VALUE })
}
