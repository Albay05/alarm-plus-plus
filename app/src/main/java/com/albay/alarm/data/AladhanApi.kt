package com.albay.alarm.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.IOException
import java.util.Locale
import java.util.concurrent.TimeUnit

/** Şehir/ülke Aladhan tarafından bulunamadı (HTTP 400/404 veya boş yanıt). */
class LocationNotFoundException : IOException("location not found")

object AladhanApi {
    private val client = OkHttpClient.Builder()
        .connectTimeout(5, TimeUnit.SECONDS)
        .readTimeout(10, TimeUnit.SECONDS)
        .callTimeout(15, TimeUnit.SECONDS)
        .build()

    private val json = Json { ignoreUnknownKeys = true }

    /** [month] = 1..12. Tek HTTP isteğiyle ilgili ayın tüm günlerini getirir. */
    suspend fun fetchMonth(
        location: UserLocation,
        year: Int,
        month: Int,
        config: PrayerConfig = PrayerConfig(),
    ): List<PrayerTimes> = withContext(Dispatchers.IO) {
        val url = if (location.isGps) {
            "https://api.aladhan.com/v1/calendar".toHttpUrl().newBuilder()
                .addPathSegment(year.toString())
                .addPathSegment(month.toString())
                .addQueryParameter("latitude", location.lat.toString())
                .addQueryParameter("longitude", location.lon.toString())
        } else {
            "https://api.aladhan.com/v1/calendarByCity".toHttpUrl().newBuilder()
                .addPathSegment(year.toString())
                .addPathSegment(month.toString())
                .addQueryParameter("city", location.city.orEmpty())
                .addQueryParameter("country", location.country.orEmpty())
        }
            .addQueryParameter("method", config.method.apiId)
            .addQueryParameter("school", config.school.apiId)
            .build()

        client.newCall(Request.Builder().url(url).build()).execute().use { response ->
            if (response.code == 400 || response.code == 404) throw LocationNotFoundException()
            if (!response.isSuccessful) throw IOException("HTTP ${response.code}")
            val body = response.body.string()
            val root = try {
                json.parseToJsonElement(body).jsonObject
            } catch (e: Exception) {
                throw IOException("Beklenmeyen yanıt", e)
            }
            val code = root["code"]?.jsonPrimitive?.intOrNull
            if (code == 400 || code == 404) throw LocationNotFoundException()
            val items = root["data"]?.jsonArray ?: throw IOException("data dizisi yok")
            if (items.isEmpty()) throw LocationNotFoundException()

            items.map { element ->
                val obj = element.jsonObject
                val timings = obj["timings"]?.jsonObject ?: throw IOException("timings yok")
                val rawDate = obj["date"]?.jsonObject
                    ?.get("gregorian")?.jsonObject
                    ?.get("date")?.jsonPrimitive?.content
                    ?: throw IOException("date yok")
                parsePrayerTimes(toIsoDate(rawDate), timings)
            }
        }
    }

    /** Tek bir gün için aylık isteği sarar (daha az HTTP çağrısı için tercih edilen yol [fetchMonth]). */
    suspend fun fetch(
        location: UserLocation,
        isoDate: String,
        config: PrayerConfig = PrayerConfig(),
    ): PrayerTimes {
        val parts = isoDate.split("-")
        val year = parts[0].toInt()
        val month = parts[1].toInt()
        return fetchMonth(location, year, month, config).firstOrNull { it.date == isoDate }
            ?: throw IOException("$isoDate için vakit bulunamadı")
    }

    private fun parsePrayerTimes(isoDate: String, timings: JsonObject): PrayerTimes {
        // Değerler "05:50" ya da "05:50 (+03)" gelebilir, ilk 5 karakter yeterli
        fun time(key: String) = timings[key]?.jsonPrimitive?.content?.take(5)
            ?: throw IOException("$key yok")
        return PrayerTimes(
            date = isoDate,
            fajr = time("Fajr"),
            sunrise = time("Sunrise"),
            dhuhr = time("Dhuhr"),
            asr = time("Asr"),
            maghrib = time("Maghrib"),
            isha = time("Isha"),
        )
    }

    /** "dd-MM-yyyy" -> "yyyy-MM-dd" */
    private fun toIsoDate(ddMmYyyy: String): String {
        val parts = ddMmYyyy.split("-")
        if (parts.size != 3) throw IOException("Geçersiz tarih: $ddMmYyyy")
        val d = parts[0].toInt()
        val m = parts[1].toInt()
        val y = parts[2].toInt()
        return "%04d-%02d-%02d".format(Locale.US, y, m, d)
    }
}
