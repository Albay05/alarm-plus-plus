package com.albay.alarm.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.albay.alarm.R
import com.albay.alarm.alarm.AlarmScheduler
import com.albay.alarm.alarm.RescheduleWorker
import com.albay.alarm.data.AladhanApi
import com.albay.alarm.data.AppDatabase
import com.albay.alarm.data.LocationNotFoundException
import com.albay.alarm.data.PrayerTimes
import com.albay.alarm.data.SettingsRepository
import com.albay.alarm.data.UserLocation
import com.albay.alarm.data.toEntity
import com.albay.alarm.data.todayIsoDate
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class PrayerUiState(
    /** Ayarlar DataStore'dan okunana kadar false (konum banner'ı yanıp sönmesin). */
    val ready: Boolean = false,
    val location: UserLocation? = null,
    val times: PrayerTimes? = null,
    val loading: Boolean = false,
    val error: String? = null,
)

class PrayerViewModel(private val app: Application) : AndroidViewModel(app) {
    private val settings = SettingsRepository(app)
    private val loading = MutableStateFlow(false)
    private val error = MutableStateFlow<String?>(null)

    val state: StateFlow<PrayerUiState> = combine(
        settings.location, settings.times, loading, error,
    ) { location, times, loading, error ->
        PrayerUiState(true, location, times, loading, error)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), PrayerUiState())

    init {
        // Uygulama açılınca: konum varsa ve önbellek bugüne ait değilse vakitleri yenile
        viewModelScope.launch {
            val location = settings.location.first() ?: return@launch
            if (settings.times.first()?.date != todayIsoDate()) refresh(location, saveLocation = false)
        }
    }

    fun setCity(city: String, country: String) {
        val c = city.trim()
        if (c.isEmpty()) {
            error.value = app.getString(R.string.error_city_empty)
            return
        }
        viewModelScope.launch { refresh(UserLocation(city = c, country = country.trim()), true) }
    }

    fun setGps(lat: Double, lon: Double) {
        viewModelScope.launch { refresh(UserLocation(lat = lat, lon = lon), true) }
    }

    fun reportError(message: String) {
        error.value = message
    }

    fun clearError() {
        error.value = null
    }

    private suspend fun refresh(location: UserLocation, saveLocation: Boolean) {
        loading.value = true
        error.value = null
        try {
            val today = todayIsoDate()
            val times = AladhanApi.fetch(location, today)
            val cacheKey = location.cacheKey()
            val prayerDao = AppDatabase.get(app).prayerTimesDao()
            if (saveLocation) {
                settings.save(location, times)
                prayerDao.deleteOtherKeys(cacheKey)
            } else {
                settings.saveTimes(times)
            }
            prayerDao.deleteBefore(today)
            prayerDao.upsert(times.toEntity(cacheKey))

            // Önce eldeki vakitlerle hemen kur, ileri günleri WorkManager arka planda doldursun
            AlarmScheduler.rescheduleAll(app, allowNetwork = false, triggerSyncIfMissing = false)
            RescheduleWorker.enqueueOneShot(app, replace = saveLocation)
        } catch (e: LocationNotFoundException) {
            error.value = app.getString(R.string.error_not_found)
        } catch (e: Exception) {
            error.value = app.getString(R.string.error_network)
        } finally {
            loading.value = false
        }
    }
}
