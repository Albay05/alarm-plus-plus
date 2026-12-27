package com.albay.alarm.data

import androidx.room.Dao
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Entity(tableName = "prayer_times_cache")
data class PrayerTimesEntity(
    @PrimaryKey val date: String, // yyyy-MM-dd
    val cacheKey: String,
    val fajr: String,
    val sunrise: String = "",
    val dhuhr: String,
    val asr: String,
    val maghrib: String,
    val isha: String,
) {
    fun toPrayerTimes(): PrayerTimes = PrayerTimes(
        date = date,
        fajr = fajr,
        sunrise = sunrise,
        dhuhr = dhuhr,
        asr = asr,
        maghrib = maghrib,
        isha = isha,
    )
}

fun PrayerTimes.toEntity(cacheKey: String): PrayerTimesEntity = PrayerTimesEntity(
    date = date,
    cacheKey = cacheKey,
    fajr = fajr,
    sunrise = sunrise,
    dhuhr = dhuhr,
    asr = asr,
    maghrib = maghrib,
    isha = isha,
)

@Dao
interface PrayerTimesDao {
    @Query("SELECT * FROM prayer_times_cache")
    fun observeAll(): Flow<List<PrayerTimesEntity>>

    @Query("SELECT * FROM prayer_times_cache WHERE date = :date AND cacheKey = :cacheKey LIMIT 1")
    suspend fun get(date: String, cacheKey: String): PrayerTimesEntity?

    @Query("SELECT * FROM prayer_times_cache WHERE cacheKey = :cacheKey AND date BETWEEN :fromDate AND :toDate")
    suspend fun getRange(cacheKey: String, fromDate: String, toDate: String): List<PrayerTimesEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entity: PrayerTimesEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(entities: List<PrayerTimesEntity>)

    @Query("DELETE FROM prayer_times_cache WHERE date < :beforeDate")
    suspend fun deleteBefore(beforeDate: String)

    @Query("DELETE FROM prayer_times_cache WHERE cacheKey != :cacheKey")
    suspend fun deleteOtherKeys(cacheKey: String)

    @Query("DELETE FROM prayer_times_cache")
    suspend fun clearAll()
}
