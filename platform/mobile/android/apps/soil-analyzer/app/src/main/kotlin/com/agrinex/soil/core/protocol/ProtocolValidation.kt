package com.agrinex.soil.core.protocol

/** Structural problems that make a payload unsafe to store. */
class ProtocolViolation(message: String) : IllegalArgumentException(message)

object ProtocolValidation {
    private val DEVICE_ID = Regex("^AGX-SOIL-[A-Z0-9]{6}$")
    private val SCAN_ID = Regex("^scan-[A-Za-z0-9-]{8,64}$")
    private val FIRMWARE = Regex("^\\d+\\.\\d+\\.\\d+$")
    private val SHA256 = Regex("^sha256:[0-9a-f]{64}$")

    fun deviceProblem(device: Device): String? {
        if (!DEVICE_ID.matches(device.deviceId)) return "Invalid device_id: ${device.deviceId}"
        if (!FIRMWARE.matches(device.firmwareVersion)) {
            return "Invalid firmware_version: ${device.firmwareVersion}"
        }
        if (device.sensor.model != SensorSpec.MODEL) {
            return "Unsupported sensor model: ${device.sensor.model}"
        }
        if (device.sensor.channels != SensorSpec.CHANNEL_COUNT) {
            return "Sensor reports ${device.sensor.channels} channels; protocol v1 requires 18."
        }
        if (device.sensor.wavelengthsNm != SensorSpec.WAVELENGTHS_NM) {
            return "Sensor band set does not match the protocol v1 18-band set."
        }
        if (device.capabilities.maxReplicates !in 1..5) {
            return "Device reports an invalid max_replicates value."
        }
        return null
    }

    /** Fatal structural problems. A scan with any of these is never stored. */
    fun scanProblems(scan: Scan): List<String> {
        val problems = mutableListOf<String>()
        if (!SCAN_ID.matches(scan.scanId)) problems += "Invalid scan_id: ${scan.scanId}"
        if (!DEVICE_ID.matches(scan.deviceId)) problems += "Invalid device_id: ${scan.deviceId}"
        if (scan.integrationMs < 2.78 || scan.integrationMs > 711.0) {
            problems += "integration_ms outside the AS7265x range."
        }
        if (scan.gain !in setOf(1, 3, 16, 64)) problems += "Unsupported gain: ${scan.gain}"
        if (scan.replicates !in 1..5) problems += "replicates must be 1..5."
        if (scan.channels.size != SensorSpec.CHANNEL_COUNT) {
            problems += "Expected 18 channels, received ${scan.channels.size}."
        }
        val wavelengths = scan.channels.map { it.wavelengthNm }
        if (wavelengths != wavelengths.sorted() || wavelengths.distinct().size != wavelengths.size) {
            problems += "Channels are not in strictly ascending wavelength order."
        }
        scan.channels.forEach { channel ->
            if (channel.wavelengthNm !in 410..940) {
                problems += "Channel wavelength ${channel.wavelengthNm} nm is outside 410..940."
            }
            if (channel.rawCounts.size != scan.replicates) {
                problems += "Channel ${channel.wavelengthNm} has ${channel.rawCounts.size} raw replicates, expected ${scan.replicates}."
            }
            if (channel.rawCounts.any { it < 0 }) {
                problems += "Channel ${channel.wavelengthNm} contains a negative raw count."
            }
            val calibrated = channel.calibrated
            if (calibrated != null && calibrated.size != scan.replicates) {
                problems += "Channel ${channel.wavelengthNm} calibrated array length mismatch."
            }
            val reflectance = channel.reflectance
            if (reflectance != null && reflectance.size != scan.replicates) {
                problems += "Channel ${channel.wavelengthNm} reflectance array length mismatch."
            }
        }
        if (scan.qc.validChannels !in 0..18) problems += "qc.valid_channels must be 0..18."
        if (scan.references?.dark?.kind != null && scan.references.dark.kind != ReferenceKind.DARK) {
            problems += "Dark reference has the wrong kind."
        }
        if (scan.references?.white?.kind != null && scan.references.white.kind != ReferenceKind.WHITE) {
            problems += "White reference has the wrong kind."
        }
        if (scan.rawChecksum != null && !SHA256.matches(scan.rawChecksum)) {
            problems += "raw_checksum is not a sha256 digest."
        }
        return problems
    }

    /** Evidence warnings. These do not discard the record; they block analysis. */
    fun scanWarnings(scan: Scan): List<String> {
        val warnings = mutableListOf<String>()
        if (scan.state == ScanState.COMPLETE && !scan.qc.passed) {
            warnings += "Device marked the scan complete although QC did not pass."
        }
        val dark = scan.references?.dark
        val white = scan.references?.white
        if (scan.state == ScanState.COMPLETE && dark == null) warnings += "No dark reference is attached."
        if (scan.state == ScanState.COMPLETE && white == null) warnings += "No white reference is attached."
        if (dark != null && dark.validity != ReferenceValidity.VALID) {
            warnings += "Dark reference validity is ${dark.validity}."
        }
        if (white != null && white.validity != ReferenceValidity.VALID) {
            warnings += "White reference validity is ${white.validity}."
        }
        if (scan.state == ScanState.COMPLETE) {
            scan.channels.filter { it.validity == ChannelValidity.VALID }.forEach { channel ->
                if (channel.reflectance == null && scan.mode == ScanMode.SAMPLE) {
                    warnings += "Channel ${channel.wavelengthNm} nm is valid but has no reflectance."
                }
            }
            val counted = scan.channels.count { it.validity == ChannelValidity.VALID }
            if (counted != scan.qc.validChannels) {
                warnings += "qc.valid_channels ${scan.qc.validChannels} does not match the channel list ($counted)."
            }
        }
        return warnings
    }

    fun requireStorableScan(scan: Scan) {
        val problems = scanProblems(scan)
        if (problems.isNotEmpty()) {
            throw ProtocolViolation(problems.joinToString("; "))
        }
    }
}
