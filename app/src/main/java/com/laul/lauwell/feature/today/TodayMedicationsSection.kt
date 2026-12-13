package com.laul.lauwell.feature.today

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.laul.lauwell.core.common.clockTime
import com.laul.lauwell.core.medication.DoseOutcome
import com.laul.lauwell.core.medication.DoseSlot
import com.laul.lauwell.core.medication.DoseTaken
import com.laul.lauwell.core.medication.MedicationCourse
import com.laul.lauwell.core.medication.Schedule
import com.laul.lauwell.core.medication.ScheduledDose
import com.laul.lauwell.core.record.RecordId
import com.laul.lauwell.core.thing.Medication
import com.laul.lauwell.core.thing.ThingId
import com.laul.lauwell.core.ui.components.CountStepper
import com.laul.lauwell.core.ui.components.DoseChoice
import com.laul.lauwell.core.ui.components.FieldLabel
import com.laul.lauwell.core.ui.components.FilledButton
import com.laul.lauwell.core.ui.components.LauWellBottomSheet
import com.laul.lauwell.core.ui.components.OptionChip
import com.laul.lauwell.core.ui.components.RecordDoseButton
import com.laul.lauwell.core.ui.components.RecordedDose
import com.laul.lauwell.core.ui.components.Section
import com.laul.lauwell.core.ui.components.StrokeButton
import com.laul.lauwell.core.ui.theme.LauWellTheme
import com.laul.lauwell.feature.medications.amountText
import com.laul.lauwell.feature.medications.relativeDayText
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.temporal.ChronoUnit

/**
 * Today's Medications section (design boards 1 and 4): the take's time on the header's right, one row per dose
 * due then (amount, name and strength, then the record button, or the outcome once recorded), and once all are
 * recorded a line saying so with the next take's time. With no take to show, only the next take's time. [now] is
 * read on each tap.
 */
@Composable
internal fun MedicationsSection(
    take: TodayTake,
    onChoice: (DoseSlot, DoseChoice) -> Unit,
    onAnotherTime: (DoseSlot, LocalDateTime) -> Unit,
    now: () -> LocalDateTime = LocalDateTime::now,
) {
    val colors = LauWellTheme.colors
    val type = LauWellTheme.typography
    var pickTime by remember { mutableStateOf<DoseSlot?>(null) }
    Section("Medications", trailing = {
        (take.time ?: take.next)?.let { BasicText(clockTime(it.toLocalTime()), style = type.metricSmall.copy(fontSize = 14.sp, color = colors.ink2)) }
    }) {
        Column {
            take.slots.forEachIndexed { i, slot ->
                DoseRow(slot, divider = i < take.slots.lastIndex || take.done, now = now) { choice ->
                    if (choice == DoseChoice.AnotherTime) pickTime = slot else onChoice(slot, choice)
                }
            }
            if (take.done || take.slots.isEmpty()) DoneLine(take, now().toLocalDate())
        }
    }
    AnotherTimeSheet(pickTime, now, onDismiss = { pickTime = null }) { slot, at ->
        pickTime = null
        onAnotherTime(slot, at)
    }
}

/** One dose: "1 | Melatonin 3 mg | ✓|▾" (board 1), its name in `ink2` once recorded (board 4). */
@Composable
private fun DoseRow(slot: DoseSlot, divider: Boolean, now: () -> LocalDateTime, onChoice: (DoseChoice) -> Unit) {
    val colors = LauWellTheme.colors
    val type = LauWellTheme.typography
    val name = slot.medication.name
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .drawBehind {
                if (divider) drawLine(colors.lineSoft, Offset(0f, size.height), Offset(size.width, size.height), strokeWidth = 1.dp.toPx())
            },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        BasicText(
            slot.amount?.let(::amountText).orEmpty(),
            style = type.metricSmall.copy(fontSize = 16.sp, color = colors.ink),
            modifier = Modifier.padding(start = 2.dp).width(AmountColumn),
            maxLines = 1,
        )
        Column(Modifier.weight(1f).padding(start = 6.dp, end = LauWellTheme.spacing.xs)) {
            BasicText(
                name,
                style = type.item.copy(fontSize = 16.sp, lineHeight = 20.sp, color = if (slot.taken == null) colors.ink else colors.ink2),
                maxLines = 1,
            )
            slot.medication.strength?.takeIf { it.isNotBlank() }?.let {
                BasicText(it, style = type.metricSmall.copy(fontSize = 13.sp, lineHeight = 16.sp, color = colors.ink2), maxLines = 1)
            }
        }
        val taken = slot.taken
        if (taken == null) {
            RecordDoseButton(name, slot.scheduledFor, onChoice = onChoice, now = now)
        } else {
            RecordedDose(name, slot.scheduledFor, taken.state, taken.at?.toLocalTime(), onChoice = onChoice, now = now)
        }
    }
}

/** "Tonight's take is done" (when one is), then the next take: "Next: 8:00 AM tomorrow" (Notion task notes). */
@Composable
private fun DoneLine(take: TodayTake, today: LocalDate) {
    val colors = LauWellTheme.colors
    val type = LauWellTheme.typography
    Column(Modifier.padding(top = LauWellTheme.spacing.sm), verticalArrangement = Arrangement.spacedBy(2.dp)) {
        take.time?.let { BasicText(takeDoneText(it), style = type.item.copy(color = colors.dose.onTimeText, fontWeight = FontWeight.SemiBold)) }
        take.next?.let { next ->
            val day = if (next.toLocalDate() == today) "" else " " + relativeDayText(next.toLocalDate(), today).lowercase()
            BasicText("Next: ${clockTime(next.toLocalTime())}$day", style = type.caption.copy(fontSize = 13.sp, color = colors.ink2))
        }
    }
}

/**
 * "Another time" (design board 3): the dose taken at a time of today the user picks, from quick choices (now, 30
 * min, 1 h or 2 h ago) or a 5-minute stepper; an earlier day is changed from History.
 */
@Composable
private fun AnotherTimeSheet(
    slot: DoseSlot?,
    now: () -> LocalDateTime,
    onDismiss: () -> Unit,
    onSave: (DoseSlot, LocalDateTime) -> Unit,
) {
    LauWellBottomSheet(visible = slot != null, onDismissRequest = onDismiss) {
        if (slot == null) return@LauWellBottomSheet
        val colors = LauWellTheme.colors
        val type = LauWellTheme.typography
        val opened = remember(slot) { now().truncatedTo(ChronoUnit.MINUTES) }
        val quick = remember(opened) {
            listOf("Now · ${clockTime(opened.toLocalTime())}" to opened) +
                listOf(30L to "30 min ago", 60L to "1 h ago", 120L to "2 h ago")
                    .map { (minutes, label) -> label to opened.minusMinutes(minutes) }
                    .filter { it.second.toLocalDate() == opened.toLocalDate() }
        }
        var at by remember(slot) { mutableStateOf(opened) }
        Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Column {
                BasicText(slot.medication.name, style = type.title.copy(fontSize = 20.sp, lineHeight = 26.sp, fontWeight = FontWeight.Bold, color = colors.ink))
                slot.medication.strength?.takeIf { it.isNotBlank() }?.let {
                    BasicText(it, style = type.metricSmall.copy(fontSize = 13.sp, color = colors.ink2))
                }
            }
            quick.chunked(2).forEach { pair ->
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    pair.forEach { (label, time) ->
                        OptionChip(label, selected = at == time, onClick = { at = time }, modifier = Modifier.weight(1f))
                    }
                }
            }
            FieldLabel("Taken at")
            CountStepper(
                value = clockTime(at.toLocalTime()),
                onDecrease = { at = at.minusMinutes(StepMinutes) },
                onIncrease = { at = at.plusMinutes(StepMinutes) },
                description = "taken at ${clockTime(at.toLocalTime())}",
                modifier = Modifier.semantics { contentDescription = "Taken at ${clockTime(at.toLocalTime())}" },
                canDecrease = at.minusMinutes(StepMinutes).toLocalDate() == opened.toLocalDate(),
                canIncrease = !at.plusMinutes(StepMinutes).isAfter(opened),
            )
            BasicText("Yesterday and earlier: change the day from History.", style = type.caption.copy(fontSize = 13.sp, color = colors.ink2))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                StrokeButton("Cancel", onClick = onDismiss, modifier = Modifier.weight(1f))
                FilledButton("Save", onClick = { onSave(slot, at) }, modifier = Modifier.weight(1f))
            }
        }
    }
}

private val AmountColumn = 14.dp
private const val StepMinutes = 5L

// Previews ---------------------------------------------------------------------------------------------------------

private object TodaySamples {
    val evening: LocalDateTime = LocalDate.of(2026, 12, 2).atTime(20, 0)
    private val created = Instant.parse("2026-11-01T12:00:00Z")

    fun slot(id: String, name: String, strength: String, taken: DoseTaken? = null): DoseSlot {
        val medication = Medication(ThingId(id), name, strength, createdAt = created)
        val course = MedicationCourse(RecordId("c$id"), medication.id, LocalDate.of(2026, 11, 1), schedule = Schedule.Daily(listOf(ScheduledDose(LocalTime.of(20, 0), 1.0))))
        return DoseSlot(medication, course, evening, 1.0, taken?.copy(course = course.id, medication = medication.id))
    }

    fun taken(at: LocalDateTime?, outcome: DoseOutcome = DoseOutcome.Taken) =
        DoseTaken(RecordId("d"), RecordId("c"), ThingId("m"), evening, outcome, at)
}

@Composable
private fun SectionPreview(take: TodayTake) {
    LauWellTheme {
        Column(Modifier.padding(20.dp)) {
            MedicationsSection(take, onChoice = { _, _ -> }, onAnotherTime = { _, _ -> }, now = { TodaySamples.evening.plusMinutes(95) })
        }
    }
}

@Preview(name = "Today · medications to take", showBackground = true, widthDp = 390)
@Composable
private fun PendingPreview() {
    with(TodaySamples) {
        SectionPreview(
            TodayTake(
                evening,
                listOf(
                    slot("1", "Magnesium", "200 mg", taken(evening)),
                    slot("2", "Atorvastatin", "20 mg", taken(evening.plusMinutes(90))),
                    slot("3", "Iron", "300 mg", taken(null, DoseOutcome.Skipped)),
                    slot("4", "Vitamin B12", "500 µg"),
                ),
                next = null,
            ),
        )
    }
}

@Preview(name = "Today · take done", showBackground = true, widthDp = 390)
@Composable
private fun DonePreview() {
    with(TodaySamples) {
        SectionPreview(TodayTake(evening, listOf(slot("1", "Magnesium", "200 mg", taken(evening))), next = evening.plusHours(12)))
    }
}
