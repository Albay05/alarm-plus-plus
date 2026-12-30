package com.albay.alarm.data

import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

enum class AppThemeMode { SYSTEM, LIGHT, DARK }

private val Context.dataStore by preferencesDataStore("settings")

/** Seçilen konum, hesaplama/ikindi ayarları, tema ve bugünün vakitleri DataStore'da tutulur. */
class SettingsRepository(private val context: Context) {
    private val locationKey = stringPreferencesKey("location")
    private val timesKey = stringPreferencesKey("times")
    private val methodKey = stringPreferencesKey("calculation_method")
    private val schoolKey = stringPreferencesKey("asr_school")
    private val themeModeKey = stringPreferencesKey("theme_mode")
    private val json = Json { ignoreUnknownKeys = true }

    val location: Flow<UserLocation?> = context.dataStore.data.map { prefs ->
        prefs[locationKey]?.let { runCatching { json.decodeFromString<UserLocation>(it) }.getOrNull() }
    }

    val times: Flow<PrayerTimes?> = context.dataStore.data.map { prefs ->
        prefs[timesKey]?.let { runCatching { json.decodeFromString<PrayerTimes>(it) }.getOrNull() }
    }

    val config: Flow<PrayerConfig> = context.dataStore.data.map { prefs ->
        PrayerConfig(
            method = PrayerMethod.fromApiId(prefs[methodKey]),
            school = AsrSchool.fromApiId(prefs[schoolKey]),
        )
    }

    val methodConfigured: Flow<Boolean> = context.dataStore.data.map { prefs ->
        prefs[methodKey] != null
    }

    val themeMode: Flow<AppThemeMode> = context.dataStore.data.map { prefs ->
        prefs[themeModeKey]
            ?.let { runCatching { AppThemeMode.valueOf(it) }.getOrNull() }
            ?: AppThemeMode.SYSTEM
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

    suspend fun saveConfig(config: PrayerConfig) {
        context.dataStore.edit {
            it[methodKey] = config.method.apiId
            it[schoolKey] = config.school.apiId
        }
    }

    suspend fun saveMethod(method: PrayerMethod) {
        context.dataStore.edit { it[methodKey] = method.apiId }
    }

    suspend fun saveSchool(school: AsrSchool) {
        context.dataStore.edit { it[schoolKey] = school.apiId }
    }

    suspend fun saveThemeMode(mode: AppThemeMode) {
        context.dataStore.edit { it[themeModeKey] = mode.name }
    }
}
