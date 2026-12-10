package com.agrinex.soil.core.net

import com.agrinex.soil.core.protocol.ProtocolViolation

object HonestErrors {
    fun message(t: Throwable?): String {
        if (t == null) return "Unknown error."
        return when (t) {
            is ApiHttpException -> when (t.code) {
                "NOT_FITTED" -> "The AS7265x sensor is not fitted. Scanning is blocked."
                "NOT_READY", "WARMUP_REQUIRED" -> "The device is warming up or not ready. Wait and retry."
                "CALIBRATION_MISSING" -> "The device has no calibration. Capture references or flash a calibration."
                "CALIBRATION_EXPIRED" -> "The device calibration has expired. Recalibrate before scanning."
                "SENSOR_OPEN", "SENSOR_SHORT" -> "The sensor has an electrical fault (${t.code})."
                "SATURATED" -> "A reference or sample channel saturated. Reduce integration or gain and retry."
                "LOW_SIGNAL" -> "The signal is near the noise floor. Check the sample and LED current."
                "REFERENCE_INVALID" -> "The dark or white reference is invalid. No reflectance is produced."
                "OUT_OF_RANGE" -> "A value is outside the instrument range. Nothing was stored as valid."
                "STALE" -> "The device reading is stale. Reconnect before using it."
                "COMMUNICATION_TIMEOUT" -> "The device did not answer in time."
                "OVER_TEMPERATURE" -> "The device is too hot. Illumination was stopped; let it cool."
                "BUFFER_OVERFLOW" -> "The device scan buffer overflowed. Fetch stored scans before starting another."
                "POWER_LOW" -> "Device power is low."
                "BUSY" -> "The device is already scanning. Wait for it to finish or abort the scan."
                "NOT_FOUND" -> "The device has no record with that identifier."
                "BAD_REQUEST" -> "The device rejected the request as invalid."
                "INTERNAL_FAULT" -> "The device reported an internal fault."
                else -> t.message ?: "The device returned an error."
            }
            is ApiTransportException -> when {
                t.message?.contains("CLEARTEXT", ignoreCase = true) == true ->
                    "Cleartext HTTP is restricted to the device SoftAP address (agrinex-soil.local or 192.168.4.1)."
                else -> t.message ?: "Could not reach the device."
            }
            is ApiContractException -> t.message ?: "The device response does not match protocol v1."
            is ProtocolViolation -> t.message ?: "The device payload violates protocol v1."
            else -> t.message?.takeIf { it.isNotBlank() } ?: t.javaClass.simpleName
        }
    }
}
