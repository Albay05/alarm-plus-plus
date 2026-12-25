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
        val id = intent.getLongExtra(AlarmScheduler.EXTRA_ID, -1)
        val title = intent.getStringExtra(AlarmScheduler.EXTRA_TITLE).orEmpty()
        val label = intent.getStringExtra(AlarmScheduler.EXTRA_LABEL).orEmpty()
        val snooze = intent.getBooleanExtra(AlarmScheduler.EXTRA_SNOOZE, false)

        // Önce ses/ekran: bu en kritik kısım, ağ/veritabanı beklemeden hemen başlar
        ContextCompat.startForegroundService(context, AlarmService.ringIntent(context, id, title, label))

        if (snooze) return // ertelenen alarm zaten işlenmişti
        val pending = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                // Tek seferlik alarm çaldıktan sonra kapanır; tekrarlılar için rescheduleAll sıradakini kurar
                val dao = AppDatabase.get(context).alarmDao()
                dao.getAll().firstOrNull { it.id == id && it.repeatDays == 0 }
                    ?.let { dao.upsert(it.copy(enabled = false)) }
                AlarmScheduler.rescheduleAll(context)
            } finally {
                pending.finish()
            }
        }
    }
}
