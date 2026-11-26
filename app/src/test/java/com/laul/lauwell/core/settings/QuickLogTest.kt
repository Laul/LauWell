package com.laul.lauwell.core.settings

import com.laul.lauwell.core.catalog.MetricRegistry
import com.laul.lauwell.core.catalog.metrics.CardiovascularMetrics.BloodPressure
import com.laul.lauwell.core.catalog.metrics.MindMetrics.Mood
import com.laul.lauwell.core.catalog.metrics.SymptomMetrics.Fatigue
import org.junit.Assert.assertEquals
import org.junit.Test

class QuickLogTest {

    @Test
    fun `only metrics that exist and can be logged become chips`() {
        // Ostomy output and symptom aren't in the registry yet; blood pressure waits for the manual vs device rule.
        assertEquals(listOf(Fatigue, BloodPressure, Mood), quickLogChips(DefaultQuickLog, MetricRegistry.all))
    }

    @Test
    fun `a switched-off metric gets no chip`() {
        assertEquals(listOf(Fatigue, BloodPressure), quickLogChips(DefaultQuickLog, MetricRegistry.all - Mood))
    }
}
