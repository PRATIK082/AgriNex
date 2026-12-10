package com.agrinex.soil.core.protocol

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
data class GeoLocation(
    @SerialName("lat") val lat: Double,
    @SerialName("lon") val lon: Double,
    @SerialName("accuracy_m") val accuracyM: Double? = null,
)

@Serializable
data class Sample(
    @SerialName("sample_id") val sampleId: String,
    @SerialName("farm_id") val farmId: String? = null,
    @SerialName("field_id") val fieldId: String? = null,
    @SerialName("collected_at_utc") val collectedAtUtc: String,
    @SerialName("depth_cm") val depthCm: Double,
    @SerialName("preparation") val preparation: String,
    @SerialName("moisture_state") val moistureState: String,
    @SerialName("location") val location: GeoLocation? = null,
    @SerialName("operator") val operator: String? = null,
    @SerialName("notes") val notes: String? = null,
    @SerialName("photo_uris") val photoUris: List<String> = emptyList(),
    @SerialName("scan_ids") val scanIds: List<String> = emptyList(),
    @SerialName("lab_result_ids") val labResultIds: List<String> = emptyList(),
    @SerialName("status") val status: String = "captured",
)

@Serializable
data class LabResult(
    @SerialName("lab_result_id") val labResultId: String,
    @SerialName("sample_id") val sampleId: String,
    @SerialName("parameter_id") val parameterId: String,
    @SerialName("value") val value: Double? = null,
    @SerialName("value_text") val valueText: String? = null,
    @SerialName("unit") val unit: String? = null,
    @SerialName("basis") val basis: String? = null,
    @SerialName("method") val method: String,
    @SerialName("lab_name") val labName: String,
    @SerialName("reported_at_utc") val reportedAtUtc: String,
    @SerialName("certificate") val certificate: String? = null,
    @SerialName("notes") val notes: String? = null,
)
