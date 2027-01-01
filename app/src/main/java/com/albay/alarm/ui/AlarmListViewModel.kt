package com.albay.alarm.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.albay.alarm.alarm.AlarmScheduler
import com.albay.alarm.alarm.RescheduleWorker
import com.albay.alarm.data.AlarmEntity
import com.albay.alarm.data.AlarmRepository
import com.albay.alarm.data.AppDatabase
import com.albay.alarm.data.PrayerConfig
import com.albay.alarm.data.PrayerTimes
import com.albay.alarm.data.SettingsRepository
import com.albay.alarm.data.SoundStorage
import com.albay.alarm.data.UserLocation
import com.albay.alarm.data.formatIsoDate
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.util.Calendar

data class AlarmListItem(
    val alarm: AlarmEntity,
    val nextTriggerMillis: Long?,
    val isNextSkipped: Boolean = false,
)

data class AlarmListUiState(
    /** İlk yükleme bitene kadar false (boş durum metni yanıp sönmesin). */
    val ready: Boolean = false,
    val items: List<AlarmListItem> = emptyList(),
    val nextEnabledTriggerMillis: Long? = null,
    val nowMillis: Long = System.currentTimeMillis(),
)

private data class CachedPrayerState(
    val location: UserLocation?,
    val config: PrayerConfig,
    val times: PrayerTimes?,
    val methodConfigured: Boolean,
)

class AlarmListViewModel(app: Application) : AndroidViewModel(app) {
    private val appContext = app.applicationContext
    private val db = AppDatabase.get(appContext)
    private val repository = AlarmRepository(db.alarmDao())
    private val prayerTimesDao = db.prayerTimesDao()
    private val settings = SettingsRepository(appContext)

    /** Dakika başlarına hizalanan hafif sayaç; ekran arka plandayken durur. */
    private val clockTick: Flow<Long> = flow {
        while (true) {
            val now = System.currentTimeMillis()
            emit(now)
            val delayMs = 60_000L - (now % 60_000L) + 250L
            delay(delayMs)
        }
    }

    private val cachedPrayerState: Flow<CachedPrayerState> = combine(
        settings.location,
        settings.config,
        settings.times,
        settings.methodConfigured,
    ) { location, config, times, methodConfigured ->
        CachedPrayerState(
            location = location,
            config = config,
            times = times,
            methodConfigured = methodConfigured,
        )
    }

    val uiState: StateFlow<AlarmListUiState> = combine(
        repository.alarms,
        cachedPrayerState,
        prayerTimesDao.observeAll(),
        clockTick,
    ) { alarms, prayerState, cachedEntities, now ->
        val cacheKey = prayerState.location?.cacheKey(prayerState.config)
        val cachedMap = if (cacheKey != null && prayerState.methodConfigured) {
            cachedEntities
                .filter { it.cacheKey == cacheKey }
                .associate { it.date to it.toPrayerTimes() }
        } else {
            emptyMap()
        }

        val resolveTimes: suspend (Calendar) -> PrayerTimes? = { day ->
            if (prayerState.methodConfigured) {
                AlarmScheduler.resolveCachedTimes(formatIsoDate(day), cachedMap, prayerState.times)
            } else {
                null
            }
        }

        val items = alarms.map { alarm ->
            val next = AlarmScheduler.nextTrigger(alarm, now, resolveTimes)
            val hasSkipCandidate = alarm.enabled &&
                    alarm.repeatDays != 0 &&
                    !alarm.skippedDate.isNullOrBlank()
            val isNextSkipped = if (hasSkipCandidate) {
                val unskippedNext = AlarmScheduler.nextTrigger(
                    alarm.copy(skippedDate = null),
                    now,
                    resolveTimes,
                )
                unskippedNext != null &&
                        formatIsoDate(Calendar.getInstance().apply { timeInMillis = unskippedNext }) == alarm.skippedDate
            } else {
                false
            }
            AlarmListItem(
                alarm = alarm,
                nextTriggerMillis = next,
                isNextSkipped = isNextSkipped,
            )
        }.sortedWith(
            compareBy(
                { it.nextTriggerMillis == null },
                { it.nextTriggerMillis ?: Long.MAX_VALUE },
                { it.alarm.id },
            )
        )

        val nextEnabled = items
            .filter { it.alarm.enabled }
            .mapNotNull { it.nextTriggerMillis }
            .minOrNull()

        AlarmListUiState(
            ready = true,
            items = items,
            nextEnabledTriggerMillis = nextEnabled,
            nowMillis = now,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), AlarmListUiState())

    init {
        RescheduleWorker.enqueue(appContext)
        viewModelScope.launch {
            val activeUris = db.alarmDao().getAll().mapNotNull { it.soundUri }.toSet()
            SoundStorage.cleanupUnused(appContext, activeUris)
            AlarmScheduler.rescheduleAll(appContext, allowNetwork = false)
        }
    }

    fun save(alarm: AlarmEntity) = viewModelScope.launch {
        val validPattern = alarm.dismissPatternEnabled && PatternLockHelper.isValid(alarm.dismissPattern)
        val keepSkip = alarm.enabled && alarm.repeatDays != 0
        val coerced = alarm.copy(
            offsetMinutes = alarm.offsetMinutes.coerceIn(
                AlarmScheduler.MIN_OFFSET_MINUTES,
                AlarmScheduler.MAX_OFFSET_MINUTES,
            ),
            snoozeMinutes = alarm.snoozeMinutes.coerceIn(1, 60),
            volumePercent = alarm.volumePercent.coerceIn(20, 100),
            dismissPatternEnabled = validPattern,
            dismissPattern = if (validPattern) alarm.dismissPattern else "",
            skippedDate = if (keepSkip) alarm.skippedDate else null,
        )
        if (!coerced.enabled && coerced.id != 0L) {
            AlarmScheduler.cancel(appContext, coerced.id, includeSnooze = true)
        }
        repository.save(coerced)
        AlarmScheduler.rescheduleAll(appContext, allowNetwork = false)
    }

    fun delete(alarm: AlarmEntity) = viewModelScope.launch {
        repository.delete(alarm)
        AlarmScheduler.cancel(appContext, alarm.id, includeSnooze = true)
    }

    fun restore(alarm: AlarmEntity) = viewModelScope.launch {
        repository.save(alarm)
        AlarmScheduler.rescheduleAll(appContext, allowNetwork = false)
    }

    fun skipNext(alarm: AlarmEntity, triggerMillis: Long) = viewModelScope.launch {
        val cal = Calendar.getInstance().apply { timeInMillis = triggerMillis }
        val skippedIso = formatIsoDate(cal)
        AlarmScheduler.cancel(appContext, alarm.id, includeSnooze = true)
        repository.save(alarm.copy(enabled = true, skippedDate = skippedIso))
        AlarmScheduler.rescheduleAll(appContext, allowNetwork = false)
    }

    fun setEnabled(alarm: AlarmEntity, enabled: Boolean) = viewModelScope.launch {
        if (!enabled) AlarmScheduler.cancel(appContext, alarm.id, includeSnooze = true)
        repository.save(alarm.copy(enabled = enabled, skippedDate = null))
        AlarmScheduler.rescheduleAll(appContext, allowNetwork = false)
    }
}
