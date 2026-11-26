package com.laul.lauwell.core.summary

import com.laul.lauwell.core.catalog.MetricId
import com.laul.lauwell.core.catalog.metrics.ActivityMetrics.Steps
import com.laul.lauwell.core.catalog.metrics.CardiovascularMetrics.BloodPressure
import com.laul.lauwell.core.catalog.metrics.MindMetrics.Mood
import com.laul.lauwell.core.common.AppResult
import com.laul.lauwell.core.healthconnect.SummaryStore
import com.laul.lauwell.core.healthconnect.SyncState
import com.laul.lauwell.core.record.DailySummary
import com.laul.lauwell.core.record.DataOrigin
import com.laul.lauwell.core.record.DayValue
import com.laul.lauwell.core.record.Measurement
import com.laul.lauwell.core.record.Provenance
import com.laul.lauwell.core.record.RecordId
import com.laul.lauwell.core.record.RecordRepository
import com.laul.lauwell.core.record.RecordingMethod
import com.laul.lauwell.core.record.Source
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset

class DailySummarySourceTest {

    private val day = LocalDate.of(2026, 10, 26)
    private val steps = DailySummary(Steps.id, day, mapOf("value" to DayValue.Total(6287.0)), emptySet())

    private fun mood(id: String, at: String, value: Double) = Measurement(
        id = RecordId(id),
        metric = Mood.id,
        time = Instant.parse(at),
        zoneOffset = ZoneOffset.ofHours(-4),
        values = mapOf("value" to value),
        provenance = Provenance(Source.Manual, recordingMethod = RecordingMethod.Manual, recordedAt = Instant.parse(at)),
    )

    private val garmin = DataOrigin("com.garmin.android.apps.connectmobile")

    // Three device readings on the day, averaging 118/76.
    private val deviceBp = DailySummary(
        BloodPressure.id,
        day,
        mapOf("systolic" to DayValue.Mean(118.0, 3), "diastolic" to DayValue.Mean(76.0, 3)),
        setOf(garmin),
    )

    private fun bp(id: String, at: String, systolic: Double, diastolic: Double) = Measurement(
        id = RecordId(id),
        metric = BloodPressure.id,
        time = Instant.parse(at),
        zoneOffset = ZoneOffset.UTC,
        values = mapOf("systolic" to systolic, "diastolic" to diastolic),
        provenance = Provenance(Source.Manual, recordingMethod = RecordingMethod.Manual, recordedAt = Instant.parse(at)),
    )

    private val source = DailySummarySource(
        store = object : SummaryStore {
            override fun summaries(metric: MetricId, days: ClosedRange<LocalDate>) =
                flowOf(if (metric == BloodPressure.id) listOf(deviceBp) else listOf(steps))
            override suspend fun replace(metric: MetricId, days: ClosedRange<LocalDate>, summaries: List<DailySummary>) = Unit
            override suspend fun syncState(metric: MetricId): SyncState? = null
            override suspend fun saveSyncState(metric: MetricId, state: SyncState) = Unit
            override fun lastSyncedAt(metric: MetricId): Flow<Instant?> = flowOf(null)
        },
        records = object : RecordRepository {
            override fun newId() = RecordId("new")
            override fun measurements(metric: MetricId) = flowOf(
                AppResult.Success(
                    if (metric == BloodPressure.id) {
                        listOf(bp("b1", "2026-10-26T08:00:00Z", 130.0, 85.0), bp("b2", "2026-10-25T08:00:00Z", 120.0, 80.0))
                    } else listOf(
                        mood("m1", "2026-10-26T12:00:00Z", 3.0),
                        mood("m2", "2026-10-26T20:00:00Z", 4.0),
                        mood("m3", "2026-10-20T12:00:00Z", 2.0), // before the days asked for
                    ),
                ),
            )
            override fun save(record: Measurement) = AppResult.Success(Unit)
            override fun delete(id: RecordId) = AppResult.Success(Unit)
        },
        zone = { ZoneOffset.UTC },
    )

    @Test
    fun `a synced metric reads the Health Connect cache`() = runBlocking {
        assertEquals(listOf(steps), source.summaries(Steps, day..day).first())
    }

    @Test
    fun `a manual metric reads your entries, each day as its aggregation asks`() = runBlocking {
        val days = source.summaries(Mood, day.minusDays(2)..day).first()
        assertEquals(listOf(day), days.map { it.date })
        // Mood keeps the day's lowest, mean and highest entry.
        assertEquals(mapOf("value" to DayValue.Range(3.0, 3.5, 4.0)), days.single().values)
    }

    @Test
    fun `a metric with both sources counts your readings alongside the device's`() = runBlocking {
        val days = source.summaries(BloodPressure, day.minusDays(1)..day).first()
        assertEquals(listOf(day.minusDays(1), day), days.map { it.date })
        // A day with only your reading shows it.
        assertEquals(DayValue.Mean(120.0, 1), days.first().values["systolic"])
        // Three device readings and yours: (118 * 3 + 130) / 4, (76 * 3 + 85) / 4.
        assertEquals(mapOf("systolic" to DayValue.Mean(121.0, 4), "diastolic" to DayValue.Mean(78.25, 4)), days.last().values)
        assertEquals(setOf(garmin), days.last().origins)
    }

    @Test
    fun `your heart rate widens the day's range, the device's mean stays`() {
        assertEquals(DayValue.Range(52.0, 71.0, 140.0), mergeValue(DayValue.Range(55.0, 71.0, 140.0), DayValue.Range(52.0, 52.0, 52.0)))
        assertEquals(DayValue.Range(55.0, 71.0, 150.0), mergeValue(DayValue.Range(55.0, 71.0, 140.0), DayValue.Range(150.0, 150.0, 150.0)))
    }

    @Test
    fun `a mean without the device's count keeps the device's`() {
        assertEquals(DayValue.Mean(62.0), mergeValue(DayValue.Mean(62.0), DayValue.Mean(70.0, 1)))
    }

    @Test
    fun `totals add up, the latest is the later one`() {
        assertEquals(DayValue.Total(1500.0), mergeValue(DayValue.Total(1000.0), DayValue.Total(500.0)))
        val early = DayValue.Last(70.0, Instant.parse("2026-10-26T08:00:00Z"))
        val late = DayValue.Last(80.0, Instant.parse("2026-10-26T09:00:00Z"))
        assertEquals(late, mergeValue(early, late))
        assertEquals(late, mergeValue(late, early))
    }
}
