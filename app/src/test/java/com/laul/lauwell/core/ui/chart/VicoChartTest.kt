package com.laul.lauwell.core.ui.chart

import com.laul.lauwell.core.catalog.ChartKind
import com.laul.lauwell.core.catalog.MetricDefinition
import com.laul.lauwell.core.catalog.metrics.ActivityMetrics.Steps
import com.laul.lauwell.core.catalog.metrics.CardiovascularMetrics.BloodPressure
import com.laul.lauwell.core.catalog.metrics.CardiovascularMetrics.RestingHeartRate
import com.laul.lauwell.core.record.DailySummary
import com.laul.lauwell.core.record.DayValue
import com.patrykandpatrick.vico.compose.cartesian.data.CandlestickCartesianLayerModel
import com.patrykandpatrick.vico.compose.cartesian.data.CartesianChartModel
import com.patrykandpatrick.vico.compose.cartesian.data.ColumnCartesianLayerModel
import com.patrykandpatrick.vico.compose.cartesian.data.LineCartesianLayerModel
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDate

// Vico is imported here only to rebuild the model the chart feeds it (VicoChart.kt stays the only app file that does).
class VicoChartTest {

    private val today = LocalDate.of(2026, 11, 30) // a Monday

    private fun day(metric: MetricDefinition, daysAgo: Long): DailySummary {
        val values = when (metric) {
            BloodPressure -> mapOf("systolic" to DayValue.Mean(119.0), "diastolic" to DayValue.Mean(82.0))
            Steps -> mapOf("value" to DayValue.Total(6_000.0))
            else -> mapOf("value" to DayValue.Mean(64.0))
        }
        return DailySummary(metric.id, today.minusDays(daysAgo), values, emptySet())
    }

    /** The model VicoChart builds for [spec]: one entry per slot with data. */
    private fun vicoModel(spec: ChartSpec): CartesianChartModel {
        val x = spec.slotsWithData()
        val points = x.map { spec.slots[it].point!! }
        return when (spec.kind) {
            ChartKind.Bar, ChartKind.StackedBar -> CartesianChartModel(ColumnCartesianLayerModel.build { series(x, points.map { it.value }) })
            ChartKind.Line -> CartesianChartModel(LineCartesianLayerModel.build { series(x, points.map { it.value }) })
            ChartKind.RangeBar -> CartesianChartModel(
                CandlestickCartesianLayerModel.build(x, points.map { it.low }, points.map { it.high }, points.map { it.low }, points.map { it.high }),
                LineCartesianLayerModel.build { series(x, points.map { it.value }) },
            )
        }
    }

    @Test
    fun `sparse data keeps a one-slot x step, for every chart kind and period`() {
        // Data on two slots 5 apart, both multiples of 5: Vico's own step would be 5 (the blood pressure bug).
        val cases = listOf(
            // period, how far back the chart is loaded, days ago of the two readings, their slots
            Triple(ChartPeriod.Week, today.minusDays(19), listOf(9L, 4L)) to listOf(10, 15),
            Triple(ChartPeriod.Month, ChartPeriod.Month.days(today).start, listOf(9L, 4L)) to listOf(20, 25),
            Triple(ChartPeriod.ThreeMonths, ChartPeriod.ThreeMonths.days(today).start, listOf(49L, 14L)) to listOf(5, 10),
        )
        for (metric in listOf(BloodPressure, Steps, RestingHeartRate)) {
            for ((case, slots) in cases) {
                val (period, from, daysAgo) = case
                val spec = chartSpec(metric, daysAgo.map { day(metric, it) }, period, today, from)!!
                val model = vicoModel(spec)
                val what = "${metric.label}, ${period.label}"

                assertEquals(what, slots, spec.slotsWithData())
                assertEquals("$what: Vico's default step", 5.0, model.getXDeltaGcd(), 0.0)
                assertEquals("$what: the chart's step", 1.0, OneSlotXStep(model, 0.0, spec.slots.lastIndex.toDouble()), 0.0)
            }
        }
    }
}
