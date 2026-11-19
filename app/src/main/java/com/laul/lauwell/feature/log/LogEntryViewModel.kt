package com.laul.lauwell.feature.log

import androidx.lifecycle.ViewModel
import com.laul.lauwell.core.catalog.EntryTemplate
import com.laul.lauwell.core.catalog.MetricDefinition
import com.laul.lauwell.core.common.AppResult
import com.laul.lauwell.core.entry.PreviousValue
import com.laul.lauwell.core.entry.entryRecord
import com.laul.lauwell.core.entry.previousLabel
import com.laul.lauwell.core.record.Measurement
import com.laul.lauwell.core.record.RecordRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import java.time.Clock
import java.time.Instant
import java.time.LocalDate
import java.time.ZonedDateTime
import kotlin.math.roundToInt

/** Saves and deletes what the quick-log sheet collects, in your account. */
class LogEntryViewModel(private val records: RecordRepository, private val clock: Clock) : ViewModel() {

    /**
     * Saves [values] for [metric], taken now (the time of Save: no time field, design board K). With
     * an [original], that entry is updated in place and keeps its time.
     */
    fun save(metric: MetricDefinition, values: Map<String, Double>, original: Measurement?): AppResult<Unit> {
        val id = original?.id ?: records.newId()
        return records.save(entryRecord(id, metric, values, ZonedDateTime.now(clock), clock, original))
    }

    fun delete(entry: Measurement): AppResult<Unit> = records.delete(entry.id)

    /** The severity stepper's hint: the entry before [editing] (or the latest one), for a severity only. */
    fun previous(metric: MetricDefinition, editing: Measurement?): Flow<PreviousValue?> {
        if (metric.entry != EntryTemplate.Severity) return flowOf(null)
        return records.measurements(metric.id).map { result ->
            val entries = (result as? AppResult.Success)?.data ?: return@map null
            previousValue(metric, entries, before = editing?.time ?: Instant.now(clock), editing, clock)
        }
    }
}

/** The last of [entries] taken before [before], other than the one being edited, as the stepper shows it. */
internal fun previousValue(
    metric: MetricDefinition,
    entries: List<Measurement>,
    before: Instant,
    editing: Measurement?,
    clock: Clock,
): PreviousValue? {
    val key = metric.quantities.single().key
    val last = entries.lastOrNull { it.id != editing?.id && !it.time.isAfter(before) } ?: return null
    val value = last.values[key] ?: return null
    val day = last.time.atZone(last.zoneOffset ?: clock.zone).toLocalDate()
    return PreviousValue(value.roundToInt(), previousLabel(day, LocalDate.now(clock)))
}
