package com.rs485npk.data.local.dao

import androidx.room.*
import com.rs485npk.data.local.entity.SensorReadingEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface SensorReadingDao {
    @Query("SELECT * FROM sensor_readings ORDER BY timestamp DESC")
    fun getAllReadings(): Flow<List<SensorReadingEntity>>

    @Query("SELECT * FROM sensor_readings WHERE sensorId = :sensorId ORDER BY timestamp DESC")
    fun getReadingsBySensorId(sensorId: String): Flow<List<SensorReadingEntity>>

    @Query("SELECT * FROM sensor_readings WHERE sensorId = :sensorId AND timestamp BETWEEN :startTime AND :endTime ORDER BY timestamp DESC")
    fun getReadingsByDateRange(sensorId: String?, startTime: Long, endTime: Long): Flow<List<SensorReadingEntity>>

    @Query("SELECT * FROM sensor_readings WHERE timestamp BETWEEN :startTime AND :endTime ORDER BY timestamp DESC")
    fun getReadingsByDateRangeAll(startTime: Long, endTime: Long): Flow<List<SensorReadingEntity>>

    @Insert
    suspend fun insertReading(reading: SensorReadingEntity): Long

    @Delete
    suspend fun deleteReading(reading: SensorReadingEntity)

    @Query("DELETE FROM sensor_readings WHERE id IN (:ids)")
    suspend fun deleteReadingsByIds(ids: List<Long>)

    @Query("DELETE FROM sensor_readings")
    suspend fun deleteAllReadings()

    @Query("DELETE FROM sensor_readings WHERE sensorId = :sensorId")
    suspend fun deleteReadingsBySensorId(sensorId: String)
}
