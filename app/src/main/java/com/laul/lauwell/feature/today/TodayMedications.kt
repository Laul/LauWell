package com.laul.lauwell.feature.today

import com.laul.lauwell.core.medication.DoseSlot
import com.laul.lauwell.core.medication.DoseWindow
import com.laul.lauwell.core.medication.MedicationDay
import java.time.LocalDateTime

// Today's Medications section (design `docs/designs/final-medications-folded.html`, boards 1-4; Notion task
// "Today: Medications section (record a take)"): which take it shows. What a choice in the record menu writes is
// shared with History: feature.medications.DoseRecording.

/**
 * The take Today shows: its [time], one row per dose due then ([slots]), and the [next] take's time, today or
 * tomorrow. With no take to show (none starting within the hour, the last one missed entirely), [time] is null and [slots]
 * empty: the section only gives the next take.
 */
data class TodayTake(val time: LocalDateTime?, val slots: List<DoseSlot>, val next: LocalDateTime?) {
    /** Every dose of the take recorded: "Tonight's take is done". */
    val done: Boolean get() = slots.isNotEmpty() && slots.all { it.taken != null }
}

/**
 * The take to show at [now], from [days] (today first, then tomorrow). A take shows from [DoseWindow] before its
 * time: the earliest one with a dose still open; with none open, the latest one started, if a dose of it was
 * recorded, until the next take's hour starts ("done" when all were; a dose missed keeps its button). A take
 * missed entirely is left to History. Null when there is no take today or tomorrow: the section hides.
 */
fun todayTake(days: List<MedicationDay>, now: LocalDateTime): TodayTake? {
    val today = days.firstOrNull { it.date == now.toLocalDate() } ?: return null
    val started = today.slots.filter { !now.isBefore(it.scheduledFor.minus(DoseWindow)) }
    val time = started.filter { it.isOpen(now) }.minOfOrNull { it.scheduledFor }
        ?: started.maxOfOrNull { it.scheduledFor }?.takeIf { last -> started.any { it.scheduledFor == last && it.taken != null } }
    val after = time ?: now
    val next = days.flatMap { it.slots }.map { it.scheduledFor }.filter { it.isAfter(after) }.minOrNull()
    if (time == null) return next?.let { TodayTake(null, emptyList(), it) }
    return TodayTake(time, today.slots.filter { it.scheduledFor == time }, next)
}

/** "This morning's take is done", by the take's hour (the same parts of the day as the add flow's icons). */
fun takeDoneText(time: LocalDateTime): String = when (time.hour) {
    in 5..11 -> "This morning's take is done"
    in 12..16 -> "This afternoon's take is done"
    in 17..20 -> "This evening's take is done"
    else -> "Tonight's take is done"
}
