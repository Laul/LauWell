package com.laul.lauwell.core.catalog.metrics

import com.laul.lauwell.R
import com.laul.lauwell.core.catalog.Aggregation
import com.laul.lauwell.core.catalog.ChartKind
import com.laul.lauwell.core.catalog.DataSource
import com.laul.lauwell.core.catalog.EntryTemplate
import com.laul.lauwell.core.catalog.MetricDefinition
import com.laul.lauwell.core.catalog.MetricId
import com.laul.lauwell.core.catalog.MiniChartKind
import com.laul.lauwell.core.catalog.NavScreen
import com.laul.lauwell.core.catalog.Quantity
import com.laul.lauwell.core.catalog.StorageShape
import com.laul.lauwell.core.catalog.SubCategory

/**
 * The symptoms catalogue (M10): symptoms known in advance, each a registry entry with its own
 * template. Adding one is an entry here. Rated 0–10, 0 meaning no symptom, so a logged absence is
 * never confused with a day not logged (Notion → Decisions Tracker: *Symptom ratings are 0–10*).
 * Symptoms you name yourself are a later Backlog row.
 */
object SymptomMetrics {

    /**
     * How tired you are, 0 (no symptoms) to 10, logged as often as you like. A day keeps its lowest,
     * mean and highest entry, drawn as a range bar with the mean marked, as mood is.
     */
    val Fatigue = symptom(MetricId("fatigue"), "Fatigue", SubCategory.SymptomsSystemic, R.drawable.ic_battery_3_bar)

    val all: List<MetricDefinition> = listOf(Fatigue)

    /** A symptom rated on the severity stepper; everything but its name, place and icon is shared. */
    private fun symptom(id: MetricId, label: String, subCategory: SubCategory, icon: Int) = MetricDefinition(
        id = id,
        label = label,
        subCategory = subCategory,
        shape = StorageShape.Measurement,
        icon = icon,
        sources = setOf(DataSource.Manual),
        screens = setOf(NavScreen.Tracker),
        quantities = listOf(Quantity(key = "value", label = label, unit = "/10", scale = EntryTemplate.Severity.Scale)),
        aggregation = Aggregation.MinAverageMax,
        chartKind = ChartKind.RangeBar,
        miniChart = MiniChartKind.Line,
        entry = EntryTemplate.Severity,
    )
}
