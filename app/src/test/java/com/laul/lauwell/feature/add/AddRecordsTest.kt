package com.laul.lauwell.feature.add

import com.laul.lauwell.core.catalog.Category
import com.laul.lauwell.core.catalog.MetricRegistry
import com.laul.lauwell.core.catalog.metrics.CardiovascularMetrics.BloodPressure
import com.laul.lauwell.core.catalog.metrics.MindMetrics.Mood
import com.laul.lauwell.core.catalog.metrics.SymptomMetrics.Fatigue
import org.junit.Assert.assertEquals
import org.junit.Test

class AddRecordsTest {

    private val offered = loggable(MetricRegistry.all)

    @Test
    fun `only metrics that can be logged are offered`() {
        // Blood pressure waits for the manual vs device rule; sensor metrics have no template.
        assertEquals(listOf(Mood, Fatigue), offered)
    }

    @Test
    fun `one accordion per category with something to log, in the categories' order`() {
        assertEquals(
            listOf(CategoryGroup(Category.Lifestyle, listOf(Mood)), CategoryGroup(Category.Symptoms, listOf(Fatigue))),
            categoryGroups(offered),
        )
    }

    @Test
    fun `frequent is the quick-log set, in its order`() {
        assertEquals(listOf(Fatigue, Mood), frequent(offered))
    }

    @Test
    fun `search ranks name starts, then word starts, then aliases`() {
        // Blood pressure as if offered, to check its alias.
        val metrics = listOf(Mood, Fatigue, BloodPressure)
        assertEquals(listOf(SearchMatch(Fatigue)), searchMetrics("fat", metrics))
        assertEquals(listOf(SearchMatch(BloodPressure)), searchMetrics("press", metrics))
        assertEquals(listOf(SearchMatch(BloodPressure, alias = "BP")), searchMetrics(" bp ", metrics))
        // "ue": inside "Fatigue" only, ranked after any name or word start.
        assertEquals(listOf(SearchMatch(Fatigue)), searchMetrics("ue", metrics))
        assertEquals(emptyList<SearchMatch>(), searchMetrics("  ", metrics))
        assertEquals(emptyList<SearchMatch>(), searchMetrics("xyz", metrics))
    }

    @Test
    fun `each tab's plus opens its own categories`() {
        assertEquals(emptySet<Category>(), AddFrom.fromKey("today").open)
        assertEquals(setOf(Category.Symptoms, Category.Vitals), AddFrom.fromKey("tracker").open)
        assertEquals(setOf(Category.Treatments), AddFrom.fromKey("care").open)
        assertEquals(AddFrom.Today, AddFrom.fromKey(null))
    }

    @Test
    fun `only complete cards are saved, in card order`() {
        val selected = listOf(Fatigue.id, BloodPressure.id, Mood.id)
        val values = mapOf(
            Mood.id to mapOf("value" to 4.0),
            BloodPressure.id to mapOf("systolic" to 118.0),
            Fatigue.id to mapOf("value" to 0.0),
        )
        assertEquals(listOf(Fatigue, Mood), filled(selected, values).map { it.first })
    }

    @Test
    fun `button labels count`() {
        assertEquals("Log 1 metric", logLabel(1))
        assertEquals("Log 3 metrics", logLabel(3))
        assertEquals("Save 1 entry", saveLabel(1))
        assertEquals("Save 2 entries", saveLabel(2))
    }
}
