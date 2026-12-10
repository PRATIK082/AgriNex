package com.agrinex.soil.core.protocol

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** The fixed AS7265x band set used by protocol v1. */
object SensorSpec {
    const val CHANNEL_COUNT = 18
    const val MODEL = "AS7265x"
    val WAVELENGTHS_NM: List<Int> = listOf(
        410, 435, 460, 485, 510, 535, 560, 585,
        610, 645, 680, 705, 730, 760, 810, 860, 900, 940,
    )
}

@Serializable
data class Device(
    @SerialName("device_id") val deviceId: String,
    @SerialName("hardware_revision") val hardwareRevision: String,
    @SerialName("firmware_version") val firmwareVersion: String,
    @SerialName("sensor") val sensor: SensorInfo,
    @SerialName("capabilities") val capabilities: Capabilities,
    @SerialName("calibration_revision") val calibrationRevision: Int,
    @SerialName("uptime_ms") val uptimeMs: Long? = null,
)

@Serializable
data class SensorInfo(
    @SerialName("model") val model: String,
    @SerialName("channels") val channels: Int,
    @SerialName("wavelengths_nm") val wavelengthsNm: List<Int>,
)

@Serializable
data class Capabilities(
    @SerialName("illumination") val illumination: List<Illumination>,
    @SerialName("softap") val softap: Boolean,
    @SerialName("mdns") val mdns: String,
    @SerialName("max_replicates") val maxReplicates: Int,
)

@Serializable
enum class Illumination(val wire: String) {
    @SerialName("white") WHITE("white"),
    @SerialName("uv") UV("uv"),
    @SerialName("ir") IR("ir"),
    @SerialName("ambient") AMBIENT("ambient"),
    @SerialName("uv_white") UV_WHITE("uv_white"),
    @SerialName("uv_ir") UV_IR("uv_ir"),
    @SerialName("white_ir") WHITE_IR("white_ir"),
    @SerialName("all") ALL("all"),
}

@Serializable
data class DeviceStatus(
    @SerialName("state") val state: String,
    @SerialName("fault") val fault: String? = null,
    @SerialName("temperatures_c") val temperaturesC: List<Double> = emptyList(),
    @SerialName("calibration_revision") val calibrationRevision: Int,
    @SerialName("wifi_clients") val wifiClients: Int? = null,
    @SerialName("uptime_ms") val uptimeMs: Long? = null,
)

@Serializable
data class CalibrationInfo(
    @SerialName("revision") val revision: Int? = null,
    @SerialName("created_at_utc") val createdAtUtc: String? = null,
    @SerialName("coefficients_sha256") val coefficientsSha256: String? = null,
    @SerialName("valid") val valid: Boolean? = null,
)

@Serializable
data class Diagnostics(
    @SerialName("resets") val resets: Long? = null,
    @SerialName("scan_count") val scanCount: Long? = null,
    @SerialName("crc_errors") val crcErrors: Long? = null,
    @SerialName("dropped_frames") val droppedFrames: Long? = null,
    @SerialName("last_fault") val lastFault: String? = null,
    @SerialName("free_heap_bytes") val freeHeapBytes: Long? = null,
    @SerialName("i2c_errors") val i2cErrors: Long? = null,
    @SerialName("led_hours") val ledHours: Map<String, Double>? = null,
    @SerialName("wifi_rssi_dbm") val wifiRssiDbm: Int? = null,
)

@Serializable
data class ScanSummary(
    @SerialName("scan_id") val scanId: String,
    @SerialName("sequence") val sequence: Long,
    @SerialName("state") val state: String,
    @SerialName("created_at_monotonic_ms") val createdAtMonotonicMs: Long,
    @SerialName("qc_passed") val qcPassed: Boolean? = null,
)

@Serializable
data class ScanListResponse(
    @SerialName("scans") val scans: List<ScanSummary> = emptyList(),
)

@Serializable
data class ErrorResponse(
    @SerialName("code") val code: String,
    @SerialName("message") val message: String,
    @SerialName("detail") val detail: String? = null,
    @SerialName("sequence") val sequence: Long? = null,
)
