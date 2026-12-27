package com.albay.alarm.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.IOException
import java.util.concurrent.TimeUnit

/** Şehir/ülke Aladhan tarafından bulunamadı (HTTP 400/404). */
class LocationNotFoundException : IOException("location not found")

object AladhanApi {
    const val METHOD = "13" // 13 = Diyanet İşleri Başkanlığı, Türkiye

    private val client = OkHttpClient.Builder()
        .connectTimeout(5, TimeUnit.SECONDS)
        .readTimeout(8, TimeUnit.SECONDS)
        .callTimeout(12, TimeUnit.SECONDS)
        .build()

    private val json = Json { ignoreUnknownKeys = true }

    /** [isoDate] = yyyy-MM-dd: o günün vakitleri istenir (alarmlar ileri tarihler için de kurulur). */
    suspend fun fetch(
        location: UserLocation,
        isoDate: String,
        method: String = METHOD,
    ): PrayerTimes = withContext(Dispatchers.IO) {
        val (y, m, d) = isoDate.split("-")
        val apiDate = "$d-$m-$y" // Aladhan: dd-MM-yyyy
        val url = if (location.isGps) {
            "https://api.aladhan.com/v1/timings".toHttpUrl().newBuilder()
                .addPathSegment(apiDate)
                .addQueryParameter("latitude", location.lat.toString())
                .addQueryParameter("longitude", location.lon.toString())
        } else {
            "https://api.aladhan.com/v1/timingsByCity".toHttpUrl().newBuilder()
                .addPathSegment(apiDate)
                .addQueryParameter("city", location.city.orEmpty())
                .addQueryParameter("country", location.country.orEmpty())
        }.addQueryParameter("method", method).build()

        client.newCall(Request.Builder().url(url).build()).execute().use { response ->
            if (response.code == 400 || response.code == 404) throw LocationNotFoundException()
            if (!response.isSuccessful) throw IOException("HTTP ${response.code}")
            val body = response.body.string()
            val timings = try {
                json.parseToJsonElement(body).jsonObject["data"]!!.jsonObject["timings"]!!.jsonObject
            } catch (e: Exception) {
                throw IOException("Beklenmeyen yanıt", e)
            }
            // Değerler "05:50" ya da "05:50 (+03)" gelebilir, ilk 5 karakter yeterli
            fun time(key: String) = timings[key]?.jsonPrimitive?.content?.take(5)
                ?: throw IOException("$key yok")
            PrayerTimes(
                date = isoDate,
                fajr = time("Fajr"),
                dhuhr = time("Dhuhr"),
                asr = time("Asr"),
                maghrib = time("Maghrib"),
                isha = time("Isha"),
            )
        }
    }
}
