package com.rs485npk.domain.repository

import com.rs485npk.domain.model.*
import kotlinx.coroutines.flow.Flow

interface NPKRepository {
    fun getSensorProfiles(): Flow<List<SensorProfile>>
    suspend fun getSensorProfile(id: String): SensorProfile?
    suspend fun saveSensorProfile(profile: SensorProfile)
    suspend fun deleteSensorProfile(id: String)
    suspend fun saveReading(reading: SensorReading)
    fun getReadings(sensorId: String? = null): Flow<List<SensorReading>>
    fun getReadingsByDateRange(sensorId: String?, startTime: Long, endTime: Long): Flow<List<SensorReading>>
    suspend fun deleteReadings(readingIds: List<Long>)
    suspend fun clearAllReadings()
    suspend fun exportConfig(): String
    suspend fun importConfig(json: String): Boolean
    fun getSerialSettings(): Flow<SerialSettings>
    suspend fun saveSerialSettings(settings: SerialSettings)
    fun getPollingMode(): Flow<PollingMode>
    suspend fun savePollingMode(mode: PollingMode)
    fun getTheme(): Flow<ThemeType>
    suspend fun saveTheme(theme: ThemeType)
    fun getAppSettings(): Flow<AppSettings>
    suspend fun saveAppSettings(settings: AppSettings)
}
