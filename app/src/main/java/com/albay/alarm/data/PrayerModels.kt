package com.albay.alarm.data

import kotlinx.serialization.Serializable

/** Kullanıcının seçtiği konum: ya şehir+ülke ya da GPS koordinatı. */
@Serializable
data class UserLocation(
    val city: String? = null,
    val country: String? = null,
    val lat: Double? = null,
    val lon: Double? = null,
) {
    val isGps: Boolean get() = lat != null && lon != null
}

/** Bir güne ait 5 vakit, "HH:mm" biçiminde. [date] = yyyy-MM-dd (önbellek tazeliği için). */
@Serializable
data class PrayerTimes(
    val date: String,
    val fajr: String,
    val dhuhr: String,
    val asr: String,
    val maghrib: String,
    val isha: String,
) {
    fun of(prayer: Prayer): String = when (prayer) {
        Prayer.FAJR -> fajr
        Prayer.DHUHR -> dhuhr
        Prayer.ASR -> asr
        Prayer.MAGHRIB -> maghrib
        Prayer.ISHA -> isha
    }

    /** Vakit + offset dakika, "HH:mm" olarak (gece yarısını aşarsa 24 saate sarar). */
    fun alarmTime(prayer: Prayer, offsetMinutes: Int): String? {
        val (h, m) = of(prayer).split(":").mapNotNull { it.toIntOrNull() }.takeIf { it.size == 2 }
            ?: return null
        val total = Math.floorMod(h * 60 + m + offsetMinutes, 24 * 60)
        return "%02d:%02d".format(total / 60, total % 60)
    }
}
