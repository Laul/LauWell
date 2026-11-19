package com.laul.lauwell.core.entry

import com.laul.lauwell.core.catalog.DataSource
import com.laul.lauwell.core.catalog.EntryTemplate
import com.laul.lauwell.core.catalog.MetricDefinition
import com.laul.lauwell.core.catalog.MetricId
import com.laul.lauwell.core.catalog.NavScreen
import com.laul.lauwell.core.catalog.Quantity
import com.laul.lauwell.core.catalog.StorageShape
import com.laul.lauwell.core.catalog.SubCategory
import com.laul.lauwell.core.catalog.metrics.ActivityMetrics.Steps
import com.laul.lauwell.core.catalog.metrics.CardiovascularMetrics.BloodPressure
import com.laul.lauwell.core.catalog.metrics.MindMetrics.Mood
import com.laul.lauwell.core.record.LinkRelation
import com.laul.lauwell.core.record.RecordId
import com.laul.lauwell.core.record.RecordLink
import com.laul.lauwell.core.record.Source
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Clock
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.ZonedDateTime

class EntryTest {

    private val zone = ZoneId.of("America/Montreal")
    private val clock = Clock.fixed(Instant.parse("2026-11-18T15:00:00Z"), zone)
    private val now = ZonedDateTime.now(clock)

    /** A symptom on the severity template, as the catalogue's fatigue will be. */
    private val Fatigue = MetricDefinition(
        id = MetricId("fatigue"),
        label = "Fatigue",
        subCategory = SubCategory.SymptomsSystemic,
        shape = StorageShape.Measurement,
        icon = 0,
        sources = setOf(DataSource.Manual),
        screens = setOf(NavScreen.Tracker),
        quantities = listOf(Quantity(key = "value", label = "Fatigue", unit = "/10", scale = 0..10)),
        entry = EntryTemplate.Severity,
    )

    @Test
    fun `a card is saved only when every value is set`() {
        assertFalse(isComplete(BloodPressure, emptyMap()))
        assertFalse(isComplete(BloodPressure, mapOf("systolic" to 118.0)))
        assertTrue(isComplete(BloodPressure, mapOf("systolic" to 118.0, "diastolic" to 76.0)))
        assertTrue(isComplete(Fatigue, mapOf("value" to 0.0)))
    }

    @Test
    fun `a new entry is a manual measurement taken at Save, in the local offset`() {
        val entry = entryRecord(RecordId("m1"), Fatigue, mapOf("value" to 0.0), now, clock)

        assertEquals(Fatigue.id, entry.metric)
        assertEquals(mapOf("value" to 0.0), entry.values)
        assertEquals(now.toInstant(), entry.time)
        assertEquals(ZoneOffset.ofHours(-5), entry.zoneOffset)
        assertEquals(Source.Manual, entry.provenance.source)
        assertNull(entry.note)
    }

    @Test
    fun `editing keeps the id, time, links, note and creation time, and stamps the edit`() {
        val earlier = ZonedDateTime.of(2026, 11, 16, 21, 0, 0, 0, zone)
        val first = entryRecord(RecordId("m1"), Mood, mapOf("value" to 2.0), earlier, Clock.fixed(earlier.toInstant(), zone))
            .copy(links = listOf(RecordLink(RecordId("enc"), LinkRelation.RecordedDuring)), note = "after a walk")
        val edited = entryRecord(first.id, Mood, mapOf("value" to 4.0), now, clock, original = first)

        assertEquals(first.id, edited.id)
        assertEquals(first.time, edited.time)
        assertEquals(first.links, edited.links)
        assertEquals("after a walk", edited.note)
        assertEquals(first.provenance.recordedAt, edited.provenance.recordedAt)
        assertEquals(Instant.now(clock), edited.provenance.editedAt)
        assertEquals(mapOf("value" to 4.0), edited.values)
    }

    @Test
    fun `blood pressure saves both numbers`() {
        val entry = entryRecord(RecordId("bp"), BloodPressure, mapOf("systolic" to 118.0, "diastolic" to 76.0), now, clock)
        assertEquals(mapOf("systolic" to 118.0, "diastolic" to 76.0), entry.values)
    }

    @Test(expected = IllegalArgumentException::class)
    fun `a value off the scale is refused`() {
        entryRecord(RecordId("m1"), Fatigue, mapOf("value" to 11.0), now, clock)
    }

    @Test(expected = IllegalArgumentException::class)
    fun `a step is a whole number`() {
        entryRecord(RecordId("m1"), Mood, mapOf("value" to 3.5), now, clock)
    }

    @Test(expected = IllegalArgumentException::class)
    fun `an incomplete card is not saved`() {
        entryRecord(RecordId("bp"), BloodPressure, mapOf("systolic" to 118.0), now, clock)
    }

    @Test(expected = IllegalArgumentException::class)
    fun `a metric without a template can't be logged`() {
        entryRecord(RecordId("s"), Steps, mapOf("count" to 3.0), now, clock)
    }

    @Test
    fun `severity words follow the design`() {
        assertEquals(
            listOf("No symptoms", "Barely there", "Mild", "Mild", "Moderate", "Moderate", "Moderate", "Strong", "Strong", "Severe", "Worst"),
            (0..10).map(::severityWord),
        )
    }

    @Test
    fun `the comparison says which way it moved, higher being worse`() {
        assertEquals(Comparison("Same as yesterday", Trend.Same), severityComparison(4, 4, "yesterday"))
        assertEquals(Comparison("+2 vs yesterday · worse", Trend.Worse), severityComparison(6, 4, "yesterday"))
        assertEquals(Comparison("−4 vs Mon · better", Trend.Better), severityComparison(0, 4, "Mon"))
    }

    @Test
    fun `the previous entry is today, yesterday, a weekday, then a date`() {
        val today = LocalDate.of(2026, 11, 18)
        assertEquals("today", previousLabel(today, today))
        assertEquals("yesterday", previousLabel(today.minusDays(1), today))
        assertEquals("Mon", previousLabel(LocalDate.of(2026, 11, 16), today))
        assertEquals("Thu", previousLabel(LocalDate.of(2026, 11, 12), today))
        assertEquals("11 Nov", previousLabel(LocalDate.of(2026, 11, 11), today))
    }

    @Test
    fun `number fields take digits, and decimals only where the quantity has them`() {
        val whole = Quantity(key = "systolic", label = "Systolic", unit = "mmHg")
        val decimal = Quantity(key = "kg", label = "Weight", unit = "kg", precision = 1)
        assertEquals("118", numberText("118", whole))
        assertNull(numberText("11.8", whole))
        assertNull(numberText("-5", whole))
        assertNull(numberText("1234567", whole))
        assertEquals("72.5", numberText("72,5", decimal))
        assertNull(numberText("72.55", decimal))
        assertEquals("", numberText("", whole))
    }
}
