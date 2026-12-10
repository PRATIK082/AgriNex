package com.agrinex.soil.core.analysis

import com.agrinex.soil.core.protocol.ChannelValidity

data class ReflectanceResult(
    val reflectance: Double?,
    val validity: ChannelValidity,
    val whiteDelta: Double,
)

/**
 * Reflectance is only computed when the white reference is meaningfully above
 * dark. No clamping: a negative ratio is reported as out_of_range instead of a
 * plausible-looking zero.
 */
object SpectrumMath {
    const val MIN_WHITE_DELTA = 100.0
    const val SATURATION_COUNTS = 65535.0
    const val LOW_SIGNAL_COUNTS = 500.0

    fun reflectance(
        sampleCount: Double,
        darkCount: Double,
        whiteCount: Double,
        minWhiteDelta: Double = MIN_WHITE_DELTA,
    ): ReflectanceResult {
        val delta = whiteCount - darkCount
        if (delta <= minWhiteDelta) {
            return ReflectanceResult(null, ChannelValidity.REFERENCE_INVALID, delta)
        }
        val ratio = (sampleCount - darkCount) / delta
        return if (ratio < 0.0) {
            ReflectanceResult(null, ChannelValidity.OUT_OF_RANGE, delta)
        } else {
            ReflectanceResult(ratio, ChannelValidity.VALID, delta)
        }
    }

    fun classifyCounts(rawCount: Double): ChannelValidity = when {
        rawCount >= SATURATION_COUNTS -> ChannelValidity.SATURATED
        rawCount < LOW_SIGNAL_COUNTS -> ChannelValidity.LOW_SIGNAL
        else -> ChannelValidity.VALID
    }

    fun mean(values: List<Double>): Double? {
        if (values.isEmpty()) return null
        return values.sum() / values.size
    }

    fun meanOf(values: List<Double?>): Double? {
        if (values.isEmpty() || values.any { it == null }) return null
        return values.filterNotNull().sum() / values.size
    }
}
