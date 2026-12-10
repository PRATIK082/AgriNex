package com.rs485npk.data.local.dao

import androidx.room.*
import com.rs485npk.data.local.entity.SensorProfileEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface SensorProfileDao {
    @Query("SELECT * FROM sensor_profiles ORDER BY createdAt DESC")
    fun getAllProfiles(): Flow<List<SensorProfileEntity>>

    @Query("SELECT * FROM sensor_profiles WHERE id = :id")
    suspend fun getProfileById(id: String): SensorProfileEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertProfile(profile: SensorProfileEntity)

    @Delete
    suspend fun deleteProfile(profile: SensorProfileEntity)

    @Query("DELETE FROM sensor_profiles WHERE id = :id")
    suspend fun deleteProfileById(id: String)

    @Query("DELETE FROM sensor_profiles")
    suspend fun deleteAllProfiles()
}
