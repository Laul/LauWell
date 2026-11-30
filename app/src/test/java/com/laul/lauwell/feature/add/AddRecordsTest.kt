package com.laul.lauwell.feature.add

import com.laul.lauwell.core.catalog.Category
import com.laul.lauwell.core.catalog.MetricRegistry
import com.laul.lauwell.core.catalog.metrics.CardiovascularMetrics.BloodPressure
import com.laul.lauwell.core.catalog.metrics.CardiovascularMetrics.HeartRate
import com.laul.lauwell.core.catalog.metrics.MindMetrics.Mood
import com.laul.lauwell.core.catalog.metrics.SymptomMetrics
import com.laul.lauwell.core.catalog.metrics.SymptomMetrics.Fatigue
import com.laul.lauwell.feature.tracker.trackerGroups
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDate
import java.time.LocalTime

class AddRecordsTest {

    private val offered = loggable(MetricRegistry.all)

    @Test
    fun `only metrics that can be logged are offered`() {
        // Sensor-only metrics have no template; heart rate and blood pressure have one, though Health Connect reads them too.
        assertEquals(listOf(HeartRate, BloodPressure, Mood) + SymptomMetrics.all, offered)
    }

    @Test
    fun `one accordion per category with something to log, in the categories' order`() {
        assertEquals(
            listOf(
                CategoryGroup(Category.Vitals, listOf(HeartRate, BloodPressure)),
                CategoryGroup(Category.Lifestyle, listOf(Mood)),
                CategoryGroup(Category.Symptoms, SymptomMetrics.all),
            ),
            categoryGroups(offered),
        )
    }

    @Test
    fun `frequent is the quick-log set, in its order`() {
        assertEquals(listOf(Fatigue, BloodPressure, Mood), frequent(offered))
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
        val (fatigue, bp, mood) = listOf(Fatigue, BloodPressure, Mood).mapIndexed { i, metric -> Card(i, metric.id, Day) }
        val values = mapOf(
            mood.id to mapOf("value" to 4.0),
            bp.id to mapOf("systolic" to 118.0),
            fatigue.id to mapOf("value" to 0.0),
        )
        assertEquals(listOf(Fatigue, Mood), filled(listOf(fatigue, bp, mood), values).map { it.metric })
    }

    @Test
    fun `the same metric twice on one day is two cards`() {
        val first = Card(0, BloodPressure.id, Day, LocalTime.of(8, 0))
        val second = Card(1, BloodPressure.id, Day)
        val bp = mapOf("systolic" to 118.0, "diastolic" to 76.0)
        val values = mapOf(first.id to bp, second.id to bp)
        assertEquals(listOf(first, second), filled(listOf(first, second), values).map { it.card })
    }

    @Test
    fun `cards run newest day first, then in registry order`() {
        val (oldMood, mood, oldFatigue, fatigue, mood2) = listOf(
            Mood.id to Day.minusDays(2), Mood.id to Day, Fatigue.id to Day.minusDays(2), Fatigue.id to Day, Mood.id to Day,
        ).mapIndexed { i, (metric, day) -> Card(i, metric, day) }
        // Mood comes before Fatigue in the registry (mind metrics, then symptoms); the same metric and day, as added.
        assertEquals(listOf(mood, mood2, fatigue, oldMood, oldFatigue), cardOrder(listOf(oldMood, mood, oldFatigue, fatigue, mood2)))
    }

    @Test
    fun `search keeps the matching rows in their categories`() {
        val groups = trackerGroups(MetricRegistry.all)
        assertEquals(groups, filterGroups(groups, " "))
        val found = filterGroups(groups, "BP")
        assertEquals(listOf(Category.Vitals), found.map { it.category })
        assertEquals(listOf(BloodPressure), found.single().metrics)
        assertEquals(emptyList<Any>(), filterGroups(groups, "zzz"))
    }

    @Test
    fun `button labels count`() {
        assertEquals("Log 1 metric", logLabel(1))
        assertEquals("Log 3 metrics", logLabel(3))
        assertEquals("Save 1 entry", saveLabel(1))
        assertEquals("Save 2 entries", saveLabel(2))
    }
}

private val Day = LocalDate.of(2026, 11, 23)
