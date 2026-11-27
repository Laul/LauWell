package com.laul.lauwell.feature.tracker

import com.laul.lauwell.core.catalog.MetricDefinition
import com.laul.lauwell.core.catalog.metrics.CardiovascularMetrics.BloodPressure
import com.laul.lauwell.core.catalog.metrics.CardiovascularMetrics.HeartRate
import com.laul.lauwell.core.catalog.metrics.MindMetrics.Mood
import com.laul.lauwell.core.record.Measurement
import com.laul.lauwell.core.record.Provenance
import com.laul.lauwell.core.record.RecordId
import com.laul.lauwell.core.record.Source
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.Instant

class EntryValueTest {

    private fun entry(metric: MetricDefinition, vararg values: Pair<String, Double>) = Measurement(
        id = RecordId("e"),
        metric = metric.id,
        time = Instant.parse("2026-11-25T12:00:00Z"),
        zoneOffset = null,
        values = values.toMap(),
        provenance = Provenance(Source.Manual, recordedAt = Instant.parse("2026-11-25T12:00:00Z")),
    )

    @Test
    fun `an entry's value with its unit`() {
        assertEquals("4/5", entryValue(entry(Mood, "value" to 4.0), Mood))
        assertEquals("72 bpm", entryValue(entry(HeartRate, "value" to 72.0), HeartRate))
        assertEquals("118/76 mmHg", entryValue(entry(BloodPressure, "systolic" to 118.0, "diastolic" to 76.0), BloodPressure))
    }
}
