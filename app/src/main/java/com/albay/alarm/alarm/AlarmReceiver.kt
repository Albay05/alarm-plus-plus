package com.albay.alarm.alarm

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.core.content.ContextCompat
import com.albay.alarm.data.AppDatabase
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/** Alarm vakti gelince AlarmManager bunu tetikler: çalmayı başlatır, sonraki alarmı kurar. */
class AlarmReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != AlarmScheduler.ACTION_RING) return

        val id = intent.getLongExtra(AlarmScheduler.EXTRA_ID, -1L)
        val title = intent.getStringExtra(AlarmScheduler.EXTRA_TITLE).orEmpty()
        val label = intent.getStringExtra(AlarmScheduler.EXTRA_LABEL).orEmpty()
        val snooze = intent.getBooleanExtra(AlarmScheduler.EXTRA_SNOOZE, false)

        // Önce ses/ekran: bu en kritik kısım, veritabanı beklemeden hemen başlar
        ContextCompat.startForegroundService(context, AlarmService.ringIntent(context, id, title, label))

        if (snooze) return // ertelenen alarm zaten işlenmişti
        val pending = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                if (id != -1L) {
                    AppDatabase.get(context).alarmDao().disableIfOneShot(id)
                }
                AlarmScheduler.rescheduleAll(context, allowNetwork = false)
            } finally {
                pending.finish()
            }
        }
    }
}
