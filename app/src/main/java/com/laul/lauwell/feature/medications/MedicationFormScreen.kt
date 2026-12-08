package com.laul.lauwell.feature.medications

import android.content.res.Configuration
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.laul.lauwell.R
import com.laul.lauwell.core.catalog.Category
import com.laul.lauwell.core.common.AppResult
import com.laul.lauwell.core.common.clockTime
import com.laul.lauwell.core.di.appViewModel
import com.laul.lauwell.core.medication.MedicationWithCourses
import com.laul.lauwell.core.medication.ScheduledDose
import com.laul.lauwell.core.medication.TakeWith
import com.laul.lauwell.core.ui.components.CountStepper
import com.laul.lauwell.core.ui.components.DashedButton
import com.laul.lauwell.core.ui.components.DayStrip
import com.laul.lauwell.core.ui.components.Drums
import com.laul.lauwell.core.ui.components.FieldLabel
import com.laul.lauwell.core.ui.components.FilledButton
import com.laul.lauwell.core.ui.components.IconAction
import com.laul.lauwell.core.ui.components.OptionChip
import com.laul.lauwell.core.ui.components.PickerTextField
import com.laul.lauwell.core.ui.components.PillColor
import com.laul.lauwell.core.ui.components.PillGlyph
import com.laul.lauwell.core.ui.components.PillLook
import com.laul.lauwell.core.ui.components.PillShape
import com.laul.lauwell.core.ui.components.PillTile
import com.laul.lauwell.core.ui.components.PillTileSize
import com.laul.lauwell.core.ui.components.ScreenColumn
import com.laul.lauwell.core.ui.components.Section
import com.laul.lauwell.core.ui.components.SegmentedSelector
import com.laul.lauwell.core.ui.components.ValueRow
import com.laul.lauwell.core.ui.components.monoSpans
import com.laul.lauwell.core.ui.theme.LauWellTheme
import java.time.Clock
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalTime
import java.time.format.TextStyle
import java.util.Locale

/**
 * The add flow (design boards 10 to 12), full screen without the tab bar: 1 what (your own medications for now, or
 * typed in), 2 dose and times, 3 look and dates. Opened for [mode]: a new medication, an edit, a dose change or taking
 * one again. Back goes a step back, then closes ([onClose]); a save calls [onDone].
 */
@Composable
fun MedicationFormScreen(mode: FormMode, onClose: () -> Unit, onDone: () -> Unit) {
    val key = when (mode) {
        FormMode.New -> "new"
        is FormMode.Edit -> "edit-${mode.medication.value}"
        is FormMode.ChangeDose -> "dose-${mode.medication.value}-${mode.lastDay}"
        is FormMode.Again -> "again-${mode.medication.value}"
    }
    val viewModel = appViewModel(key = "medication-form-$key") { MedicationFormViewModel(medicationRepository, Clock.systemDefaultZone(), mode) }
    val step by viewModel.step.collectAsStateWithLifecycle()
    val draft by viewModel.draft.collectAsStateWithLifecycle()
    val query by viewModel.query.collectAsStateWithLifecycle()
    val typing by viewModel.typing.collectAsStateWithLifecycle()
    val matches by viewModel.matches.collectAsStateWithLifecycle()
    val ready by viewModel.ready.collectAsStateWithLifecycle()
    var error by remember { mutableStateOf<String?>(null) }
    BackHandler { if (!viewModel.back()) onClose() }
    if (!ready) return
    FormContent(
        step = step,
        mode = mode,
        draft = draft,
        today = viewModel.today(),
        query = query,
        typing = typing,
        matches = matches,
        error = error,
        onClose = onClose,
        onQuery = viewModel::setQuery,
        onPick = viewModel::pick,
        onType = viewModel::typeIt,
        onChangeMedication = viewModel::changeMedication,
        onEdit = viewModel::edit,
        onNext = viewModel::next,
        onSave = {
            when (val result = viewModel.save()) {
                is AppResult.Error -> error = result.message ?: "Couldn't save"
                else -> onDone()
            }
        },
    )
}

@Composable
private fun FormContent(
    step: Int,
    mode: FormMode,
    draft: MedicationDraft,
    today: LocalDate,
    query: String,
    typing: Boolean,
    matches: List<MedicationWithCourses>,
    error: String?,
    onClose: () -> Unit,
    onQuery: (String) -> Unit,
    onPick: (MedicationWithCourses) -> Unit,
    onType: () -> Unit,
    onChangeMedication: () -> Unit,
    onEdit: ((MedicationDraft) -> MedicationDraft) -> Unit,
    onNext: () -> Unit,
    onSave: () -> Unit,
) {
    val title = when (step) {
        1 -> if (mode == FormMode.New) "Add a medication" else "Medication"
        2 -> "Dose and times"
        else -> "Look and confirm"
    }
    val subtitle = when (step) {
        1 -> "What are you taking?"
        3 -> "Optional, you can skip all of it"
        else -> null
    }
    Column(Modifier.fillMaxSize()) {
        TitleBar(title, onClose, backLabel = "Close", backIcon = R.drawable.ic_close, subtitle = subtitle ?: "") {
            BasicText(
                monoSpans("{$step/3}"),
                style = LauWellTheme.typography.caption.copy(fontSize = 13.sp, color = LauWellTheme.colors.ink2),
                modifier = Modifier.semantics { contentDescription = "Step $step of 3" },
            )
        }
        ScreenColumn(Modifier.weight(1f)) {
            when (step) {
                1 -> StepWhat(draft, query, typing, matches, onQuery, onPick, onType, onEdit)
                2 -> StepDose(draft, onChangeMedication, onEdit)
                else -> StepLook(draft, mode, today, onEdit)
            }
            error?.let { BasicText(it, style = LauWellTheme.typography.body.copy(fontSize = 14.sp, color = LauWellTheme.colors.danger)) }
        }
        val (label, enabled, action) = when (step) {
            1 -> Triple("Next", typing && draft.hasMedication, onNext)
            2 -> Triple("Next", draft.hasSchedule, onNext)
            else -> Triple(
                when (mode) {
                    FormMode.New, is FormMode.Again -> "Add medication"
                    is FormMode.Edit -> "Save"
                    is FormMode.ChangeDose -> "Start the new dose"
                },
                draft.hasMedication && draft.hasSchedule,
                onSave,
            )
        }
        if (step > 1 || typing) {
            val colors = LauWellTheme.colors
            Box(
                Modifier
                    .fillMaxWidth()
                    .drawBehind { drawLine(colors.lineSoft, Offset(0f, 0f), Offset(size.width, 0f), strokeWidth = 1.dp.toPx()) }
                    .padding(start = 20.dp, end = 20.dp, top = 10.dp, bottom = 14.dp),
            ) {
                FilledButton(label, onClick = action, enabled = enabled)
            }
        }
    }
}

/** Step 1 (board 10): search your medications, or type one in: name, strength, form. */
@Composable
private fun StepWhat(
    draft: MedicationDraft,
    query: String,
    typing: Boolean,
    matches: List<MedicationWithCourses>,
    onQuery: (String) -> Unit,
    onPick: (MedicationWithCourses) -> Unit,
    onType: () -> Unit,
    onEdit: ((MedicationDraft) -> MedicationDraft) -> Unit,
) {
    if (typing) {
        Column(verticalArrangement = Arrangement.spacedBy(LauWellTheme.spacing.md)) {
            Field("Name", draft.name, "Pantoprazole") { v -> onEdit { it.copy(name = v) } }
            Field("Strength", draft.strength, "40 mg") { v -> onEdit { it.copy(strength = v) } }
            Field("Form", draft.form, "Tablet") { v -> onEdit { it.copy(form = v) } }
        }
        return
    }
    PickerTextField(query, onQuery, placeholder = "Search by name", icon = R.drawable.ic_search)
    if (matches.isNotEmpty()) {
        Section("Your medications", trailing = { CountLabel(matches.size, "match") }) {
            matches.forEachIndexed { i, entry ->
                val last = entry.courses.maxByOrNull { it.start }
                val line = listOfNotNull(entry.medication.form, last?.lastDay?.let { "ended ${dayText(it, LocalDate.now())}" }).joinToString(" · ")
                MedicationRow(entry.medication, line, { onPick(entry) }, divider = i < matches.lastIndex)
            }
        }
    }
    val typed = query.trim()
    DashedButton(
        text = if (typed.isEmpty()) "Type it in" else "Add “$typed” as typed",
        detail = "Supplements and anything not listed. You choose strength and form.",
        onClick = onType,
    )
    Note("Searching Health Canada's drug list comes later; for now, type the name in.")
}

@Composable
private fun CountLabel(count: Int, noun: String) {
    BasicText(
        monoSpans("{$count} $noun" + if (count == 1) "" else "es"),
        style = LauWellTheme.typography.body.copy(fontSize = 14.sp, color = LauWellTheme.colors.ink2),
    )
}

@Composable
private fun Field(label: String, value: String, placeholder: String, onChange: (String) -> Unit) {
    Column {
        FieldLabel(label)
        PickerTextField(value, onChange, placeholder = placeholder)
    }
}

/** Step 2 (board 11): how often, the times and amounts (or the most a day, as needed), and how to take it. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun StepDose(draft: MedicationDraft, onChangeMedication: () -> Unit, onEdit: ((MedicationDraft) -> MedicationDraft) -> Unit) {
    val colors = LauWellTheme.colors
    val type = LauWellTheme.typography
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(LauWellTheme.spacing.sm)) {
        PillTile(draft.look())
        Column {
            NameAndStrength(draft.name, draft.strength, size = 17)
            Row {
                draft.form.takeIf { it.isNotBlank() }?.let {
                    BasicText("$it · ", style = type.caption.copy(fontSize = 13.sp, color = colors.ink2))
                }
                BasicText(
                    "Change",
                    style = type.caption.copy(fontSize = 13.sp, color = colors.ink2, textDecoration = TextDecoration.Underline),
                    modifier = Modifier.clickable(onClickLabel = "Change the medication", role = Role.Button, onClick = onChangeMedication),
                )
            }
        }
    }
    Column {
        FieldLabel("Repeats")
        SegmentedSelector(Repeat.entries.map { it.label }, Repeat.entries.indexOf(draft.repeat), { i -> onEdit { it.copy(repeat = Repeat.entries[i]) } })
    }
    when (draft.repeat) {
        Repeat.Days -> Column {
            FieldLabel("On")
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                DayOfWeek.entries.forEach { day ->
                    OptionChip(day.getDisplayName(TextStyle.SHORT, Locale.ENGLISH), selected = day in draft.days, onClick = {
                        onEdit { it.copy(days = if (day in it.days) it.days - day else it.days + day) }
                    })
                }
            }
        }
        Repeat.Every -> Row(verticalAlignment = Alignment.CenterVertically) {
            BasicText(monoSpans("Every {${draft.everyDays}} days"), style = type.body.copy(color = colors.ink), modifier = Modifier.weight(1f))
            CountStepper(
                draft.everyDays.toString(),
                onDecrease = { onEdit { it.copy(everyDays = it.everyDays - 1) } },
                onIncrease = { onEdit { it.copy(everyDays = it.everyDays + 1) } },
                description = "every ${draft.everyDays} days",
                canDecrease = draft.everyDays > 2,
                canIncrease = draft.everyDays < 30,
            )
        }
        else -> Unit
    }
    if (draft.repeat == Repeat.AsNeeded) {
        Column {
            FieldLabel("Most a day")
            Row(verticalAlignment = Alignment.CenterVertically) {
                val most = draft.maxPerDay
                BasicText(
                    monoSpans(most?.let { "Up to {$it} a day" } ?: "No limit set"),
                    style = type.body.copy(color = colors.ink),
                    modifier = Modifier.weight(1f),
                )
                CountStepper(
                    most?.toString() ?: "–",
                    onDecrease = { onEdit { it.copy(maxPerDay = it.maxPerDay?.let { n -> if (n <= 1) null else n - 1 }) } },
                    onIncrease = { onEdit { it.copy(maxPerDay = (it.maxPerDay ?: 0) + 1) } },
                    description = "most a day",
                    canDecrease = most != null,
                    canIncrease = (most ?: 0) < 24,
                )
            }
        }
    } else {
        Column {
            FieldLabel("Times and amount")
            var open by rememberSaveable { mutableStateOf<Int?>(null) }
            draft.doses.forEachIndexed { index, dose ->
                DoseLine(
                    dose = dose,
                    unit = unitFor(draft.form),
                    drumsOpen = open == index,
                    onOpen = { open = if (open == index) null else index },
                    onClose = { open = null },
                    onChange = { changed -> onEdit { it.copy(doses = it.doses.toMutableList().also { list -> list[index] = changed }) } },
                    onRemove = if (draft.doses.size > 1) ({ open = null; onEdit { it.copy(doses = it.doses.filterIndexed { i, _ -> i != index }) } }) else null,
                )
            }
            BasicText(
                "+ Add a time",
                style = type.body.copy(fontSize = 14.sp, fontWeight = FontWeight.Bold, color = colors.ink),
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .clickable(role = Role.Button) { onEdit { it.copy(doses = it.doses + ScheduledDose(it.nextTime(), it.doses.lastOrNull()?.amount ?: 1.0)) } }
                    .padding(vertical = 14.dp),
            )
        }
    }
    Column {
        FieldLabel("Take it")
        FlowRow(horizontalArrangement = Arrangement.spacedBy(LauWellTheme.spacing.xs), verticalArrangement = Arrangement.spacedBy(LauWellTheme.spacing.xs)) {
            TakeWith.entries.forEach { with -> OptionChip(with.label, selected = draft.takeWith == with, onClick = { onEdit { it.copy(takeWith = with) } }) }
        }
    }
}

/** One take (board 11): its time (tap to turn the drums), its amount, and × to remove it. */
@Composable
private fun DoseLine(
    dose: ScheduledDose,
    unit: String?,
    drumsOpen: Boolean,
    onOpen: () -> Unit,
    onClose: () -> Unit,
    onChange: (ScheduledDose) -> Unit,
    onRemove: (() -> Unit)?,
) {
    val colors = LauWellTheme.colors
    val type = LauWellTheme.typography
    val amount = dose.amount ?: 1.0
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 60.dp)
            .drawBehind { drawLine(colors.lineSoft, Offset(0f, size.height), Offset(size.width, size.height), strokeWidth = 1.dp.toPx()) },
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Box(Modifier.width(132.dp).height(44.dp), contentAlignment = Alignment.CenterStart) {
            if (drumsOpen) {
                Drums(dose.time, { onChange(dose.copy(time = it)) }, onClose, Category.Treatments)
            } else {
                val shape = LauWellTheme.shapes.control
                Box(
                    Modifier
                        .height(40.dp)
                        .clip(shape)
                        .background(colors.surface)
                        .border(LauWellTheme.strokes.control, colors.ink, shape)
                        .clickable(onClickLabel = "Change the time", role = Role.Button, onClick = onOpen)
                        .padding(horizontal = 12.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    BasicText(clockTime(dose.time), style = type.metric.copy(fontSize = 18.sp, lineHeight = 24.sp, color = colors.ink))
                }
            }
        }
        Spacer(Modifier.weight(1f))
        CountStepper(
            amountText(amount),
            onDecrease = { onChange(dose.copy(amount = amount - AmountStep)) },
            onIncrease = { onChange(dose.copy(amount = amount + AmountStep)) },
            description = listOfNotNull(amountText(amount), unit, "at ${clockTime(dose.time)}").joinToString(" "),
            canDecrease = amount > AmountStep,
            canIncrease = amount < 20,
        )
        if (onRemove != null) IconAction(R.drawable.ic_close, "Remove ${clockTime(dose.time)}", onRemove)
    }
}

/** Step 3 (board 12): the pill's shape and colour, when it starts and ends, and why you take it. */
@Composable
private fun StepLook(draft: MedicationDraft, mode: FormMode, today: LocalDate, onEdit: ((MedicationDraft) -> MedicationDraft) -> Unit) {
    val colors = LauWellTheme.colors
    val type = LauWellTheme.typography
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
        PillTile(draft.look(), size = PillTileSize.Hero)
        Column {
            NameAndStrength(draft.name, draft.strength, size = 20)
            val summary = listOfNotNull(
                draft.toCourse(com.laul.lauwell.core.record.RecordId("draft"), com.laul.lauwell.core.thing.ThingId("draft")).let(::scheduleLine),
                draft.takeWith.takeIf { it != TakeWith.AnyTime }?.label?.lowercase(),
            ).joinToString(" · ")
            BasicText(monoSpans(summary), style = type.caption.copy(fontSize = 13.sp, lineHeight = 18.sp, color = colors.ink2))
        }
    }
    Column {
        FieldLabel("What does it look like?")
        Row(horizontalArrangement = Arrangement.spacedBy(LauWellTheme.spacing.xs)) {
            PillShape.entries.forEach { shape ->
                val selected = draft.shape == shape
                val tile = RoundedCornerShape(12.dp)
                Box(
                    Modifier
                        .size(52.dp)
                        .clip(tile)
                        .background(colors.surface)
                        .border(if (selected) 2.dp else LauWellTheme.strokes.control, if (selected) colors.ink else colors.lineSoft, tile)
                        .selectable(selected, role = Role.RadioButton) { onEdit { it.copy(shape = if (it.shape == shape) null else shape) } }
                        .semantics { contentDescription = "Shape ${shape.name.lowercase()}" },
                    contentAlignment = Alignment.Center,
                ) {
                    PillGlyph(PillLook(shape, draft.color ?: PillColor.White), Modifier.size(32.dp))
                }
            }
        }
        Row(Modifier.padding(top = LauWellTheme.spacing.sm), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            PillColor.entries.forEach { color ->
                val selected = draft.color == color
                Box(
                    Modifier
                        .size(34.dp)
                        .clip(CircleShape)
                        .background(color.color)
                        .border(if (selected) 3.dp else LauWellTheme.strokes.control, if (selected) colors.ink else colors.dose.pending, CircleShape)
                        .selectable(selected, role = Role.RadioButton) {
                            onEdit { it.copy(color = if (it.color == color) null else color, shape = it.shape ?: PillShape.Tablet) }
                        }
                        .semantics { contentDescription = "Colour ${color.name.lowercase()}" },
                )
            }
        }
    }
    var open by rememberSaveable { mutableStateOf<String?>(null) }
    Column {
        // A dose change starts the day after the old one ends: not changed here.
        val startFixed = mode is FormMode.ChangeDose
        ValueRow(
            "Starts",
            monoSpans(relativeDayText(draft.start, today)),
            onClick = if (startFixed) null else ({ open = if (open == "start") null else "start" }),
        )
        if (open == "start" && !startFixed) {
            DayStrip(
                day = draft.start,
                onDayChange = { day -> onEdit { it.copy(start = day) } },
                category = Category.Treatments,
                today = today,
                firstDay = today.minusDays(com.laul.lauwell.core.ui.components.StripDaysBack),
                modifier = Modifier.padding(vertical = LauWellTheme.spacing.xs),
            )
        }
        ValueRow(
            "Ends",
            monoSpans(draft.lastDay?.let { "After {${draft.forDays}} days · ${dayText(it, today)}" } ?: "Never"),
            onClick = { open = if (open == "end") null else "end" },
        )
        if (open == "end") {
            Row(Modifier.padding(vertical = LauWellTheme.spacing.xs), verticalAlignment = Alignment.CenterVertically) {
                OptionChip("Never", selected = draft.forDays == null, onClick = { onEdit { it.copy(forDays = null) } })
                Spacer(Modifier.weight(1f))
                CountStepper(
                    draft.forDays?.let { "$it" } ?: "–",
                    onDecrease = { onEdit { it.copy(forDays = it.forDays?.let { n -> if (n <= 1) null else n - 1 }) } },
                    onIncrease = { onEdit { it.copy(forDays = (it.forDays ?: 0) + 1) } },
                    description = "days in the course",
                    canDecrease = draft.forDays != null,
                    canIncrease = (draft.forDays ?: 0) < MedicationFormViewModel.MaxDays,
                )
            }
        }
        ValueRow(
            "Why you take it",
            monoSpans(draft.indication.trim().ifEmpty { "Not set" }),
            last = open != "why",
            onClick = { open = if (open == "why") null else "why" },
        )
        if (open == "why") {
            PickerTextField(draft.indication, { v -> onEdit { it.copy(indication = v) } }, placeholder = "Reflux, iron levels…")
        }
    }
}

/** The look chosen so far, or null (the medication icon). */
private fun MedicationDraft.look(): PillLook? = shape?.let { PillLook(it, color ?: PillColor.White) }

// Previews ---------------------------------------------------------------------------------------------------------

@Composable
private fun FormPreview(step: Int, typing: Boolean = false) {
    val draft = MedicationDraft(
        name = "Pantoprazole",
        strength = "40 mg",
        form = "Tablet, delayed release",
        doses = listOf(ScheduledDose(LocalTime.of(8, 0), 1.0), ScheduledDose(LocalTime.of(20, 0), 1.0)),
        takeWith = TakeWith.WithFood,
        shape = PillShape.Oval,
        color = PillColor.Cream,
        start = Samples.today,
    )
    LauWellTheme {
        Column(Modifier.fillMaxSize().background(LauWellTheme.colors.bg)) {
            FormContent(
                step, FormMode.New, draft, Samples.today, "panto", typing,
                listOf(Samples.all.last()), null, {}, {}, {}, {}, {}, {}, {}, {},
            )
        }
    }
}

@Preview(name = "Add 1/3", widthDp = 390, heightDp = 844)
@Composable
private fun AddStep1Preview() = FormPreview(1)

@Preview(name = "Add 2/3", widthDp = 390, heightDp = 844)
@Preview(name = "Add 2/3 dark", widthDp = 390, heightDp = 844, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun AddStep2Preview() = FormPreview(2)

@Preview(name = "Add 3/3", widthDp = 390, heightDp = 844)
@Composable
private fun AddStep3Preview() = FormPreview(3)
