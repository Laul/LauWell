package com.laul.lauwell.core.reminder

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.net.Uri
import com.laul.lauwell.LauWellApplication
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/**
 * Where Android calls the engine: an alarm going off ([ActionFire]), a notification button ([ActionAct]), and the
 * events that drop or move alarms (a restart, an app update, the clock or time zone changed, "Alarms & reminders"
 * allowed), which plan everything again. Not exported: the system and our own PendingIntents only.
 */
class ReminderReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        val engine = (context.applicationContext as LauWellApplication).container.reminderEngine
        val pending = goAsync()
        scope.launch {
            try {
                when (intent.action) {
                    ActionFire -> intent.reminderId()?.let { engine.fire(it) }
                    ActionAct -> {
                        val id = intent.reminderId()
                        val action = intent.getStringExtra(ExtraAction)
                        if (id != null && action != null) engine.act(id, action)
                    }
                    Intent.ACTION_BOOT_COMPLETED,
                    Intent.ACTION_MY_PACKAGE_REPLACED,
                    Intent.ACTION_TIME_CHANGED,
                    Intent.ACTION_TIMEZONE_CHANGED,
                    AlarmManager.ACTION_SCHEDULE_EXACT_ALARM_PERMISSION_STATE_CHANGED,
                    -> engine.plan(reset = true)
                }
            } finally {
                pending.finish()
            }
        }
    }

    companion object {
        private const val ActionFire = "com.laul.lauwell.reminder.FIRE"
        private const val ActionAct = "com.laul.lauwell.reminder.ACT"
        private const val ExtraAction = "action"
        private const val Scheme = "lauwell-reminder"

        /** Work started here outlives onReceive (goAsync): a few seconds at most. */
        private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

        /** The alarm of [id]. Its data URI is the id, so each reminder has its own PendingIntent. */
        fun fireIntent(context: Context, id: ReminderId): PendingIntent = PendingIntent.getBroadcast(
            context,
            0,
            Intent(context, ReminderReceiver::class.java).setAction(ActionFire).setData(uriOf(id)),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )

        /** The button [action] on the notification of [id]. */
        fun actionIntent(context: Context, id: ReminderId, action: String): PendingIntent = PendingIntent.getBroadcast(
            context,
            0,
            Intent(context, ReminderReceiver::class.java)
                .setAction(ActionAct)
                // The action in the fragment: each button its own PendingIntent.
                .setData(uriOf(id).buildUpon().fragment(action).build())
                .putExtra(ExtraAction, action),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )

        private fun uriOf(id: ReminderId): Uri = Uri.Builder().scheme(Scheme).opaquePart(id.encode()).build()

        private fun Intent.reminderId(): ReminderId? = data?.schemeSpecificPart?.let(ReminderId::decode)
    }
}
