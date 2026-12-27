package com.albay.alarm.data

import kotlinx.serialization.Serializable
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale

enum class PrayerMethod(val apiId: String) {
    DIYANET("13"),
    UMM_AL_QURA("4"),
    MWL("3"),
    ISNA("2"),
    EGYPT("5"),
    KARACHI("1"),
    UOIF("12"),
    GULF("8"),
    RUSSIA("14"),
    MOONSIGHTING("15"),
    JAKIM("17"),
    KEMENAG("20"),
    ;

    companion object {
        fun fromApiId(id: String?): PrayerMethod = entries.firstOrNull { it.apiId == id } ?: DIYANET
    }
}

enum class AsrSchool(val apiId: String) {
    STANDARD("0"), // Şafii, Maliki, Hanbeli (Diyanet varsayılanı)
    HANAFI("1"),
    ;

    companion object {
        fun fromApiId(id: String?): AsrSchool = entries.firstOrNull { it.apiId == id } ?: STANDARD
    }
}

data class PrayerConfig(
    val method: PrayerMethod = PrayerMethod.DIYANET,
    val school: AsrSchool = AsrSchool.STANDARD,
)

/** Kullanıcının seçtiği konum: ya şehir+ülke ya da GPS koordinatı. */
@Serializable
data class UserLocation(
    val city: String? = null,
    val country: String? = null,
    val lat: Double? = null,
    val lon: Double? = null,
    val displayName: String? = null,
) {
    val isGps: Boolean get() = lat != null && lon != null

    /** Önbelleğin konum, muvakkit ve ikindi hesabıyla birebir eşleşmesi için anahtar. */
    fun cacheKey(config: PrayerConfig = PrayerConfig()): String = if (isGps) {
        "gps:${"%.3f".format(Locale.US, lat)}:${"%.3f".format(Locale.US, lon)}|m:${config.method.apiId}|s:${config.school.apiId}"
    } else {
        "city:${city.orEmpty().trim().lowercase(Locale.ROOT)}:${country.orEmpty().trim().lowercase(Locale.ROOT)}|m:${config.method.apiId}|s:${config.school.apiId}"
    }

    fun formattedLabel(): String = displayName?.takeIf { it.isNotBlank() }
        ?: if (country.isNullOrBlank()) city.orEmpty() else "$city, $country"
}

/** Bir güne ait vakitler, "HH:mm" biçiminde. [date] = yyyy-MM-dd (önbellek tazeliği için). */
@Serializable
data class PrayerTimes(
    val date: String,
    val fajr: String,
    val sunrise: String = "",
    val dhuhr: String,
    val asr: String,
    val maghrib: String,
    val isha: String,
) {
    fun of(prayer: Prayer): String = when (prayer) {
        Prayer.FAJR -> fajr
        Prayer.SUNRISE -> sunrise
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

fun formatIsoDate(calendar: Calendar): String =
    SimpleDateFormat("yyyy-MM-dd", Locale.US).format(calendar.time)

fun todayIsoDate(): String = formatIsoDate(Calendar.getInstance())

fun isoDateAfter(days: Int, base: Calendar = Calendar.getInstance()): String =
    (base.clone() as Calendar).apply { add(Calendar.DAY_OF_MONTH, days) }.let(::formatIsoDate)
