package com.laul.lauwell.core.reminder

import android.Manifest
import android.app.AlarmManager
import android.app.Application
import android.app.NotificationManager
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.shadows.ShadowAlarmManager
import java.time.Instant

// The engine's Android side on Robolectric: alarms, the notification and its buttons, the alarms kept.
@RunWith(AndroidJUnit4::class)
class AndroidRemindersTest {

    private val context: Context = ApplicationProvider.getApplicationContext()
    private val alarmManager = context.getSystemService(AlarmManager::class.java)
    private val notificationManager = context.getSystemService(NotificationManager::class.java)

    private val at = Instant.parse("2026-12-13T20:00:00Z")
    private val reminder = Reminder(
        ReminderKind.MedicationDose, "c1@2026-12-13T20:00", at, "Iron 300 mg", "8:00 PM", listOf(ReminderAction("taken", "Taken")),
    )

    @Test
    fun `an exact alarm is set for the reminder, then cancelled`() {
        ShadowAlarmManager.setCanScheduleExactAlarms(true)
        val alarms = AlarmManagerReminderAlarms(context)
        alarms.set(reminder.id, at)
        val scheduled = shadowOf(alarmManager).scheduledAlarms.single()
        assertEquals(at.toEpochMilli(), scheduled.triggerAtTime)
        assertEquals(AlarmManager.RTC_WAKEUP, scheduled.type)
        alarms.cancel(reminder.id)
        assertTrue(shadowOf(alarmManager).scheduledAlarms.isEmpty())
    }

    @Test
    fun `without exact alarms it is still set, allowed while idle`() {
        ShadowAlarmManager.setCanScheduleExactAlarms(false)
        val alarms = AlarmManagerReminderAlarms(context)
        alarms.set(reminder.id, at)
        assertEquals(at.toEpochMilli(), shadowOf(alarmManager).scheduledAlarms.single().triggerAtTime)
    }

    @Test
    fun `two reminders have two alarms`() {
        ShadowAlarmManager.setCanScheduleExactAlarms(true)
        val alarms = AlarmManagerReminderAlarms(context)
        alarms.set(reminder.id, at)
        alarms.set(reminder.copy(key = "c1@2026-12-14T08:00").id, at.plusSeconds(43_200))
        assertEquals(2, shadowOf(alarmManager).scheduledAlarms.size)
    }

    @Test
    fun `the notification shows the reminder with its buttons, then Later`() {
        shadowOf(context as Application).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
        val notifier = NotificationReminderNotifier(context)
        notifier.show(reminder)
        val shown = shadowOf(notificationManager).allNotifications.single()
        assertEquals("Iron 300 mg", shadowOf(shown).contentTitle)
        assertEquals(listOf("Taken", "Later"), shown.actions.map { it.title.toString() })
        assertEquals(channelId(ReminderKind.MedicationDose), shown.channelId)
        notifier.dismiss(reminder.id)
        assertTrue(shadowOf(notificationManager).allNotifications.isEmpty())
    }

    @Test
    fun `nothing is shown without the notification permission`() {
        shadowOf(context as Application).denyPermissions(Manifest.permission.POST_NOTIFICATIONS)
        NotificationReminderNotifier(context).show(reminder)
        assertTrue(shadowOf(notificationManager).allNotifications.isEmpty())
    }

    @Test
    fun `the alarm's intent carries the reminder's id`() {
        val intent = shadowOf(ReminderReceiver.fireIntent(context, reminder.id)).savedIntent
        assertEquals(reminder.id, intent.data?.schemeSpecificPart?.let(ReminderId::decode))
        val button = shadowOf(ReminderReceiver.actionIntent(context, reminder.id, "taken")).savedIntent
        assertEquals(reminder.id, button.data?.schemeSpecificPart?.let(ReminderId::decode))
        assertEquals("taken", button.getStringExtra("action"))
    }

    @Test
    fun `the alarms set are kept across restarts`() = runBlocking {
        val store = PreferencesScheduledReminders(context)
        val alarms = mapOf(reminder.id to ScheduledAlarm(at), reminder.copy(key = "x").id to ScheduledAlarm(at, snoozed = true))
        store.write(alarms)
        assertEquals(alarms, PreferencesScheduledReminders(context).read())
        store.write(emptyMap())
        assertNull(store.read()[reminder.id])
    }
}
