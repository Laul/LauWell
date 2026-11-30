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

    /** Fever and chills as you feel them, not the thermometer reading (that one belongs in Vitals). */
    val FeverChills = symptom(MetricId("fever_chills"), "Fever & chills", SubCategory.SymptomsSystemic, R.drawable.ic_thermometer)

    val Nausea = symptom(MetricId("nausea"), "Nausea", SubCategory.SymptomsDigestive, R.drawable.ic_sick, aliases = listOf("sick", "queasy"))

    /** Self-rated clarity and concentration, 10 the foggiest. */
    val BrainFog = symptom(MetricId("brain_fog"), "Brain fog", SubCategory.SymptomsNeurological, R.drawable.ic_psychology)

    /**
     * Pain, its intensity only for now: where it is and what it feels like (a body map) come later.
     * Headache and menstrual pain have their own entries.
     */
    val Pain = symptom(MetricId("pain"), "Pain", SubCategory.SymptomsPain, R.drawable.ic_personal_injury)

    /**
     * Headache or migraine, rated 0–10 at a time. The data map makes it an Event (onset, duration);
     * until Event storage and its form exist, each entry is a rating (Notion: Event template row).
     */
    val Headache = symptom(MetricId("headache"), "Headache / migraine", SubCategory.SymptomsPain, R.drawable.ic_neurology, aliases = listOf("migraine"))

    /** Heart palpitations, rated 0–10 at a time; an Event in the data map, as [Headache]. */
    val Palpitations = symptom(
        MetricId("heart_palpitations"), "Heart palpitations", SubCategory.SymptomsCardiovascular, R.drawable.ic_cardiology,
        aliases = listOf("racing heart", "skipped beat"),
    )

    val MenstrualPain = symptom(
        MetricId("menstrual_pain"), "Menstrual pain", SubCategory.SymptomsWomanHealth, R.drawable.ic_menstrual_health,
        aliases = listOf("period pain", "cramps"),
    )

    /** In the data map's order: by sub-category, then name. */
    val all: List<MetricDefinition> = listOf(Palpitations, Nausea, BrainFog, Headache, Pain, Fatigue, FeverChills, MenstrualPain)

    /** A symptom rated on the severity stepper; everything but its name, place and icon is shared. */
    private fun symptom(id: MetricId, label: String, subCategory: SubCategory, icon: Int, aliases: List<String> = emptyList()) = MetricDefinition(
        id = id,
        label = label,
        aliases = aliases,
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
