package com.laul.lauwell.feature.medications

import android.content.res.Configuration
import androidx.annotation.DrawableRes
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.laul.lauwell.R
import com.laul.lauwell.core.common.AppResult
import com.laul.lauwell.core.di.appViewModel
import com.laul.lauwell.core.medication.MedicationCourse
import com.laul.lauwell.core.medication.MedicationWithCourses
import com.laul.lauwell.core.medication.Schedule
import com.laul.lauwell.core.medication.ScheduledDose
import com.laul.lauwell.core.record.RecordId
import com.laul.lauwell.core.thing.Medication
import com.laul.lauwell.core.thing.ThingId
import com.laul.lauwell.core.ui.components.DashedButton
import com.laul.lauwell.core.ui.components.IconAction
import com.laul.lauwell.core.ui.components.LauWellIcon
import com.laul.lauwell.core.ui.components.MedicationForm
import com.laul.lauwell.core.ui.components.Panel
import com.laul.lauwell.core.ui.components.PillColor
import com.laul.lauwell.core.ui.components.PillLook
import com.laul.lauwell.core.ui.components.PillTile
import com.laul.lauwell.core.ui.components.ScreenColumn
import com.laul.lauwell.core.ui.components.Section
import com.laul.lauwell.core.ui.components.UnderlineTabs
import com.laul.lauwell.core.ui.components.monoSpans
import com.laul.lauwell.core.ui.theme.LauWellTheme
import java.time.Clock
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime

/**
 * Care › Medications (design board 6): the medications taken now, scheduled then as needed, a dashed row to add
 * one, and the ended ones folded under "Ended". A row opens the medication ([onOpen]). The History tab (board 9) is
 * [MedicationHistoryTab].
 */
@Composable
fun MedicationsScreen(onBack: () -> Unit, onOpen: (ThingId) -> Unit, onAdd: () -> Unit) {
    val viewModel = appViewModel { MedicationsViewModel(medicationRepository, Clock.systemDefaultZone()) }
    val lists by viewModel.lists.collectAsStateWithLifecycle()
    MedicationsContent(lists, onBack, onOpen, onAdd, history = { MedicationHistoryTab(onOpen, it) })
}

@Composable
private fun MedicationsContent(
    lists: AppResult<MedicationLists>?,
    onBack: () -> Unit,
    onOpen: (ThingId) -> Unit,
    onAdd: () -> Unit,
    history: @Composable (Modifier) -> Unit = {},
) {
    var endedOpen by rememberSaveable { mutableStateOf(false) }
    var tab by rememberSaveable { mutableIntStateOf(0) }
    Column(Modifier.fillMaxSize()) {
        TitleBar("Medications", onBack, backLabel = "Back to Care")
        UnderlineTabs(
            tabs = listOf("Medications", "History"),
            selectedIndex = tab,
            onSelect = { tab = it },
            modifier = Modifier.padding(horizontal = LauWellTheme.spacing.lg),
        )
        if (tab == 1) {
            history(Modifier.weight(1f))
            return@Column
        }
        ScreenColumn(Modifier.weight(1f).padding(top = LauWellTheme.spacing.xs)) {
            when (lists) {
                null, AppResult.Loading -> Unit
                is AppResult.Error -> Note(lists.message ?: "Couldn't read your medications")
                is AppResult.Success -> {
                    val data = lists.data
                    Section("Scheduled") {
                        if (data.scheduled.isEmpty()) Note(if (data.isEmpty) "No medications yet." else "Nothing scheduled.")
                        data.scheduled.forEachIndexed { i, listed ->
                            MedicationRow(listed.medication, listLine(listed, LocalDate.now()), { onOpen(listed.medication.id) }, divider = i < data.scheduled.lastIndex)
                        }
                        DashedButton("Add a medication", onClick = onAdd, modifier = Modifier.padding(top = 10.dp))
                    }
                    if (data.asNeeded.isNotEmpty()) {
                        Section("As needed") {
                            data.asNeeded.forEachIndexed { i, listed ->
                                MedicationRow(listed.medication, listLine(listed, LocalDate.now()), { onOpen(listed.medication.id) }, divider = i < data.asNeeded.lastIndex)
                            }
                        }
                    }
                    if (data.ended.isNotEmpty()) Ended(data.ended, endedOpen, { endedOpen = !endedOpen }, onOpen)
                }
            }
        }
    }
}

/** A list row's second line: the schedule, then "ends today" once it was ended but runs to its last day. */
internal fun listLine(listed: Listed, today: LocalDate): String {
    val lastDay = listed.course.lastDay?.takeIf { listed.course.endReason != null }
    return scheduleLine(listed.course) + (lastDay?.let { " · ends {${relativeDayText(it, today).lowercase()}}" } ?: "")
}

/** The folded "Ended" panel (board 6): its count, then once opened the medications, each with when it ended. */
@Composable
private fun Ended(ended: List<MedicationWithCourses>, open: Boolean, onToggle: () -> Unit, onOpen: (ThingId) -> Unit) {
    val colors = LauWellTheme.colors
    val type = LauWellTheme.typography
    Panel {
        Row(
            Modifier
                .fillMaxWidth()
                .heightIn(min = 52.dp)
                .clickable(onClickLabel = if (open) "Hide ended medications" else "Show ended medications", role = Role.Button, onClick = onToggle),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            BasicText("Ended", style = type.body.copy(fontWeight = FontWeight.Medium, color = colors.ink), modifier = Modifier.weight(1f))
            BasicText(monoSpans("{${ended.size}}"), style = type.body.copy(color = colors.ink2), modifier = Modifier.padding(end = LauWellTheme.spacing.xs))
            LauWellIcon(if (open) R.drawable.ic_expand_less else R.drawable.ic_expand_more, contentDescription = null, tint = colors.ink2, size = 20.dp)
        }
        if (open) {
            ended.forEachIndexed { i, entry ->
                val last = entry.courses.maxByOrNull { it.start }
                val line = last?.lastDay?.let { "Ended ${dayText(it, LocalDate.now())}" + (last.endReason?.let { r -> " · ${r.label.lowercase()}" } ?: "") }
                    ?: "No course"
                MedicationRow(entry.medication, line, { onOpen(entry.medication.id) }, divider = i < ended.lastIndex, dimmed = true)
            }
        }
    }
}

/**
 * A medication in a list (boards 6 and 10): its pill, the name and strength (Mono), a second [line] with Mono parts,
 * and a chevron. [divider] draws the `lineSoft` rule under it; [dimmed] sets the name in `ink2` (ended).
 */
@Composable
internal fun MedicationRow(
    medication: Medication,
    line: String,
    onClick: () -> Unit,
    divider: Boolean,
    dimmed: Boolean = false,
) {
    val colors = LauWellTheme.colors
    val type = LauWellTheme.typography
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .drawBehind {
                if (divider) drawLine(colors.lineSoft, Offset(0f, size.height), Offset(size.width, size.height), strokeWidth = 1.dp.toPx())
            }
            .clickable(onClickLabel = "Open ${medication.name}", role = Role.Button, onClick = onClick)
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(LauWellTheme.spacing.sm),
    ) {
        PillTile(medication.look())
        Column(Modifier.weight(1f)) {
            NameAndStrength(medication.name, medication.strength, dimmed)
            BasicText(monoSpans(line), style = type.caption.copy(fontSize = 13.sp, lineHeight = 18.sp, color = colors.ink2), maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        LauWellIcon(R.drawable.ic_chevron_right, contentDescription = null, tint = colors.ink2, size = 20.dp)
    }
}

/** "Pantoprazole  40 mg  [Pantoloc]": the name, then the strength in Mono `ink2`, then the [brand], on one baseline. */
@Composable
internal fun NameAndStrength(name: String, strength: String?, dimmed: Boolean = false, size: Int = 16, brand: String? = null) {
    val colors = LauWellTheme.colors
    val type = LauWellTheme.typography
    Row(horizontalArrangement = Arrangement.spacedBy(LauWellTheme.spacing.xs)) {
        BasicText(
            name,
            style = type.body.copy(fontSize = size.sp, lineHeight = (size + 6).sp, fontWeight = FontWeight.Medium, color = if (dimmed) colors.ink2 else colors.ink),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f, fill = false).alignByBaseline(),
        )
        strength?.takeIf { it.isNotBlank() }?.let {
            BasicText(it, style = type.metricSmall.copy(fontSize = 13.sp, lineHeight = 18.sp, color = colors.ink2), maxLines = 1, modifier = Modifier.alignByBaseline())
        }
        brand?.takeIf { it.isNotBlank() }?.let {
            BasicText(
                "[$it]",
                style = type.body.copy(fontSize = 13.sp, lineHeight = 18.sp, color = colors.ink2),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f, fill = false).alignByBaseline(),
            )
        }
    }
}

/**
 * A pushed screen's top bar as the medication boards draw it: a 44dp back (or close) button, then the [title] in the
 * headline style when given, and [actions] on the right.
 */
@Composable
internal fun TitleBar(
    title: String?,
    onBack: () -> Unit,
    backLabel: String = "Back",
    @DrawableRes backIcon: Int = R.drawable.ic_arrow_back,
    subtitle: String? = null,
    trailing: (@Composable () -> Unit)? = null,
) {
    val colors = LauWellTheme.colors
    val type = LauWellTheme.typography
    Row(
        Modifier
            .fillMaxWidth()
            .padding(start = LauWellTheme.spacing.xs, end = LauWellTheme.spacing.lg, top = LauWellTheme.spacing.xs, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        IconAction(backIcon, backLabel, onBack)
        Column(Modifier.weight(1f)) {
            if (title != null) {
                BasicText(
                    title,
                    style = (if (subtitle != null) type.title.copy(fontSize = 20.sp, lineHeight = 26.sp, fontWeight = FontWeight.Bold) else type.headline).copy(color = colors.ink),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.semantics { heading() },
                )
            }
            subtitle?.takeIf { it.isNotEmpty() }?.let { BasicText(it, style = type.caption.copy(fontSize = 13.sp, lineHeight = 18.sp, color = colors.ink2), maxLines = 1) }
        }
        trailing?.invoke()
    }
}

/** A line of `ink2` text in place of what isn't there. */
@Composable
internal fun Note(text: String, modifier: Modifier = Modifier) {
    BasicText(
        text,
        style = LauWellTheme.typography.body.copy(fontSize = 14.sp, lineHeight = 20.sp, color = LauWellTheme.colors.ink2),
        modifier = modifier.padding(vertical = LauWellTheme.spacing.xs),
    )
}

/** The pill as described, or null (the medication icon). */
internal fun Medication.look(): PillLook? {
    val form = MedicationForm.fromKey(pillShape) ?: MedicationForm.fromLabel(form) ?: return null
    return PillLook(form, PillColor.fromKey(pillColor) ?: PillColor.White)
}

// Previews ---------------------------------------------------------------------------------------------------------

internal object Samples {
    val now: Instant = Instant.parse("2026-12-05T20:00:00Z")
    val today: LocalDate = LocalDate.of(2026, 12, 5)

    private fun med(id: String, name: String, strength: String, form: String? = null, shape: MedicationForm? = null, color: PillColor? = null) =
        Medication(ThingId(id), name, strength, form = form, pillShape = shape?.key, pillColor = color?.key, createdAt = now)

    private fun daily(id: String, med: Medication, vararg hours: Int, start: LocalDate = today.minusDays(20)) = MedicationCourse(
        RecordId(id), med.id, start, schedule = Schedule.Daily(hours.map { ScheduledDose(LocalTime.of(it, 0), 1.0) }), doseUnit = "capsule",
    )

    val iron = med("m6", "Iron", "300 mg", "Capsule", MedicationForm.Capsule, PillColor.Red)
    val all: List<MedicationWithCourses> = listOf(
        MedicationWithCourses(med("m1", "Vitamin D", "1000 IU", shape = MedicationForm.Softgel, color = PillColor.Yellow), listOf(daily("c1", med("m1", "", ""), 8))),
        MedicationWithCourses(med("m2", "Pantoprazole", "40 mg", shape = MedicationForm.Tablet, color = PillColor.Yellow), listOf(daily("c2", med("m2", "", ""), 8, 20))),
        MedicationWithCourses(med("m3", "Magnesium", "200 mg"), listOf(daily("c3", med("m3", "", ""), 20))),
        MedicationWithCourses(
            iron,
            listOf(
                daily("c6", iron, 8, 14, 20, start = LocalDate.of(2026, 11, 12)),
                daily("c5", iron, 20, start = LocalDate.of(2026, 10, 3)).copy(lastDay = LocalDate.of(2026, 11, 11), endReason = com.laul.lauwell.core.medication.EndReason.DoseChanged),
            ),
        ),
        MedicationWithCourses(
            med("m7", "Vitamin B12", "500 µg"),
            listOf(MedicationCourse(RecordId("c7"), ThingId("m7"), today.minusDays(30), schedule = Schedule.OnDays(setOf(DayOfWeek.MONDAY, DayOfWeek.THURSDAY), listOf(ScheduledDose(LocalTime.of(20, 0)))))),
        ),
        MedicationWithCourses(
            med("m8", "Paracetamol", "500 mg", shape = MedicationForm.Tablet, color = PillColor.White),
            listOf(MedicationCourse(RecordId("c8"), ThingId("m8"), today.minusDays(30), schedule = Schedule.AsNeeded, maxPerDay = 4)),
        ),
        MedicationWithCourses(
            med("m9", "Amoxicillin", "500 mg"),
            listOf(daily("c9", med("m9", "", ""), 8, 20, start = today.minusDays(20)).copy(lastDay = today.minusDays(10), endReason = com.laul.lauwell.core.medication.EndReason.Finished)),
        ),
    )
}

@Preview(name = "Medications light", widthDp = 390, heightDp = 844)
@Preview(name = "Medications dark", widthDp = 390, heightDp = 844, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun MedicationsPreview() {
    LauWellTheme {
        Column(Modifier.fillMaxSize().background(LauWellTheme.colors.bg)) {
            MedicationsContent(AppResult.Success(medicationLists(Samples.all, Samples.today)), {}, {}, {})
        }
    }
}

@Preview(name = "Medications empty", widthDp = 390, heightDp = 500)
@Composable
private fun MedicationsEmptyPreview() {
    LauWellTheme {
        Column(Modifier.fillMaxSize().background(LauWellTheme.colors.bg)) {
            MedicationsContent(AppResult.Success(medicationLists(emptyList(), Samples.today)), {}, {}, {})
            Spacer(Modifier.size(1.dp))
        }
    }
}
