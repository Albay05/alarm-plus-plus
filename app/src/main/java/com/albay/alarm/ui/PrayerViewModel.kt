package com.albay.alarm.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.albay.alarm.R
import com.albay.alarm.alarm.AlarmScheduler
import com.albay.alarm.alarm.RescheduleWorker
import com.albay.alarm.data.AppThemeMode
import com.albay.alarm.data.AladhanApi
import com.albay.alarm.data.AppDatabase
import com.albay.alarm.data.AsrSchool
import com.albay.alarm.data.CityPreset
import com.albay.alarm.data.LocationNotFoundException
import com.albay.alarm.data.PrayerConfig
import com.albay.alarm.data.PrayerMethod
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
import java.util.Calendar

data class PrayerUiState(
    /** Ayarlar DataStore'dan okunana kadar false (konum banner'ı yanıp sönmesin). */
    val ready: Boolean = false,
    val location: UserLocation? = null,
    val config: PrayerConfig = PrayerConfig(),
    val times: PrayerTimes? = null,
    val loading: Boolean = false,
    val error: String? = null,
)

class PrayerViewModel(private val app: Application) : AndroidViewModel(app) {
    private val settings = SettingsRepository(app)
    private val loading = MutableStateFlow(false)
    private val error = MutableStateFlow<String?>(null)

    val themeMode: StateFlow<AppThemeMode> = settings.themeMode
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), AppThemeMode.SYSTEM)

    fun setThemeMode(mode: AppThemeMode) {
        viewModelScope.launch { settings.saveThemeMode(mode) }
    }

    val state: StateFlow<PrayerUiState> = combine(
        settings.location,
        settings.config,
        settings.times,
        loading,
        error,
    ) { location, config, times, loading, error ->
        PrayerUiState(true, location, config, times, loading, error)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), PrayerUiState())

    init {
        viewModelScope.launch {
            val location = settings.location.first() ?: return@launch
            val config = settings.config.first()
            val cached = settings.times.first()
            if (cached?.date != todayIsoDate() || cached.sunrise.isBlank()) {
                refresh(location, config, saveLocation = false, configChanged = false)
            }
        }
    }

    fun setCity(city: String, country: String) {
        val c = city.trim()
        if (c.isEmpty()) {
            error.value = app.getString(R.string.error_city_empty)
            return
        }
        viewModelScope.launch {
            val config = settings.config.first()
            refresh(
                UserLocation(city = c, country = country.trim()),
                config,
                saveLocation = true,
                configChanged = false,
            )
        }
    }

    fun setCityPreset(preset: CityPreset) {
        viewModelScope.launch {
            val config = settings.config.first()
            refresh(
                UserLocation(
                    city = preset.apiCity,
                    country = preset.apiCountry,
                    displayName = preset.displayLabel,
                ),
                config,
                saveLocation = true,
                configChanged = false,
            )
        }
    }

    fun setGps(lat: Double, lon: Double) {
        viewModelScope.launch {
            val config = settings.config.first()
            refresh(UserLocation(lat = lat, lon = lon), config, saveLocation = true, configChanged = false)
        }
    }

    fun setMethod(method: PrayerMethod) {
        viewModelScope.launch {
            val current = settings.config.first()
            if (current.method == method) return@launch
            applyConfig(current.copy(method = method))
        }
    }

    fun setSchool(school: AsrSchool) {
        viewModelScope.launch {
            val current = settings.config.first()
            if (current.school == school) return@launch
            applyConfig(current.copy(school = school))
        }
    }

    fun reportError(message: String) {
        error.value = message
    }

    fun clearError() {
        error.value = null
    }

    private suspend fun applyConfig(newConfig: PrayerConfig) {
        settings.saveConfig(newConfig)
        val location = settings.location.first()
        if (location == null) {
            AlarmScheduler.rescheduleAll(app, allowNetwork = false)
            return
        }
        AppDatabase.get(app).prayerTimesDao().clearAll()
        refresh(location, newConfig, saveLocation = false, configChanged = true)
    }

    private suspend fun refresh(
        location: UserLocation,
        config: PrayerConfig,
        saveLocation: Boolean,
        configChanged: Boolean,
    ) {
        loading.value = true
        error.value = null
        try {
            val now = Calendar.getInstance()
            val today = todayIsoDate()
            val monthDays = AladhanApi.fetchMonth(
                location = location,
                year = now.get(Calendar.YEAR),
                month = now.get(Calendar.MONTH) + 1,
                config = config,
            ).filter { it.date >= today }

            val todayTimes = monthDays.firstOrNull { it.date == today }
                ?: throw IllegalStateException("Bugünün vakti yanıt içinde yok")

            val cacheKey = location.cacheKey(config)
            val prayerDao = AppDatabase.get(app).prayerTimesDao()
            if (saveLocation) {
                settings.save(location, todayTimes)
                prayerDao.deleteOtherKeys(cacheKey)
            } else {
                settings.saveTimes(todayTimes)
            }
            prayerDao.deleteBefore(today)
            prayerDao.upsertAll(monthDays.map { it.toEntity(cacheKey) })

            AlarmScheduler.rescheduleAll(app, allowNetwork = false, triggerSyncIfMissing = false)
            // Ay sonuna yakınsak bir sonraki ayı arka planda çekmesi için tetikle
            RescheduleWorker.enqueueOneShot(app, replace = saveLocation || configChanged)
        } catch (e: LocationNotFoundException) {
            error.value = app.getString(R.string.error_not_found)
        } catch (e: Exception) {
            error.value = app.getString(
                if (configChanged) R.string.error_network_config_saved else R.string.error_network
            )
            if (configChanged) RescheduleWorker.enqueueOneShot(app, replace = true)
        } finally {
            loading.value = false
        }
    }
}
