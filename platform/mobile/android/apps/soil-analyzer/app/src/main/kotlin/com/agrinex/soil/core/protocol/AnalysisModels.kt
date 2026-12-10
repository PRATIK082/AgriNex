package com.agrinex.soil.core.protocol

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
enum class EvidenceClass {
    @SerialName("measured") MEASURED,
    @SerialName("estimated") ESTIMATED,
    @SerialName("lab") LAB,
    @SerialName("derived") DERIVED,
    @SerialName("not_measured") NOT_MEASURED,
}

@Serializable
enum class ParameterState {
    @SerialName("measured") MEASURED,
    @SerialName("estimated") ESTIMATED,
    @SerialName("lab") LAB,
    @SerialName("derived") DERIVED,
    @SerialName("not_measured") NOT_MEASURED,
}

@Serializable
enum class ParameterCategory {
    @SerialName("sample") SAMPLE,
    @SerialName("instrument") INSTRUMENT,
    @SerialName("chemical_macro") CHEMICAL_MACRO,
    @SerialName("chemical_micro") CHEMICAL_MICRO,
    @SerialName("chemical_other") CHEMICAL_OTHER,
    @SerialName("physical") PHYSICAL,
    @SerialName("hydrological") HYDROLOGICAL,
    @SerialName("biological") BIOLOGICAL,
    @SerialName("water") WATER,
    @SerialName("contaminant") CONTAMINANT,
    @SerialName("interpretation") INTERPRETATION,
}

@Serializable
enum class DomainStatus {
    @SerialName("in_domain") IN_DOMAIN,
    @SerialName("out_of_domain") OUT_OF_DOMAIN,
    @SerialName("unknown") UNKNOWN,
}

@Serializable
enum class UncertaintyType {
    @SerialName("interval") INTERVAL,
    @SerialName("sd") SD,
    @SerialName("range") RANGE,
}

@Serializable
data class Uncertainty(
    @SerialName("type") val type: UncertaintyType? = null,
    @SerialName("level") val level: Double? = null,
    @SerialName("low") val low: Double? = null,
    @SerialName("high") val high: Double? = null,
    @SerialName("sd") val sd: Double? = null,
)

@Serializable
data class ParameterQc(
    @SerialName("scan_id") val scanId: String? = null,
    @SerialName("valid_channels") val validChannels: Int? = null,
    @SerialName("passed") val passed: Boolean? = null,
)

@Serializable
data class ParameterRecord(
    @SerialName("record_id") val recordId: String,
    @SerialName("sample_id") val sampleId: String,
    @SerialName("parameter_id") val parameterId: String,
    @SerialName("display_name") val displayName: String? = null,
    @SerialName("category") val category: ParameterCategory,
    @SerialName("state") val state: ParameterState,
    @SerialName("value") val value: Double? = null,
    @SerialName("value_text") val valueText: String? = null,
    @SerialName("unit") val unit: String? = null,
    @SerialName("basis") val basis: String? = null,
    @SerialName("method") val method: String,
    @SerialName("evidence_class") val evidenceClass: EvidenceClass,
    @SerialName("uncertainty") val uncertainty: Uncertainty? = null,
    @SerialName("model_id") val modelId: String? = null,
    @SerialName("domain_status") val domainStatus: DomainStatus? = null,
    @SerialName("device_id") val deviceId: String? = null,
    @SerialName("scan_id") val scanId: String? = null,
    @SerialName("lab_result_id") val labResultId: String? = null,
    @SerialName("inputs") val inputs: List<String>? = null,
    @SerialName("qc") val qc: ParameterQc? = null,
    @SerialName("limitations") val limitations: String? = null,
    @SerialName("reason") val reason: String? = null,
    @SerialName("created_at_utc") val createdAtUtc: String,
)
