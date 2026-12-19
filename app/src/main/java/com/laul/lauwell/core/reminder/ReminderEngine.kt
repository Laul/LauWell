package com.laul.lauwell.core.reminder

import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.time.Clock
import java.time.Duration
import java.time.Instant

/** Sets and cancels the alarm of a reminder: exact when the phone allows it ([exact]), a few minutes late otherwise. */
interface ReminderAlarms {
    fun set(id: ReminderId, at: Instant)
    fun cancel(id: ReminderId)

    /** Whether alarms go off on the minute ("Alarms & reminders" allowed, Android 12+). */
    val exact: Boolean
}

/** Shows a reminder as a notification (its actions, then "Later"), or takes it away. */
interface ReminderNotifier {
    fun show(reminder: Reminder)
    fun dismiss(id: ReminderId)
}

/** An alarm the engine has set: when, and whether it is a snooze (kept until it goes off, whatever the plan says). */
data class ScheduledAlarm(val at: Instant, val snoozed: Boolean = false)

/** The alarms set, kept across restarts so a plan can cancel the ones not wanted any more. */
interface ScheduledReminders {
    suspend fun read(): Map<ReminderId, ScheduledAlarm>
    suspend fun write(alarms: Map<ReminderId, ScheduledAlarm>)
}

/**
 * Plans every [ReminderSource]'s reminders of the next [Horizon] as alarms, shows a reminder when its alarm goes
 * off (if its source still wants it), and handles the notification's buttons. [plan] runs on app start, on each
 * source change, after each alarm, every few hours ([ReminderPlanWorker]) and after a restart or a time change.
 */
class ReminderEngine(
    sources: List<ReminderSource>,
    private val alarms: ReminderAlarms,
    private val notifier: ReminderNotifier,
    private val scheduled: ScheduledReminders,
    private val clock: Clock,
) {
    private val sources: Map<ReminderKind, ReminderSource> = sources.associateBy { it.kind }
    private val lock = Mutex()

    val allSources: Collection<ReminderSource> get() = sources.values

    /**
     * Sets the alarms of the reminders due in the next [Horizon], cancels those not wanted any more. [reset] sets
     * them all again, as after a restart (Android drops every alarm) or an app update.
     */
    suspend fun plan(reset: Boolean = false) = lock.withLock {
        val now = clock.instant()
        val wanted = sources.values
            .flatMap { it.planned(now, now.plus(Horizon)) }
            .filter { it.at.isAfter(now) }
            .associate { it.id to ScheduledAlarm(it.at) }
        val before = scheduled.read()
        val snoozes = before.filter { (_, alarm) -> alarm.snoozed && alarm.at.isAfter(now) }
        val next = wanted + snoozes
        before.keys.filter { it !in next }.forEach(alarms::cancel)
        next.forEach { (id, alarm) -> if (reset || before[id] != alarm) alarms.set(id, alarm.at) }
        scheduled.write(next)
    }

    /** The alarm of [id] went off: shows it if its source still wants it, then plans the next ones. */
    suspend fun fire(id: ReminderId) {
        val reminder = sources[id.kind]?.current(id.key, clock.instant())
        if (reminder != null) notifier.show(reminder) else notifier.dismiss(id)
        lock.withLock { scheduled.write(scheduled.read() - id) }
        plan()
    }

    /** [action] pressed on the notification of [id]: "Later" sets it again in [SnoozeDelay]; others go to the source. */
    suspend fun act(id: ReminderId, action: String) {
        notifier.dismiss(id)
        if (action == LaterAction.key) {
            val at = clock.instant().plus(SnoozeDelay)
            lock.withLock {
                alarms.set(id, at)
                scheduled.write(scheduled.read() + (id to ScheduledAlarm(at, snoozed = true)))
            }
        } else {
            sources[id.kind]?.onAction(id.key, action)
            plan()
        }
    }

    companion object {
        /** How far ahead alarms are set: two days, re-planned every few hours. */
        val Horizon: Duration = Duration.ofHours(48)

        /** "Later" reminds again after this. */
        val SnoozeDelay: Duration = Duration.ofMinutes(15)

        /** The engine's own button, on every reminder after the source's. */
        val LaterAction = ReminderAction("later", "Later")
    }
}
