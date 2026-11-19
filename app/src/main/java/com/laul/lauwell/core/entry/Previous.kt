package com.laul.lauwell.core.entry

import com.laul.lauwell.core.catalog.EntryTemplate
import com.laul.lauwell.core.catalog.MetricDefinition
import com.laul.lauwell.core.common.AppResult
import com.laul.lauwell.core.record.Measurement
import com.laul.lauwell.core.record.RecordRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import java.time.Clock
import java.time.Instant
import java.time.LocalDate
import kotlin.math.roundToInt

/**
 * The severity stepper's hint, live: the entry before [editing] (or the latest one when adding),
 * for a metric on the severity template; always null for the others, which show no hint.
 */
fun previousEntry(records: RecordRepository, metric: MetricDefinition, editing: Measurement?, clock: Clock): Flow<PreviousValue?> {
    if (metric.entry != EntryTemplate.Severity) return flowOf(null)
    return records.measurements(metric.id).map { result ->
        val entries = (result as? AppResult.Success)?.data ?: return@map null
        previousValue(metric, entries, before = editing?.time ?: Instant.now(clock), editing, clock)
    }
}

/** The last of [entries] taken before [before], other than the one being edited, as the stepper shows it. */
fun previousValue(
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
