package com.laul.lauwell.feature.today

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.laul.lauwell.core.catalog.MetricDefinition
import com.laul.lauwell.core.catalog.MetricId
import com.laul.lauwell.core.catalog.MetricRegistry
import com.laul.lauwell.core.catalog.ToggleRepository
import com.laul.lauwell.core.common.AppResult
import com.laul.lauwell.core.healthconnect.HealthSync
import com.laul.lauwell.core.medication.DoseSlot
import com.laul.lauwell.core.medication.MedicationRepository
import com.laul.lauwell.core.settings.DefaultQuickLog
import com.laul.lauwell.core.settings.PinnedMetrics
import com.laul.lauwell.core.settings.pinnedTiles
import com.laul.lauwell.core.settings.quickLogChips
import com.laul.lauwell.core.summary.DailySummarySource
import com.laul.lauwell.core.summary.MetricSummary
import com.laul.lauwell.core.summary.metricSummaries
import com.laul.lauwell.core.ui.components.DoseChoice
import com.laul.lauwell.feature.medications.recordChoice
import com.laul.lauwell.feature.medications.takenAt
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.Clock
import java.time.LocalDateTime
import java.time.temporal.ChronoUnit

class TodayViewModel(
    toggleRepository: ToggleRepository,
    pinnedMetrics: PinnedMetrics,
    summarySource: DailySummarySource,
    private val healthSync: HealthSync,
    private val medications: MedicationRepository,
    private val clock: Clock,
) : ViewModel() {

    /** Null until both the pinned set and the switched-off set are read, so no tile flashes. */
    val pinned: StateFlow<List<MetricDefinition>?> =
        combine(pinnedMetrics.pinned, toggleRepository.switchedOff) { stored, switchedOff ->
            pinnedTiles(stored, MetricRegistry.visible(switchedOff))
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    /** The quick-log chips, in the default order; empty until the switched-off set is read. */
    val quickLog: StateFlow<List<MetricDefinition>> = toggleRepository.switchedOff
        .map { switchedOff -> quickLogChips(DefaultQuickLog, MetricRegistry.visible(switchedOff)) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    /** Each pinned metric's value, context line and goal progress, from its daily summaries. */
    val summaries: StateFlow<Map<MetricId, MetricSummary>> =
        metricSummaries(pinned.filterNotNull(), summarySource, clock)
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyMap())

    /** The time, each minute on the minute: the take shown moves on by itself, and at midnight the day does. */
    private val minutes: Flow<LocalDateTime> = flow {
        while (true) {
            val now = LocalDateTime.now(clock)
            emit(now)
            delay(ChronoUnit.MILLIS.between(now, now.truncatedTo(ChronoUnit.MINUTES).plusMinutes(1)).coerceAtLeast(1))
        }
    }

    /** The Medications section's take ([todayTake]); null hides the section (nothing due today, or still reading). */
    @OptIn(ExperimentalCoroutinesApi::class)
    val take: StateFlow<TodayTake?> = minutes.map { it.toLocalDate() }.distinctUntilChanged()
        .flatMapLatest { day -> medications.days(day, day.plusDays(1)) }
        .combine(minutes) { days, now -> (days as? AppResult.Success)?.data?.let { todayTake(it, now) } }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    /**
     * Records [choice] for [slot], replacing any earlier recording; [DoseChoice.Reset] deletes it instead.
     * [DoseChoice.AnotherTime] goes through [recordAt] once the time is picked.
     */
    fun record(slot: DoseSlot, choice: DoseChoice) = medications.recordChoice(slot, choice)

    /** Records [slot] taken at [at], any day (the "Another time" sheet). */
    fun recordAt(slot: DoseSlot, at: LocalDateTime) {
        medications.record(takenAt(slot, at, medications.newDoseId()))
    }

    /** Syncs the pinned metrics whose permission is granted; called whenever the screen resumes. */
    fun sync() {
        viewModelScope.launch { healthSync.sync(pinned.filterNotNull().first()) }
    }
}
