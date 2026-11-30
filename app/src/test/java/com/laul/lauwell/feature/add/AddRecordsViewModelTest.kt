package com.laul.lauwell.feature.add

import androidx.test.ext.junit.runners.AndroidJUnit4
import com.laul.lauwell.core.catalog.EverythingOnToggleRepository
import com.laul.lauwell.core.catalog.MetricId
import com.laul.lauwell.core.catalog.metrics.ActivityMetrics.Steps
import com.laul.lauwell.core.catalog.metrics.CardiovascularMetrics.BloodPressure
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
import java.time.LocalTime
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

    private fun cards() = viewModel.cards.value

    @Test
    fun `the phone picker adds on today, a second tap removes every card of the metric`() {
        viewModel.toggleSelected(Fatigue.id)
        assertEquals(listOf(Cell(Fatigue.id, today)), cards().map { it.cell })
        viewModel.setDay(cards().single().id, today.minusDays(1))
        viewModel.toggleSelected(Fatigue.id)
        assertEquals(emptyList<Card>(), cards())
    }

    @Test
    fun `plus on a cell always adds another card, removing the cell drops them all with their values`() {
        val cell = Cell(Mood.id, today.minusDays(2))
        val other = Cell(Mood.id, today)
        viewModel.addCard(cell)
        viewModel.addCard(cell)
        viewModel.addCard(other)
        assertEquals(2, count(cards(), cell))
        viewModel.setValues(cards().first().id, mapOf("value" to 4.0))
        viewModel.removeCell(cell)
        assertEquals(listOf(other), cards().map { it.cell })
        assertEquals(emptyMap<Int, Map<String, Double>>(), viewModel.values.value)
    }

    @Test
    fun `the table's counts follow a card's day`() {
        val thu = Cell(BloodPressure.id, today.minusDays(1))
        repeat(2) { viewModel.addCard(thu) }
        viewModel.setDay(cards().first().id, today.minusDays(2))
        assertEquals(1, count(cards(), thu))
        assertEquals(1, count(cards(), Cell(BloodPressure.id, today.minusDays(2))))
    }

    @Test
    fun `a card on today starts at the current time, which follows its day until the user sets it`() {
        viewModel.addCard(Cell(Mood.id, today))
        viewModel.addCard(Cell(Fatigue.id, today.minusDays(1)))
        val (mood, fatigue) = cards()
        assertEquals(LocalTime.of(20, 0), mood.time)
        assertEquals(null, fatigue.time)
        viewModel.setDay(mood.id, today.minusDays(2))
        assertEquals(null, cards()[0].time)
        viewModel.setDay(mood.id, today)
        assertEquals(LocalTime.of(20, 0), cards()[0].time)
        // Set by the user: it stays whatever the day.
        viewModel.setTime(mood.id, LocalTime.of(9, 5))
        viewModel.setDay(mood.id, today.minusDays(2))
        assertEquals(LocalTime.of(9, 5), cards()[0].time)
        // Cleared by the user: it stays cleared, even back on today.
        viewModel.setTime(fatigue.id, null)
        viewModel.setDay(fatigue.id, today)
        assertEquals(null, cards()[1].time)
    }

    @Test
    fun `a card keeps its id and values while its day and time change`() {
        viewModel.toggleSelected(Mood.id)
        val id = cards().single().id
        viewModel.setValues(id, mapOf("value" to 4.0))
        viewModel.setDay(id, today.minusDays(3))
        viewModel.setTime(id, LocalTime.of(7, 40))
        assertEquals(Card(id, Mood.id, today.minusDays(3), LocalTime.of(7, 40), timeSuggested = false), cards().single())
        assertEquals(mapOf(id to mapOf("value" to 4.0)), viewModel.values.value)
    }

    @Test
    fun `from a detail, the metric starts added on today, once`() {
        viewModel.preselect(Fatigue.id)
        assertEquals(listOf(Cell(Fatigue.id, today)), cards().map { it.cell })
        viewModel.drop(cards().single().id)
        viewModel.preselect(Fatigue.id)
        assertEquals(emptyList<Card>(), cards())
    }

    @Test
    fun `from a detail, nothing is added when it can't be logged by hand`() {
        viewModel.preselect(Steps.id)
        assertEquals(emptyList<Card>(), cards())
    }

    @Test
    fun `restart empties the screen`() {
        viewModel.toggleSelected(Mood.id)
        viewModel.setValues(cards().single().id, mapOf("value" to 4.0))
        viewModel.setQuery("fat")
        viewModel.restart()
        assertEquals(emptyList<Card>(), cards())
        assertEquals(emptyMap<Int, Map<String, Double>>(), viewModel.values.value)
        assertEquals("", viewModel.query.value)
    }

    @Test
    fun `save keeps the filled cards only, each on its day, at its time or untimed`() {
        viewModel.addCard(Cell(Mood.id, today))
        viewModel.addCard(Cell(Fatigue.id, today.minusDays(3)))
        viewModel.addCard(Cell(Fatigue.id, today))
        val (mood, pastFatigue) = cards()
        viewModel.setValues(mood.id, mapOf("value" to 4.0))
        viewModel.setTime(mood.id, LocalTime.of(7, 40))
        viewModel.setValues(pastFatigue.id, mapOf("value" to 6.0))
        assertEquals(AppResult.Success(2), viewModel.save())
        assertEquals(listOf(Mood.id, Fatigue.id), saved.map { it.metric })
        assertEquals(Instant.parse("2026-11-19T07:40:00Z"), saved[0].time)
        assertEquals(true, saved[0].timeSet)
        // No time picked: 00:00 of its day, untimed.
        assertEquals(Instant.parse("2026-11-16T00:00:00Z"), saved[1].time)
        assertEquals(false, saved[1].timeSet)
    }
}
