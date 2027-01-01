package com.albay.alarm.data

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(
    entities = [AlarmEntity::class, PrayerTimesEntity::class],
    version = 6,
    exportSchema = false,
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun alarmDao(): AlarmDao
    abstract fun prayerTimesDao(): PrayerTimesDao

    companion object {
        @Volatile private var instance: AppDatabase? = null

        private val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `prayer_times_cache` (
                        `date` TEXT NOT NULL,
                        `cacheKey` TEXT NOT NULL,
                        `fajr` TEXT NOT NULL,
                        `dhuhr` TEXT NOT NULL,
                        `asr` TEXT NOT NULL,
                        `maghrib` TEXT NOT NULL,
                        `isha` TEXT NOT NULL,
                        PRIMARY KEY(`date`)
                    )
                    """.trimIndent()
                )
            }
        }

        private val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "ALTER TABLE `prayer_times_cache` ADD COLUMN `sunrise` TEXT NOT NULL DEFAULT ''"
                )
                db.execSQL("DELETE FROM `prayer_times_cache`")
            }
        }

        private val MIGRATION_3_4 = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE `alarms` ADD COLUMN `audioRoute` TEXT NOT NULL DEFAULT 'DEFAULT'")
                db.execSQL("ALTER TABLE `alarms` ADD COLUMN `headphoneFallback` TEXT NOT NULL DEFAULT 'SPEAKER'")
                db.execSQL("ALTER TABLE `alarms` ADD COLUMN `soundUri` TEXT")
                db.execSQL("ALTER TABLE `alarms` ADD COLUMN `soundName` TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE `alarms` ADD COLUMN `vibrate` INTEGER NOT NULL DEFAULT 1")
                db.execSQL("ALTER TABLE `alarms` ADD COLUMN `snoozeMinutes` INTEGER NOT NULL DEFAULT 10")
                db.execSQL("ALTER TABLE `alarms` ADD COLUMN `volumePercent` INTEGER NOT NULL DEFAULT 80")
            }
        }

        private val MIGRATION_4_5 = object : Migration(4, 5) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE `alarms` ADD COLUMN `snoozeEnabled` INTEGER NOT NULL DEFAULT 1")
                db.execSQL("ALTER TABLE `alarms` ADD COLUMN `dismissPatternEnabled` INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE `alarms` ADD COLUMN `dismissPattern` TEXT NOT NULL DEFAULT ''")
            }
        }

        private val MIGRATION_5_6 = object : Migration(5, 6) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE `alarms` ADD COLUMN `skippedDate` TEXT")
            }
        }

        fun get(context: Context): AppDatabase = instance ?: synchronized(this) {
            instance ?: Room.databaseBuilder(
                context.applicationContext,
                AppDatabase::class.java,
                "alarm.db",
            )
                .addMigrations(
                    MIGRATION_1_2,
                    MIGRATION_2_3,
                    MIGRATION_3_4,
                    MIGRATION_4_5,
                    MIGRATION_5_6,
                )
                .build()
                .also { instance = it }
        }
    }
}
