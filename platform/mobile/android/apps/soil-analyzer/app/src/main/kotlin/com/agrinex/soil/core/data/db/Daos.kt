package com.agrinex.soil.core.data.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import kotlinx.coroutines.flow.Flow

@Dao
interface DeviceDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(device: DeviceEntity)

    @Query("SELECT * FROM devices WHERE deviceId = :deviceId")
    suspend fun get(deviceId: String): DeviceEntity?

    @Query("SELECT * FROM devices ORDER BY deviceId")
    fun observeAll(): Flow<List<DeviceEntity>>
}

@Dao
interface SampleDao {
    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insert(sample: SampleEntity)

    @Query("SELECT * FROM samples WHERE sampleId = :sampleId")
    suspend fun get(sampleId: String): SampleEntity?

    @Query("SELECT * FROM samples WHERE sampleId = :sampleId")
    fun observe(sampleId: String): Flow<SampleEntity?>

    @Transaction
    @Query("SELECT * FROM samples ORDER BY collectedAtUtc DESC, sampleId DESC")
    fun observeAllWithScans(): Flow<List<SampleWithScans>>

    @Transaction
    @Query("SELECT * FROM samples WHERE sampleId = :sampleId")
    fun observeWithScans(sampleId: String): Flow<SampleWithScans?>

    @Query("SELECT COUNT(*) FROM samples WHERE sampleId LIKE :prefix || '%'")
    suspend fun countWithPrefix(prefix: String): Int

    @Query("SELECT * FROM samples WHERE createdAtUtc < :cutoffUtc")
    suspend fun olderThan(cutoffUtc: String): List<SampleEntity>

    @Query("DELETE FROM samples WHERE createdAtUtc < :cutoffUtc")
    suspend fun deleteOlderThan(cutoffUtc: String): Int
}

@Dao
interface ScanDao {
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertScan(scan: ScanEntity): Long

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertChannels(channels: List<ChannelEntity>)

    @Query("SELECT * FROM scans WHERE scanId = :scanId")
    suspend fun getScanEntity(scanId: String): ScanEntity?

    @Transaction
    @Query("SELECT * FROM scans WHERE scanId = :scanId")
    suspend fun getScan(scanId: String): ScanWithChannels?

    @Transaction
    @Query("SELECT * FROM scans WHERE scanId = :scanId")
    fun observeScan(scanId: String): Flow<ScanWithChannels?>

    @Transaction
    @Query("SELECT * FROM scans WHERE sampleId = :sampleId ORDER BY sequence ASC")
    fun observeForSample(sampleId: String): Flow<List<ScanWithChannels>>

    @Transaction
    @Query("SELECT * FROM scans WHERE sampleId = :sampleId ORDER BY sequence ASC")
    suspend fun getForSample(sampleId: String): List<ScanWithChannels>

    @Transaction
    @Query("SELECT * FROM scans WHERE sampleId = :sampleId AND state = 'complete' ORDER BY sequence DESC LIMIT 1")
    suspend fun latestComplete(sampleId: String): ScanWithChannels?

    @Query("SELECT COUNT(*) FROM scans WHERE sampleId = :sampleId")
    suspend fun countForSample(sampleId: String): Int

    @Query("SELECT COUNT(*) FROM scans WHERE state = 'complete'")
    fun observeCompleteCount(): Flow<Int>

    @Query(
        "SELECT rawJsonPath FROM scans WHERE sampleId IN " +
            "(SELECT sampleId FROM samples WHERE createdAtUtc < :cutoffUtc) " +
            "AND rawJsonPath IS NOT NULL",
    )
    suspend fun rawPathsOlderThan(cutoffUtc: String): List<String>
}

@Dao
interface ParameterRecordDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(records: List<ParameterRecordEntity>)

    @Query("DELETE FROM parameter_records WHERE sampleId = :sampleId AND scanId = :scanId")
    suspend fun deleteForScan(sampleId: String, scanId: String?)

    @Query(
        "SELECT * FROM parameter_records WHERE sampleId = :sampleId " +
            "ORDER BY category, parameterId",
    )
    fun observeForSample(sampleId: String): Flow<List<ParameterRecordEntity>>

    @Query(
        "SELECT * FROM parameter_records WHERE sampleId = :sampleId " +
            "ORDER BY category, parameterId",
    )
    suspend fun getForSample(sampleId: String): List<ParameterRecordEntity>
}

@Dao
interface LabResultDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(result: LabResultEntity)

    @Query("SELECT * FROM lab_results WHERE sampleId = :sampleId ORDER BY parameterId, reportedAtUtc")
    suspend fun getForSample(sampleId: String): List<LabResultEntity>

    @Query("SELECT * FROM lab_results WHERE sampleId = :sampleId ORDER BY parameterId, reportedAtUtc")
    fun observeForSample(sampleId: String): Flow<List<LabResultEntity>>
}
