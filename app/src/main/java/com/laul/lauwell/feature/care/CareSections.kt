package com.laul.lauwell.feature.care

import androidx.annotation.DrawableRes
import com.laul.lauwell.R
import com.laul.lauwell.core.catalog.Category
import com.laul.lauwell.core.catalog.ToggleKey

/**
 * The sections of the Care tab, one card each on its main screen (design board 5, "Final · Care (main screen)").
 * A new Care section is an entry here, not a new navigation destination. Each keeps its category's color.
 *
 * @param emptySummary the card's line until its section has data (or a screen) of its own.
 */
enum class CareSection(
    val title: String,
    @DrawableRes val icon: Int,
    val category: Category,
    val emptySummary: String,
) {
    Medications("Medications", R.drawable.ic_medication, Category.Treatments, "No medications yet"),
    Ostomy("Ostomy", R.drawable.ic_water_drop, Category.Ostomy, "No pouch change logged yet"),
    Appointments("Appointments", R.drawable.ic_calendar_month, Category.HealthcareResources, "No appointment coming up"),
    Suppliers("Suppliers", R.drawable.ic_store, Category.HealthcareResources, "Pharmacies and online stores"),
}

/** The sections shown, in order: a section whose category is switched off (Settings) is left out, e.g. Ostomy. */
fun visibleCareSections(switchedOff: Set<ToggleKey>): List<CareSection> =
    CareSection.entries.filter { ToggleKey.OfCategory(it.category) !in switchedOff }

/**
 * What a card shows beyond its title, once its section has data: the [summary], an optional [progress] (0 to 1)
 * read out as [progressDescription], and a [footer]. `{…}` marks the Mono parts (numbers, times).
 */
data class CareCardContent(
    val summary: String,
    val progress: Float? = null,
    val progressDescription: String = "",
    val footer: String? = null,
)
