package com.albay.alarm.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.albay.alarm.R
import com.albay.alarm.alarm.AlarmScheduler
import com.albay.alarm.data.AladhanApi
import com.albay.alarm.data.LocationNotFoundException
import com.albay.alarm.data.PrayerTimes
import com.albay.alarm.data.SettingsRepository
import com.albay.alarm.data.UserLocation
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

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
            if (settings.times.first()?.date != today()) refresh(location, saveLocation = false)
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
            val times = AladhanApi.fetch(location, today())
            if (saveLocation) settings.save(location, times) else settings.saveTimes(times)
            // Konum/vakitler değişti: namaz alarmlarını yeni vakitlere göre yeniden kur
            AlarmScheduler.rescheduleAll(app)
        } catch (e: LocationNotFoundException) {
            error.value = app.getString(R.string.error_not_found)
        } catch (e: Exception) {
            error.value = app.getString(R.string.error_network)
        } finally {
            loading.value = false
        }
    }

    private fun today(): String = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())
}
