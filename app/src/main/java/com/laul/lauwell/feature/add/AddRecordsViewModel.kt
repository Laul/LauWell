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
import java.time.ZonedDateTime

/**
 * Add records, both steps (design board K): picking metrics, then one card per metric. One ViewModel
 * for the route, so the selection and what was entered survive Back from the cards, folding and
 * unfolding, and (later) the Fold's split pane showing both steps at once.
 */
class AddRecordsViewModel(
    toggleRepository: ToggleRepository,
    private val records: RecordRepository,
    private val clock: Clock,
    from: AddFrom,
    /** Metrics ticked from the start: the one on screen, for the Fold's day pane (board H3). */
    private val preselected: List<MetricId> = emptyList(),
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

    /** The chosen metrics, in the order they were picked: the cards' order. */
    private val _selected = MutableStateFlow(preselected)
    val selected: StateFlow<List<MetricId>> = _selected.asStateFlow()

    /** Each card's values, by `Quantity.key`; a metric is absent until something is entered. */
    private val _values = MutableStateFlow<Map<MetricId, Map<String, Double>>>(emptyMap())
    val values: StateFlow<Map<MetricId, Map<String, Double>>> = _values.asStateFlow()

    fun setQuery(query: String) = _query.update { query }

    fun toggleExpanded(category: Category) = _expanded.update { if (category in it) it - category else it + category }

    /** Picks or unpicks [id]; unpicking drops what its card held. */
    fun toggleSelected(id: MetricId) {
        if (id in _selected.value) drop(id) else _selected.update { it + id }
    }

    /** "Log N metrics": on to the cards. */
    fun startEntry() {
        if (_selected.value.isNotEmpty()) _step.value = Step.Enter
    }

    /** Back from the cards, keeping the selection; [discard] also clears what was entered. */
    fun backToPicker(discard: Boolean) {
        if (discard) _values.value = emptyMap()
        _step.value = Step.Pick
    }

    fun setValues(id: MetricId, values: Map<String, Double>) =
        _values.update { if (values.isEmpty()) it - id else it + (id to values) }

    /** The × on a card: the metric leaves the selection; with none left, back to the picker. */
    fun drop(id: MetricId) {
        _selected.update { it - id }
        _values.update { it - id }
        if (_selected.value.isEmpty()) _step.value = Step.Pick
    }

    /** Back to how it opened (the day pane, closed or saved): the starting selection, nothing entered. */
    fun restart() {
        _query.value = ""
        _selected.value = preselected
        _values.value = emptyMap()
        _step.value = Step.Pick
    }

    fun previous(metric: MetricDefinition): Flow<PreviousValue?> = previousEntry(records, metric, editing = null, clock)

    /**
     * "Save N entries": every selected card with all its values becomes an entry taken now; cards
     * with nothing (or part of a pair) are skipped, never blocking the others. Stops at the first
     * failure, with what was saved before it kept.
     */
    fun save(): AppResult<Int> {
        val now = ZonedDateTime.now(clock)
        val toSave = filled(_selected.value, _values.value)
        toSave.forEach { (metric, values) ->
            val result = records.save(entryRecord(records.newId(), metric, values, now, clock))
            if (result is AppResult.Error) return result
        }
        return AppResult.Success(toSave.size)
    }
}

/** The selected metrics whose card is complete, in card order, with their values. */
internal fun filled(selected: List<MetricId>, values: Map<MetricId, Map<String, Double>>): List<Pair<MetricDefinition, Map<String, Double>>> =
    selected.mapNotNull { id ->
        val metric = MetricRegistry[id] ?: return@mapNotNull null
        val entered = values[id] ?: return@mapNotNull null
        (metric to entered).takeIf { isComplete(metric, entered) }
    }
