package com.laul.lauwell.feature.today

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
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
import com.laul.lauwell.core.ui.components.DoseChoice
import com.laul.lauwell.core.ui.components.DoseTimelineRow
import com.laul.lauwell.core.ui.components.RailPosition
import com.laul.lauwell.core.ui.components.DoseTimeSheet
import com.laul.lauwell.core.ui.components.Section
import com.laul.lauwell.core.ui.components.monoSpans
import com.laul.lauwell.core.ui.components.takenText
import com.laul.lauwell.core.ui.theme.LauWellTheme
import com.laul.lauwell.feature.medications.amountText
import com.laul.lauwell.feature.medications.relativeDayText
import com.laul.lauwell.feature.medications.unitFor
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime

/**
 * Today's Medications section (design board "v9 · Today", then the 2026-12-22 change): "Next take" on the header's
 * right while doses wait, then the doses due as History's timeline rows without the hour column (rail with a dot,
 * card with the name in bold and the strength, under them the amount and the scheduled time, and the dose control
 * shared with History), and once all are recorded a line saying so with the next take's time. With no take to show,
 * only the next take's time. A name opens the medication ([onOpen]). [now] is read on each tap.
 */
@Composable
internal fun MedicationsSection(
    take: TodayTake,
    onChoice: (DoseSlot, DoseChoice) -> Unit,
    onAnotherTime: (DoseSlot, LocalDateTime) -> Unit,
    onOpen: (ThingId) -> Unit,
    now: () -> LocalDateTime = LocalDateTime::now,
) {
    val colors = LauWellTheme.colors
    val type = LauWellTheme.typography
    var pickTime by remember { mutableStateOf<DoseSlot?>(null) }
    // The time moved into each row (easy to miss up here, and needed to record a late take); a label stays.
    Section("Medications", trailing = {
        if (!take.done && take.slots.isNotEmpty()) BasicText("Next take", style = type.body.copy(fontSize = 14.sp, color = colors.ink2))
    }) {
        Column {
            take.slots.forEachIndexed { i, slot ->
                DoseTimelineRow(
                    scheduled = slot.scheduledFor,
                    name = slot.medication.name,
                    strength = slot.medication.strength.orEmpty(),
                    state = slot.state,
                    takenAt = slot.taken?.takenText(),
                    position = railPosition(i, take.slots.size),
                    onChoice = { choice -> if (choice == DoseChoice.AnotherTime) pickTime = slot else onChoice(slot, choice) },
                    showTime = false,
                    detail = monoSpans(doseLine(slot)),
                    onOpen = { onOpen(slot.medication.id) },
                    now = now,
                )
            }
            if (take.done || take.slots.isEmpty()) DoneLine(take, now().toLocalDate())
        }
    }
    val picking = pickTime
    DoseTimeSheet(picking?.scheduledFor, picking?.medication?.name.orEmpty(), picking?.medication?.strength, now, onDismiss = { pickTime = null }) { at ->
        pickTime = null
        if (picking != null) onAnotherTime(picking, at)
    }
}

/**
 * A Today card's second line, Mono parts in braces ([monoSpans]): "{1} tablet · {8:00 PM}", "{2} tablets · …";
 * the unit is the course's, else the form's ("dose" with neither); without an amount, the time only.
 */
internal fun doseLine(slot: DoseSlot): String {
    val time = "{${clockTime(slot.scheduledFor.toLocalTime())}}"
    val amount = slot.amount ?: return time
    val unit = (slot.course.doseUnit ?: unitFor(slot.medication.form))?.takeIf { it.isNotBlank() } ?: "dose"
    return "{${amountText(amount)}} ${if (amount > 1) plural(unit) else unit} · $time"
}

/** "tablet" → "tablets", "patch" → "patches"; abbreviations ("mL", "mg") stay as they are. */
private fun plural(unit: String): String = when {
    unit.length <= 2 || unit.any { it.isUpperCase() } -> unit
    unit.endsWith("ch") || unit.endsWith("sh") || unit.endsWith("s") || unit.endsWith("x") -> unit + "es"
    else -> unit + "s"
}

/** Where the [index]th of [count] rows sits on the rail. */
private fun railPosition(index: Int, count: Int): RailPosition = when {
    count == 1 -> RailPosition.Only
    index == 0 -> RailPosition.First
    index == count - 1 -> RailPosition.Last
    else -> RailPosition.Middle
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
            MedicationsSection(take, onChoice = { _, _ -> }, onAnotherTime = { _, _ -> }, onOpen = {}, now = { TodaySamples.evening.plusMinutes(95) })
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
