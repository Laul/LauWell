package com.laul.lauwell.feature.medications

import android.content.res.Configuration
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.rememberScrollState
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
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.laul.lauwell.R
import com.laul.lauwell.core.catalog.Category
import com.laul.lauwell.core.common.AppResult
import com.laul.lauwell.core.common.clockTime
import com.laul.lauwell.core.di.appViewModel
import com.laul.lauwell.core.medication.DrugMatch
import com.laul.lauwell.core.medication.MedicationWithCourses
import com.laul.lauwell.core.medication.ScheduledDose
import com.laul.lauwell.core.medication.TakeWith
import com.laul.lauwell.core.ui.components.CountStepper
import com.laul.lauwell.core.ui.components.DashedButton
import com.laul.lauwell.core.ui.components.DayStrip
import com.laul.lauwell.core.ui.components.Drums
import com.laul.lauwell.core.ui.components.DrumsSize
import com.laul.lauwell.core.ui.components.FieldLabel
import com.laul.lauwell.core.ui.components.FilledButton
import com.laul.lauwell.core.ui.components.IconAction
import com.laul.lauwell.core.ui.components.LauWellBottomSheet
import com.laul.lauwell.core.ui.components.LauWellIcon
import com.laul.lauwell.core.ui.components.MedicationForm
import com.laul.lauwell.core.ui.components.OptionChip
import com.laul.lauwell.core.ui.components.PickerTextField
import com.laul.lauwell.core.ui.components.PillColor
import com.laul.lauwell.core.ui.components.PillGlyph
import com.laul.lauwell.core.ui.components.PillLook
import com.laul.lauwell.core.ui.components.PillTile
import com.laul.lauwell.core.ui.components.PillTileSize
import com.laul.lauwell.core.ui.components.ScreenColumn
import com.laul.lauwell.core.ui.components.Section
import com.laul.lauwell.core.ui.components.StripDaysBack
import com.laul.lauwell.core.ui.components.StrokeButton
import com.laul.lauwell.core.ui.components.ValueRow
import com.laul.lauwell.core.ui.components.monoSpans
import com.laul.lauwell.core.ui.theme.LauWellTheme
import java.time.Clock
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.util.Locale

/**
 * The add flow (design flow A v3), full screen without the tab bar: 1 find (your own medications, Health Canada's
 * list, or typed in), 2 one form. Opened for [mode]: a new medication from step 1; an edit, a dose change or taking one again on the
 * form alone. Back goes from the form to step 1, then closes ([onClose]); a save calls [onDone].
 */
@Composable
fun MedicationFormScreen(mode: FormMode, onClose: () -> Unit, onDone: () -> Unit) {
    val key = when (mode) {
        FormMode.New -> "new"
        is FormMode.Edit -> "edit-${mode.medication.value}"
        is FormMode.ChangeDose -> "dose-${mode.medication.value}-${mode.lastDay}"
        is FormMode.Again -> "again-${mode.medication.value}"
    }
    val viewModel = appViewModel(key = "medication-form-$key") { MedicationFormViewModel(medicationRepository, drugLookup, Clock.systemDefaultZone(), mode) }
    val step by viewModel.step.collectAsStateWithLifecycle()
    val draft by viewModel.draft.collectAsStateWithLifecycle()
    val query by viewModel.query.collectAsStateWithLifecycle()
    val matches by viewModel.matches.collectAsStateWithLifecycle()
    val found by viewModel.found.collectAsStateWithLifecycle()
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
        matches = matches,
        found = found,
        error = error,
        onClose = onClose,
        onQuery = viewModel::setQuery,
        onPick = viewModel::pick,
        onPickFound = viewModel::pickFound,
        onChooseAnother = viewModel::chooseAnother,
        onType = viewModel::typeIt,
        onEdit = viewModel::edit,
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
    matches: List<MedicationWithCourses>,
    found: Found,
    error: String?,
    onClose: () -> Unit,
    onQuery: (String) -> Unit,
    onPick: (MedicationWithCourses) -> Unit,
    onPickFound: (DrugMatch) -> Unit,
    onChooseAnother: () -> Unit,
    onType: () -> Unit,
    onEdit: ((MedicationDraft) -> MedicationDraft) -> Unit,
    onSave: () -> Unit,
) {
    val title = when (mode) {
        FormMode.New -> "Add a medication"
        is FormMode.Edit -> "Edit medication"
        is FormMode.ChangeDose -> "New dose"
        is FormMode.Again -> "Take it again"
    }
    val subtitle = when {
        step == 1 -> "What are you taking?"
        mode == FormMode.New && draft.medication == null && !draft.locked -> "Typed by hand"
        else -> null
    }
    Column(Modifier.fillMaxSize()) {
        TitleBar(title, onClose, backLabel = "Close", backIcon = R.drawable.ic_close, subtitle = subtitle ?: "") {
            if (mode == FormMode.New) {
                BasicText(
                    monoSpans("{$step/2}"),
                    style = LauWellTheme.typography.caption.copy(fontSize = 13.sp, color = LauWellTheme.colors.ink2),
                    modifier = Modifier.semantics { contentDescription = "Step $step of 2" },
                )
            }
        }
        if (step == 1) {
            ScreenColumn(Modifier.weight(1f)) { StepFind(query, matches, found, onQuery, onPick, onPickFound, onType) }
            return@Column
        }
        // The card stays pinned over the form, filling in as it is typed.
        Box(Modifier.padding(start = 20.dp, end = 20.dp, top = LauWellTheme.spacing.xs, bottom = 4.dp)) { TopCard(draft) }
        ScreenColumn(Modifier.weight(1f)) {
            FormFields(draft, mode, today, onEdit, onChooseAnother)
            error?.let { BasicText(it, style = LauWellTheme.typography.body.copy(fontSize = 14.sp, color = LauWellTheme.colors.danger)) }
        }
        BottomBar(
            label = when (mode) {
                FormMode.New, is FormMode.Again -> "Add medication"
                is FormMode.Edit -> "Save"
                is FormMode.ChangeDose -> "Start the new dose"
            },
            stillNeeded = draft.stillNeeded,
            onClick = onSave,
        )
    }
}

/** Step 1: search your medications and Health Canada's list, or add one as typed. */
@Composable
private fun StepFind(
    query: String,
    matches: List<MedicationWithCourses>,
    found: Found,
    onQuery: (String) -> Unit,
    onPick: (MedicationWithCourses) -> Unit,
    onPickFound: (DrugMatch) -> Unit,
    onType: () -> Unit,
) {
    PickerTextField(query, onQuery, placeholder = "Search by name", icon = R.drawable.ic_search)
    if (matches.isNotEmpty()) {
        Section("Your medications") {
            matches.forEachIndexed { i, entry ->
                val last = entry.courses.maxByOrNull { it.start }
                val line = listOfNotNull(entry.medication.form, last?.lastDay?.let { "ended ${dayText(it, LocalDate.now())}" }).joinToString(" · ")
                MedicationRow(entry.medication, line, { onPick(entry) }, divider = i < matches.lastIndex)
            }
        }
    }
    HealthCanada(found, onPickFound)
    val typed = query.trim()
    DashedButton(
        text = if (typed.isEmpty()) "Type it in" else "Add “$typed” as typed",
        detail = "Supplements and anything not listed. You choose strength and form.",
        onClick = onType,
    )
}

/** Step 1's Health Canada section: "Health Canada · 3 matches", then a row per product, its brand at the end. */
@Composable
private fun HealthCanada(found: Found, onPick: (DrugMatch) -> Unit) {
    when (found) {
        Found.Idle -> Unit
        Found.Searching -> Note("Searching Health Canada…")
        Found.Unavailable -> Note("Health Canada's list can't be reached right now. You can still type it in.")
        is Found.Results -> {
            val matches = found.matches
            if (matches.isEmpty()) {
                Note("Not in Health Canada's drug list. Supplements aren't there: type it in.")
                return
            }
            Section("Health Canada · ${matches.size} ${if (matches.size == 1) "match" else "matches"}") {
                matches.forEachIndexed { i, match -> FoundRow(match, { onPick(match) }, divider = i < matches.lastIndex) }
            }
        }
    }
}

/** A Health Canada result: the form's icon, name, strength and brand, then Health Canada's form, the route and the DIN. */
@Composable
private fun FoundRow(match: DrugMatch, onClick: () -> Unit, divider: Boolean) {
    val colors = LauWellTheme.colors
    val type = LauWellTheme.typography
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .drawBehind {
                if (divider) drawLine(colors.lineSoft, Offset(0f, size.height), Offset(size.width, size.height), strokeWidth = 1.dp.toPx())
            }
            .clickable(onClickLabel = "Choose ${match.ingredients} ${match.strength}", role = Role.Button, onClick = onClick)
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(LauWellTheme.spacing.sm),
    ) {
        PillTile(PillLook(MedicationForm.fromKey(match.form) ?: MedicationForm.Other))
        Column(Modifier.weight(1f)) {
            NameAndStrength(match.ingredients, match.strength, brand = match.brand)
            BasicText(
                listOfNotNull(match.dosageForm, match.route, match.din?.let { "DIN $it" }).filter { it.isNotBlank() }.joinToString(" · "),
                style = type.caption.copy(fontSize = 13.sp, lineHeight = 18.sp, color = colors.ink2),
                maxLines = 1,
            )
        }
    }
}

/** The pinned card (flow A v3): the icon, name and strength, the form, then the schedule so far. */
@Composable
private fun TopCard(draft: MedicationDraft) {
    val colors = LauWellTheme.colors
    val type = LauWellTheme.typography
    val treatments = colors.forCategory(Category.Treatments)
    val shape = RoundedCornerShape(12.dp)
    val edge = treatments.fg.copy(alpha = 0.28f)
    Column(
        Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(treatments.fg.copy(alpha = 0.07f))
            .border(1.dp, edge, shape)
            .padding(horizontal = 14.dp, vertical = 12.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            PillTile(draft.look, size = PillTileSize.Card, tinted = true)
            Column(Modifier.weight(1f)) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    BasicText(
                        draft.name.trim().ifEmpty { "Name" },
                        style = type.body.copy(fontSize = 18.sp, lineHeight = 24.sp, fontWeight = FontWeight.Bold, color = if (draft.name.isBlank()) colors.dose.pending else colors.ink),
                        maxLines = 1,
                        modifier = Modifier.weight(1f, fill = false).alignByBaseline(),
                    )
                    BasicText(
                        draft.strength.ifEmpty { "strength" },
                        style = type.metricSmall.copy(fontSize = 14.sp, color = if (draft.strength.isEmpty()) colors.dose.pending else colors.ink),
                        maxLines = 1,
                        modifier = Modifier.alignByBaseline(),
                    )
                }
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    BasicText(
                        draft.formLine ?: "form",
                        style = type.caption.copy(fontSize = 13.sp, lineHeight = 18.sp, color = if (draft.form == null) colors.dose.pending else colors.ink2),
                        maxLines = 1,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                    if (draft.locked) {
                        BasicText(
                            "Health Canada",
                            style = type.caption.copy(fontSize = 11.sp, lineHeight = 14.sp, fontWeight = FontWeight.SemiBold, color = treatments.fg),
                            modifier = Modifier
                                .clip(CircleShape)
                                .background(treatments.fg.copy(alpha = 0.12f))
                                .padding(horizontal = 8.dp, vertical = 2.dp),
                        )
                    }
                }
            }
        }
        Box(
            Modifier
                .padding(top = 6.dp)
                .fillMaxWidth()
                .drawBehind {
                    drawLine(edge, Offset(0f, 0f), Offset(size.width, 0f), strokeWidth = 1.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(4.dp.toPx(), 3.dp.toPx())))
                }
                .padding(top = 6.dp),
        ) {
            ScheduleSummary(draft)
        }
    }
}

/** "☀ 8:00 AM · ☾ 8:00 PM · every day", "Mon 8:00 AM · Thu 8:00 PM", "As needed · no fixed times". */
@Composable
private fun ScheduleSummary(draft: MedicationDraft) {
    val colors = LauWellTheme.colors
    val type = LauWellTheme.typography
    val text = colors.forCategory(Category.Treatments).fg
    val style = type.caption.copy(fontSize = 13.sp, lineHeight = 18.sp, fontWeight = FontWeight.Medium, color = colors.dose.onTimeText)
    @OptIn(ExperimentalLayoutApi::class)
    FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalArrangement = Arrangement.spacedBy(2.dp), itemVerticalAlignment = Alignment.CenterVertically) {
        @Composable
        fun time(dose: ScheduledDose) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                LauWellIcon(timeOfDayIcon(dose.time), contentDescription = null, tint = text, size = 15.dp)
                BasicText(clockTime(dose.time), style = style.copy(fontFamily = type.metricSmall.fontFamily))
            }
        }
        @Composable
        fun dot() = BasicText("·", style = style.copy(color = colors.dose.pending))
        @Composable
        fun words(s: String) = BasicText(s, style = style)
        when (draft.repeat) {
            Repeat.AsNeeded -> words("As needed · no fixed times")
            Repeat.OnEach -> if (draft.days.isEmpty()) {
                words("Choose the days")
            } else {
                draft.days.sorted().forEachIndexed { i, day ->
                    if (i > 0) dot()
                    words(day.getDisplayName(TextStyle.SHORT, Locale.ENGLISH))
                    draft.dosesFor(day).forEach { time(it) }
                }
            }
            else -> {
                draft.everyDayDoses.forEach { time(it); dot() }
                words(
                    if (draft.repeat == Repeat.Daily) "every day"
                    else "every ${draft.everyDays} days from ${draft.start.dayOfWeek.getDisplayName(TextStyle.SHORT, Locale.ENGLISH)}",
                )
            }
        }
    }
}

/** The form under the card: what it is, how often and when, then More options. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun FormFields(
    draft: MedicationDraft,
    mode: FormMode,
    today: LocalDate,
    onEdit: ((MedicationDraft) -> MedicationDraft) -> Unit,
    onChooseAnother: () -> Unit,
) {
    var picking by rememberSaveable { mutableStateOf(false) }
    var unitOpen by rememberSaveable { mutableStateOf(false) }
    var timeOf by remember { mutableStateOf<ScheduledDose?>(null) }
    if (draft.locked) {
        LockedFields(draft, canChooseAnother = mode == FormMode.New, onChooseAnother)
    } else {
        EditableFields(draft, onEdit, onPickForm = { picking = true }, onUnit = { unitOpen = true })
    }
    Column {
        FieldLabel("Color")
        ColorRow(draft.color) { color -> onEdit { it.copy(color = color) } }
    }
    Column {
        FieldLabel("Repeats")
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Repeat.entries.forEach { r -> OptionChip(r.label, selected = draft.repeat == r, onClick = { onEdit { it.withRepeat(r) } }, pill = true) }
        }
    }
    when (draft.repeat) {
        Repeat.Daily -> Times(draft, null, onOpen = { timeOf = it }, onEdit = onEdit)
        Repeat.OnEach -> OnEach(draft, onOpen = { timeOf = it }, onEdit = onEdit)
        Repeat.EveryFew -> EveryFew(draft, today, mode, onOpen = { timeOf = it }, onEdit = onEdit)
        Repeat.AsNeeded -> Note("No times to set. You log each dose from Today when you take it.")
    }
    MoreOptions(draft, mode, today, onEdit)

    FormSheet(picking, draft.form, draft.color, onDismiss = { picking = false }) { form ->
        picking = false
        onEdit { it.copy(form = form) }
    }
    UnitSheet(unitOpen, draft.unit, onDismiss = { unitOpen = false }) { unit ->
        unitOpen = false
        onEdit { it.copy(unit = unit) }
    }
    TimeSheet(timeOf, onDismiss = { timeOf = null }) { old, time ->
        timeOf = null
        onEdit { it.replace(old, old.copy(time = time)) }
    }
}

/** Name, strength and form as typed. */
@Composable
private fun EditableFields(
    draft: MedicationDraft,
    onEdit: ((MedicationDraft) -> MedicationDraft) -> Unit,
    onPickForm: () -> Unit,
    onUnit: () -> Unit,
) {
    Column {
        FieldLabel("Name")
        PickerTextField(draft.name, { v -> onEdit { it.copy(name = v) } }, placeholder = "Calcium")
    }
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Column(Modifier.weight(1f)) {
            FieldLabel("Strength")
            PickerTextField(
                draft.amount,
                { v -> onEdit { it.copy(amount = v) } },
                placeholder = "Amount",
                keyboardType = KeyboardType.Decimal,
                trailing = { UnitButton(draft.unit) { onUnit() } },
            )
        }
        Column(Modifier.weight(1f)) {
            FieldLabel("Form")
            FormButton(draft.form, draft.color, onPickForm)
        }
    }
}

/**
 * Name, strength and form from Health Canada (flow A v3 boards 1-2), then the brand and the DIN when known: read only,
 * each with a lock. A lock opens the note under the name: why, and "Choose another medication" (a new medication
 * only: back to the search).
 */
@Composable
private fun LockedFields(draft: MedicationDraft, canChooseAnother: Boolean, onChooseAnother: () -> Unit) {
    var why by rememberSaveable { mutableStateOf(false) }
    Column {
        FieldLabel("Name")
        LockedField(draft.name, onLock = { why = !why })
        if (why) LockNote(canChooseAnother, onChooseAnother)
    }
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Column(Modifier.weight(1f)) {
            FieldLabel("Strength")
            LockedField(draft.strength, mono = true, onLock = { why = !why })
        }
        Column(Modifier.weight(1f)) {
            FieldLabel("Form")
            LockedField(draft.form?.label.orEmpty(), look = draft.look, onLock = { why = !why })
        }
    }
    val brand = draft.found?.brand?.takeIf { it.isNotBlank() }
    // The DIN only when the match is one product (a brand may come in a few packagings, each with its own).
    val din = draft.found?.din
    if (brand != null || din != null) {
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            if (brand != null) {
                Column(Modifier.weight(1f)) {
                    FieldLabel("Brand")
                    LockedField(brand, onLock = { why = !why })
                }
            }
            if (din != null) {
                Column(Modifier.weight(1f)) {
                    FieldLabel("DIN")
                    LockedField(din, mono = true, onLock = { why = !why })
                }
            }
        }
    }
}

/** A field that can't be edited: its text on the soft surface, and a lock at the end. */
@Composable
private fun LockedField(text: String, onLock: () -> Unit, mono: Boolean = false, look: PillLook? = null) {
    val colors = LauWellTheme.colors
    val type = LauWellTheme.typography
    val shape = LauWellTheme.shapes.control
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 44.dp)
            .clip(shape)
            .background(colors.surface2)
            .clickable(onClickLabel = "Why this is locked", role = Role.Button, onClick = onLock)
            .padding(start = LauWellTheme.spacing.sm, end = LauWellTheme.spacing.xs),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        if (look != null) PillGlyph(look, Modifier.size(22.dp))
        BasicText(
            text,
            style = (if (mono) type.metricSmall.copy(fontSize = 15.sp) else type.item).copy(color = colors.ink2),
            maxLines = 1,
            modifier = Modifier.weight(1f),
        )
        LauWellIcon(R.drawable.ic_lock, contentDescription = "Locked", tint = colors.ink2, size = 18.dp)
    }
}

/** The lock's note (flow A v3 board 2). */
@Composable
private fun LockNote(canChooseAnother: Boolean, onChooseAnother: () -> Unit) {
    val colors = LauWellTheme.colors
    val shape = LauWellTheme.shapes.panel
    Column(
        Modifier
            .padding(top = LauWellTheme.spacing.xs)
            .fillMaxWidth()
            .clip(shape)
            .background(colors.panel)
            .border(LauWellTheme.strokes.hairline, colors.panelLine, shape)
            .padding(LauWellTheme.spacing.sm),
        verticalArrangement = Arrangement.spacedBy(LauWellTheme.spacing.xs),
    ) {
        BasicText(
            "Matched to the Health Canada record. Name, strength, form, brand and DIN can’t be edited.",
            style = LauWellTheme.typography.body.copy(fontSize = 14.sp, lineHeight = 20.sp, color = colors.ink),
        )
        if (canChooseAnother) StrokeButton("Choose another medication", onClick = onChooseAnother)
    }
}

/** The strength's unit, at the end of its field: "mg ⌄". */
@Composable
private fun UnitButton(unit: String, onClick: () -> Unit) {
    val colors = LauWellTheme.colors
    Row(
        Modifier
            .heightIn(min = 40.dp)
            .clickable(onClickLabel = "Change the unit", role = Role.Button, onClick = onClick),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        BasicText(unit.ifEmpty { "unit" }, style = LauWellTheme.typography.metricSmall.copy(fontSize = 14.sp, color = colors.ink2))
        LauWellIcon(R.drawable.ic_expand_more, contentDescription = null, tint = colors.ink2, size = 18.dp)
    }
}

/** The Form field: the chosen form's icon and name, or "Choose", and a chevron; opens the picker. */
@Composable
private fun FormButton(form: MedicationForm?, color: PillColor?, onClick: () -> Unit) {
    val colors = LauWellTheme.colors
    val type = LauWellTheme.typography
    val shape = LauWellTheme.shapes.control
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 44.dp)
            .clip(shape)
            .border(LauWellTheme.strokes.control, colors.lineSoft, shape)
            .clickable(onClickLabel = "Choose the form", role = Role.Button, onClick = onClick)
            .padding(horizontal = LauWellTheme.spacing.sm),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        if (form != null) PillGlyph(PillLook(form, color ?: PillColor.White), Modifier.size(22.dp))
        BasicText(form?.label ?: "Choose", style = type.item.copy(color = if (form == null) colors.ink2 else colors.ink), modifier = Modifier.weight(1f), maxLines = 1)
        LauWellIcon(R.drawable.ic_chevron_right, contentDescription = null, tint = colors.ink2, size = 18.dp)
    }
}

/** The nine swatches; the chosen one ringed in ink. Tapping it again clears it. */
@Composable
private fun ColorRow(selected: PillColor?, onSelect: (PillColor?) -> Unit) {
    val colors = LauWellTheme.colors
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        PillColor.entries.forEach { color ->
            val on = selected == color
            Box(
                Modifier
                    .size(34.dp)
                    .clip(CircleShape)
                    .background(color.color)
                    .border(if (on) 3.dp else LauWellTheme.strokes.control, if (on) colors.ink else colors.lineSoft, CircleShape)
                    .selectable(on, role = Role.RadioButton) { onSelect(if (on) null else color) }
                    .semantics { contentDescription = "Color ${color.name.lowercase()}" },
            )
        }
    }
}

/** "Times and amount" for every day ([day] null) or for one day of "On each…". */
@Composable
private fun Times(
    draft: MedicationDraft,
    day: DayOfWeek?,
    onOpen: (ScheduledDose) -> Unit,
    onEdit: ((MedicationDraft) -> MedicationDraft) -> Unit,
    label: Boolean = true,
) {
    val doses = if (day == null) draft.everyDayDoses else draft.dosesFor(day)
    Column {
        if (label) FieldLabel("Times and amount")
        doses.forEach { dose ->
            DoseLine(
                dose = dose,
                unit = draft.form?.let(::doseUnitFor),
                onOpen = { onOpen(dose) },
                onChange = { changed -> onEdit { it.replace(dose, changed) } },
                onRemove = if (doses.size > 1) ({ onEdit { it.remove(dose) } }) else null,
            )
        }
        AddTime { onEdit { it.addTime(day) } }
    }
}

@Composable
private fun AddTime(onClick: () -> Unit) {
    BasicText(
        "+ Add a time",
        style = LauWellTheme.typography.body.copy(fontSize = 14.sp, fontWeight = FontWeight.Bold, color = LauWellTheme.colors.ink),
        modifier = Modifier
            .heightIn(min = 48.dp)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(vertical = 14.dp),
    )
}

/** "On each…" (board 7): the weekday chips, then each chosen day with its own takes and "Copy to all days". */
@Composable
private fun OnEach(draft: MedicationDraft, onOpen: (ScheduledDose) -> Unit, onEdit: ((MedicationDraft) -> MedicationDraft) -> Unit) {
    Column {
        FieldLabel("Days")
        WeekdayChips(selected = draft.days) { day -> onEdit { it.toggleDay(day) } }
    }
    draft.days.sorted().forEach { day ->
        Column {
            Row(verticalAlignment = Alignment.CenterVertically) {
                FieldLabel(day.getDisplayName(TextStyle.FULL, Locale.ENGLISH), Modifier.weight(1f))
                if (draft.days.size > 1) {
                    BasicText(
                        "Copy to all days",
                        style = LauWellTheme.typography.body.copy(fontSize = 14.sp, fontWeight = FontWeight.Bold, color = LauWellTheme.colors.dose.onTimeText),
                        modifier = Modifier
                            .heightIn(min = 44.dp)
                            .clickable(onClickLabel = "Copy ${day.getDisplayName(TextStyle.FULL, Locale.ENGLISH)}'s times to all days", role = Role.Button) {
                                onEdit { it.copyToAllDays(day) }
                            }
                            .padding(vertical = 12.dp),
                    )
                }
            }
            Times(draft, day, onOpen, onEdit, label = false)
        }
    }
}

/** "Every few days" (board 8): days between takes, the first take's weekday and the next three dates, then the times. */
@Composable
private fun EveryFew(
    draft: MedicationDraft,
    today: LocalDate,
    mode: FormMode,
    onOpen: (ScheduledDose) -> Unit,
    onEdit: ((MedicationDraft) -> MedicationDraft) -> Unit,
) {
    val colors = LauWellTheme.colors
    val type = LauWellTheme.typography
    Column {
        FieldLabel("Days between takes")
        Row(verticalAlignment = Alignment.CenterVertically) {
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
    }
    // An edit keeps the course's first day: the weekday is shown, not changed.
    if (mode == FormMode.New || mode is FormMode.Again) {
        Column {
            FieldLabel("First take on")
            WeekdayChips(selected = setOf(draft.start.dayOfWeek)) { day -> onEdit { it.firstOn(day, today) } }
            val next = (0..2).map { draft.start.plusDays(it.toLong() * draft.everyDays) }
            BasicText(
                monoSpans("Next: " + next.joinToString(" · ") { "{${it.format(NextDay)}}" }),
                style = type.caption.copy(fontSize = 13.sp, lineHeight = 18.sp, color = colors.ink2),
                modifier = Modifier.padding(top = LauWellTheme.spacing.xs),
            )
        }
    }
    Times(draft, null, onOpen, onEdit)
}

private val NextDay = DateTimeFormatter.ofPattern("EEE d", Locale.ENGLISH)

/** Mo to Su as 40dp toggles, ink when on. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun WeekdayChips(selected: Set<DayOfWeek>, onToggle: (DayOfWeek) -> Unit) {
    val colors = LauWellTheme.colors
    val shape = LauWellTheme.shapes.control
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        DayOfWeek.entries.forEach { day ->
            val on = day in selected
            Box(
                Modifier
                    .size(40.dp)
                    .clip(shape)
                    .background(if (on) colors.ink else colors.surface)
                    .border(LauWellTheme.strokes.control, if (on) colors.ink else colors.lineSoft, shape)
                    .selectable(on, role = Role.Checkbox) { onToggle(day) }
                    .semantics { contentDescription = day.getDisplayName(TextStyle.FULL, Locale.ENGLISH) },
                contentAlignment = Alignment.Center,
            ) {
                BasicText(
                    day.getDisplayName(TextStyle.SHORT, Locale.ENGLISH).take(2),
                    style = LauWellTheme.typography.body.copy(fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = if (on) colors.surface else colors.ink),
                )
            }
        }
    }
}

/** One take: its time-of-day icon, its time (opens the time sheet), its amount, and × to remove it. */
@Composable
private fun DoseLine(
    dose: ScheduledDose,
    unit: String?,
    onOpen: () -> Unit,
    onChange: (ScheduledDose) -> Unit,
    onRemove: (() -> Unit)?,
) {
    val colors = LauWellTheme.colors
    val type = LauWellTheme.typography
    val treatments = colors.forCategory(Category.Treatments)
    val amount = dose.amount ?: 1.0
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .drawBehind { drawLine(colors.lineSoft, Offset(0f, size.height), Offset(size.width, size.height), strokeWidth = 1.dp.toPx()) },
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Box(
            Modifier
                .size(36.dp)
                .clip(CircleShape)
                .background(treatments.fg.copy(alpha = 0.07f))
                .border(1.dp, treatments.fg.copy(alpha = 0.28f), CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            LauWellIcon(timeOfDayIcon(dose.time), contentDescription = null, tint = treatments.fg, size = 22.dp)
        }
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

/** "More options": how to take it, when it starts and ends, notes; folded to one row until opened. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun MoreOptions(draft: MedicationDraft, mode: FormMode, today: LocalDate, onEdit: ((MedicationDraft) -> MedicationDraft) -> Unit) {
    val colors = LauWellTheme.colors
    val type = LauWellTheme.typography
    var open by rememberSaveable { mutableStateOf(false) }
    var row by rememberSaveable { mutableStateOf<String?>(null) }
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .clickable(onClickLabel = if (open) "Hide more options" else "Show more options", role = Role.Button) { open = !open },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            BasicText("More options", style = type.body.copy(fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = colors.ink))
            BasicText("Take it with food · starts · ends · notes", style = type.caption.copy(fontSize = 13.sp, lineHeight = 18.sp, color = colors.ink2))
        }
        LauWellIcon(if (open) R.drawable.ic_expand_less else R.drawable.ic_expand_more, contentDescription = null, tint = colors.ink2, size = 20.dp)
    }
    if (!open) return
    Column {
        FieldLabel("Take it")
        FlowRow(horizontalArrangement = Arrangement.spacedBy(LauWellTheme.spacing.xs), verticalArrangement = Arrangement.spacedBy(LauWellTheme.spacing.xs)) {
            TakeWith.entries.forEach { with -> OptionChip(with.label, selected = draft.takeWith == with, onClick = { onEdit { it.copy(takeWith = with) } }) }
        }
    }
    Column {
        // A dose change starts the day after the old one ends; "Every few days" sets it with its first weekday.
        val startFixed = mode is FormMode.ChangeDose
        ValueRow(
            "Starts",
            monoSpans(relativeDayText(draft.start, today)),
            onClick = if (startFixed) null else ({ row = if (row == "start") null else "start" }),
        )
        if (row == "start" && !startFixed) {
            DayStrip(
                day = minOf(draft.start, today),
                onDayChange = { day -> onEdit { it.copy(start = day) } },
                category = Category.Treatments,
                today = today,
                firstDay = today.minusDays(StripDaysBack),
                modifier = Modifier.padding(vertical = LauWellTheme.spacing.xs),
            )
        }
        ValueRow(
            "Ends",
            monoSpans(draft.lastDay?.let { "After {${draft.forDays}} days · ${dayText(it, today)}" } ?: "Never"),
            onClick = { row = if (row == "end") null else "end" },
        )
        if (row == "end") {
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
    }
    Column {
        FieldLabel("Notes")
        PickerTextField(draft.note, { v -> onEdit { it.copy(note = v) } }, placeholder = "Anything to remember")
    }
}

/** "Add medication" (or Save), disabled with "Still needed: …" above it until the form is complete. */
@Composable
private fun BottomBar(label: String, stillNeeded: List<String>, onClick: () -> Unit) {
    val colors = LauWellTheme.colors
    Column(
        Modifier
            .fillMaxWidth()
            .drawBehind { drawLine(colors.lineSoft, Offset(0f, 0f), Offset(size.width, 0f), strokeWidth = 1.dp.toPx()) }
            .padding(start = 20.dp, end = 20.dp, top = 10.dp, bottom = 14.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        if (stillNeeded.isNotEmpty()) {
            BasicText(
                buildAnnotatedString {
                    append("Still needed: ")
                    withStyle(SpanStyle(color = colors.ink)) { append(stillNeeded.joinToString(", ")) }
                },
                style = LauWellTheme.typography.caption.copy(fontSize = 13.sp, lineHeight = 18.sp, color = colors.ink2, textAlign = TextAlign.Center),
                modifier = Modifier.fillMaxWidth(),
            )
        }
        FilledButton(label, onClick = onClick, enabled = stillNeeded.isEmpty())
    }
}

/** The Form picker (board 4): twelve forms, text and icon, four a row; "Done" closes it. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun FormSheet(visible: Boolean, selected: MedicationForm?, color: PillColor?, onDismiss: () -> Unit, onPick: (MedicationForm) -> Unit) {
    val colors = LauWellTheme.colors
    val type = LauWellTheme.typography
    LauWellBottomSheet(visible = visible, onDismissRequest = onDismiss) {
        Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Column {
                BasicText("Form", style = type.title.copy(fontSize = 20.sp, lineHeight = 26.sp, fontWeight = FontWeight.Bold, color = colors.ink))
                BasicText("The shape is also the icon in your lists.", style = type.caption.copy(fontSize = 13.sp, lineHeight = 18.sp, color = colors.ink2))
            }
            MedicationForm.entries.chunked(4).forEach { line ->
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    line.forEach { form ->
                        val on = form == selected
                        val treatments = colors.forCategory(Category.Treatments)
                        val shape = RoundedCornerShape(12.dp)
                        Column(
                            Modifier
                                .weight(1f)
                                .height(78.dp)
                                .clip(shape)
                                .background(if (on) treatments.fg.copy(alpha = 0.07f) else colors.surface)
                                .border(LauWellTheme.strokes.control, if (on) treatments.fg else colors.lineSoft, shape)
                                .selectable(on, role = Role.RadioButton) { onPick(form) },
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterVertically),
                        ) {
                            PillGlyph(PillLook(form, if (on) color ?: PillColor.White else PillColor.White), Modifier.size(34.dp))
                            BasicText(form.label, style = type.caption.copy(fontSize = 13.sp, lineHeight = 16.sp, fontWeight = if (on) FontWeight.SemiBold else FontWeight.Medium, color = colors.ink))
                        }
                    }
                }
            }
            FilledButton("Done", onClick = onDismiss)
        }
    }
}

/** The strength's unit. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun UnitSheet(visible: Boolean, selected: String, onDismiss: () -> Unit, onPick: (String) -> Unit) {
    LauWellBottomSheet(visible = visible, onDismissRequest = onDismiss) {
        Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
            BasicText("Unit", style = LauWellTheme.typography.title.copy(fontSize = 20.sp, lineHeight = 26.sp, fontWeight = FontWeight.Bold, color = LauWellTheme.colors.ink))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                StrengthUnits.forEach { unit -> OptionChip(unit, selected = unit == selected, onClick = { onPick(unit) }) }
            }
        }
    }
}

/**
 * The time of a take (flow A v2, board 7): the drums, quick times, −15 / +15 min, then Done. Times in 12-hour
 * (decision of 2026-11-29).
 */
@Composable
private fun TimeSheet(dose: ScheduledDose?, onDismiss: () -> Unit, onDone: (ScheduledDose, LocalTime) -> Unit) {
    LauWellBottomSheet(visible = dose != null, onDismissRequest = onDismiss) {
        if (dose == null) return@LauWellBottomSheet
        var time by remember(dose) { mutableStateOf(dose.time) }
        Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
            BasicText("Time", style = LauWellTheme.typography.title.copy(fontSize = 20.sp, lineHeight = 26.sp, fontWeight = FontWeight.Bold, color = LauWellTheme.colors.ink))
            Box(Modifier.fillMaxWidth().padding(vertical = 14.dp)) {
                Drums(time, { time = it }, onClose = {}, category = Category.Treatments, drums = DrumsSize.Large)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                QuickTimes.forEach { quick ->
                    OptionChip(clockTime(quick), selected = time == quick, onClick = { time = quick }, modifier = Modifier.weight(1f))
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                StrokeButton("−15 min", onClick = { time = time.minusMinutes(15) }, modifier = Modifier.weight(1f).height(44.dp))
                StrokeButton("+15 min", onClick = { time = time.plusMinutes(15) }, modifier = Modifier.weight(1f).height(44.dp))
            }
            FilledButton("Done", onClick = { onDone(dose, time) })
        }
    }
}

private val QuickTimes = listOf(LocalTime.of(8, 0), LocalTime.of(12, 0), LocalTime.of(18, 0), LocalTime.of(22, 0))

// Previews ---------------------------------------------------------------------------------------------------------

@Composable
private fun FormPreview(step: Int, draft: MedicationDraft) {
    LauWellTheme {
        Column(Modifier.fillMaxSize().background(LauWellTheme.colors.bg)) {
            FormContent(step, FormMode.New, draft, Samples.today, "panto", listOf(Samples.all.last()), Found.Results(SampleMatches), null, {}, {}, {}, {}, {}, {}, {}, {})
        }
    }
}

private val SampleMatches = listOf(
    DrugMatch("Pantoprazole", "40 mg", "Tablet, enteric coated", "tablet", "oral", "A02BC02", "02229453", 1, "Pantoloc"),
    DrugMatch("Pantoprazole", "40 mg", "Tablet, delayed release", "tablet", "oral", "A02BC02", "02285479", 1, "Teva-Pantoprazole"),
    DrugMatch("Pantoprazole", "40 mg/vial", "Powder for solution", "injection", "intravenous", null, "02229454", 1, "Pantoprazole For Injection"),
)

private val typedIncomplete = MedicationDraft(name = "Calcium", start = LocalDate.of(2026, 12, 5))

private val typedDaily = typedIncomplete.copy(
    amount = "500",
    form = MedicationForm.Capsule,
    color = PillColor.Blue,
    doses = listOf(ScheduledDose(LocalTime.of(8, 0), 1.0), ScheduledDose(LocalTime.of(20, 0), 1.0)),
)

@Preview(name = "Add 1/2", widthDp = 390, heightDp = 844)
@Composable
private fun FindPreview() = FormPreview(1, typedIncomplete)

@Preview(name = "Add 2/2 from Health Canada", widthDp = 390, heightDp = 1200)
@Composable
private fun FoundPreview() = FormPreview(2, MedicationDraft.fromMatch(SampleMatches.first(), LocalDate.of(2026, 12, 5), Samples.now).copy(color = PillColor.Yellow))

@Preview(name = "Add 2/2 incomplete", widthDp = 390, heightDp = 844)
@Composable
private fun IncompletePreview() = FormPreview(2, typedIncomplete)

@Preview(name = "Add 2/2 daily", widthDp = 390, heightDp = 1200)
@Preview(name = "Add 2/2 daily dark", widthDp = 390, heightDp = 1200, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun DailyPreview() = FormPreview(2, typedDaily)

@Preview(name = "Add 2/2 on each", widthDp = 390, heightDp = 1300)
@Composable
private fun OnEachPreview() = FormPreview(
    2,
    typedDaily.withRepeat(Repeat.OnEach).toggleDay(DayOfWeek.MONDAY).toggleDay(DayOfWeek.THURSDAY).let { d ->
        d.replace(d.dosesFor(DayOfWeek.THURSDAY).first(), ScheduledDose(LocalTime.of(20, 0), 2.0, DayOfWeek.THURSDAY))
    },
)

@Preview(name = "Form sheet", widthDp = 390, heightDp = 520)
@Composable
private fun FormSheetPreview() {
    LauWellTheme {
        Box(Modifier.fillMaxSize().background(LauWellTheme.colors.bg)) {
            FormSheet(true, MedicationForm.Capsule, PillColor.Blue, {}, {})
        }
    }
}
