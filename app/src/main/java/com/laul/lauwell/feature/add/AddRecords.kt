package com.laul.lauwell.feature.add

import com.laul.lauwell.core.catalog.Category
import com.laul.lauwell.core.catalog.MetricDefinition
import com.laul.lauwell.core.catalog.MetricId
import com.laul.lauwell.core.settings.DefaultQuickLog
import com.laul.lauwell.core.settings.quickLogChips

/**
 * Add records' rules, apart from drawing (Notion: *Add records screen*, design board K): what the
 * picker lists, how search matches, and which categories a tab's "+" opens with. Lists come from the
 * registry: a metric shows once it can be logged ([MetricDefinition.canLog]) and is visible.
 */

/** One accordion of the picker: a category and its loggable metrics, in registry order. */
data class CategoryGroup(val category: Category, val metrics: List<MetricDefinition>)

/** The metrics Add records offers, out of the [visible] ones. */
fun loggable(visible: List<MetricDefinition>): List<MetricDefinition> = visible.filter { it.canLog }

/** One group per category that has something to log, in the categories' order. */
fun categoryGroups(loggable: List<MetricDefinition>): List<CategoryGroup> =
    Category.entries.mapNotNull { category ->
        loggable.filter { it.category == category }.takeIf { it.isNotEmpty() }?.let { CategoryGroup(category, it) }
    }

/**
 * The Frequent row. Until the app counts what you log most, it is your quick-log set (fatigue, blood
 * pressure, ostomy output, mood…): the shortcuts you chose as the ones you log often.
 */
fun frequent(loggable: List<MetricDefinition>, quickLog: List<MetricId> = DefaultQuickLog): List<MetricDefinition> =
    quickLogChips(quickLog, loggable)

/** A search result: the metric, and the alias it was found by when its name didn't match ("BP"). */
data class SearchMatch(val metric: MetricDefinition, val alias: String? = null)

/**
 * The metrics matching [query] across every category, ignoring case: names starting with it first,
 * then names with a word starting with it, then names containing it, then aliases ("BP"). Empty for
 * a blank query.
 */
fun searchMetrics(query: String, loggable: List<MetricDefinition>): List<SearchMatch> {
    val q = query.trim().lowercase()
    if (q.isEmpty()) return emptyList()
    fun rank(metric: MetricDefinition): Int? {
        val name = metric.label.lowercase()
        return when {
            name.startsWith(q) -> 0
            name.split(' ', '-', '/', '(').any { it.startsWith(q) } -> 1
            q in name -> 2
            metric.aliases.any { it.lowercase().startsWith(q) } -> 3
            else -> null
        }
    }
    return loggable
        .mapNotNull { metric -> rank(metric)?.let { it to metric } }
        .sortedBy { it.first }
        .map { (rank, metric) ->
            SearchMatch(metric, alias = if (rank == 3) metric.aliases.first { it.lowercase().startsWith(q) } else null)
        }
}

/**
 * Which accordions are open when Add records opens from a tab's "+" (design board K, L1): from Today
 * none (Frequent first), from Tracker Symptoms and Vitals, from Care Treatments, from Records Labs
 * and Medical Records.
 */
enum class AddFrom(val key: String, val open: Set<Category>) {
    Today("today", emptySet()),
    Tracker("tracker", setOf(Category.Symptoms, Category.Vitals)),
    Care("care", setOf(Category.Treatments)),
    Records("records", setOf(Category.Labs, Category.MedicalRecords)),
    ;

    companion object {
        fun fromKey(key: String?): AddFrom = entries.firstOrNull { it.key == key } ?: Today
    }
}

/** "Log 3 metrics", "Log 1 metric". */
fun logLabel(count: Int): String = "Log $count metric${if (count == 1) "" else "s"}"

/** "Save 3 entries", "Save 1 entry". */
fun saveLabel(count: Int): String = "Save $count ${if (count == 1) "entry" else "entries"}"
