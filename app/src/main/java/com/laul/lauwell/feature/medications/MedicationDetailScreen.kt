package com.laul.lauwell.feature.medications

import android.content.res.Configuration
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.laul.lauwell.R
import com.laul.lauwell.core.catalog.Category
import com.laul.lauwell.core.common.AppResult
import com.laul.lauwell.core.di.appViewModel
import com.laul.lauwell.core.medication.EndReason
import com.laul.lauwell.core.medication.MedicationCourse
import com.laul.lauwell.core.medication.Schedule
import com.laul.lauwell.core.thing.ThingId
import com.laul.lauwell.core.ui.components.DangerOutlineButton
import com.laul.lauwell.core.ui.components.DashedButton
import com.laul.lauwell.core.ui.components.DayStrip
import com.laul.lauwell.core.ui.components.FieldLabel
import com.laul.lauwell.core.ui.components.FilledButton
import com.laul.lauwell.core.ui.components.LauWellBottomSheet
import com.laul.lauwell.core.ui.components.OptionChip
import com.laul.lauwell.core.ui.components.Panel
import com.laul.lauwell.core.ui.components.PillTile
import com.laul.lauwell.core.ui.components.PillTileSize
import com.laul.lauwell.core.ui.components.ScreenColumn
import com.laul.lauwell.core.ui.components.Section
import com.laul.lauwell.core.ui.components.StrokeButton
import com.laul.lauwell.core.ui.components.ValueRow
import com.laul.lauwell.core.ui.components.monoSpans
import com.laul.lauwell.core.ui.components.MenuAction
import com.laul.lauwell.core.ui.components.MenuItem
import com.laul.lauwell.core.ui.components.Switch
import androidx.compose.foundation.selection.toggleable
import androidx.compose.ui.semantics.Role
import com.laul.lauwell.core.ui.theme.LauWellTheme
import java.time.Clock
import java.time.LocalDate

/**
 * A medication (design board 7): its pill, name and strength, the current course's schedule, the last 7 days and the
 * earlier courses; the header's "…" menu edits it ([onEdit]) or deletes it for good (a sheet asks twice, then [onDeleted]
 * goes back), "End this medication" opens the end sheet (board 8). "Dose changed"
 * there goes on to the form ([onChangeDose]) for the new dose, which ends this course. An ended medication offers
 * "Take it again" ([onTakeAgain]) instead.
 */
@Composable
fun MedicationDetailScreen(
    id: ThingId,
    onBack: () -> Unit,
    onEdit: () -> Unit,
    onChangeDose: (lastDay: LocalDate) -> Unit,
    onTakeAgain: () -> Unit,
    onDeleted: () -> Unit,
) {
    val viewModel = appViewModel(key = "medication-${id.value}") { MedicationDetailViewModel(medicationRepository, Clock.systemDefaultZone(), id) }
    val detail by viewModel.detail.collectAsStateWithLifecycle()
    var ending by rememberSaveable { mutableStateOf(false) }
    var deleting by rememberSaveable { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    val today = remember { viewModel.today() }
    fun report(result: AppResult<Unit>) {
        error = (result as? AppResult.Error)?.let { it.message ?: "Couldn't save" }
    }
    DetailContent(
        detail, today, error, onBack, onEdit,
        onDelete = { error = null; deleting = true },
        onEnd = { error = null; ending = true },
        onUndoEnd = { report(viewModel.undoEnd()) },
        onTakeAgain = onTakeAgain,
    )
    val current = detail?.current
    EndSheet(
        visible = ending && current != null,
        name = detail?.medication?.name.orEmpty(),
        course = current,
        today = today,
        onDismiss = { ending = false },
        onEnd = { lastDay, reason ->
            ending = false
            if (reason == EndReason.DoseChanged) onChangeDose(lastDay) else report(viewModel.end(lastDay, reason))
        },
    )
    DeleteSheet(
        visible = deleting && detail != null,
        name = detail?.medication?.name.orEmpty(),
        courses = detail?.entry?.courses?.size ?: 0,
        onDismiss = { deleting = false },
        onDelete = {
            deleting = false
            val result = viewModel.delete()
            report(result)
            if (result is AppResult.Success) onDeleted()
        },
    )
}

@Composable
private fun DetailContent(
    detail: MedicationDetail?,
    today: LocalDate,
    error: String?,
    onBack: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
    onEnd: () -> Unit,
    onUndoEnd: () -> Unit,
    onTakeAgain: () -> Unit,
) {
    val colors = LauWellTheme.colors
    val type = LauWellTheme.typography
    Column(Modifier.fillMaxSize()) {
        TitleBar(null, onBack, backLabel = "Back to Medications") {
            if (detail != null) {
                MenuAction(
                    "More for ${detail.medication.name}",
                    listOf(
                        MenuItem("Edit", R.drawable.ic_edit, onClick = onEdit),
                        MenuItem("Delete", R.drawable.ic_delete, danger = true, onClick = onDelete),
                    ),
                )
            }
        }
        if (detail == null) return@Column
        val current = detail.current
        ScreenColumn(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                PillTile(detail.medication.look(), size = PillTileSize.Detail)
                Column {
                    BasicText(detail.medication.name, style = type.headline.copy(color = colors.ink))
                    strengthLine(detail.medication, current).takeIf { it.isNotEmpty() }?.let {
                        BasicText(it, style = type.metricSmall.copy(fontSize = 14.sp, lineHeight = 20.sp, color = colors.ink2))
                    }
                    // "Pantoloc · DIN 02229453": the brand and DIN, when the medication came from Health Canada.
                    listOfNotNull(
                        detail.medication.brand?.takeIf { it.isNotBlank() },
                        detail.medication.referenceCode?.takeIf { it.isNotBlank() }?.let { "DIN $it" },
                    ).takeIf { it.isNotEmpty() }?.let {
                        BasicText(it.joinToString(" · "), style = type.metricSmall.copy(fontSize = 13.sp, lineHeight = 18.sp, color = colors.ink2))
                    }
                }
            }
            if (current != null) {
                Schedule(current, today)
                Week(detail)
            } else {
                val last = detail.entry.courses.maxByOrNull { it.start }
                Section("Course") {
                    Note(last?.lastDay?.let { "Ended ${dayText(it, today)}" + (last.endReason?.let { r -> " · ${r.label.lowercase()}" } ?: "") } ?: "No course yet.")
                }
            }
            if (detail.earlier.isNotEmpty()) {
                Section("Earlier") {
                    detail.earlier.forEach { course ->
                        val (first, second) = earlierLines(course, today)
                        Column(Modifier.fillMaxWidth().heightIn(min = 52.dp).padding(vertical = 6.dp), verticalArrangement = Arrangement.Center) {
                            BasicText(monoSpans(first), style = type.body.copy(fontSize = 15.sp, lineHeight = 20.sp, color = colors.ink))
                            BasicText(second, style = type.caption.copy(fontSize = 13.sp, lineHeight = 18.sp, color = colors.ink2))
                        }
                    }
                }
            }
            when {
                current == null -> DashedButton("Take it again", onClick = onTakeAgain)
                detail.ending -> Ending(detail, today, onUndoEnd)
                else -> DangerOutlineButton("End this medication", onClick = onEnd)
            }
            error?.let { BasicText(it, style = type.body.copy(fontSize = 14.sp, lineHeight = 20.sp, color = colors.danger)) }
        }
    }
}

/** The "Schedule" rows (board 7). A course starting later says so on its first row. */
@Composable
private fun Schedule(course: MedicationCourse, today: LocalDate) {
    Section("Schedule") {
        val asNeeded = course.schedule == Schedule.AsNeeded
        ValueRow("Takes", monoSpans(takesText(course)))
        if (!asNeeded) {
            ValueRow("Times", monoSpans(timesText(course)))
            ValueRow("Repeats", monoSpans(repeatsText(course.schedule)))
        }
        ValueRow("Take it", monoSpans(course.takeWith.label))
        course.indication?.let { ValueRow("For", monoSpans(it)) }
        val ends = course.lastDay
        ValueRow(if (course.start.isAfter(today)) "Starts" else "Since", monoSpans(relativeDayText(course.start, today)), last = ends == null)
        if (ends != null) ValueRow("Ends", monoSpans(relativeDayText(ends, today)), last = true)
    }
}

/**
 * In place of "End this medication" once it was ended but runs to its last day: when and why, what follows (the new
 * dose), and "Undo end" when nothing follows yet.
 */
@Composable
private fun Ending(detail: MedicationDetail, today: LocalDate, onUndoEnd: () -> Unit) {
    val colors = LauWellTheme.colors
    val type = LauWellTheme.typography
    val current = detail.current ?: return
    Panel {
        Column(Modifier.padding(vertical = LauWellTheme.spacing.sm), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            BasicText(
                monoSpans(endingText(current, today) ?: return@Column),
                style = type.body.copy(fontWeight = FontWeight.Medium, color = colors.ink),
            )
            val next = detail.next
            BasicText(
                if (next != null) monoSpans("New dose from {${relativeDayText(next.start, today).lowercase()}}: ${scheduleLine(next)}")
                else monoSpans("Its doses can still be logged until then."),
                style = type.caption.copy(fontSize = 13.sp, lineHeight = 18.sp, color = colors.ink2),
            )
            if (detail.canUndoEnd) {
                StrokeButton("Undo end", onClick = onUndoEnd, modifier = Modifier.padding(top = LauWellTheme.spacing.xs))
            }
        }
    }
}

/** "Last 7 days" (board 7): a dot per day, or for an as-needed medication the number of takes. */
@Composable
private fun Week(detail: MedicationDetail) {
    val colors = LauWellTheme.colors
    val type = LauWellTheme.typography
    Section("Last 7 days") {
        Row(Modifier.fillMaxWidth().padding(top = LauWellTheme.spacing.xs)) {
            detail.week.forEach { day ->
                Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Box(Modifier.size(22.dp), contentAlignment = Alignment.Center) {
                        if (detail.asNeeded) {
                            BasicText(day.takes.toString(), style = type.metricSmall.copy(color = if (day.takes > 0) colors.ink else colors.ink2))
                        } else {
                            DayDot(day.mark)
                        }
                    }
                    BasicText(dayInitial(day.date.dayOfWeek), style = type.caption.copy(fontWeight = FontWeight.Medium, color = colors.ink2))
                }
            }
        }
        BasicText(
            if (detail.asNeeded) "Takes logged each day." else "Dot = day complete: teal on time, amber with a late take, empty with a miss.",
            style = type.caption.copy(fontSize = 13.sp, lineHeight = 18.sp, color = colors.ink2),
            modifier = Modifier.padding(top = LauWellTheme.spacing.xs),
        )
    }
}

@Composable
private fun DayDot(mark: DayMark) {
    val dose = LauWellTheme.colors.dose
    val description = when (mark) {
        DayMark.OnTime -> "All taken on time"
        DayMark.Late -> "All taken, one late"
        DayMark.Missed -> "A dose missed or skipped"
        DayMark.Open -> "Doses still to take"
        DayMark.None -> "Nothing due"
    }
    val modifier = Modifier.size(22.dp).clip(CircleShape).semantics { contentDescription = description }
    when (mark) {
        DayMark.OnTime -> Box(modifier.background(dose.onTime))
        DayMark.Late -> Box(modifier.background(dose.late))
        DayMark.Missed, DayMark.Open -> Box(modifier.border(2.dp, dose.pending, CircleShape))
        DayMark.None -> Box(Modifier.size(22.dp).semantics { contentDescription = description })
    }
}

/**
 * "End …?" (board 8): the last day (today, yesterday, or a day picked in the strip, not before the course started)
 * and why. "Dose changed" goes on to the new dose, which starts the day after.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun EndSheet(
    visible: Boolean,
    name: String,
    course: MedicationCourse?,
    today: LocalDate,
    onDismiss: () -> Unit,
    onEnd: (LocalDate, EndReason) -> Unit,
) {
    LauWellBottomSheet(visible = visible, onDismissRequest = onDismiss) {
        if (course == null) return@LauWellBottomSheet
        EndSheetContent(name, course, today, onDismiss, onEnd)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun EndSheetContent(
    name: String,
    course: MedicationCourse,
    today: LocalDate,
    onDismiss: () -> Unit,
    onEnd: (LocalDate, EndReason) -> Unit,
) {
    val colors = LauWellTheme.colors
    val type = LauWellTheme.typography
    val first = minOf(course.start, today)
    var lastDay by rememberSaveable { mutableStateOf(today.toEpochDay()) }
    var picking by rememberSaveable { mutableStateOf(false) }
    var reason by rememberSaveable { mutableStateOf<EndReason?>(null) }
    val day = LocalDate.ofEpochDay(lastDay)
    // A course that started today can't end yesterday.
    LaunchedEffect(first) { if (day.isBefore(first)) lastDay = first.toEpochDay() }
    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Column {
            BasicText("End $name?", style = type.title.copy(fontSize = 20.sp, lineHeight = 26.sp, fontWeight = FontWeight.Bold, color = colors.ink))
            BasicText("Past takes stay in History.", style = type.body.copy(fontSize = 14.sp, lineHeight = 20.sp, color = colors.ink2))
        }
        Column {
            FieldLabel("Last day")
            Row(horizontalArrangement = Arrangement.spacedBy(LauWellTheme.spacing.xs)) {
                OptionChip("Today", selected = !picking && day == today, onClick = { picking = false; lastDay = today.toEpochDay() })
                if (!today.minusDays(1).isBefore(first)) {
                    OptionChip("Yesterday", selected = !picking && day == today.minusDays(1), onClick = { picking = false; lastDay = today.minusDays(1).toEpochDay() })
                }
                OptionChip("Pick a date", selected = picking, onClick = { picking = true })
            }
            if (picking) {
                DayStrip(
                    day = day,
                    onDayChange = { lastDay = it.toEpochDay() },
                    category = Category.Treatments,
                    today = today,
                    firstDay = first,
                    modifier = Modifier.padding(top = LauWellTheme.spacing.xs),
                )
            }
        }
        Column {
            FieldLabel("Why")
            FlowRow(horizontalArrangement = Arrangement.spacedBy(LauWellTheme.spacing.xs), verticalArrangement = Arrangement.spacedBy(LauWellTheme.spacing.xs)) {
                EndReason.entries.forEach { r -> OptionChip(r.label, selected = reason == r, onClick = { reason = r }) }
            }
        }
        if (reason == EndReason.DoseChanged) {
            BasicText(
                "Dose changed: you will be asked for the new dose and times, and the new course starts ${relativeDayText(day.plusDays(1), today).lowercase()}.",
                style = type.caption.copy(fontSize = 13.sp, lineHeight = 18.sp, color = colors.ink2),
            )
        }
        Row(Modifier.padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            StrokeButton("Cancel", onClick = onDismiss, modifier = Modifier.weight(1f).height(52.dp))
            FilledButton(
                text = if (reason == EndReason.DoseChanged) "End and continue" else "End",
                onClick = { reason?.let { onEnd(day, it) } },
                enabled = reason != null,
                danger = true,
                modifier = Modifier.weight(2f),
            )
        }
    }
}

/**
 * "Delete …?": the second confirmation after the menu's Delete. What goes is spelled out, and the Delete button
 * stays off until the switch says the user understands it can't be undone.
 */
@Composable
private fun DeleteSheet(visible: Boolean, name: String, courses: Int, onDismiss: () -> Unit, onDelete: () -> Unit) {
    LauWellBottomSheet(visible = visible, onDismissRequest = onDismiss) {
        DeleteSheetContent(name, courses, onDismiss, onDelete)
    }
}

@Composable
private fun DeleteSheetContent(name: String, courses: Int, onDismiss: () -> Unit, onDelete: () -> Unit) {
    val colors = LauWellTheme.colors
    val type = LauWellTheme.typography
    var sure by rememberSaveable { mutableStateOf(false) }
    val history = when (courses) {
        0 -> "every dose logged for it"
        1 -> "its course and every dose logged for it"
        else -> "its $courses courses and every dose logged for it"
    }
    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Column {
            BasicText("Delete $name?", style = type.title.copy(fontSize = 20.sp, lineHeight = 26.sp, fontWeight = FontWeight.Bold, color = colors.ink))
            BasicText(
                "This removes $name, $history, from Today, History and all your devices. To stop taking it and keep its history, end it instead.",
                style = type.body.copy(fontSize = 14.sp, lineHeight = 20.sp, color = colors.ink2),
            )
        }
        Row(
            Modifier
                .fillMaxWidth()
                .heightIn(min = 52.dp)
                .toggleable(value = sure, role = Role.Switch, onValueChange = { sure = it }),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(LauWellTheme.spacing.sm),
        ) {
            BasicText("I understand this can't be undone", style = type.body.copy(fontWeight = FontWeight.Medium, color = colors.ink), modifier = Modifier.weight(1f))
            Switch(checked = sure)
        }
        Row(Modifier.padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            StrokeButton("Cancel", onClick = onDismiss, modifier = Modifier.weight(1f).height(52.dp))
            FilledButton(text = "Delete", onClick = onDelete, enabled = sure, danger = true, modifier = Modifier.weight(2f))
        }
    }
}

// Previews ---------------------------------------------------------------------------------------------------------

private fun sampleDetail(): MedicationDetail {
    val entry = Samples.all.first { it.medication.name == "Iron" }
    val marks = listOf(DayMark.OnTime, DayMark.OnTime, DayMark.Late, DayMark.OnTime, DayMark.Missed, DayMark.OnTime, DayMark.Open)
    val week = marks.mapIndexed { i, mark -> WeekDay(Samples.today.minusDays(6L - i), mark, 0) }
    return MedicationDetail(entry, entry.current(Samples.today), entry.earlier(Samples.today), week)
}

@Preview(name = "Medication detail light", widthDp = 390, heightDp = 844)
@Preview(name = "Medication detail dark", widthDp = 390, heightDp = 844, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun DetailPreview() {
    LauWellTheme {
        Column(Modifier.fillMaxSize().background(LauWellTheme.colors.bg)) {
            DetailContent(sampleDetail(), Samples.today, null, {}, {}, {}, {}, {}, {})
        }
    }
}

@Preview(name = "Medication ending", widthDp = 390, heightDp = 844)
@Composable
private fun EndingPreview() {
    val detail = sampleDetail()
    val ended = detail.current!!.copy(lastDay = Samples.today, endReason = EndReason.SideEffects)
    val entry = detail.entry.copy(courses = detail.entry.courses.map { if (it.id == ended.id) ended else it })
    LauWellTheme {
        Column(Modifier.fillMaxSize().background(LauWellTheme.colors.bg)) {
            DetailContent(detail.copy(entry = entry, current = ended), Samples.today, null, {}, {}, {}, {}, {}, {})
        }
    }
}

@Preview(name = "End sheet", widthDp = 390, heightDp = 520)
@Composable
private fun EndSheetPreview() {
    LauWellTheme {
        Column(Modifier.background(LauWellTheme.colors.surface).padding(20.dp)) {
            EndSheetContent("Iron", sampleDetail().current!!, Samples.today, {}, { _, _ -> })
        }
    }
}

@Preview(name = "Delete sheet", widthDp = 390, heightDp = 360)
@Composable
private fun DeleteSheetPreview() {
    LauWellTheme {
        Column(Modifier.background(LauWellTheme.colors.surface).padding(20.dp)) {
            DeleteSheetContent("Iron", 2, {}, {})
        }
    }
}
