package com.agrinex.soil.core.analysis

import com.agrinex.soil.core.protocol.CoefficientDomain
import com.agrinex.soil.core.protocol.ModelDomain
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ApplicabilityDomainTest {
    private val featureCount = 18

    @Test
    fun rangeDomainSeparatesInsideAndOutside() {
        val domain = CoefficientDomain(
            method = "range",
            threshold = 0.5,
            min = List(featureCount) { 0.0 },
            max = List(featureCount) { 1.0 },
        )
        val manifest = ModelDomain(method = "range", threshold = 0.5)

        val inside = ApplicabilityDomain.check(manifest, domain, DoubleArray(featureCount) { 0.5 })
        assertTrue(inside is DomainResult.InDomain)

        val outsideRange = ApplicabilityDomain.check(
            manifest,
            domain,
            DoubleArray(featureCount) { 2.0 },
        )
        assertTrue(outsideRange is DomainResult.OutOfDomain)
        assertEquals(1.0, (outsideRange as DomainResult.OutOfDomain).distance, 1e-12)
    }

    @Test
    fun mahalanobisDomainUsesIdentityDistance() {
        val inverse = List(featureCount) { row ->
            List(featureCount) { column -> if (row == column) 1.0 else 0.0 }
        }
        val artifact = CoefficientDomain(
            method = "mahalanobis",
            threshold = 3.5,
            mean = List(featureCount) { 0.0 },
            covarianceInverse = inverse,
        )
        val manifest = ModelDomain(method = "mahalanobis", threshold = 3.5)

        val inside = ApplicabilityDomain.check(
            manifest,
            artifact,
            DoubleArray(featureCount) { 0.1 },
        )
        assertTrue(inside is DomainResult.InDomain)

        val outside = ApplicabilityDomain.check(
            manifest,
            artifact,
            DoubleArray(featureCount) { 1.0 },
        )
        assertTrue(outside is DomainResult.OutOfDomain)
    }

    @Test
    fun missingOrBrokenStatisticNeverBecomesInDomain() {
        val manifest = ModelDomain(method = "mahalanobis", threshold = 3.5)
        val mismatched = CoefficientDomain(method = "range", threshold = 3.5)
        val result = ApplicabilityDomain.check(
            manifest,
            mismatched,
            DoubleArray(featureCount) { 0.0 },
        )
        assertTrue(result is DomainResult.Unknown)

        val zeroThreshold = ApplicabilityDomain.check(
            ModelDomain(method = "range", threshold = 0.0),
            CoefficientDomain(
                method = "range",
                threshold = 0.0,
                min = List(featureCount) { 0.0 },
                max = List(featureCount) { 1.0 },
            ),
            DoubleArray(featureCount) { 0.5 },
        )
        assertTrue(zeroThreshold is DomainResult.Unknown)

        val unsupported = ApplicabilityDomain.check(
            ModelDomain(method = "pca_knn", threshold = 1.0),
            CoefficientDomain(method = "pca_knn", threshold = 1.0),
            DoubleArray(featureCount) { 0.5 },
        )
        assertTrue(unsupported is DomainResult.Unknown)
    }
}
