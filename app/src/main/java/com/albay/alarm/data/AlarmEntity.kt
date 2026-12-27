package com.albay.alarm.data

import androidx.room.Entity
import androidx.room.PrimaryKey

enum class AlarmType { FIXED, PRAYER }

enum class Prayer { FAJR, SUNRISE, DHUHR, ASR, MAGHRIB, ISHA }

/**
 * Tek tablo, iki tür alarm:
 * - FIXED: [hour]:[minute] saatinde çalar.
 * - PRAYER: [prayer] vaktinden [offsetMinutes] dakika sonra çalar (negatif = önce).
 * [repeatDays]: bit maskesi, bit 0 = Pazartesi ... bit 6 = Pazar. 0 = tekrar yok.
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
)
