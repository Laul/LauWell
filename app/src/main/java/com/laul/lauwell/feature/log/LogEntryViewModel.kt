package com.laul.lauwell.feature.log

import androidx.lifecycle.ViewModel
import com.laul.lauwell.core.catalog.MetricDefinition
import com.laul.lauwell.core.common.AppResult
import com.laul.lauwell.core.entry.PreviousValue
import com.laul.lauwell.core.entry.editedEntryTime
import com.laul.lauwell.core.entry.entryRecord
import com.laul.lauwell.core.entry.entryTime
import com.laul.lauwell.core.entry.previousEntry
import com.laul.lauwell.core.record.Measurement
import com.laul.lauwell.core.record.RecordRepository
import kotlinx.coroutines.flow.Flow
import java.time.Clock
import java.time.LocalDate
import java.time.LocalTime
import java.time.temporal.ChronoUnit

/** Saves and deletes what the quick-log sheet collects, in your account. */
class LogEntryViewModel(private val records: RecordRepository, private val clock: Clock) : ViewModel() {

    fun today(): LocalDate = LocalDate.now(clock)

    /** The time a new entry starts on: now, to the minute. */
    fun now(): LocalTime = LocalTime.now(clock).truncatedTo(ChronoUnit.MINUTES)

    /**
     * Saves [values] for [metric] on [day], at [time] or untimed (00:00 of that day, [entryTime]). With
     * an [original], that entry is updated in place; it keeps its exact time while its day and time
     * read as they were ([editedEntryTime]).
     */
    fun save(metric: MetricDefinition, values: Map<String, Double>, day: LocalDate, time: LocalTime?, original: Measurement?): AppResult<Unit> {
        val id = original?.id ?: records.newId()
        val at = original?.let { editedEntryTime(it, day, time, clock.zone) } ?: entryTime(day, time, clock.zone)
        return records.save(entryRecord(id, metric, values, at.at, clock, original, timeSet = at.timeSet))
    }

    fun delete(entry: Measurement): AppResult<Unit> = records.delete(entry.id)

    /** The severity stepper's hint: the entry before [editing] (or the latest one), for a severity only. */
    fun previous(metric: MetricDefinition, editing: Measurement?): Flow<PreviousValue?> =
        previousEntry(records, metric, editing, clock)
}
