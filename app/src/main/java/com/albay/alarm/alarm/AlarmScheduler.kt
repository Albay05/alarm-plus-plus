package com.albay.alarm.alarm

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import android.util.Log
import com.albay.alarm.MainActivity
import com.albay.alarm.R
import com.albay.alarm.data.AladhanApi
import com.albay.alarm.data.AlarmEntity
import com.albay.alarm.data.AlarmType
import com.albay.alarm.data.AppDatabase
import com.albay.alarm.data.LocationNotFoundException
import com.albay.alarm.data.Prayer
import com.albay.alarm.data.PrayerTimes
import com.albay.alarm.data.SettingsRepository
import com.albay.alarm.data.formatIsoDate
import com.albay.alarm.data.isoDateAfter
import com.albay.alarm.data.toEntity
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.util.Calendar

fun Prayer.nameRes(): Int = when (this) {
    Prayer.FAJR -> R.string.prayer_fajr
    Prayer.SUNRISE -> R.string.prayer_sunrise
    Prayer.DHUHR -> R.string.prayer_dhuhr
    Prayer.ASR -> R.string.prayer_asr
    Prayer.MAGHRIB -> R.string.prayer_maghrib
    Prayer.ISHA -> R.string.prayer_isha
}

/** Bildirimde/çalma ekranında görünen başlık: "07:30" ya da "Akşam − 15 dk". */
fun alarmTitleText(context: Context, alarm: AlarmEntity): String = when (alarm.type) {
    AlarmType.FIXED -> "%02d:%02d".format(alarm.hour, alarm.minute)
    AlarmType.PRAYER -> {
        val name = context.getString(alarm.prayer.nameRes())
        when {
            alarm.offsetMinutes < 0 -> context.getString(R.string.prayer_title_before, name, -alarm.offsetMinutes)
            alarm.offsetMinutes > 0 -> context.getString(R.string.prayer_title_after, name, alarm.offsetMinutes)
            else -> name
        }
    }
}

/**
 * Alarmları AlarmManager'a kurar. setAlarmClock Doze modunda bile tam zamanında çalar;
 * Android 13+ sürümünde USE_EXACT_ALARM otomatik verilir, Android 12'de SCHEDULE_EXACT_ALARM
 * kullanıcı tarafından geri alınırsa SecurityException yakalanır.
 * Her alarm için sadece SIRADAKİ çalma kurulur; çalınca [AlarmReceiver] bir sonrakini kurar.
 */
object AlarmScheduler {
    const val ACTION_RING = "com.albay.alarm.RING"
    const val EXTRA_ID = "alarm_id"
    const val EXTRA_TITLE = "alarm_title"
    const val EXTRA_LABEL = "alarm_label"
    const val EXTRA_SNOOZE = "alarm_snooze"
    const val MIN_OFFSET_MINUTES = -180
    const val MAX_OFFSET_MINUTES = 180
    private const val SNOOZE_REQUEST_BASE = 1_000_000_000
    private const val LOOKAHEAD_DAYS = 8
    private const val TAG = "AlarmScheduler"

    private val mutex = Mutex()

    fun canScheduleExactAlarms(context: Context): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return true
        return context.getSystemService(AlarmManager::class.java)?.canScheduleExactAlarms() ?: true
    }

    fun resolveCachedTimes(
        iso: String,
        cachedMap: Map<String, PrayerTimes>,
        cachedToday: PrayerTimes?,
    ): PrayerTimes? {
        cachedMap[iso]?.let { return it }
        if (cachedToday?.date == iso) return cachedToday
        return cachedMap.keys.filter { it <= iso }.maxOrNull()?.let { cachedMap[it] }
            ?: cachedMap.values.firstOrNull()
            ?: cachedToday
    }

    /**
     * Tüm alarmları veritabanından okuyup yeniden kurar.
     * BroadcastReceiver'lar ANR riskini önlemek için [allowNetwork] = false kullanmalıdır;
     * eksik vakitler varsa WorkManager tek seferlik senkronizasyonla doldurur.
     */
    suspend fun rescheduleAll(
        context: Context,
        allowNetwork: Boolean = false,
        triggerSyncIfMissing: Boolean = true,
    ) {
        val app = context.applicationContext
        var needsNetworkSync = false

        mutex.withLock {
            val db = AppDatabase.get(app)
            val alarms = db.alarmDao().getAll()
            val prayerDao = db.prayerTimesDao()
            val settings = SettingsRepository(app)
            val location = settings.location.first()
            val config = settings.config.first()
            val cachedToday = settings.times.first()
            val cacheKey = location?.cacheKey(config)

            val baseDay = Calendar.getInstance()
            val startIso = formatIsoDate(baseDay)
            val endIso = isoDateAfter(LOOKAHEAD_DAYS, baseDay)
            val cachedMap = if (cacheKey != null) {
                prayerDao.getRange(cacheKey, startIso, endIso)
                    .associate { it.date to it.toPrayerTimes() }
                    .toMutableMap()
            } else {
                HashMap()
            }
            var offline = false

            suspend fun timesFor(day: Calendar): PrayerTimes? {
                val iso = formatIsoDate(day)
                cachedMap[iso]?.takeIf { it.sunrise.isNotBlank() }?.let { return it }

                if (allowNetwork && location != null && cacheKey != null && !offline) {
                    try {
                        val monthDays = AladhanApi.fetchMonth(
                            location,
                            day.get(Calendar.YEAR),
                            day.get(Calendar.MONTH) + 1,
                            config,
                        )
                        val upcoming = monthDays.filter { it.date >= startIso }
                        prayerDao.upsertAll(upcoming.map { it.toEntity(cacheKey) })
                        upcoming.forEach { cachedMap[it.date] = it }
                        cachedMap[startIso]?.let { settings.saveTimes(it) }
                        cachedMap[iso]?.let { return it }
                    } catch (e: Exception) {
                        offline = true
                        Log.w(TAG, "Vakit alınamadı ($iso), önbellek kullanılacak", e)
                    }
                }

                if (location != null) needsNetworkSync = true
                return resolveCachedTimes(iso, cachedMap, cachedToday)
            }

            val now = System.currentTimeMillis()
            for (alarm in alarms) {
                if (!alarm.enabled) {
                    cancel(app, alarm.id)
                    continue
                }
                val at = nextTrigger(alarm, now, ::timesFor)
                if (at == null) {
                    cancel(app, alarm.id)
                } else {
                    setClock(app, at, ringPendingIntent(app, alarm, snooze = false))
                }
            }
        }

        if (needsNetworkSync && triggerSyncIfMissing) {
            RescheduleWorker.enqueueOneShot(app)
        }
    }

    /**
     * WorkManager tarafından çağrılır: önümüzdeki [LOOKAHEAD_DAYS] günü kapsayan
     * ayları tek istekle indirip Room önbelleğine yazar.
     * Geçici ağ hatasında false döner (yeniden denenebilir).
     */
    suspend fun syncPrayerCache(context: Context): Boolean = mutex.withLock {
        val app = context.applicationContext
        val settings = SettingsRepository(app)
        val location = settings.location.first() ?: return true
        val config = settings.config.first()
        val prayerDao = AppDatabase.get(app).prayerTimesDao()
        val cacheKey = location.cacheKey(config)
        val baseDay = Calendar.getInstance()
        val today = formatIsoDate(baseDay)
        val endIso = isoDateAfter(LOOKAHEAD_DAYS, baseDay)

        prayerDao.deleteBefore(today)
        prayerDao.deleteOtherKeys(cacheKey)

        val existingDates = prayerDao.getRange(cacheKey, today, endIso)
            .filter { it.sunrise.isNotBlank() }
            .map { it.date }
            .toSet()

        val monthsToFetch = (0..LOOKAHEAD_DAYS)
            .map { offset ->
                val cal = (baseDay.clone() as Calendar).apply { add(Calendar.DAY_OF_MONTH, offset) }
                Triple(cal.get(Calendar.YEAR), cal.get(Calendar.MONTH) + 1, formatIsoDate(cal))
            }
            .filter { it.third !in existingDates }
            .map { it.first to it.second }
            .distinct()

        var allSucceeded = true
        var todayTimes: PrayerTimes? = null

        for ((year, month) in monthsToFetch) {
            try {
                val monthDays = AladhanApi.fetchMonth(location, year, month, config)
                    .filter { it.date >= today }
                prayerDao.upsertAll(monthDays.map { it.toEntity(cacheKey) })
                monthDays.firstOrNull { it.date == today }?.let { todayTimes = it }
            } catch (e: LocationNotFoundException) {
                Log.w(TAG, "Konum bulunamadı: $year-$month", e)
                allSucceeded = true
                break
            } catch (e: Exception) {
                Log.w(TAG, "Aylık vakit önbelleği güncellenemedi: $year-$month", e)
                allSucceeded = false
                break
            }
        }

        val latestToday = todayTimes ?: prayerDao.get(today, cacheKey)?.toPrayerTimes()
        if (latestToday != null) {
            settings.saveTimes(latestToday)
        }
        return allSucceeded
    }

    fun cancel(context: Context, alarmId: Long, includeSnooze: Boolean = false) {
        val app = context.applicationContext
        val am = app.getSystemService(AlarmManager::class.java)
        existingPendingFor(app, alarmId, snooze = false)?.let {
            am.cancel(it)
            it.cancel()
        }
        if (includeSnooze) {
            existingPendingFor(app, alarmId, snooze = true)?.let {
                am.cancel(it)
                it.cancel()
            }
        }
    }

    fun snooze(context: Context, alarmId: Long, title: String, label: String, minutes: Int) {
        val app = context.applicationContext
        val at = System.currentTimeMillis() + minutes * 60_000L
        setClock(app, at, pendingFor(app, alarmId, title, label, snooze = true))
    }

    private fun setClock(app: Context, at: Long, operation: PendingIntent) {
        val show = PendingIntent.getActivity(
            app, 0, Intent(app, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE,
        )
        try {
            app.getSystemService(AlarmManager::class.java)
                .setAlarmClock(AlarmManager.AlarmClockInfo(at, show), operation)
        } catch (e: SecurityException) {
            Log.e(TAG, "Alarm kurulamadı: izin yok", e)
        }
    }

    private fun ringPendingIntent(app: Context, alarm: AlarmEntity, snooze: Boolean) =
        pendingFor(app, alarm.id, alarmTitleText(app, alarm), alarm.label, snooze)

    private fun requestCodeFor(id: Long, snooze: Boolean): Int =
        if (snooze) SNOOZE_REQUEST_BASE + id.toInt() else id.toInt()

    private fun existingPendingFor(app: Context, id: Long, snooze: Boolean): PendingIntent? =
        PendingIntent.getBroadcast(
            app,
            requestCodeFor(id, snooze),
            Intent(app, AlarmReceiver::class.java).setAction(ACTION_RING),
            PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE,
        )

    private fun pendingFor(
        app: Context,
        id: Long,
        title: String,
        label: String,
        snooze: Boolean,
    ): PendingIntent {
        val intent = Intent(app, AlarmReceiver::class.java)
            .setAction(ACTION_RING)
            .putExtra(EXTRA_ID, id)
            .putExtra(EXTRA_TITLE, title)
            .putExtra(EXTRA_LABEL, label)
            .putExtra(EXTRA_SNOOZE, snooze)
        return PendingIntent.getBroadcast(
            app,
            requestCodeFor(id, snooze),
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }

    /**
     * [now]'dan sonraki ilk çalma anı (ms) ya da bulunamazsa null.
     * repeatDays == 0: tekrar yok → bugün/yarın ilk uygun an; aksi halde seçili günlerden ilki.
     */
    internal suspend fun nextTrigger(
        alarm: AlarmEntity,
        now: Long,
        timesFor: suspend (Calendar) -> PrayerTimes?,
    ): Long? {
        for (offset in 0..LOOKAHEAD_DAYS) {
            val day = Calendar.getInstance().apply {
                timeInMillis = now
                set(Calendar.HOUR_OF_DAY, 0)
                set(Calendar.MINUTE, 0)
                set(Calendar.SECOND, 0)
                set(Calendar.MILLISECOND, 0)
                add(Calendar.DAY_OF_MONTH, offset)
            }
            if (alarm.repeatDays != 0) {
                val bit = (day.get(Calendar.DAY_OF_WEEK) + 5) % 7 // Pazartesi=0 ... Pazar=6
                if (alarm.repeatDays and (1 shl bit) == 0) continue
            }
            val minutes = when (alarm.type) {
                AlarmType.FIXED -> alarm.hour * 60 + alarm.minute
                AlarmType.PRAYER -> {
                    val times = timesFor(day) ?: return null
                    val parts = times.of(alarm.prayer).split(":").mapNotNull { it.toIntOrNull() }
                    if (parts.size != 2) return null
                    parts[0] * 60 + parts[1] + alarm.offsetMinutes
                }
            }
            val at = (day.clone() as Calendar).apply { add(Calendar.MINUTE, minutes) }.timeInMillis
            if (at > now) return at
        }
        return null
    }
}
