package com.albay.alarm.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.albay.alarm.alarm.AlarmScheduler
import com.albay.alarm.alarm.RescheduleWorker
import com.albay.alarm.data.AlarmEntity
import com.albay.alarm.data.AlarmRepository
import com.albay.alarm.data.AppDatabase
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class AlarmListViewModel(app: Application) : AndroidViewModel(app) {
    private val repository = AlarmRepository(AppDatabase.get(app).alarmDao())

    /** null = henüz yüklenmedi (boş durum metni yanıp sönmesin diye). */
    val alarms: StateFlow<List<AlarmEntity>?> = repository.alarms
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    private val appContext = app.applicationContext

    init {
        // Uygulama açılınca alarmları tazele (örn. güncelleme sonrası) ve periyodik yenilemeyi garantile
        RescheduleWorker.enqueue(appContext)
        viewModelScope.launch { AlarmScheduler.rescheduleAll(appContext) }
    }

    fun save(alarm: AlarmEntity) = viewModelScope.launch {
        repository.save(alarm)
        AlarmScheduler.rescheduleAll(appContext)
    }

    fun delete(alarm: AlarmEntity) = viewModelScope.launch {
        repository.delete(alarm)
        AlarmScheduler.cancel(appContext, alarm.id, includeSnooze = true)
    }

    fun setEnabled(alarm: AlarmEntity, enabled: Boolean) = viewModelScope.launch {
        // Kullanıcı alarmı kapattıysa ertelenmiş çalma da iptal olmalı
        if (!enabled) AlarmScheduler.cancel(appContext, alarm.id, includeSnooze = true)
        save(alarm.copy(enabled = enabled)).join()
    }
}
