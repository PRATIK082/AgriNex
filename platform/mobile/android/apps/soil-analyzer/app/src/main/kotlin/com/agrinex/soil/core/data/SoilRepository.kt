package com.agrinex.soil.core.data

import androidx.room.withTransaction
import com.agrinex.soil.core.data.db.AppDatabase
import com.agrinex.soil.core.data.db.DeviceEntity
import com.agrinex.soil.core.data.db.LabResultEntity
import com.agrinex.soil.core.data.db.ParameterRecordEntity
import com.agrinex.soil.core.data.db.SampleEntity
import com.agrinex.soil.core.data.db.SampleWithScans
import com.agrinex.soil.core.data.db.ScanWithChannels
import com.agrinex.soil.core.data.db.toChannelEntities
import com.agrinex.soil.core.data.db.toEntity
import com.agrinex.soil.core.data.db.integrityWarnings
import com.agrinex.soil.core.data.db.toProtocolRecord
import com.agrinex.soil.core.data.db.toProtocolSample
import com.agrinex.soil.core.data.db.toProtocolScan
import com.agrinex.soil.core.data.db.toProtocolLabResult
import com.agrinex.soil.core.protocol.LabResult
import com.agrinex.soil.core.protocol.ParameterRecord
import com.agrinex.soil.core.protocol.ProtocolJson
import com.agrinex.soil.core.protocol.ProtocolValidation
import com.agrinex.soil.core.protocol.ProtocolViolation
import com.agrinex.soil.core.protocol.Sample
import com.agrinex.soil.core.protocol.Scan
import com.agrinex.soil.core.protocol.ScanEnvelope
import com.agrinex.soil.core.protocol.ScanState
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.format.DateTimeParseException
import kotlinx.coroutines.flow.Flow

data class StoredScan(
    val scan: Scan,
    val sampleId: String?,
    val integrityWarnings: List<String>,
    val rawJsonPath: String?,
)

data class SaveScanOutcome(
    val newlyStored: Boolean,
    val rawJsonSha256: String,
)

class SoilRepository(
    private val db: AppDatabase,
    private val rawStore: RawScanStore,
) {
    fun observeSamples(): Flow<List<SampleWithScans>> = db.sampleDao().observeAllWithScans()

    fun observeSample(sampleId: String): Flow<SampleEntity?> = db.sampleDao().observe(sampleId)

    fun observeSampleWithScans(sampleId: String): Flow<SampleWithScans?> =
        db.sampleDao().observeWithScans(sampleId)

    fun observeScans(sampleId: String): Flow<List<ScanWithChannels>> =
        db.scanDao().observeForSample(sampleId)

    fun observeScan(scanId: String): Flow<ScanWithChannels?> = db.scanDao().observeScan(scanId)

    fun observeParameterRecords(sampleId: String): Flow<List<ParameterRecordEntity>> =
        db.parameterRecordDao().observeForSample(sampleId)

    fun observeLabResults(sampleId: String): Flow<List<LabResultEntity>> =
        db.labResultDao().observeForSample(sampleId)

    suspend fun getSample(sampleId: String): SampleEntity? = db.sampleDao().get(sampleId)

    suspend fun getDevice(deviceId: String): DeviceEntity? = db.deviceDao().get(deviceId)

    suspend fun saveDevice(device: DeviceEntity) {
        db.deviceDao().upsert(device)
    }

    suspend fun saveSample(sample: SampleEntity): Result<Unit> {
        validateSample(sample)?.let { return Result.failure(IllegalArgumentException(it)) }
        return try {
            db.sampleDao().insert(sample)
            Result.success(Unit)
        } catch (e: Exception) {
            Result.failure(
                IllegalArgumentException("Sample ${sample.sampleId} could not be saved: ${e.message}", e),
            )
        }
    }

    suspend fun nextSampleId(date: LocalDate): String {
        val prefix = "S-$date-"
        val next = db.sampleDao().countWithPrefix(prefix) + 1
        return prefix + "%03d".format(next)
    }

    /**
     * Stores a completed scan exactly once. Partial, aborted or malformed scans
     * are rejected; an existing scan_id is never overwritten.
     */
    suspend fun saveCompletedScan(
        sampleId: String,
        envelope: ScanEnvelope,
    ): Result<SaveScanOutcome> {
        val scan = envelope.scan
        if (scan.state != ScanState.COMPLETE) {
            return Result.failure(
                ProtocolViolation("Only complete scans can be stored; received ${scan.state}."),
            )
        }
        val validationError = runCatching {
            ProtocolValidation.requireStorableScan(scan)
        }.exceptionOrNull()
        if (validationError != null) {
            return Result.failure(validationError)
        }
        if (db.sampleDao().get(sampleId) == null) {
            return Result.failure(IllegalStateException("Sample $sampleId does not exist locally."))
        }
        val existing = db.scanDao().getScanEntity(scan.scanId)
        if (existing != null) {
            if (existing.sampleId != null && existing.sampleId != sampleId) {
                return Result.failure(
                    IllegalStateException("Scan ${scan.scanId} is already stored for another sample."),
                )
            }
            return Result.success(
                SaveScanOutcome(newlyStored = false, rawJsonSha256 = existing.rawJsonSha256.orEmpty()),
            )
        }

        val warnings = ProtocolValidation.scanWarnings(scan)
        val rawJson = envelope.rawJson.ifBlank {
            ProtocolJson.encodeToString(Scan.serializer(), scan)
        }
        return try {
            val raw = rawStore.store(rawJson)
            val scanEntity = scan.toEntity(
                sampleId = sampleId,
                rawJsonPath = raw.relativePath,
                rawJsonSha256 = raw.sha256,
                integrityWarnings = warnings,
            )
            val channels = scan.toChannelEntities()
            db.withTransaction {
                val rowId = db.scanDao().insertScan(scanEntity)
                if (rowId != -1L) {
                    db.scanDao().insertChannels(channels)
                }
            }
            val stored = db.scanDao().getScanEntity(scan.scanId) != null
            if (!stored) {
                Result.failure(IllegalStateException("Scan could not be committed atomically."))
            } else {
                Result.success(SaveScanOutcome(newlyStored = true, rawJsonSha256 = raw.sha256))
            }
        } catch (e: Exception) {
            Result.failure(IllegalStateException("Scan ${scan.scanId} was not stored: ${e.message}", e))
        }
    }

    suspend fun latestCompleteScan(sampleId: String): StoredScan? {
        val relation = db.scanDao().latestComplete(sampleId) ?: return null
        return StoredScan(
            scan = relation.toProtocolScan(),
            sampleId = relation.scan.sampleId,
            integrityWarnings = relation.scan.integrityWarnings(),
            rawJsonPath = relation.scan.rawJsonPath,
        )
    }

    suspend fun getScan(scanId: String): StoredScan? {
        val relation = db.scanDao().getScan(scanId) ?: return null
        return StoredScan(
            scan = relation.toProtocolScan(),
            sampleId = relation.scan.sampleId,
            integrityWarnings = relation.scan.integrityWarnings(),
            rawJsonPath = relation.scan.rawJsonPath,
        )
    }

    suspend fun getScans(sampleId: String): List<StoredScan> {
        return db.scanDao().getForSample(sampleId).map { relation ->
            StoredScan(
                scan = relation.toProtocolScan(),
                sampleId = relation.scan.sampleId,
                integrityWarnings = relation.scan.integrityWarnings(),
                rawJsonPath = relation.scan.rawJsonPath,
            )
        }
    }

    suspend fun getSampleProtocol(sampleId: String): Sample? {
        val entity = db.sampleDao().get(sampleId) ?: return null
        val scans = db.scanDao().getForSample(sampleId).map { it.scan.scanId }
        val labResults = db.labResultDao().getForSample(sampleId).map { it.labResultId }
        return entity.toProtocolSample(scanIds = scans, labResultIds = labResults)
    }

    suspend fun replaceAnalysis(sampleId: String, scanId: String, records: List<ParameterRecord>) {
        val entities = records.map { it.toEntity() }
        db.withTransaction {
            db.parameterRecordDao().deleteForScan(sampleId, scanId)
            db.parameterRecordDao().insertAll(entities)
        }
    }

    suspend fun getParameterRecords(sampleId: String): List<ParameterRecord> =
        db.parameterRecordDao().getForSample(sampleId).map { it.toProtocolRecord() }

    suspend fun getLabResults(sampleId: String): List<LabResult> =
        db.labResultDao().getForSample(sampleId).map { it.toProtocolLabResult() }

    suspend fun saveLabResult(result: LabResultEntity) {
        db.labResultDao().upsert(result)
    }

    /**
     * Retention pruning deletes sample rows (cascading to scans, channels,
     * parameter records and lab rows) and then removes their raw files. Exported
     * PDFs live outside the app sandbox and are unaffected.
     */
    suspend fun pruneOlderThan(days: Int): Int {
        if (days <= 0) return 0
        val cutoff = Instant.now().minus(Duration.ofDays(days.toLong())).toString()
        val rawPaths = db.scanDao().rawPathsOlderThan(cutoff)
        val deleted = db.sampleDao().deleteOlderThan(cutoff)
        if (deleted > 0) {
            rawPaths.forEach { path ->
                runCatching { rawStore.delete(path) }
            }
        }
        return deleted
    }

    suspend fun completeScanCount(sampleId: String): Int =
        db.scanDao().getForSample(sampleId).count { it.scan.state == ScanState.COMPLETE }

    private fun validateSample(sample: SampleEntity): String? {
        if (!SAMPLE_ID.matches(sample.sampleId)) {
            return "Sample ID must be 1-64 characters using letters, digits, dot, dash or underscore."
        }
        if (sample.fieldId.isNullOrBlank()) return "Field / zone is required."
        if (sample.depthCm <= 0.0 || sample.depthCm > 300.0) {
            return "Depth must be between 0 and 300 cm."
        }
        if (sample.samplingMethod.isBlank()) return "Sampling method is required."
        if (sample.preparation.isBlank()) return "Preparation is required."
        if (sample.moistureState.isBlank()) return "Moisture state is required."
        try {
            LocalDate.parse(sample.collectedAtUtc.take(10))
        } catch (e: DateTimeParseException) {
            return "Collection date must be YYYY-MM-DD."
        }
        return null
    }

    private companion object {
        val SAMPLE_ID = Regex("^[A-Za-z0-9._-]{1,64}$")
    }
}
