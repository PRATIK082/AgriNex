package com.agrinex.soil.core.analysis

import com.agrinex.soil.core.protocol.ChannelValidity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SpectrumMathTest {
    @Test
    fun zeroWhiteDeltaReturnsNoReflectance() {
        val result = SpectrumMath.reflectance(
            sampleCount = 500.0,
            darkCount = 100.0,
            whiteCount = 100.0,
        )
        assertNull(result.reflectance)
        assertEquals(ChannelValidity.REFERENCE_INVALID, result.validity)
        assertEquals(0.0, result.whiteDelta, 1e-12)
    }

    @Test
    fun whiteDeltaAtThresholdIsRejected() {
        val result = SpectrumMath.reflectance(
            sampleCount = 500.0,
            darkCount = 100.0,
            whiteCount = 200.0,
        )
        assertNull(result.reflectance)
        assertEquals(ChannelValidity.REFERENCE_INVALID, result.validity)
    }

    @Test
    fun validReflectanceIsNotClamped() {
        val result = SpectrumMath.reflectance(
            sampleCount = 300.0,
            darkCount = 100.0,
            whiteCount = 600.0,
        )
        assertEquals(0.4, result.reflectance ?: Double.NaN, 1e-12)
        assertEquals(ChannelValidity.VALID, result.validity)
    }

    @Test
    fun negativeRatioIsOutOfRangeAndNotZero() {
        val result = SpectrumMath.reflectance(
            sampleCount = 50.0,
            darkCount = 100.0,
            whiteCount = 600.0,
        )
        assertNull(result.reflectance)
        assertEquals(ChannelValidity.OUT_OF_RANGE, result.validity)
    }

    @Test
    fun countClassificationUsesDocumentedLimits() {
        assertEquals(ChannelValidity.SATURATED, SpectrumMath.classifyCounts(65535.0))
        assertEquals(ChannelValidity.LOW_SIGNAL, SpectrumMath.classifyCounts(499.0))
        assertEquals(ChannelValidity.VALID, SpectrumMath.classifyCounts(500.0))
    }

    @Test
    fun meansNeverHideMissingValues() {
        assertNull(SpectrumMath.meanOf(emptyList()))
        assertNull(SpectrumMath.meanOf(listOf(1.0, null, 3.0)))
        assertEquals(2.0, SpectrumMath.meanOf(listOf(1.0, 3.0)) ?: Double.NaN, 1e-12)
        assertEquals(2.0, SpectrumMath.mean(listOf(1.0, 2.0, 3.0)) ?: Double.NaN, 1e-12)
    }
}
