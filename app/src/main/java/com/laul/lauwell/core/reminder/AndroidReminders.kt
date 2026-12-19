package com.laul.lauwell.core.reminder

import android.Manifest
import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.content.pm.PackageManager
import android.os.Build
import android.provider.Settings
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.core.content.edit
import androidx.core.net.toUri
import com.laul.lauwell.MainActivity
import com.laul.lauwell.R
import java.time.Instant

// The engine's Android side: exact alarms (AlarmManager), notifications (one channel per ReminderKind), and the
// alarms set, in their own SharedPreferences file. Each alarm and button is a PendingIntent to ReminderReceiver.

/**
 * Alarms through [AlarmManager]: on the minute and while the phone idles when "Alarms & reminders" is allowed
 * (always below Android 12; asked for from Android 14), otherwise allowed while idle but a few minutes late.
 */
class AlarmManagerReminderAlarms(private val context: Context) : ReminderAlarms {
    private val alarmManager = context.getSystemService(AlarmManager::class.java)

    override val exact: Boolean get() = ReminderPermissions.canAlarmExactly(context)

    override fun set(id: ReminderId, at: Instant) {
        val intent = ReminderReceiver.fireIntent(context, id)
        val millis = at.toEpochMilli()
        try {
            if (exact) {
                alarmManager.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, millis, intent)
            } else {
                alarmManager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, millis, intent)
            }
        } catch (_: SecurityException) {
            // The permission was taken away between the check and the call.
            alarmManager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, millis, intent)
        }
    }

    override fun cancel(id: ReminderId) {
        alarmManager.cancel(ReminderReceiver.fireIntent(context, id))
    }
}

/**
 * Notifications, one channel per [ReminderKind] (made on first use). A reminder's tag is its id, so one reminder is
 * one notification, replaced when shown again. Without the notification permission nothing is shown.
 */
class NotificationReminderNotifier(private val context: Context) : ReminderNotifier {
    private val manager = NotificationManagerCompat.from(context)

    override fun show(reminder: Reminder) {
        if (!ReminderPermissions.canNotify(context)) return
        ensureChannels(context)
        val id = reminder.id
        val open = PendingIntent.getActivity(
            context,
            0,
            Intent(context, MainActivity::class.java).setFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP),
            PendingIntent.FLAG_IMMUTABLE,
        )
        val builder = NotificationCompat.Builder(context, channelId(reminder.kind))
            .setSmallIcon(iconOf(reminder.kind))
            .setContentTitle(reminder.title)
            .setContentText(reminder.text)
            .setWhen(reminder.at.toEpochMilli())
            .setShowWhen(true)
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
            .setContentIntent(open)
            .setAutoCancel(true)
        (reminder.actions + ReminderEngine.LaterAction).forEach { action ->
            builder.addAction(0, action.label, ReminderReceiver.actionIntent(context, id, action.key))
        }
        @Suppress("MissingPermission") // Checked above (canNotify).
        manager.notify(id.encode(), NotificationId, builder.build())
    }

    override fun dismiss(id: ReminderId) {
        manager.cancel(id.encode(), NotificationId)
    }

    private companion object {
        /** One number for all: the tag (the reminder's id) tells notifications apart. */
        const val NotificationId = 1
    }
}

/** The channel of [kind]: "reminder-dose", "reminder-appliance"… */
fun channelId(kind: ReminderKind): String = "reminder-${kind.key}"

private fun iconOf(kind: ReminderKind): Int = when (kind) {
    ReminderKind.MedicationDose -> R.drawable.ic_medication
    ReminderKind.ApplianceChange -> R.drawable.ic_healing
    ReminderKind.Appointment -> R.drawable.ic_calendar_month
}

/** Makes the channels of every kind (Android 8+); doses ring and show on top ([NotificationManager.IMPORTANCE_HIGH]). */
fun ensureChannels(context: Context) {
    val manager = context.getSystemService(NotificationManager::class.java)
    ReminderKind.entries.forEach { kind ->
        val channel = NotificationChannel(channelId(kind), kind.channelName, NotificationManager.IMPORTANCE_HIGH)
        channel.description = kind.channelDescription
        manager.createNotificationChannel(channel)
    }
}

/** The alarms set, as "id|epoch millis|snoozed" lines, in their own preferences file (`reminders`). */
class PreferencesScheduledReminders(context: Context) : ScheduledReminders {
    private val prefs: SharedPreferences = context.getSharedPreferences("reminders", Context.MODE_PRIVATE)

    override suspend fun read(): Map<ReminderId, ScheduledAlarm> =
        prefs.getStringSet(Key, emptySet()).orEmpty().mapNotNull { line ->
            val parts = line.split('|')
            if (parts.size != 3) return@mapNotNull null
            val id = ReminderId.decode(parts[0]) ?: return@mapNotNull null
            val at = parts[1].toLongOrNull()?.let(Instant::ofEpochMilli) ?: return@mapNotNull null
            id to ScheduledAlarm(at, parts[2] == "1")
        }.toMap()

    override suspend fun write(alarms: Map<ReminderId, ScheduledAlarm>) {
        prefs.edit {
            putStringSet(Key, alarms.map { (id, alarm) -> "${id.encode()}|${alarm.at.toEpochMilli()}|${if (alarm.snoozed) 1 else 0}" }.toSet())
        }
    }

    private companion object {
        const val Key = "scheduled"
    }
}

/** What reminders need from the user: the notification permission (Android 13+) and exact alarms (Android 12+). */
object ReminderPermissions {
    /** The permission to ask at runtime before the first reminder (Android 13+); null below. */
    val notificationPermission: String? =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) Manifest.permission.POST_NOTIFICATIONS else null

    /** Notifications allowed: the permission (Android 13+) and not switched off for the app. */
    fun canNotify(context: Context): Boolean {
        val permission = notificationPermission
        val granted = permission == null || ContextCompat.checkSelfPermission(context, permission) == PackageManager.PERMISSION_GRANTED
        return granted && NotificationManagerCompat.from(context).areNotificationsEnabled()
    }

    /** Alarms on the minute allowed ("Alarms & reminders"): always below Android 12. */
    fun canAlarmExactly(context: Context): Boolean =
        Build.VERSION.SDK_INT < Build.VERSION_CODES.S || context.getSystemService(AlarmManager::class.java).canScheduleExactAlarms()

    /** The system page where "Alarms & reminders" is allowed for LauWell (Android 12+); null below. */
    fun exactAlarmSettings(context: Context): Intent? =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, "package:${context.packageName}".toUri())
        } else {
            null
        }
}
