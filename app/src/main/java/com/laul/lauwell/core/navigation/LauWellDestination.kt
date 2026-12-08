package com.laul.lauwell.core.navigation

import androidx.annotation.DrawableRes
import com.laul.lauwell.R
import com.laul.lauwell.core.catalog.MetricId
import com.laul.lauwell.core.thing.ThingId
import java.time.LocalDate

/**
 * The four bottom-nav tabs (PLAN.md → Decisions → App navigation). Each tab is a nested graph
 * ([graphRoute]) whose first screen is [route], so screens pushed inside a tab (a metric detail)
 * keep the bottom bar with that tab selected, and each tab keeps its own back stack.
 *
 * A new tracker is a registry entry, never a new entry here.
 */
enum class TopLevelTab(
    val route: String,
    val label: String,
    @DrawableRes val icon: Int,
    @DrawableRes val selectedIcon: Int,
) {
    Today("today", "Today", R.drawable.ic_sunny, R.drawable.ic_sunny_filled),
    Tracker("tracker", "Tracker", R.drawable.ic_target, R.drawable.ic_target_active),
    Care("care", "Care", R.drawable.ic_medical_services, R.drawable.ic_medical_services_filled),
    Records("records", "Records", R.drawable.ic_folder, R.drawable.ic_folder_active),
    ;

    val graphRoute: String get() = "${route}_tab"
}

/** Screens outside the tab roots. */
object Routes {
    /** Opened from the gear in every tab's header; shown without the bottom bar. */
    const val SETTINGS = "settings"

    /** The Health Connect grant screen: once after sign-in, then from Settings; no bottom bar. */
    const val HEALTH_CONNECT = "health-connect"

    /**
     * Add records, from a tab's "+"; no bottom bar (on a wide window the rail stays, that tab selected).
     * [ADD_FROM_ARG] is the tab, which decides what opens first; [ADD_METRIC_ARG], when opened from a
     * metric's detail on the open Fold, the metric added from the start.
     */
    const val ADD_FROM_ARG = "from"
    const val ADD_METRIC_ARG = "metric"
    const val ADD_RECORDS = "add-records?$ADD_FROM_ARG={$ADD_FROM_ARG}&$ADD_METRIC_ARG={$ADD_METRIC_ARG}"

    fun addRecords(from: String, metric: MetricId? = null): String =
        "add-records?$ADD_FROM_ARG=$from" + (metric?.let { "&$ADD_METRIC_ARG=${it.value}" } ?: "")

    const val METRIC_ID_ARG = "metricId"
    const val METRIC_DETAIL = "metric/{$METRIC_ID_ARG}"

    fun metricDetail(id: MetricId): String = "metric/${id.value}"

    /** Care › Medications (design board 6), in the Care tab: the tab bar stays. */
    const val MEDICATIONS = "care/medications"

    const val MEDICATION_ID_ARG = "medicationId"

    /** One medication (board 7), in the Care tab. */
    const val MEDICATION_DETAIL = "care/medications/{$MEDICATION_ID_ARG}"

    fun medicationDetail(id: ThingId): String = "care/medications/${id.value}"

    /**
     * The add flow (boards 10 to 12), full screen without the tab bar. [MEDICATION_MODE_ARG]: `new`, `edit`, `dose`
     * (a dose change, with [MEDICATION_LAST_DAY_ARG] the old course's last day, ISO) or `again`.
     */
    const val MEDICATION_MODE_ARG = "mode"
    const val MEDICATION_LAST_DAY_ARG = "lastDay"
    const val MEDICATION_FORM =
        "medication-form?$MEDICATION_MODE_ARG={$MEDICATION_MODE_ARG}&$MEDICATION_ID_ARG={$MEDICATION_ID_ARG}&$MEDICATION_LAST_DAY_ARG={$MEDICATION_LAST_DAY_ARG}"

    fun medicationForm(mode: String, id: ThingId? = null, lastDay: LocalDate? = null): String =
        "medication-form?$MEDICATION_MODE_ARG=$mode" + (id?.let { "&$MEDICATION_ID_ARG=${it.value}" } ?: "") +
            (lastDay?.let { "&$MEDICATION_LAST_DAY_ARG=$it" } ?: "")
}
