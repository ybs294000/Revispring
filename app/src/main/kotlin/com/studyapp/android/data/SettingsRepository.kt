package com.studyapp.android.data

import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.studyapp.engine.Portability
import com.studyapp.engine.Preferences
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.map
import kotlinx.serialization.encodeToString
import javax.inject.Inject
import javax.inject.Singleton

private val Context.settingsDataStore by preferencesDataStore("settings")
@Singleton class SettingsRepository @Inject constructor(@ApplicationContext private val context: Context) {
    private val key = stringPreferencesKey("preferences_v1")
    val preferences = context.settingsDataStore.data.map { values -> values[key]?.let { Portability.json.decodeFromString<Preferences>(it) } ?: Preferences() }
    suspend fun update(transform: (Preferences) -> Preferences) {
        context.settingsDataStore.edit { values ->
            val old = values[key]?.let { Portability.json.decodeFromString<Preferences>(it) } ?: Preferences()
            val next = transform(old); next.validate(); values[key] = Portability.json.encodeToString(next)
        }
    }
}
