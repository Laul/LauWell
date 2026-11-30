package com.laul.lauwell.core.entry

import com.laul.lauwell.core.catalog.Quantity
import com.laul.lauwell.core.catalog.metrics.ActivityMetrics.Steps
import com.laul.lauwell.core.catalog.metrics.CardiovascularMetrics.BloodPressure
import com.laul.lauwell.core.catalog.metrics.MindMetrics.Mood
import com.laul.lauwell.core.catalog.metrics.SymptomMetrics.Fatigue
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
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.ZonedDateTime

class EntryTest {

    private val zone = ZoneId.of("America/Montreal")
    private val clock = Clock.fixed(Instant.parse("2026-11-18T15:00:00Z"), zone)
    private val now = ZonedDateTime.now(clock)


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
    fun `editing keeps the id, links, note and creation time, takes the time given, and stamps the edit`() {
        val earlier = ZonedDateTime.of(2026, 11, 16, 21, 0, 0, 0, zone)
        val first = entryRecord(RecordId("m1"), Mood, mapOf("value" to 2.0), earlier, Clock.fixed(earlier.toInstant(), zone))
            .copy(links = listOf(RecordLink(RecordId("enc"), LinkRelation.RecordedDuring)), note = "after a walk")
        val edited = entryRecord(first.id, Mood, mapOf("value" to 4.0), now, clock, original = first)

        assertEquals(first.id, edited.id)
        assertEquals(now.toInstant(), edited.time)
        assertEquals(first.links, edited.links)
        assertEquals("after a walk", edited.note)
        assertEquals(first.provenance.recordedAt, edited.provenance.recordedAt)
        assertEquals(Instant.now(clock), edited.provenance.editedAt)
        assertEquals(mapOf("value" to 4.0), edited.values)
    }

    @Test
    fun `a chosen time is kept, without one the entry sits at the start of its day, untimed`() {
        val day = LocalDate.of(2026, 11, 25)
        assertEquals(EntryTime(ZonedDateTime.of(day, LocalTime.of(8, 15), zone), timeSet = true), entryTime(day, LocalTime.of(8, 15), zone))
        assertEquals(EntryTime(ZonedDateTime.of(day, LocalTime.MIDNIGHT, zone), timeSet = false), entryTime(day, null, zone))
        // Where the clock jumps at midnight (Santiago, 2026-09-06), the day starts at 01:00.
        val santiago = ZoneId.of("America/Santiago")
        assertEquals(LocalTime.of(1, 0), entryTime(LocalDate.of(2026, 9, 6), null, santiago).at.toLocalTime())
    }

    @Test
    fun `an untimed entry says so`() {
        val at = entryTime(LocalDate.of(2026, 11, 25), null, zone)
        val first = entryRecord(RecordId("m1"), Mood, mapOf("value" to 2.0), at.at, clock, timeSet = at.timeSet)
        assertFalse(first.timeSet)
        assertEquals(at.at.toInstant(), first.time)
        assertEquals(LocalDate.of(2026, 11, 25) to null, entryDayTime(first, zone))
        assertTrue(entryRecord(RecordId("m2"), Mood, mapOf("value" to 4.0), now, clock).timeSet)
    }

    @Test
    fun `an edit keeps its exact time while its row reads the same, and moves when it changes`() {
        // 8:13 PM in Vancouver, read back in Montreal: the row shows its own offset's day and time.
        val vancouver = ZonedDateTime.of(2026, 11, 20, 20, 13, 0, 0, ZoneId.of("America/Vancouver"))
        val first = entryRecord(RecordId("m1"), Mood, mapOf("value" to 2.0), vancouver, clock)
        val (day, time) = entryDayTime(first, zone)
        assertEquals(LocalDate.of(2026, 11, 20) to LocalTime.of(20, 13), day to time)
        assertEquals(EntryTime(vancouver.withZoneSameInstant(vancouver.offset), true), editedEntryTime(first, day, time, zone))
        // Moved to the day before, no time: the start of that day, here, untimed.
        assertEquals(entryTime(day.minusDays(1), null, zone), editedEntryTime(first, day.minusDays(1), null, zone))
        assertEquals(entryTime(day, LocalTime.of(20, 15), zone), editedEntryTime(first, day, LocalTime.of(20, 15), zone))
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
