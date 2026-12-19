package com.laul.lauwell.core.reminder

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Clock
import java.time.Duration
import java.time.Instant
import java.time.ZoneOffset

// The engine on fakes: what it sets, cancels, shows and hands back to a source.
class ReminderEngineTest {

    private var now = Instant.parse("2026-12-13T18:00:00Z")
    private val clock = object : Clock() {
        override fun getZone() = ZoneOffset.UTC
        override fun withZone(zone: java.time.ZoneId?) = this
        override fun instant() = now
    }

    private class FakeSource(override val kind: ReminderKind = ReminderKind.MedicationDose) : ReminderSource {
        var reminders = listOf<Reminder>()
        var stillWanted = true
        val actions = mutableListOf<Pair<String, String>>()
        override suspend fun planned(from: Instant, to: Instant) = reminders.filter { !it.at.isBefore(from) && it.at.isBefore(to) }
        override suspend fun current(key: String, now: Instant) = reminders.firstOrNull { it.key == key }?.takeIf { stillWanted }
        override suspend fun onAction(key: String, action: String) { actions += key to action }
        override val changes: Flow<Unit> = emptyFlow()
    }

    private class FakeAlarms : ReminderAlarms {
        val set = mutableMapOf<ReminderId, Instant>()
        var sets = 0
        override fun set(id: ReminderId, at: Instant) { set[id] = at; sets++ }
        override fun cancel(id: ReminderId) { set.remove(id) }
        override val exact = true
    }

    private class FakeNotifier : ReminderNotifier {
        val shown = mutableMapOf<ReminderId, Reminder>()
        override fun show(reminder: Reminder) { shown[reminder.id] = reminder }
        override fun dismiss(id: ReminderId) { shown.remove(id) }
    }

    private class FakeStore : ScheduledReminders {
        var alarms = mapOf<ReminderId, ScheduledAlarm>()
        override suspend fun read() = alarms
        override suspend fun write(alarms: Map<ReminderId, ScheduledAlarm>) { this.alarms = alarms }
    }

    private val source = FakeSource()
    private val alarms = FakeAlarms()
    private val notifier = FakeNotifier()
    private val store = FakeStore()
    private val engine = ReminderEngine(listOf(source), alarms, notifier, store, clock)

    private fun dose(key: String, at: String) =
        Reminder(ReminderKind.MedicationDose, key, Instant.parse(at), "Iron 300 mg", "8:00 PM", listOf(ReminderAction("taken", "Taken")))

    private val evening = dose("c1@20:00", "2026-12-13T20:00:00Z")
    private val morning = dose("c1@08:00", "2026-12-14T08:00:00Z")

    @Test
    fun `plan sets the alarms of the next two days, not the past nor beyond`() = runBlocking {
        source.reminders = listOf(dose("past", "2026-12-13T17:00:00Z"), evening, morning, dose("far", "2026-12-16T08:00:00Z"))
        engine.plan()
        assertEquals(mapOf(evening.id to evening.at, morning.id to morning.at), alarms.set)
        assertEquals(setOf(evening.id, morning.id), store.alarms.keys)
    }

    @Test
    fun `a new plan cancels what is not wanted and leaves the rest alone`() = runBlocking {
        source.reminders = listOf(evening, morning)
        engine.plan()
        source.reminders = listOf(morning)
        engine.plan()
        assertEquals(mapOf(morning.id to morning.at), alarms.set)
        assertEquals("each alarm set once", 2, alarms.sets)
    }

    @Test
    fun `a reset sets every alarm again, as after a restart`() = runBlocking {
        source.reminders = listOf(evening)
        engine.plan()
        alarms.set.clear()
        engine.plan(reset = true)
        assertEquals(mapOf(evening.id to evening.at), alarms.set)
    }

    @Test
    fun `an alarm going off shows the reminder its source still wants`() = runBlocking {
        source.reminders = listOf(evening, morning)
        engine.plan()
        now = evening.at
        engine.fire(evening.id)
        assertEquals(evening, notifier.shown[evening.id])
        assertEquals(setOf(morning.id), store.alarms.keys)
    }

    @Test
    fun `nothing is shown when the source no longer wants it`() = runBlocking {
        source.reminders = listOf(evening)
        engine.plan()
        source.stillWanted = false
        now = evening.at
        engine.fire(evening.id)
        assertTrue(notifier.shown.isEmpty())
    }

    @Test
    fun `Later sets it again in 15 minutes, kept by the next plans`() = runBlocking {
        source.reminders = listOf(evening)
        engine.plan()
        now = evening.at
        engine.fire(evening.id)
        engine.act(evening.id, ReminderEngine.LaterAction.key)
        assertTrue(notifier.shown.isEmpty())
        val again = evening.at.plus(Duration.ofMinutes(15))
        assertEquals(again, alarms.set[evening.id])
        engine.plan()
        assertEquals("the snooze survives a plan", again, alarms.set[evening.id])
        assertTrue(source.actions.isEmpty())

        now = again
        engine.fire(evening.id)
        assertEquals(evening, notifier.shown[evening.id])
        assertNull(store.alarms[evening.id])
    }

    @Test
    fun `another button goes to the source and closes the notification`() = runBlocking {
        source.reminders = listOf(evening)
        now = evening.at
        engine.fire(evening.id)
        engine.act(evening.id, "taken")
        assertEquals(listOf(evening.key to "taken"), source.actions)
        assertTrue(notifier.shown.isEmpty())
    }

    @Test
    fun `an id travels as text and back`() {
        assertEquals(evening.id, ReminderId.decode(evening.id.encode()))
        assertEquals("dose:c1@20:00", evening.id.encode())
        assertNull(ReminderId.decode("nope:x"))
        assertNull(ReminderId.decode("dose:"))
    }
}
