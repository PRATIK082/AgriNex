package com.agrinex.soil.core.analysis

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PlsrInferenceTest {
    @Test
    fun predictsInterceptPlusLinearCombination() {
        val features = DoubleArray(18) { it.toDouble() }
        val coefficients = List(18) { (it + 1).toDouble() / 10.0 }
        val value = PlsrInference.predict(features, coefficients, intercept = 0.5)
        val expected = 0.5 + features.indices.sumOf { features[it] * coefficients[it] }
        assertEquals(expected, value ?: Double.NaN, 1e-12)
    }

    @Test
    fun rejectsDimensionMismatchAndEmptyInput() {
        assertNull(PlsrInference.predict(DoubleArray(18), List(17) { 0.1 }, 0.0))
        assertNull(PlsrInference.predict(DoubleArray(0), emptyList(), 0.0))
    }

    @Test
    fun rejectsNonFiniteCoefficientsAndFeatures() {
        val features = DoubleArray(18) { 1.0 }
        val coefficients = List(18) { 0.1 }.toMutableList()
        coefficients[4] = Double.NaN
        assertNull(PlsrInference.predict(features, coefficients, 0.0))

        val badFeatures = features.copyOf()
        badFeatures[0] = Double.POSITIVE_INFINITY
        assertNull(PlsrInference.predict(badFeatures, List(18) { 0.1 }, 0.0))
    }

    @Test
    fun uncertaintyIntervalIsTwoSidedNinetyPercent() {
        val uncertainty = UncertaintyMath.interval90(value = 10.0, rmse = 2.0)
        assertEquals(0.9, uncertainty?.level ?: 0.0, 1e-12)
        assertEquals(10.0 - UncertaintyMath.Z90 * 2.0, uncertainty?.low ?: 0.0, 1e-9)
        assertEquals(10.0 + UncertaintyMath.Z90 * 2.0, uncertainty?.high ?: 0.0, 1e-9)
        assertNull(UncertaintyMath.interval90(10.0, -1.0))
    }
}
