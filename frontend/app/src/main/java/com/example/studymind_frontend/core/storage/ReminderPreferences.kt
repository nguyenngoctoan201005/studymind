package com.example.studymind_frontend.core.storage

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

interface ReminderPreferences {
    val flashcardReminderEnabled: Flow<Boolean>
    suspend fun setFlashcardReminderEnabled(enabled: Boolean)
}

class DataStoreReminderPreferences(
    private val dataStore: DataStore<Preferences>
) : ReminderPreferences {

    override val flashcardReminderEnabled: Flow<Boolean> = dataStore.data.map { prefs ->
        prefs[KEY_FLASHCARD_REMINDER_ENABLED] ?: false
    }

    override suspend fun setFlashcardReminderEnabled(enabled: Boolean) {
        dataStore.edit { prefs ->
            prefs[KEY_FLASHCARD_REMINDER_ENABLED] = enabled
        }
    }

    companion object {
        private val KEY_FLASHCARD_REMINDER_ENABLED = booleanPreferencesKey("flashcard_reminder_enabled")
    }
}
