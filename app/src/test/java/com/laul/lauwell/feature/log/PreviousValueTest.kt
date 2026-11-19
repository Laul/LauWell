package com.laul.lauwell.feature.log

import com.laul.lauwell.core.catalog.metrics.SymptomMetrics.Fatigue
import com.laul.lauwell.core.entry.PreviousValue
import com.laul.lauwell.core.record.Measurement
import com.laul.lauwell.core.record.Provenance
import com.laul.lauwell.core.record.RecordId
import com.laul.lauwell.core.record.RecordingMethod
import com.laul.lauwell.core.record.Source
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.Clock
import java.time.Instant
import java.time.ZoneId
import java.time.ZoneOffset

class PreviousValueTest {

    // 10:00 on Wed 18 Nov in Montreal.
    private val clock = Clock.fixed(Instant.parse("2026-11-18T15:00:00Z"), ZoneId.of("America/Montreal"))

    private fun entry(id: String, at: String, value: Double) = Measurement(
        RecordId(id), Fatigue.id, Instant.parse(at), ZoneOffset.ofHours(-5), mapOf("value" to value),
        Provenance(Source.Manual, recordingMethod = RecordingMethod.Manual, recordedAt = Instant.parse(at)),
    )

    private val entries = listOf(
        entry("a", "2026-11-16T14:00:00Z", 6.0),
        // 21:00 on the 17th in Montreal, though the 18th in UTC.
        entry("b", "2026-11-18T02:00:00Z", 4.0),
    )

    @Test
    fun `a new entry compares with the latest one, on its local day`() {
        assertEquals(PreviousValue(4, "yesterday"), previousValue(Fatigue, entries, Instant.now(clock), editing = null, clock))
    }

    @Test
    fun `an edited entry compares with the one before it`() {
        val editing = entries[1]
        assertEquals(PreviousValue(6, "Mon"), previousValue(Fatigue, entries, editing.time, editing, clock))
    }

    @Test
    fun `no previous entry, no hint`() {
        assertNull(previousValue(Fatigue, emptyList(), Instant.now(clock), editing = null, clock))
        assertNull(previousValue(Fatigue, entries.take(1), entries[0].time, entries[0], clock))
    }
}
