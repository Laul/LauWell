package com.laul.lauwell.core.ui.components

import android.content.res.Configuration
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.laul.lauwell.R
import com.laul.lauwell.core.catalog.Category
import com.laul.lauwell.core.catalog.MiniChartKind
import com.laul.lauwell.core.entry.PreviousValue
import com.laul.lauwell.core.medication.DoseState
import com.laul.lauwell.core.ui.theme.LauWellTheme

// Design reference: the Today, Tracker, quick-log and Steps screens of the locked design (13b).
// Sample values only; nothing here is wired to data.

@Preview(name = "Light", widthDp = 360, heightDp = 1400)
@Preview(name = "Dark", widthDp = 360, heightDp = 1400, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun ComponentsPreview() {
    LauWellTheme {
        val spacing = LauWellTheme.spacing
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(LauWellTheme.colors.bg)
                .padding(spacing.lg),
            verticalArrangement = Arrangement.spacedBy(spacing.lg),
        ) {
            Section("Quick log") {
                Row(horizontalArrangement = Arrangement.spacedBy(spacing.xs)) {
                    QuickLogChip(R.drawable.ic_battery_3_bar, "Fatigue", Category.Symptoms, onClick = {})
                    QuickLogChip(R.drawable.ic_blood_pressure, "Blood pressure", Category.Vitals, onClick = {})
                }
            }
            Section(
                "Pinned",
                trailing = {
                    LauWellIcon(R.drawable.ic_edit_pinned, "Edit pinned", LauWellTheme.colors.ink2, size = spacing.xl)
                },
            ) {
                Panel(contentPadding = PaddingValues(spacing.panel)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(spacing.sm)) {
                        PinnedTile(R.drawable.ic_footprint, "Steps", "4,812", "", "of 8,000", Category.Lifestyle, 0.6f, Modifier.weight(1f))
                        PinnedTile(R.drawable.ic_favorite, "Resting HR", "64", "bpm", "in range", Category.Vitals, null, Modifier.weight(1f))
                        PinnedTile(R.drawable.ic_water_drop, "Output", null, "L", "no entry yet", Category.Vitals, null, Modifier.weight(1f))
                    }
                }
            }
            Section("Mini charts", category = Category.Lifestyle) {
                Panel {
                    MetricRow(R.drawable.ic_footprint, "Steps", "60% of goal", "4,812", Category.Lifestyle, SampleSteps, onClick = {})
                    PanelDivider()
                    MetricRow(R.drawable.ic_mood, "Mood", "1 low day", "Good", Category.Lifestyle, SampleMood, onClick = {})
                    PanelDivider()
                    MetricRow(R.drawable.ic_psychology, "Brain fog", "4 episodes", "Mild", Category.Symptoms, SampleBrainFog, onClick = {})
                    PanelDivider()
                    MetricRow(R.drawable.ic_menstrual_health, "Menstrual cycle", "Fertile window", "Day 14", Category.Vitals, SampleCycle, onClick = {})
                    PanelDivider()
                    MetricRow(R.drawable.ic_footprint, "Empty bars", "No data yet", null, Category.Lifestyle, MiniChartData.empty(MiniChartKind.Bars), onClick = {})
                }
                Row(Modifier.height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(spacing.xs)) {
                    MetricWidget(R.drawable.ic_footprint, "Steps", "60% of goal", "4,812", "steps", Category.Lifestyle, SampleSteps, onClick = {}, modifier = Modifier.weight(1f).fillMaxHeight())
                    MetricWidget(R.drawable.ic_mood, "Mood", "No data yet", null, null, Category.Lifestyle, MiniChartData.empty(MiniChartKind.Line), onClick = {}, modifier = Modifier.weight(1f).fillMaxHeight())
                }
            }
            var range by remember { mutableIntStateOf(0) }
            SegmentedSelector(listOf("Week", "Month", "3 months"), range, onSelect = { range = it })
            Row(horizontalArrangement = Arrangement.spacedBy(spacing.xs)) {
                StrokeButton("Log", onClick = {})
                StrokeButton("Disabled", onClick = {}, enabled = false)
            }
            FilledButton("Allow 3 permissions", onClick = {})
            QuietButton("Not now", onClick = {})
        }
    }
}

@Preview(name = "Entry inputs light", widthDp = 360, heightDp = 760)
@Preview(name = "Entry inputs dark", widthDp = 360, heightDp = 760, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun EntryInputsPreview() {
    LauWellTheme {
        // Design board K: the severity stepper, mood faces and blood pressure fields.
        var severity by remember { mutableStateOf<Int?>(6) }
        var mood by remember { mutableStateOf<Int?>(4) }
        var systolic by remember { mutableStateOf("118") }
        var diastolic by remember { mutableStateOf("") }
        Column(
            modifier = Modifier.fillMaxSize().background(LauWellTheme.colors.bg).padding(LauWellTheme.spacing.lg),
            verticalArrangement = Arrangement.spacedBy(LauWellTheme.spacing.lg),
        ) {
            SeverityStepper(severity, { severity = it }, Category.Symptoms, PreviousValue(4, "yesterday"))
            SeverityStepper(null, {}, Category.Symptoms, previous = null)
            FaceRating(mood, { mood = it }, Category.Lifestyle, 1..5, listOf("Awful", "Bad", "Okay", "Good", "Great"))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                NumberField("Systolic", "mmHg", systolic, { systolic = it }, Category.Vitals, Modifier.weight(1f))
                NumberField("Diastolic", "mmHg", diastolic, { diastolic = it }, Category.Vitals, Modifier.weight(1f))
            }
        }
    }
}

@Preview(name = "Date + time light", widthDp = 390, heightDp = 400)
@Preview(name = "Date + time dark", widthDp = 390, heightDp = 400, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun DateTimeRowPreview() {
    LauWellTheme {
        // Design boards H and I: today with no time; Thu 26 at 07:40; drums blank on a past day; drums on 08:15 today.
        val today = java.time.LocalDate.of(2026, 11, 27)
        var day by remember { mutableStateOf(today) }
        var time by remember { mutableStateOf<java.time.LocalTime?>(null) }
        Column(
            modifier = Modifier.fillMaxSize().background(LauWellTheme.colors.bg).padding(LauWellTheme.spacing.md),
            verticalArrangement = Arrangement.spacedBy(LauWellTheme.spacing.xxl),
        ) {
            DateTimeRow(day, { day = it }, time, { time = it }, Category.Vitals, today)
            DateTimeRow(today.minusDays(1), {}, java.time.LocalTime.of(7, 40), {}, Category.Vitals, today)
            DateTimeRow(today.minusDays(1), {}, null, {}, Category.Symptoms, today, openDrums = true)
            DateTimeRow(today, {}, java.time.LocalTime.of(8, 15), {}, Category.Symptoms, today, openDrums = true)
        }
    }
}

// The design's sample week (UI-spec, mini-chart rules).
private val SampleSteps = MiniChartData.Bars(listOf(7420.0, 9104.0, 5880.0, null, 8260.0, 6530.0, 4812.0), max = 10000.0, goal = 8000.0)
private val SampleMood = MiniChartData.Line(listOf(3.0, 4.0, 4.0, 2.0, 3.0, 4.0, null), min = 1.0, max = 5.0)
private val SampleBrainFog = MiniChartData.SeverityDots(listOf(0, 1, 2, 1, 1, null, null), levels = 4)
private val SampleCycle = MiniChartData.CycleStrip(day = 14, period = 1..5, fertile = 12..16)

@Preview(name = "Picker light", widthDp = 360, heightDp = 720)
@Preview(name = "Picker dark", widthDp = 360, heightDp = 720, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun ThingPickerPreview() {
    LauWellTheme {
        var selected by remember { mutableStateOf<String?>("p2") }
        var query by remember { mutableStateOf("") }
        Box(Modifier.fillMaxSize().background(LauWellTheme.colors.bg), contentAlignment = Alignment.BottomCenter) {
            SheetSurface {
                BasicText("Pickup", style = LauWellTheme.typography.headline.copy(color = LauWellTheme.colors.ink))
                ThingPicker(
                    options = SamplePharmacies,
                    selectedId = selected,
                    onSelect = { selected = it },
                    query = query,
                    onQueryChange = { query = it },
                    kindLabel = "pharmacy",
                    onCreate = {},
                )
                FilledButton("Save", onClick = {})
            }
        }
    }
}

@Preview(name = "Picker, new light", widthDp = 360, heightDp = 360)
@Preview(name = "Picker, new dark", widthDp = 360, heightDp = 360, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun NewThingFormPreview() {
    LauWellTheme {
        Box(Modifier.fillMaxSize().background(LauWellTheme.colors.bg), contentAlignment = Alignment.BottomCenter) {
            SheetSurface {
                NewThingForm(kindLabel = "pharmacy", initialName = "Uniprix", onAdd = {}, onCancel = {})
            }
        }
    }
}

private val SamplePharmacies = listOf(
    PickerOption("p1", "Jean Coutu Laurier", "Last used Sun 1 Nov"),
    PickerOption("p2", "Pharmaprix Mont-Royal"),
    PickerOption("p3", "Familiprix Saint-Denis"),
)

@Preview(name = "Medication light", widthDp = 390, heightDp = 900)
@Preview(name = "Medication dark", widthDp = 390, heightDp = 900, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun MedicationPreview() {
    LauWellTheme {
        // The dose control and its menu (docs/designs/medication-history-v1.html), then boards 8 and 11 of final-medications-folded.html.
        val spacing = LauWellTheme.spacing
        val evening = java.time.LocalDateTime.of(2026, 12, 5, 20, 0)
        val time = { h: Int, m: Int -> evening.withHour(h).withMinute(m) }
        val clock = { h: Int, m: Int -> com.laul.lauwell.core.common.clockTime(time(h, m)) }
        Column(
            modifier = Modifier.fillMaxSize().background(LauWellTheme.colors.bg).padding(spacing.lg),
            verticalArrangement = Arrangement.spacedBy(spacing.lg),
        ) {
            Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(spacing.xs), modifier = Modifier.fillMaxWidth()) {
                DoseControl("Melatonin", DoseState.NotTaken, null, onChoice = {})
                DoseControl("Melatonin", DoseState.OnTime, null, onChoice = {})
                DoseControl("Melatonin", DoseState.Late, clock(21, 30), onChoice = {})
                DoseControl("Melatonin", DoseState.Skipped, null, onChoice = {})
            }
            DoseRowMenu(recorded = true, skipped = true, onChoice = {})
            Row(horizontalArrangement = Arrangement.spacedBy(spacing.xs), verticalAlignment = Alignment.CenterVertically) {
                MedicationForm.entries.take(4).forEachIndexed { i, form ->
                    PillTile(PillLook(form, listOf(PillColor.Tan, PillColor.White, PillColor.Red, PillColor.Yellow)[i]))
                }
                PillTile(null)
                PillTile(PillLook(MedicationForm.Tablet, PillColor.Tan), size = PillTileSize.Hero)
                DoseState.entries.forEach { DoseDot(it) }
            }
            Section("Saturday 5 December") {
                Column {
                    DoseTimelineRow(time(8, 0), "Vitamin D", "1000 IU", DoseState.OnTime, clock(8, 5), RailPosition.First)
                    DoseTimelineRow(time(8, 0), "Pantoprazole", "40 mg", DoseState.Late, clock(9, 20), RailPosition.Middle)
                    DoseTimelineRow(time(20, 0), "Atorvastatin", "20 mg", DoseState.Skipped, null, RailPosition.Middle)
                    DoseTimelineRow(time(20, 0), "Melatonin", "3 mg", DoseState.NotTaken, null, RailPosition.Middle, onChoice = {})
                    DoseTimelineRow(time(20, 0), "Iron", "300 mg", DoseState.Late, "Sun 9:30 AM", RailPosition.Last)
                }
            }
        }
    }
}
