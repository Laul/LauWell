package com.laul.lauwell.core.medication

import com.laul.lauwell.core.common.AppResult
import com.laul.lauwell.core.common.clockTime
import com.laul.lauwell.core.reminder.Reminder
import com.laul.lauwell.core.reminder.ReminderAction
import com.laul.lauwell.core.reminder.ReminderKind
import com.laul.lauwell.core.reminder.ReminderSource
import com.laul.lauwell.core.settings.ReminderPreferences
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import java.time.Clock
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.temporal.ChronoUnit

/**
 * Dose reminders (Notion: "Medication: dose reminders"): one reminder per take, i.e. per scheduled time with a dose
 * not recorded yet, so three medications at 8:00 PM make one notification. "Taken" records every dose of the take
 * still open, like Today's check: at its scheduled time within [DoseWindow], else at the time pressed. Only while
 * dose reminders are on (Settings).
 *
 * The key is the take's local time ("2026-12-13T20:00"); planned in the phone's time zone ([clock]).
 */
@OptIn(ExperimentalCoroutinesApi::class)
class DoseReminders(
    private val medications: MedicationRepository,
    private val preferences: ReminderPreferences,
    private val clock: Clock,
) : ReminderSource {

    override val kind = ReminderKind.MedicationDose

    override suspend fun planned(from: Instant, to: Instant): List<Reminder> {
        if (!preferences.doseReminders.first()) return emptyList()
        val zone = clock.zone
        val days = days(from.atZone(zone).toLocalDate(), to.atZone(zone).toLocalDate())
        return days.flatMap { it.slots }
            .filter { it.taken == null }
            .groupBy { it.scheduledFor }
            .map { (time, slots) -> reminderOf(time, slots) }
            .filter { !it.at.isBefore(from) && it.at.isBefore(to) }
    }

    override suspend fun current(key: String, now: Instant): Reminder? {
        if (!preferences.doseReminders.first()) return null
        val time = parse(key) ?: return null
        if (!now.isBefore(time.atZone(clock.zone).toInstant().plus(StaysFor))) return null
        val open = openSlots(time)
        return if (open.isEmpty()) null else reminderOf(time, open)
    }

    override suspend fun onAction(key: String, action: String) {
        if (action != TakenAction.key) return
        val time = parse(key) ?: return
        val now = LocalDateTime.now(clock).truncatedTo(ChronoUnit.MINUTES)
        val at = if (isInDoseWindow(time, now)) time else now
        openSlots(time).forEach { slot ->
            val dose = DoseTaken(medications.newDoseId(), slot.course.id, slot.medication.id, time, DoseOutcome.Taken, at)
            medications.record(dose)
        }
    }

    /** Doses recorded, courses edited, or reminders switched on or off: today and the next two days. */
    override val changes: Flow<Unit> = preferences.doseReminders.flatMapLatest { on ->
        if (!on) {
            flowOf(Unit)
        } else {
            val today = LocalDate.now(clock)
            medications.days(today, today.plusDays(2)).map { }
        }
    }

    private suspend fun openSlots(time: LocalDateTime): List<DoseSlot> =
        days(time.toLocalDate(), time.toLocalDate()).flatMap { it.slots }.filter { it.scheduledFor == time && it.taken == null }

    private suspend fun days(from: LocalDate, to: LocalDate): List<MedicationDay> =
        when (val result = medications.days(from, to).first { it !is AppResult.Loading }) {
            is AppResult.Success -> result.data
            else -> emptyList()
        }

    private fun reminderOf(time: LocalDateTime, slots: List<DoseSlot>): Reminder {
        val labels = slots.map { it.medication.label }
        val hour = clockTime(time)
        val (title, text) = if (labels.size == 1) {
            labels.single() to "$hour dose"
        } else {
            "${labels.size} medications at $hour" to labels.joinToString(" · ")
        }
        return Reminder(kind, time.toString(), time.atZone(clock.zone).toInstant(), title, text, listOf(TakenAction))
    }

    private fun parse(key: String): LocalDateTime? = runCatching { LocalDateTime.parse(key) }.getOrNull()

    companion object {
        val TakenAction = ReminderAction("taken", "Taken")

        /** How long after its time a take is still reminded (a "Later", an alarm that came late); then it is missed. */
        val StaysFor: Duration = Duration.ofHours(3)
    }
}
