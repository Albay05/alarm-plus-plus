package com.albay.alarm.data

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.PrimaryKey

enum class AlarmType { FIXED, PRAYER }

enum class Prayer { FAJR, SUNRISE, DHUHR, ASR, MAGHRIB, ISHA }

enum class AudioRoute { DEFAULT, HEADPHONES_ONLY }

enum class HeadphoneFallback { SPEAKER, VIBRATE_ONLY, SILENT_NOTIFICATION }

/**
 * Tek tablo, iki tür alarm:
 * - FIXED: [hour]:[minute] saatinde çalar.
 * - PRAYER: [prayer] vaktinden [offsetMinutes] dakika sonra çalar (negatif = önce).
 * [repeatDays]: bit maskesi, bit 0 = Pazartesi ... bit 6 = Pazar. 0 = tekrar yok.
 * [skippedDate]: tekrar eden alarmın bir sonraki atlanacak çalma tarihi (YYYY-MM-DD).
 */
@Entity(tableName = "alarms")
data class AlarmEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val label: String = "",
    val enabled: Boolean = true,
    val type: AlarmType = AlarmType.FIXED,
    val hour: Int = 7,
    val minute: Int = 0,
    val prayer: Prayer = Prayer.FAJR,
    val offsetMinutes: Int = 0,
    val repeatDays: Int = 0,
    @ColumnInfo(defaultValue = "'DEFAULT'") val audioRoute: AudioRoute = AudioRoute.DEFAULT,
    @ColumnInfo(defaultValue = "'SPEAKER'") val headphoneFallback: HeadphoneFallback = HeadphoneFallback.SPEAKER,
    val soundUri: String? = null,
    @ColumnInfo(defaultValue = "''") val soundName: String = "",
    @ColumnInfo(defaultValue = "1") val vibrate: Boolean = true,
    @ColumnInfo(defaultValue = "10") val snoozeMinutes: Int = 10,
    @ColumnInfo(defaultValue = "80") val volumePercent: Int = 80,
    @ColumnInfo(defaultValue = "1") val snoozeEnabled: Boolean = true,
    @ColumnInfo(defaultValue = "0") val dismissPatternEnabled: Boolean = false,
    @ColumnInfo(defaultValue = "''") val dismissPattern: String = "",
    val skippedDate: String? = null,
)
