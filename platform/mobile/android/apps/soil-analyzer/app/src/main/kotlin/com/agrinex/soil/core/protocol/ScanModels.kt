package com.agrinex.soil.core.protocol

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
enum class ScanMode {
    @SerialName("dark") DARK,
    @SerialName("white") WHITE,
    @SerialName("sample") SAMPLE,
}

@Serializable
enum class ScanState {
    @SerialName("idle") IDLE,
    @SerialName("dark") DARK,
    @SerialName("white") WHITE,
    @SerialName("sample") SAMPLE,
    @SerialName("qc") QC,
    @SerialName("complete") COMPLETE,
    @SerialName("aborted") ABORTED,
    @SerialName("error") ERROR,
}

@Serializable
enum class ChannelValidity {
    @SerialName("valid") VALID,
    @SerialName("invalid") INVALID,
    @SerialName("saturated") SATURATED,
    @SerialName("low_signal") LOW_SIGNAL,
    @SerialName("out_of_range") OUT_OF_RANGE,
    @SerialName("reference_invalid") REFERENCE_INVALID,
}

@Serializable
enum class ReferenceKind {
    @SerialName("dark") DARK,
    @SerialName("white") WHITE,
}

@Serializable
enum class ReferenceValidity {
    @SerialName("valid") VALID,
    @SerialName("invalid") INVALID,
    @SerialName("saturated") SATURATED,
    @SerialName("low_signal") LOW_SIGNAL,
    @SerialName("reference_invalid") REFERENCE_INVALID,
}

@Serializable
data class LedCurrents(
    @SerialName("white") val white: Int,
    @SerialName("uv") val uv: Int,
    @SerialName("ir") val ir: Int,
)

@Serializable
data class Reference(
    @SerialName("reference_id") val referenceId: String,
    @SerialName("kind") val kind: ReferenceKind,
    @SerialName("captured_at_monotonic_ms") val capturedAtMonotonicMs: Long,
    @SerialName("integration_ms") val integrationMs: Double,
    @SerialName("gain") val gain: Int,
    @SerialName("led_currents_ma") val ledCurrentsMa: LedCurrents? = null,
    @SerialName("temperatures_c") val temperaturesC: List<Double>? = null,
    @SerialName("raw_counts") val rawCounts: List<Long>,
    @SerialName("validity") val validity: ReferenceValidity,
    @SerialName("checksum") val checksum: String? = null,
)

@Serializable
data class ScanReferences(
    @SerialName("dark") val dark: Reference? = null,
    @SerialName("white") val white: Reference? = null,
)

@Serializable
data class ScanChannel(
    @SerialName("wavelength_nm") val wavelengthNm: Int,
    @SerialName("raw_counts") val rawCounts: List<Long>,
    @SerialName("calibrated") val calibrated: List<Double>? = null,
    @SerialName("reflectance") val reflectance: List<Double?>? = null,
    @SerialName("validity") val validity: ChannelValidity,
    @SerialName("snr") val snr: Double? = null,
)

@Serializable
data class Qc(
    @SerialName("valid_channels") val validChannels: Int,
    @SerialName("saturated_channels") val saturatedChannels: List<Int> = emptyList(),
    @SerialName("low_signal_channels") val lowSignalChannels: List<Int> = emptyList(),
    @SerialName("mean_snr") val meanSnr: Double? = null,
    @SerialName("white_delta_min") val whiteDeltaMin: Double? = null,
    @SerialName("passed") val passed: Boolean,
)

@Serializable
data class Scan(
    @SerialName("scan_id") val scanId: String,
    @SerialName("device_id") val deviceId: String,
    @SerialName("sequence") val sequence: Long,
    @SerialName("mode") val mode: ScanMode,
    @SerialName("state") val state: ScanState,
    @SerialName("created_at_monotonic_ms") val createdAtMonotonicMs: Long,
    @SerialName("received_at_utc") val receivedAtUtc: String? = null,
    @SerialName("integration_ms") val integrationMs: Double,
    @SerialName("gain") val gain: Int,
    @SerialName("led_currents_ma") val ledCurrentsMa: LedCurrents? = null,
    @SerialName("temperatures_c") val temperaturesC: List<Double>? = null,
    @SerialName("replicates") val replicates: Int,
    @SerialName("illumination") val illumination: Illumination = Illumination.WHITE,
    @SerialName("references") val references: ScanReferences? = null,
    @SerialName("channels") val channels: List<ScanChannel>,
    @SerialName("qc") val qc: Qc,
    @SerialName("firmware_version") val firmwareVersion: String,
    @SerialName("calibration_revision") val calibrationRevision: Int,
    @SerialName("raw_checksum") val rawChecksum: String? = null,
)

/** A scan object together with the exact JSON text received from the device. */
data class ScanEnvelope(
    val scan: Scan,
    val rawJson: String,
)

@Serializable
enum class ScanRequestMode {
    @SerialName("sample") SAMPLE,
    @SerialName("reference") REFERENCE,
}

@Serializable
data class ScanRequest(
    @SerialName("mode") val mode: ScanRequestMode = ScanRequestMode.SAMPLE,
    @SerialName("replicates") val replicates: Int,
    @SerialName("illumination") val illumination: Illumination = Illumination.WHITE,
    @SerialName("led_current_ma") val ledCurrentMa: Int = 50,
    @SerialName("integration_ms") val integrationMs: Double = 27.8,
    @SerialName("gain") val gain: Int = 16,
    @SerialName("capture_dark") val captureDark: Boolean = true,
    @SerialName("capture_white") val captureWhite: Boolean = true,
    @SerialName("sample_id") val sampleId: String? = null,
)

@Serializable
data class ScanStartResponse(
    @SerialName("scan_id") val scanId: String,
    @SerialName("state") val state: String,
)

@Serializable
data class ScanProgressFrame(
    @SerialName("scan_id") val scanId: String? = null,
    @SerialName("progress") val progress: Int? = null,
    @SerialName("state") val state: String? = null,
    @SerialName("phase") val phase: String? = null,
    @SerialName("replicates_done") val replicatesDone: Int? = null,
)
