package com.laul.lauwell.feature.add

import androidx.test.ext.junit.runners.AndroidJUnit4
import com.laul.lauwell.core.catalog.EverythingOnToggleRepository
import com.laul.lauwell.core.catalog.MetricId
import com.laul.lauwell.core.catalog.metrics.CardiovascularMetrics.HeartRate
import com.laul.lauwell.core.catalog.metrics.MindMetrics.Mood
import com.laul.lauwell.core.catalog.metrics.SymptomMetrics.Fatigue
import com.laul.lauwell.core.common.AppResult
import com.laul.lauwell.core.record.Measurement
import com.laul.lauwell.core.record.RecordId
import com.laul.lauwell.core.record.RecordRepository
import kotlinx.coroutines.flow.flowOf
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import java.time.Clock
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset

@RunWith(AndroidJUnit4::class)
class AddRecordsViewModelTest {

    private val saved = mutableListOf<Measurement>()
    private val records = object : RecordRepository {
        override fun newId() = RecordId("new-${saved.size}")
        override fun measurements(metric: MetricId) = flowOf(AppResult.Success(emptyList<Measurement>()))
        override fun save(record: Measurement): AppResult<Unit> = AppResult.Success(Unit).also { saved += record }
        override fun delete(id: RecordId) = AppResult.Success(Unit)
    }
    private val clock = Clock.fixed(Instant.parse("2026-11-19T20:00:00Z"), ZoneOffset.UTC)

    private val viewModel = AddRecordsViewModel(EverythingOnToggleRepository, records, clock, AddFrom.Tracker)
    private val today = LocalDate.of(2026, 11, 19)

    @Test
    fun `the phone picker adds on today, a second tap removes`() {
        viewModel.toggleSelected(Fatigue.id)
        assertEquals(listOf(Cell(Fatigue.id, today)), viewModel.cells.value)
        viewModel.toggleSelected(Fatigue.id)
        assertEquals(emptyList<Cell>(), viewModel.cells.value)
    }

    @Test
    fun `removing a cell drops what its card held`() {
        val cell = Cell(Mood.id, today.minusDays(2))
        viewModel.toggle(cell)
        viewModel.setValues(cell, mapOf("value" to 4.0))
        viewModel.toggle(cell)
        assertEquals(emptyMap<Cell, Map<String, Double>>(), viewModel.values.value)
    }

    @Test
    fun `from a detail, the metric starts added on today, once`() {
        viewModel.preselect(Fatigue.id, recordedToday = false)
        assertEquals(listOf(Cell(Fatigue.id, today)), viewModel.cells.value)
        viewModel.drop(Cell(Fatigue.id, today))
        viewModel.preselect(Fatigue.id, recordedToday = false)
        assertEquals(emptyList<Cell>(), viewModel.cells.value)
    }

    @Test
    fun `from a detail, nothing is added when it is recorded today or can't be logged by hand`() {
        viewModel.preselect(Fatigue.id, recordedToday = true)
        assertEquals(emptyList<Cell>(), viewModel.cells.value)
        val other = AddRecordsViewModel(EverythingOnToggleRepository, records, clock, AddFrom.Tracker)
        other.preselect(HeartRate.id, recordedToday = false)
        assertEquals(emptyList<Cell>(), other.cells.value)
    }

    @Test
    fun `restart empties the screen`() {
        viewModel.toggleSelected(Mood.id)
        viewModel.setValues(Cell(Mood.id, today), mapOf("value" to 4.0))
        viewModel.setQuery("fat")
        viewModel.restart()
        assertEquals(emptyList<Cell>(), viewModel.cells.value)
        assertEquals(emptyMap<Cell, Map<String, Double>>(), viewModel.values.value)
        assertEquals("", viewModel.query.value)
    }

    @Test
    fun `save keeps the filled cards only, each on its day`() {
        val todayMood = Cell(Mood.id, today)
        val pastFatigue = Cell(Fatigue.id, today.minusDays(3))
        viewModel.toggle(todayMood)
        viewModel.toggle(pastFatigue)
        viewModel.toggle(Cell(Fatigue.id, today))
        viewModel.setValues(todayMood, mapOf("value" to 4.0))
        viewModel.setValues(pastFatigue, mapOf("value" to 6.0))
        assertEquals(AppResult.Success(2), viewModel.save())
        assertEquals(listOf(Mood.id, Fatigue.id), saved.map { it.metric })
        assertEquals(Instant.parse("2026-11-19T20:00:00Z"), saved[0].time)
        assertEquals(Instant.parse("2026-11-16T20:00:00Z"), saved[1].time)
    }
}
