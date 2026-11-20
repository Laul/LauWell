package com.laul.lauwell.feature.add

import androidx.test.ext.junit.runners.AndroidJUnit4
import com.laul.lauwell.core.catalog.EverythingOnToggleRepository
import com.laul.lauwell.core.catalog.MetricId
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

    // The open Fold's "Add to this day" pane, opened from Fatigue's detail.
    private val pane = AddRecordsViewModel(EverythingOnToggleRepository, records, clock, AddFrom.Tracker, listOf(Fatigue.id))

    @Test
    fun `the metric on screen starts ticked`() {
        assertEquals(listOf(Fatigue.id), pane.selected.value)
    }

    @Test
    fun `restart goes back to how the pane opened`() {
        pane.toggleSelected(Mood.id)
        pane.setValues(Mood.id, mapOf("value" to 4.0))
        pane.toggleSelected(Fatigue.id)
        pane.restart()
        assertEquals(listOf(Fatigue.id), pane.selected.value)
        assertEquals(emptyMap<MetricId, Map<String, Double>>(), pane.values.value)
    }

    @Test
    fun `save keeps the filled cards only`() {
        pane.toggleSelected(Mood.id)
        pane.setValues(Mood.id, mapOf("value" to 4.0))
        assertEquals(AppResult.Success(1), pane.save())
        assertEquals(listOf(Mood.id), saved.map { it.metric })
    }
}
