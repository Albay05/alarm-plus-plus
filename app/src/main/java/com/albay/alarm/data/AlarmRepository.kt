package com.albay.alarm.data

import kotlinx.coroutines.flow.Flow

class AlarmRepository(private val dao: AlarmDao) {
    val alarms: Flow<List<AlarmEntity>> = dao.observeAll()

    suspend fun save(alarm: AlarmEntity) {
        dao.upsert(alarm)
    }

    suspend fun delete(alarm: AlarmEntity) = dao.delete(alarm)
}
