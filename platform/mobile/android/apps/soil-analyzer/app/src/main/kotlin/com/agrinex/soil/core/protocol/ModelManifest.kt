package com.agrinex.soil.core.protocol

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
data class ModelManifest(
    @SerialName("manifest_version") val manifestVersion: String,
    @SerialName("model_id") val modelId: String,
    @SerialName("model_version") val modelVersion: String,
    @SerialName("target") val target: ModelTarget,
    @SerialName("sensor") val sensor: ModelSensor,
    @SerialName("preprocessing") val preprocessing: List<String>,
    @SerialName("algorithm") val algorithm: String,
    @SerialName("training") val training: ModelTraining,
    @SerialName("metrics") val metrics: ModelMetrics,
    @SerialName("domain") val domain: ModelDomain,
    @SerialName("artifacts") val artifacts: ModelArtifacts,
    @SerialName("limitations") val limitations: List<String>,
    @SerialName("created_at_utc") val createdAtUtc: String,
)

@Serializable
data class ModelTarget(
    @SerialName("parameter_id") val parameterId: String,
    @SerialName("unit") val unit: String,
    @SerialName("basis") val basis: String,
)

@Serializable
data class ModelSensor(
    @SerialName("model") val model: String,
    @SerialName("channels") val channels: Int,
    @SerialName("wavelengths_nm") val wavelengthsNm: List<Int>,
)

@Serializable
data class ModelTraining(
    @SerialName("datasets") val datasets: List<ModelDataset>,
    @SerialName("simulation") val simulation: String,
    @SerialName("n_samples") val nSamples: Int,
    @SerialName("split") val split: String,
)

@Serializable
data class ModelDataset(
    @SerialName("name") val name: String,
    @SerialName("license") val license: String,
    @SerialName("version") val version: String,
    @SerialName("url") val url: String? = null,
)

@Serializable
data class ModelMetrics(
    @SerialName("r2") val r2: Double,
    @SerialName("rmse") val rmse: Double,
    @SerialName("bias") val bias: Double,
    @SerialName("rpd") val rpd: Double? = null,
    @SerialName("n_test") val nTest: Int,
)

@Serializable
data class ModelDomain(
    @SerialName("method") val method: String,
    @SerialName("threshold") val threshold: Double,
    @SerialName("coverage_train") val coverageTrain: Double? = null,
)

@Serializable
data class ModelArtifacts(
    @SerialName("coefficients") val coefficients: String,
    @SerialName("sha256") val sha256: String,
)

@Serializable
data class CoefficientPayload(
    @SerialName("model_id") val modelId: String,
    @SerialName("wavelengths_nm") val wavelengthsNm: List<Int>,
    @SerialName("coefficients") val coefficients: List<Double>,
    @SerialName("intercept") val intercept: Double,
    @SerialName("domain") val domain: CoefficientDomain,
    @SerialName("valid_range") val validRange: ValidRange? = null,
)

@Serializable
data class CoefficientDomain(
    @SerialName("method") val method: String,
    @SerialName("threshold") val threshold: Double,
    @SerialName("mean") val mean: List<Double> = emptyList(),
    @SerialName("covariance_inverse") val covarianceInverse: List<List<Double>> = emptyList(),
    @SerialName("min") val min: List<Double> = emptyList(),
    @SerialName("max") val max: List<Double> = emptyList(),
)

@Serializable
data class ValidRange(
    @SerialName("low") val low: Double,
    @SerialName("high") val high: Double,
)

/** A manifest plus its verified coefficient artefact. */
data class LoadedModel(
    val manifest: ModelManifest,
    val coefficients: CoefficientPayload,
)
