package com.laul.lauwell.core.settings

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

/**
 * Which reminders are on (Settings). Off until turned on there, where the notification permission is asked at the
 * same time. Not health data.
 */
interface ReminderPreferences {
    val doseReminders: Flow<Boolean>
    suspend fun setDoseReminders(on: Boolean)
}

/** [ReminderPreferences] in the app's Preferences DataStore. */
class DataStoreReminderPreferences(private val dataStore: DataStore<Preferences>) : ReminderPreferences {

    override val doseReminders: Flow<Boolean> = dataStore.data.map { it[DoseRemindersKey] ?: false }

    override suspend fun setDoseReminders(on: Boolean) {
        dataStore.edit { it[DoseRemindersKey] = on }
    }

    private companion object {
        val DoseRemindersKey = booleanPreferencesKey("dose_reminders")
    }
}
