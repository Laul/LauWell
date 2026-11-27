package com.laul.lauwell.core.catalog

import androidx.health.connect.client.records.HeartRateRecord
import com.laul.lauwell.core.catalog.metrics.CardiovascularMetrics
import com.laul.lauwell.core.catalog.metrics.MindMetrics
import org.junit.Assert.assertEquals
import org.junit.Test

class MetricDefinitionTest {

    private fun quantity(key: String) = Quantity(key = key, label = key, unit = "")

    private fun metric(
        subCategory: SubCategory,
        shape: StorageShape,
        quantities: List<Quantity> = emptyList(),
        chartKind: ChartKind? = null,
        sources: Set<DataSource> = setOf(DataSource.Manual),
        screens: Set<NavScreen> = setOf(NavScreen.Tracker),
    ) = MetricDefinition(
        MetricId("x"), "X", subCategory, shape,
        icon = 0, sources = sources, screens = screens, quantities = quantities, chartKind = chartKind,
    )

    @Test(expected = IllegalArgumentException::class)
    fun `a measurement needs a quantity`() {
        metric(SubCategory.VitalsMetabolic, StorageShape.Measurement)
    }

    @Test(expected = IllegalArgumentException::class)
    fun `quantity keys are unique`() {
        metric(SubCategory.VitalsMetabolic, StorageShape.Measurement, quantities = listOf(quantity("a"), quantity("a")))
    }

    @Test(expected = IllegalArgumentException::class)
    fun `a chart needs an aggregation`() {
        metric(
            SubCategory.VitalsMetabolic, StorageShape.Measurement,
            quantities = listOf(quantity("a")),
            chartKind = ChartKind.Line,
        )
    }

    @Test(expected = IllegalArgumentException::class)
    fun `metric ids are snake_case`() {
        MetricId("Heart Rate")
    }

    @Test(expected = IllegalArgumentException::class)
    fun `a metric needs a source`() {
        metric(SubCategory.SymptomsPain, StorageShape.Event, sources = emptySet())
    }

    @Test(expected = IllegalArgumentException::class)
    fun `a metric needs a screen`() {
        metric(SubCategory.SymptomsPain, StorageShape.Event, screens = emptySet())
    }

    @Test
    fun `manual when it can be logged by hand`() {
        assertEquals(false, metric(SubCategory.SymptomsPain, StorageShape.Event, sources = setOf(DataSource.Wearable)).isManual)
        assertEquals(true, metric(SubCategory.SymptomsPain, StorageShape.Event, sources = setOf(DataSource.Wearable, DataSource.Manual)).isManual)
    }

    @Test(expected = IllegalArgumentException::class)
    fun `only a wearable metric is read from Health Connect`() {
        MetricDefinition(
            MetricId("x"), "X", SubCategory.SymptomsPain, StorageShape.Event,
            icon = 0, sources = setOf(DataSource.Manual), screens = setOf(NavScreen.Tracker),
            healthConnectTypes = setOf(HeartRateRecord::class),
        )
    }

    @Test
    fun `a metric can be pinned when it has a number to summarise`() {
        assertEquals(true, CardiovascularMetrics.HeartRate.canPin)
        assertEquals(false, CardiovascularMetrics.EcgTrace.canPin)
    }

    @Test
    fun `category comes from the sub-category`() {
        val metric = metric(SubCategory.SymptomsPain, StorageShape.Event)
        assertEquals(Category.Symptoms, metric.category)
    }

    @Test(expected = IllegalArgumentException::class)
    fun `a severity is one quantity on 0 to 10`() {
        MetricDefinition(
            MetricId("x"), "X", SubCategory.SymptomsSystemic, StorageShape.Measurement,
            icon = 0, sources = setOf(DataSource.Manual), screens = setOf(NavScreen.Tracker),
            quantities = listOf(Quantity(key = "value", label = "X", unit = "/10", scale = 1..10)),
            entry = EntryTemplate.Severity,
        )
    }

    @Test(expected = IllegalArgumentException::class)
    fun `only a manual metric has an entry template`() {
        MetricDefinition(
            MetricId("x"), "X", SubCategory.VitalsMetabolic, StorageShape.Measurement,
            icon = 0, sources = setOf(DataSource.Wearable), screens = setOf(NavScreen.Tracker),
            quantities = listOf(quantity("a")), entry = EntryTemplate.Numbers,
        )
    }

    @Test
    fun `a metric with an entry template is offered for logging, also when read from Health Connect`() {
        assertEquals(true, MindMetrics.Mood.canLog)
        // Blood pressure: your readings count alongside the device's (manual vs device rule).
        assertEquals(true, CardiovascularMetrics.BloodPressure.canLog)
        assertEquals(true, CardiovascularMetrics.HeartRate.canLog)
        // A sensor-only metric has no template.
        assertEquals(false, CardiovascularMetrics.RestingHeartRate.canLog)
    }
}
