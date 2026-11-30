package com.laul.lauwell.feature.log

import com.laul.lauwell.core.catalog.MetricId
import com.laul.lauwell.core.catalog.metrics.MindMetrics.Mood
import com.laul.lauwell.core.common.AppResult
import com.laul.lauwell.core.record.Measurement
import com.laul.lauwell.core.record.RecordId
import com.laul.lauwell.core.record.RecordRepository
import kotlinx.coroutines.flow.flowOf
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.Clock
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneOffset

class LogEntryViewModelTest {

    private val saved = mutableListOf<Measurement>()
    private val records = object : RecordRepository {
        override fun newId() = RecordId("new-${saved.size}")
        override fun measurements(metric: MetricId) = flowOf(AppResult.Success(emptyList<Measurement>()))
        override fun save(record: Measurement): AppResult<Unit> = AppResult.Success(Unit).also { saved += record }
        override fun delete(id: RecordId) = AppResult.Success(Unit)
    }
    private val viewModel = LogEntryViewModel(records, Clock.fixed(Instant.parse("2026-11-19T20:00:00Z"), ZoneOffset.UTC))
    private val today = LocalDate.of(2026, 11, 19)

    @Test
    fun `a new entry is saved on its day, untimed without a time, else at it`() {
        viewModel.save(Mood, mapOf("value" to 4.0), today.minusDays(2), null, original = null)
        viewModel.save(Mood, mapOf("value" to 3.0), today, LocalTime.of(7, 40), original = null)
        assertEquals(Instant.parse("2026-11-17T00:00:00Z"), saved[0].time)
        assertEquals(false, saved[0].timeSet)
        assertEquals(Instant.parse("2026-11-19T07:40:00Z"), saved[1].time)
        assertEquals(true, saved[1].timeSet)
    }

    @Test
    fun `an edit keeps its id, and its time unless the row changed`() {
        viewModel.save(Mood, mapOf("value" to 4.0), today, LocalTime.of(8, 13), original = null)
        val first = saved.single()
        viewModel.save(Mood, mapOf("value" to 2.0), today, LocalTime.of(8, 13), original = first)
        assertEquals(first.id, saved[1].id)
        assertEquals(first.time, saved[1].time)
        viewModel.save(Mood, mapOf("value" to 2.0), today.minusDays(1), null, original = first)
        assertEquals(first.id, saved[2].id)
        assertEquals(Instant.parse("2026-11-18T00:00:00Z"), saved[2].time)
        assertEquals(false, saved[2].timeSet)
    }
}
