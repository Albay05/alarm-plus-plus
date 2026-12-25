package com.albay.alarm.data

import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

private val Context.dataStore by preferencesDataStore("settings")

/** Seçilen konum ve bugünün vakitleri (çevrimdışı çalışsın diye önbellek) DataStore'da tutulur. */
class SettingsRepository(private val context: Context) {
    private val locationKey = stringPreferencesKey("location")
    private val timesKey = stringPreferencesKey("times")
    private val json = Json { ignoreUnknownKeys = true }

    val location: Flow<UserLocation?> = context.dataStore.data.map { prefs ->
        prefs[locationKey]?.let { runCatching { json.decodeFromString<UserLocation>(it) }.getOrNull() }
    }

    val times: Flow<PrayerTimes?> = context.dataStore.data.map { prefs ->
        prefs[timesKey]?.let { runCatching { json.decodeFromString<PrayerTimes>(it) }.getOrNull() }
    }

    suspend fun save(location: UserLocation, times: PrayerTimes) {
        context.dataStore.edit {
            it[locationKey] = json.encodeToString(location)
            it[timesKey] = json.encodeToString(times)
        }
    }

    suspend fun saveTimes(times: PrayerTimes) {
        context.dataStore.edit { it[timesKey] = json.encodeToString(times) }
    }
}
