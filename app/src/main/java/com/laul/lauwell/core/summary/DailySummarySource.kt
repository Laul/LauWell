package com.laul.lauwell.core.summary

import com.laul.lauwell.core.catalog.MetricDefinition
import com.laul.lauwell.core.common.AppResult
import com.laul.lauwell.core.healthconnect.SummaryStore
import com.laul.lauwell.core.healthconnect.daysFromReadings
import com.laul.lauwell.core.record.DailySummary
import com.laul.lauwell.core.record.DayValue
import com.laul.lauwell.core.record.RecordRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import java.time.LocalDate
import java.time.ZoneId

/**
 * Where a metric's daily summaries come from: the Health Connect cache (Room) for a synced metric,
 * your own entries (Room, synced to Postgres) for one you only log by hand (mood), and both for a
 * metric with both sources (heart rate, blood pressure), merged day by day ([mergeDays]). Screens read
 * summaries through this, never knowing which.
 */
class DailySummarySource(
    private val store: SummaryStore,
    private val records: RecordRepository,
    private val zone: () -> ZoneId = ZoneId::systemDefault,
) {
    fun summaries(metric: MetricDefinition, days: ClosedRange<LocalDate>): Flow<List<DailySummary>> {
        if (!metric.isManual) return store.summaries(metric.id, days)
        // Each day is summarised from its entries as the metric's aggregation asks; an unreadable list shows as no data.
        val entries = records.measurements(metric.id).map { result ->
            val readings = (result as? AppResult.Success)?.data.orEmpty()
            daysFromReadings(metric, readings, days, zone())
        }
        if (metric.healthConnectTypes.isEmpty()) return entries
        return combine(store.summaries(metric.id, days), entries, ::mergeDays)
    }
}

/**
 * The manual vs device rule (Notion: *Manual vs device rule for metrics with both sources*): both
 * count, neither replaces the other. A day with only one source keeps it as is; a day with both
 * merges each quantity ([mergeValue]) and keeps the device's apps as its origins. Sorted by day.
 */
internal fun mergeDays(device: List<DailySummary>, manual: List<DailySummary>): List<DailySummary> {
    val byDay = manual.associateBy { it.date }
    val merged = device.map { day ->
        val mine = byDay[day.date] ?: return@map day
        day.copy(
            values = day.values.mapValues { (key, value) -> mine.values[key]?.let { mergeValue(value, it) } ?: value },
            origins = day.origins + mine.origins,
        )
    }
    val deviceDays = device.map { it.date }.toSet()
    return (merged + manual.filter { it.date !in deviceDays }).sortedBy { it.date }
}

/**
 * One quantity of a day from both sources:
 * - a mean (blood pressure) takes your readings in, weighted by count. Without the device's count
 *   (Health Connect's aggregation gives none), the device's mean stays: one reading can't be weighed
 *   against an unknown number of samples;
 * - lowest–mean–highest (heart rate): your readings widen the lowest and highest, the device's mean
 *   stays, for the same reason (thousands of samples a day against one reading);
 * - a total adds both; the latest is whichever came last.
 */
internal fun mergeValue(device: DayValue, manual: DayValue): DayValue = when {
    device is DayValue.Mean && manual is DayValue.Mean -> {
        val deviceCount = device.count
        val manualCount = manual.count
        if (deviceCount == null || manualCount == null) {
            device
        } else {
            val count = deviceCount + manualCount
            DayValue.Mean((device.value * deviceCount + manual.value * manualCount) / count, count)
        }
    }
    device is DayValue.Range && manual is DayValue.Range -> {
        val low = minOf(device.min, manual.min)
        val high = maxOf(device.max, manual.max)
        DayValue.Range(low, device.average.coerceIn(low, high), high)
    }
    device is DayValue.Total && manual is DayValue.Total -> DayValue.Total(device.value + manual.value)
    device is DayValue.Last && manual is DayValue.Last -> if (manual.at.isAfter(device.at)) manual else device
    else -> error("A day is summarised one way: ${device.aggregation} vs ${manual.aggregation}")
}
