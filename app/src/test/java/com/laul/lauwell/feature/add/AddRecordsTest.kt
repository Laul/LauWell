package com.laul.lauwell.feature.add

import com.laul.lauwell.core.catalog.Category
import com.laul.lauwell.core.catalog.MetricRegistry
import com.laul.lauwell.core.catalog.metrics.CardiovascularMetrics.BloodPressure
import com.laul.lauwell.core.catalog.metrics.CardiovascularMetrics.HeartRate
import com.laul.lauwell.core.catalog.metrics.MindMetrics.Mood
import com.laul.lauwell.core.catalog.metrics.SymptomMetrics.Fatigue
import com.laul.lauwell.core.entry.EntryTime
import com.laul.lauwell.feature.tracker.trackerGroups
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZonedDateTime

class AddRecordsTest {

    private val offered = loggable(MetricRegistry.all)

    @Test
    fun `only metrics that can be logged are offered`() {
        // Sensor-only metrics have no template; heart rate and blood pressure have one, though Health Connect reads them too.
        assertEquals(listOf(HeartRate, BloodPressure, Mood, Fatigue), offered)
    }

    @Test
    fun `one accordion per category with something to log, in the categories' order`() {
        assertEquals(
            listOf(
                CategoryGroup(Category.Vitals, listOf(HeartRate, BloodPressure)),
                CategoryGroup(Category.Lifestyle, listOf(Mood)),
                CategoryGroup(Category.Symptoms, listOf(Fatigue)),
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
        val (fatigue, bp, mood) = listOf(Fatigue, BloodPressure, Mood).map { Cell(it.id, Day) }
        val values = mapOf(
            mood to mapOf("value" to 4.0),
            bp to mapOf("systolic" to 118.0),
            fatigue to mapOf("value" to 0.0),
        )
        assertEquals(listOf(Fatigue, Mood), filled(listOf(fatigue, bp, mood), values).map { it.metric })
    }

    @Test
    fun `the same metric on two days is two cards`() {
        val today = Cell(Mood.id, Day)
        val yesterday = Cell(Mood.id, Day.minusDays(1))
        val values = mapOf(today to mapOf("value" to 4.0), yesterday to mapOf("value" to 2.0))
        assertEquals(listOf(today, yesterday), filled(listOf(today, yesterday), values).map { it.cell })
    }

    @Test
    fun `cards run newest day first, then in registry order`() {
        val cells = listOf(Cell(Mood.id, Day.minusDays(2)), Cell(Mood.id, Day), Cell(Fatigue.id, Day.minusDays(2)), Cell(Fatigue.id, Day))
        // Mood comes before Fatigue in the registry (mind metrics, then symptoms).
        assertEquals(
            listOf(Cell(Mood.id, Day), Cell(Fatigue.id, Day), Cell(Mood.id, Day.minusDays(2)), Cell(Fatigue.id, Day.minusDays(2))),
            cardOrder(cells),
        )
    }

    @Test
    fun `a card on today is taken at Save, on another day at its 00_00 without a time`() {
        val zone = ZoneId.of("America/Toronto")
        val now = ZonedDateTime.of(Day, LocalTime.of(14, 32), zone)
        assertEquals(EntryTime(now, timeSet = true), cardTime(Day, now))
        assertEquals(EntryTime(ZonedDateTime.of(Day.minusDays(3), LocalTime.MIDNIGHT, zone), timeSet = false), cardTime(Day.minusDays(3), now))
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
    fun `a card's day chip`() {
        assertEquals("Today", dayChipLabel(Day, Day))
        assertEquals("Fri 20", dayChipLabel(LocalDate.of(2026, 11, 20), Day))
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
