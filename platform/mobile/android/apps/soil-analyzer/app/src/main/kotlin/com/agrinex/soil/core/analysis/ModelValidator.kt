package com.agrinex.soil.core.analysis

import com.agrinex.soil.core.protocol.CoefficientPayload
import com.agrinex.soil.core.protocol.ModelManifest
import com.agrinex.soil.core.protocol.SensorSpec

object ModelValidator {
    private val MODEL_ID = Regex("^[a-z0-9][a-z0-9-]{2,63}$")
    private val HEX64 = Regex("^[0-9a-f]{64}$")

    fun validate(manifest: ModelManifest, artifact: CoefficientPayload): String? {
        if (manifest.manifestVersion != "1.0.0") return "Unsupported manifest_version ${manifest.manifestVersion}."
        if (!MODEL_ID.matches(manifest.modelId)) return "Invalid model_id ${manifest.modelId}."
        if (!HEX64.matches(manifest.artifacts.sha256.lowercase())) {
            return "artifacts.sha256 must be 64 lowercase hex characters."
        }
        if (manifest.target.parameterId.isBlank() || manifest.target.unit.isBlank() ||
            manifest.target.basis.isBlank()
        ) {
            return "Model target is incomplete."
        }
        if (manifest.sensor.model != SensorSpec.MODEL ||
            manifest.sensor.channels != SensorSpec.CHANNEL_COUNT ||
            manifest.sensor.wavelengthsNm != SensorSpec.WAVELENGTHS_NM
        ) {
            return "Model sensor does not match the AS7265x 18-band set."
        }
        if (manifest.preprocessing.isEmpty()) return "Model preprocessing is empty."
        if (manifest.algorithm.lowercase() != "plsr") {
            return "Only PLSR inference is implemented; model uses ${manifest.algorithm}."
        }
        if (manifest.training.nSamples < 20) return "Model training sample count is implausibly small."
        if (manifest.training.datasets.isEmpty()) return "Model has no training dataset provenance."
        if (manifest.metrics.rmse < 0.0 || !manifest.metrics.rmse.isFinite()) {
            return "Model RMSE is invalid."
        }
        if (manifest.metrics.nTest < 1) return "Model has no held-out test count."
        if (manifest.domain.threshold <= 0.0) return "Model domain threshold must be positive."
        if (manifest.limitations.isEmpty()) return "Model has no documented limitations."
        if (manifest.artifacts.coefficients.isBlank()) return "Model coefficient artefact is missing."
        if (manifest.artifacts.coefficients.contains("..") ||
            manifest.artifacts.coefficients.contains('/') ||
            manifest.artifacts.coefficients.contains('\\')
        ) {
            return "Model coefficient artefact must be a plain asset file name."
        }
        val hasMode = manifest.preprocessing.any { it == "raw" || it == "reflectance" }
        if (!hasMode) return "Model preprocessing does not select raw or reflectance input."

        if (artifact.modelId != manifest.modelId) return "Artefact model_id does not match the manifest."
        if (artifact.wavelengthsNm != SensorSpec.WAVELENGTHS_NM) {
            return "Artefact wavelengths do not match the protocol 18-band set."
        }
        if (artifact.coefficients.size != SensorSpec.CHANNEL_COUNT) {
            return "Artefact must contain exactly 18 PLSR coefficients."
        }
        if (artifact.coefficients.any { !it.isFinite() }) return "Artefact coefficients must be finite."
        if (!artifact.intercept.isFinite()) return "Artefact intercept must be finite."
        if (artifact.domain.method != manifest.domain.method) {
            return "Artefact domain method does not match the manifest."
        }
        if (artifact.domain.threshold != manifest.domain.threshold) {
            return "Artefact domain threshold does not match the manifest."
        }
        when (artifact.domain.method.lowercase()) {
            "mahalanobis" -> {
                if (artifact.domain.mean.size != SensorSpec.CHANNEL_COUNT) {
                    return "Mahalanobis mean must have 18 values."
                }
                val inverse = artifact.domain.covarianceInverse
                if (inverse.size != SensorSpec.CHANNEL_COUNT ||
                    inverse.any { it.size != SensorSpec.CHANNEL_COUNT }
                ) {
                    return "Mahalanobis covariance inverse must be 18x18."
                }
                if (inverse.flatten().any { !it.isFinite() }) {
                    return "Mahalanobis covariance inverse contains non-finite values."
                }
            }
            "range" -> {
                if (artifact.domain.min.size != SensorSpec.CHANNEL_COUNT ||
                    artifact.domain.max.size != SensorSpec.CHANNEL_COUNT
                ) {
                    return "Range domain bounds must have 18 values."
                }
            }
            "pca_knn", "pls_leverage" -> Unit
            else -> return "Unknown domain method ${artifact.domain.method}."
        }
        artifact.validRange?.let { range ->
            if (!range.low.isFinite() || !range.high.isFinite() || range.low > range.high) {
                return "Artefact valid_range is invalid."
            }
        }
        return null
    }
}
