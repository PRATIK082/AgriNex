package com.agrinex.soil.core.data.db

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import com.agrinex.soil.core.protocol.ChannelValidity
import com.agrinex.soil.core.protocol.DomainStatus
import com.agrinex.soil.core.protocol.EvidenceClass
import com.agrinex.soil.core.protocol.Illumination
import com.agrinex.soil.core.protocol.ParameterCategory
import com.agrinex.soil.core.protocol.ParameterState
import com.agrinex.soil.core.protocol.ScanMode
import com.agrinex.soil.core.protocol.ScanState

@Entity(tableName = "devices")
data class DeviceEntity(
    @PrimaryKey val deviceId: String,
    val hardwareRevision: String,
    val firmwareVersion: String,
    val sensorModel: String,
    val sensorChannels: Int,
    val wavelengthsCsv: String,
    val illuminationCsv: String,
    val softap: Boolean,
    val mdns: String,
    val maxReplicates: Int,
    val calibrationRevision: Int,
    val uptimeMs: Long?,
)

@Entity(
    tableName = "samples",
    indices = [Index("createdAtUtc")],
)
data class SampleEntity(
    @PrimaryKey val sampleId: String,
    val farmId: String?,
    val fieldId: String?,
    val collectedAtUtc: String,
    val depthCm: Double,
    val samplingMethod: String,
    val preparation: String,
    val moistureState: String,
    val lat: Double?,
    val lon: Double?,
    val accuracyM: Double?,
    val operator: String?,
    val notes: String?,
    val photoUrisJson: String,
    val status: String,
    val createdAtUtc: String,
)

@Entity(
    tableName = "scans",
    foreignKeys = [
        ForeignKey(
            entity = SampleEntity::class,
            parentColumns = ["sampleId"],
            childColumns = ["sampleId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [Index("sampleId"), Index("sequence")],
)
data class ScanEntity(
    @PrimaryKey val scanId: String,
    val sampleId: String?,
    val deviceId: String,
    val sequence: Long,
    val mode: ScanMode,
    val state: ScanState,
    val createdAtMonotonicMs: Long,
    val receivedAtUtc: String?,
    val integrationMs: Double,
    val gain: Int,
    val illumination: Illumination = Illumination.WHITE,
    val ledWhiteMa: Int?,
    val ledUvMa: Int?,
    val ledIrMa: Int?,
    val temperaturesCsv: String,
    val replicates: Int,
    val referencesJson: String?,
    val qcValidChannels: Int,
    val qcSaturatedCsv: String,
    val qcLowSignalCsv: String,
    val qcMeanSnr: Double?,
    val qcWhiteDeltaMin: Double?,
    val qcPassed: Boolean,
    val firmwareVersion: String,
    val calibrationRevision: Int,
    val rawChecksum: String?,
    val rawJsonPath: String?,
    val rawJsonSha256: String?,
    val integrityWarningsJson: String,
)

@Entity(
    tableName = "scan_channels",
    foreignKeys = [
        ForeignKey(
            entity = ScanEntity::class,
            parentColumns = ["scanId"],
            childColumns = ["scanId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [Index("scanId")],
)
data class ChannelEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val scanId: String,
    val wavelengthNm: Int,
    val rawCountsCsv: String,
    val calibratedCsv: String?,
    val reflectanceCsv: String?,
    val validity: ChannelValidity,
    val snr: Double?,
)

@Entity(
    tableName = "parameter_records",
    foreignKeys = [
        ForeignKey(
            entity = SampleEntity::class,
            parentColumns = ["sampleId"],
            childColumns = ["sampleId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [Index("sampleId"), Index("scanId"), Index("parameterId")],
)
data class ParameterRecordEntity(
    @PrimaryKey val recordId: String,
    val sampleId: String,
    val scanId: String?,
    val parameterId: String,
    val displayName: String?,
    val category: ParameterCategory,
    val state: ParameterState,
    val value: Double?,
    val valueText: String?,
    val unit: String?,
    val basis: String?,
    val method: String,
    val evidenceClass: EvidenceClass,
    val uncertaintyJson: String?,
    val modelId: String?,
    val domainStatus: DomainStatus?,
    val deviceId: String?,
    val labResultId: String?,
    val inputsJson: String?,
    val qcJson: String?,
    val limitations: String?,
    val reason: String?,
    val createdAtUtc: String,
)

@Entity(
    tableName = "lab_results",
    foreignKeys = [
        ForeignKey(
            entity = SampleEntity::class,
            parentColumns = ["sampleId"],
            childColumns = ["sampleId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [Index("sampleId"), Index("parameterId")],
)
data class LabResultEntity(
    @PrimaryKey val labResultId: String,
    val sampleId: String,
    val parameterId: String,
    val value: Double?,
    val valueText: String?,
    val unit: String?,
    val basis: String?,
    val method: String,
    val labName: String,
    val reportedAtUtc: String,
    val certificate: String?,
    val notes: String?,
)
