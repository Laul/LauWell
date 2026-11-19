package com.laul.lauwell.feature.log

import androidx.lifecycle.ViewModel
import com.laul.lauwell.core.catalog.MetricDefinition
import com.laul.lauwell.core.common.AppResult
import com.laul.lauwell.core.entry.PreviousValue
import com.laul.lauwell.core.entry.entryRecord
import com.laul.lauwell.core.entry.previousEntry
import com.laul.lauwell.core.record.Measurement
import com.laul.lauwell.core.record.RecordRepository
import kotlinx.coroutines.flow.Flow
import java.time.Clock
import java.time.ZonedDateTime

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
    fun previous(metric: MetricDefinition, editing: Measurement?): Flow<PreviousValue?> =
        previousEntry(records, metric, editing, clock)
}
