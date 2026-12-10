package com.agrinex.soil.core.analysis

import com.agrinex.soil.core.protocol.CoefficientDomain
import com.agrinex.soil.core.protocol.ModelDomain
import com.agrinex.soil.core.protocol.ModelMetrics
import com.agrinex.soil.core.protocol.Uncertainty
import com.agrinex.soil.core.protocol.UncertaintyType
import kotlin.math.sqrt

sealed interface DomainResult {
    data class InDomain(val distance: Double, val threshold: Double) : DomainResult
    data class OutOfDomain(val distance: Double, val threshold: Double) : DomainResult
    data class Unknown(val reason: String) : DomainResult
}

object ApplicabilityDomain {
    fun check(manifest: ModelDomain, artifact: CoefficientDomain, features: DoubleArray): DomainResult {
        if (manifest.method != artifact.method) {
            return DomainResult.Unknown(
                "Manifest domain method ${manifest.method} does not match artefact ${artifact.method}.",
            )
        }
        if (manifest.threshold <= 0.0) {
            return DomainResult.Unknown("Model domain threshold is invalid.")
        }
        return when (manifest.method.lowercase()) {
            "mahalanobis" -> mahalanobis(artifact, features, manifest.threshold)
            "range" -> range(artifact, features, manifest.threshold)
            "pca_knn", "pls_leverage" -> DomainResult.Unknown(
                "Domain method ${manifest.method} is not implemented by this app build.",
            )
            else -> DomainResult.Unknown("Unknown domain method ${manifest.method}.")
        }
    }

    private fun mahalanobis(
        artifact: CoefficientDomain,
        features: DoubleArray,
        threshold: Double,
    ): DomainResult {
        val mean = artifact.mean
        val inverse = artifact.covarianceInverse
        if (mean.size != features.size || inverse.size != features.size) {
            return DomainResult.Unknown("Mahalanobis domain statistics have the wrong dimension.")
        }
        if (inverse.any { it.size != features.size }) {
            return DomainResult.Unknown("Mahalanobis covariance inverse has the wrong dimension.")
        }
        val delta = DoubleArray(features.size) { features[it] - mean[it] }
        var quadratic = 0.0
        for (row in delta.indices) {
            var rowSum = 0.0
            for (column in delta.indices) {
                rowSum += inverse[row][column] * delta[column]
            }
            quadratic += delta[row] * rowSum
        }
        if (!quadratic.isFinite() || quadratic < -1e-9) {
            return DomainResult.Unknown("Mahalanobis distance is not a valid non-negative value.")
        }
        val distance = sqrt(quadratic.coerceAtLeast(0.0))
        return if (distance <= threshold) {
            DomainResult.InDomain(distance, threshold)
        } else {
            DomainResult.OutOfDomain(distance, threshold)
        }
    }

    private fun range(
        artifact: CoefficientDomain,
        features: DoubleArray,
        threshold: Double,
    ): DomainResult {
        val min = artifact.min
        val max = artifact.max
        if (min.size != features.size || max.size != features.size) {
            return DomainResult.Unknown("Range domain statistics have the wrong dimension.")
        }
        var worst = 0.0
        for (index in features.indices) {
            if (min[index] > max[index]) {
                return DomainResult.Unknown("Range domain minimum exceeds maximum.")
            }
            val span = (max[index] - min[index]).coerceAtLeast(1e-12)
            val violation = when {
                features[index] < min[index] -> (min[index] - features[index]) / span
                features[index] > max[index] -> (features[index] - max[index]) / span
                else -> 0.0
            }
            if (violation > worst) worst = violation
        }
        return if (worst <= 0.0) {
            DomainResult.InDomain(0.0, threshold)
        } else {
            // The schema threshold is in Mahalanobis units; for range models the
            // threshold is treated as a normalised violation limit.
            if (worst <= threshold) DomainResult.InDomain(worst, threshold)
            else DomainResult.OutOfDomain(worst, threshold)
        }
    }
}

object UncertaintyMath {
    /** Two-sided normal 90% multiplier. */
    const val Z90 = 1.6448536269514722

    fun interval90(value: Double, rmse: Double): Uncertainty? {
        if (!value.isFinite() || !rmse.isFinite() || rmse < 0.0) return null
        val half = Z90 * rmse
        return Uncertainty(
            type = UncertaintyType.INTERVAL,
            level = 0.9,
            low = value - half,
            high = value + half,
            sd = null,
        )
    }

    fun fromMetrics(value: Double, metrics: ModelMetrics): Uncertainty? =
        interval90(value, metrics.rmse)
}

object PlsrInference {
    /**
     * Single-target PLSR: y = intercept + sum(coefficient_i * feature_i).
     * The vector is not clamped, rounded or constrained to a plausible range.
     */
    fun predict(features: DoubleArray, coefficients: List<Double>, intercept: Double): Double? {
        if (features.size != coefficients.size || features.isEmpty()) return null
        var value = intercept
        for (index in features.indices) {
            val coefficient = coefficients[index]
            if (!coefficient.isFinite()) return null
            value += coefficient * features[index]
        }
        return value.takeIf { it.isFinite() }
    }
}
