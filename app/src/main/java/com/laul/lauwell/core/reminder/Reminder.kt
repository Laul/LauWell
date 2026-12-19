package com.laul.lauwell.core.reminder

import kotlinx.coroutines.flow.Flow
import java.time.Instant

// The reminder engine (Notion: "Reminder engine (shared notifications)", decision "Reminders: exact alarms",
// 2026-12-13): one engine for every kind of reminder (medication doses now; appliance changes and appointments
// later). A feature plugs in a [ReminderSource]; the engine plans its reminders as exact alarms, shows them as
// notifications, and hands the buttons back to the source. "Later" (snooze) is the engine's own.

/**
 * A kind of reminder: one Android notification channel each, so a kind can be silenced in the phone's settings
 * without the others. [key] is part of every reminder's id and of the channel id: never rename it once shipped.
 */
enum class ReminderKind(val key: String, val channelName: String, val channelDescription: String) {
    MedicationDose("dose", "Medication doses", "A dose to take, at its scheduled time"),
    ApplianceChange("appliance", "Appliance changes", "An ostomy appliance due for a change"),
    Appointment("appointment", "Appointments", "An appointment coming up"),
    ;

    companion object {
        fun fromKey(key: String): ReminderKind? = entries.firstOrNull { it.key == key }
    }
}

/**
 * One reminder: [kind] and the source's own [key] (a dose: its course and scheduled time) make its [id]. Shown at
 * [at] with [title] and [text], and the [actions] the source handles (e.g. "Taken"); the engine adds "Later".
 * No health detail goes beyond what the notification shows, and nothing of it is logged.
 */
data class Reminder(
    val kind: ReminderKind,
    val key: String,
    val at: Instant,
    val title: String,
    val text: String,
    val actions: List<ReminderAction> = emptyList(),
) {
    val id: ReminderId get() = ReminderId(kind, key)
}

/** A reminder's identity across planning, the alarm, the notification and its buttons. */
data class ReminderId(val kind: ReminderKind, val key: String) {
    /** "dose:c12@2026-12-13T20:00": how it travels in alarms and notification intents. */
    fun encode(): String = "${kind.key}:$key"

    companion object {
        fun decode(text: String): ReminderId? {
            val kind = ReminderKind.fromKey(text.substringBefore(':', "")) ?: return null
            return ReminderId(kind, text.substringAfter(':').takeIf { it.isNotEmpty() } ?: return null)
        }
    }
}

/** A button on the notification: [key] goes back to the source's [ReminderSource.onAction]. */
data class ReminderAction(val key: String, val label: String)

/** What a feature gives the engine. Implementations read their own data (Room); none of it goes to the logs. */
interface ReminderSource {
    val kind: ReminderKind

    /** The reminders due in [from] to [to] (from included), as the data stands now. */
    suspend fun planned(from: Instant, to: Instant): List<Reminder>

    /**
     * Read again when the alarm goes off ([key] from [planned]), with [now]: the reminder to show, or null when it
     * is not needed any more (the dose was taken, the course ended). A snoozed reminder asks again too.
     */
    suspend fun current(key: String, now: Instant): Reminder?

    /** The user pressed [action] (one of the reminder's [Reminder.actions]) on the notification of [key]. */
    suspend fun onAction(key: String, action: String)

    /** Emits whenever the source's data changes, so the engine plans again. */
    val changes: Flow<Unit>
}
