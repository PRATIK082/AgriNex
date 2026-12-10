package com.rs485npk.data.repository

import com.rs485npk.data.local.PreferencesManager
import com.rs485npk.data.local.dao.SensorProfileDao
import com.rs485npk.data.local.dao.SensorReadingDao
import com.rs485npk.data.local.entity.SensorProfileEntity
import com.rs485npk.data.local.entity.SensorReadingEntity
import com.rs485npk.domain.model.*
import com.rs485npk.domain.repository.NPKRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class NPKRepositoryImpl @Inject constructor(
    private val profileDao: SensorProfileDao,
    private val readingDao: SensorReadingDao,
    private val preferencesManager: PreferencesManager
) : NPKRepository {

    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
        prettyPrint = true
    }

    override fun getSensorProfiles(): Flow<List<SensorProfile>> {
        return profileDao.getAllProfiles().map { entities ->
            entities.map { it.toDomain() }
        }
    }

    override suspend fun getSensorProfile(id: String): SensorProfile? {
        return profileDao.getProfileById(id)?.toDomain()
    }

    override suspend fun saveSensorProfile(profile: SensorProfile) {
        profileDao.insertProfile(profile.toEntity())
    }

    override suspend fun deleteSensorProfile(id: String) {
        profileDao.deleteProfileById(id)
        readingDao.deleteReadingsBySensorId(id)
    }

    override suspend fun saveReading(reading: SensorReading) {
        readingDao.insertReading(reading.toEntity())
    }

    override fun getReadings(sensorId: String?): Flow<List<SensorReading>> {
        return if (sensorId != null) {
            readingDao.getReadingsBySensorId(sensorId)
        } else {
            readingDao.getAllReadings()
        }.map { entities ->
            entities.map { it.toDomain() }
        }
    }

    override fun getReadingsByDateRange(
        sensorId: String?,
        startTime: Long,
        endTime: Long
    ): Flow<List<SensorReading>> {
        return if (sensorId != null) {
            readingDao.getReadingsByDateRange(sensorId, startTime, endTime)
        } else {
            readingDao.getReadingsByDateRangeAll(startTime, endTime)
        }.map { entities ->
            entities.map { it.toDomain() }
        }
    }

    override suspend fun deleteReadings(readingIds: List<Long>) {
        readingDao.deleteReadingsByIds(readingIds)
    }

    override suspend fun clearAllReadings() {
        readingDao.deleteAllReadings()
    }

    override suspend fun exportConfig(): String {
        val profiles = profileDao.getAllProfiles().first().map { it.toDomain() }
        val settings = preferencesManager.serialSettings.first()

        val config = SensorConfig(
            version = 1,
            sensors = profiles,
            serialSettings = settings
        )

        return json.encodeToString(config)
    }

    override suspend fun importConfig(jsonString: String): Boolean {
        return try {
            val config = json.decodeFromString<SensorConfig>(jsonString)

            profileDao.deleteAllProfiles()
            config.sensors.forEach { profile ->
                profileDao.insertProfile(profile.toEntity())
            }

            preferencesManager.saveSerialSettings(config.serialSettings)
            true
        } catch (e: Exception) {
            false
        }
    }

    override fun getSerialSettings(): Flow<SerialSettings> {
        return preferencesManager.serialSettings
    }

    override suspend fun saveSerialSettings(settings: SerialSettings) {
        preferencesManager.saveSerialSettings(settings)
    }

    override fun getPollingMode(): Flow<PollingMode> {
        return preferencesManager.pollingMode
    }

    override suspend fun savePollingMode(mode: PollingMode) {
        preferencesManager.savePollingMode(mode)
    }

    override fun getTheme(): Flow<ThemeType> {
        return preferencesManager.theme
    }

    override suspend fun saveTheme(theme: ThemeType) {
        preferencesManager.saveTheme(theme)
    }

    override fun getAppSettings(): Flow<AppSettings> {
        return preferencesManager.appSettings
    }

    override suspend fun saveAppSettings(settings: AppSettings) {
        preferencesManager.saveAppSettings(settings)
    }

    private fun SensorProfileEntity.toDomain(): SensorProfile {
        val parameters = try {
            json.decodeFromString<List<ParameterConfig>>(parametersJson)
        } catch (e: Exception) {
            DefaultParameters.toConfigList()
        }

        return SensorProfile(
            id = id,
            name = name,
            slaveId = slaveId,
            parameters = parameters,
            pollingInterval = pollingInterval,
            createdAt = createdAt,
            updatedAt = updatedAt
        )
    }

    private fun SensorProfile.toEntity(): SensorProfileEntity {
        return SensorProfileEntity(
            id = id,
            name = name,
            slaveId = slaveId,
            parametersJson = json.encodeToString(parameters),
            pollingInterval = pollingInterval,
            createdAt = createdAt,
            updatedAt = System.currentTimeMillis()
        )
    }

    private fun SensorReadingEntity.toDomain(): SensorReading {
        val values = try {
            json.decodeFromString<Map<String, Float?>>(valuesJson)
        } catch (e: Exception) {
            emptyMap()
        }

        return SensorReading(
            id = id,
            sensorId = sensorId,
            sensorName = sensorName,
            timestamp = timestamp,
            values = values
        )
    }

    private fun SensorReading.toEntity(): SensorReadingEntity {
        return SensorReadingEntity(
            id = if (id == 0L) 0 else id,
            sensorId = sensorId,
            sensorName = sensorName,
            timestamp = timestamp,
            valuesJson = json.encodeToString(values)
        )
    }
}
