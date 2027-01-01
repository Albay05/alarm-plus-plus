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
import com.albay.alarm.data.AudioRoute
import com.albay.alarm.data.HeadphoneFallback
import com.albay.alarm.data.LocationNotFoundException
import com.albay.alarm.data.Prayer
import com.albay.alarm.data.PrayerTimes
import com.albay.alarm.data.SettingsRepository
import com.albay.alarm.data.formatIsoDate
import com.albay.alarm.data.isoDateAfter
import com.albay.alarm.data.toEntity
import com.albay.alarm.ui.PatternLockHelper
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

/** Alarm tetiklenirken ve ertelenirken Intent üzerinden eksiksiz taşınan ayarlar. */
data class AlarmRingPayload(
    val id: Long = -1L,
    val title: String = "",
    val label: String = "",
    val audioRoute: AudioRoute = AudioRoute.DEFAULT,
    val headphoneFallback: HeadphoneFallback = HeadphoneFallback.SPEAKER,
    val soundUri: String? = null,
    val vibrate: Boolean = true,
    val snoozeEnabled: Boolean = true,
    val snoozeMinutes: Int = DEFAULT_SNOOZE_MINUTES,
    val volumePercent: Int = DEFAULT_VOLUME_PERCENT,
    val dismissPatternEnabled: Boolean = false,
    val dismissPattern: String = "",
) {
    val requiresPattern: Boolean
        get() = dismissPatternEnabled && PatternLockHelper.isValid(dismissPattern)

    fun writeTo(intent: Intent): Intent = intent
        .putExtra(AlarmScheduler.EXTRA_ID, id)
        .putExtra(AlarmScheduler.EXTRA_TITLE, title)
        .putExtra(AlarmScheduler.EXTRA_LABEL, label)
        .putExtra(AlarmScheduler.EXTRA_AUDIO_ROUTE, audioRoute.name)
        .putExtra(AlarmScheduler.EXTRA_FALLBACK, headphoneFallback.name)
        .putExtra(AlarmScheduler.EXTRA_SOUND_URI, soundUri)
        .putExtra(AlarmScheduler.EXTRA_VIBRATE, vibrate)
        .putExtra(AlarmScheduler.EXTRA_SNOOZE_ENABLED, snoozeEnabled)
        .putExtra(AlarmScheduler.EXTRA_SNOOZE_MINUTES, snoozeMinutes)
        .putExtra(AlarmScheduler.EXTRA_VOLUME_PERCENT, volumePercent)
        .putExtra(AlarmScheduler.EXTRA_DISMISS_PATTERN_ENABLED, dismissPatternEnabled)
        .putExtra(AlarmScheduler.EXTRA_DISMISS_PATTERN, dismissPattern)

    companion object {
        const val DEFAULT_SNOOZE_MINUTES = 10
        const val DEFAULT_VOLUME_PERCENT = 80

        fun fromAlarm(context: Context, alarm: AlarmEntity) = AlarmRingPayload(
            id = alarm.id,
            title = alarmTitleText(context, alarm),
            label = alarm.label,
            audioRoute = alarm.audioRoute,
            headphoneFallback = alarm.headphoneFallback,
            soundUri = alarm.soundUri,
            vibrate = alarm.vibrate,
            snoozeEnabled = alarm.snoozeEnabled,
            snoozeMinutes = alarm.snoozeMinutes.coerceIn(1, 60),
            volumePercent = alarm.volumePercent.coerceIn(20, 100),
            dismissPatternEnabled = alarm.dismissPatternEnabled,
            dismissPattern = alarm.dismissPattern,
        )

        fun fromIntent(intent: Intent?): AlarmRingPayload {
            if (intent == null) return AlarmRingPayload()
            val route = intent.getStringExtra(AlarmScheduler.EXTRA_AUDIO_ROUTE)
                ?.let { runCatching { AudioRoute.valueOf(it) }.getOrNull() }
                ?: AudioRoute.DEFAULT
            val fallback = intent.getStringExtra(AlarmScheduler.EXTRA_FALLBACK)
                ?.let { runCatching { HeadphoneFallback.valueOf(it) }.getOrNull() }
                ?: HeadphoneFallback.SPEAKER
            return AlarmRingPayload(
                id = intent.getLongExtra(AlarmScheduler.EXTRA_ID, -1L),
                title = intent.getStringExtra(AlarmScheduler.EXTRA_TITLE).orEmpty(),
                label = intent.getStringExtra(AlarmScheduler.EXTRA_LABEL).orEmpty(),
                audioRoute = route,
                headphoneFallback = fallback,
                soundUri = intent.getStringExtra(AlarmScheduler.EXTRA_SOUND_URI),
                vibrate = intent.getBooleanExtra(AlarmScheduler.EXTRA_VIBRATE, true),
                snoozeEnabled = intent.getBooleanExtra(AlarmScheduler.EXTRA_SNOOZE_ENABLED, true),
                snoozeMinutes = intent.getIntExtra(AlarmScheduler.EXTRA_SNOOZE_MINUTES, DEFAULT_SNOOZE_MINUTES)
                    .coerceIn(1, 60),
                volumePercent = intent.getIntExtra(AlarmScheduler.EXTRA_VOLUME_PERCENT, DEFAULT_VOLUME_PERCENT)
                    .coerceIn(20, 100),
                dismissPatternEnabled = intent.getBooleanExtra(AlarmScheduler.EXTRA_DISMISS_PATTERN_ENABLED, false),
                dismissPattern = intent.getStringExtra(AlarmScheduler.EXTRA_DISMISS_PATTERN).orEmpty(),
            )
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
    const val EXTRA_AUDIO_ROUTE = "alarm_audio_route"
    const val EXTRA_FALLBACK = "alarm_headphone_fallback"
    const val EXTRA_SOUND_URI = "alarm_sound_uri"
    const val EXTRA_VIBRATE = "alarm_vibrate"
    const val EXTRA_SNOOZE_ENABLED = "alarm_snooze_enabled"
    const val EXTRA_SNOOZE_MINUTES = "alarm_snooze_minutes"
    const val EXTRA_VOLUME_PERCENT = "alarm_volume_percent"
    const val EXTRA_DISMISS_PATTERN_ENABLED = "alarm_dismiss_pattern_enabled"
    const val EXTRA_DISMISS_PATTERN = "alarm_dismiss_pattern"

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
            val methodConfigured = settings.methodConfigured.first()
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

                if (allowNetwork && location != null && cacheKey != null && methodConfigured && !offline) {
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

                if (location != null && methodConfigured) needsNetworkSync = true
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
                    val payload = AlarmRingPayload.fromAlarm(app, alarm)
                    setClock(app, at, pendingFor(app, payload, snooze = false))
                }
            }
        }

        if (needsNetworkSync && triggerSyncIfMissing) {
            RescheduleWorker.enqueueOneShot(app)
        }
    }

    suspend fun syncPrayerCache(context: Context): Boolean = mutex.withLock {
        val app = context.applicationContext
        val settings = SettingsRepository(app)
        val location = settings.location.first() ?: return true
        if (!settings.methodConfigured.first()) return true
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

    fun snooze(context: Context, payload: AlarmRingPayload, minutes: Int = payload.snoozeMinutes) {
        val app = context.applicationContext
        val at = System.currentTimeMillis() + minutes.coerceIn(1, 60) * 60_000L
        setClock(app, at, pendingFor(app, payload, snooze = true))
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
        payload: AlarmRingPayload,
        snooze: Boolean,
    ): PendingIntent {
        val intent = Intent(app, AlarmReceiver::class.java)
            .setAction(ACTION_RING)
            .putExtra(EXTRA_SNOOZE, snooze)
        payload.writeTo(intent)
        return PendingIntent.getBroadcast(
            app,
            requestCodeFor(payload.id, snooze),
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }

    internal suspend fun nextTrigger(
        alarm: AlarmEntity,
        now: Long,
        timesFor: suspend (Calendar) -> PrayerTimes?,
    ): Long? {
        val skipped = alarm.skippedDate?.takeIf { it.isNotBlank() }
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
            val atCal = (day.clone() as Calendar).apply { add(Calendar.MINUTE, minutes) }
            val at = atCal.timeInMillis
            if (at > now) {
                if (skipped != null && formatIsoDate(atCal) == skipped) continue
                return at
            }
        }
        return null
    }
}
