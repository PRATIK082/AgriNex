package com.agrinex.soil.core.analysis

import com.agrinex.soil.core.protocol.Scan
import com.agrinex.soil.core.protocol.ScanChannel
import com.agrinex.soil.core.protocol.SensorSpec
import kotlin.math.abs
import kotlin.math.sqrt

sealed interface PreprocessResult {
    data class Success(
        val values: DoubleArray,
        val mode: String,
        val steps: List<String>,
    ) : PreprocessResult

    data class Failure(val reason: String) : PreprocessResult
}

/**
 * Manifest-driven preprocessing. Tokens are applied in the order published in
 * the manifest. "dark_subtract" and "white_normalise" are device-side steps:
 * they are validated as requiring reflectance but are not applied twice.
 */
object SpectrumPreprocessing {
    fun apply(scan: Scan, tokens: List<String>): PreprocessResult {
        val channels = scan.channels.sortedBy { it.wavelengthNm }
        if (channels.size != SensorSpec.CHANNEL_COUNT) {
            return PreprocessResult.Failure("Expected 18 spectral bands, found ${channels.size}.")
        }
        if (channels.map { it.wavelengthNm } != SensorSpec.WAVELENGTHS_NM) {
            return PreprocessResult.Failure("Spectral bands do not match the protocol v1 18-band set.")
        }
        var values: DoubleArray? = null
        var mode: String? = null
        val steps = mutableListOf<String>()
        for (rawToken in tokens) {
            val token = rawToken.trim().lowercase()
            when {
                token == "raw" -> {
                    if (mode == "reflectance") {
                        return PreprocessResult.Failure("Manifest selects both raw and reflectance input.")
                    }
                    val vector = channelMeans(channels) { channel ->
                        channel.rawCounts.map { it.toDouble() }
                    } ?: return PreprocessResult.Failure("Raw replicate counts are incomplete.")
                    values = vector
                    mode = "raw"
                    steps += token
                }
                token == "reflectance" -> {
                    if (mode == "raw") {
                        return PreprocessResult.Failure("Manifest selects both raw and reflectance input.")
                    }
                    val vector = channelMeans(channels) { channel ->
                        val reflectance = channel.reflectance
                            ?: return@channelMeans null
                        if (reflectance.size != channel.rawCounts.size || reflectance.any { it == null }) {
                            return@channelMeans null
                        }
                        reflectance.map { it!! }
                    } ?: return PreprocessResult.Failure(
                        "Reflectance is missing or null for at least one band; no model is run.",
                    )
                    values = vector
                    mode = "reflectance"
                    steps += token
                }
                token == "dark_subtract" || token == "white_normalise" -> {
                    if (mode == null) {
                        return PreprocessResult.Failure("$token requires a selected spectral vector.")
                    }
                    if (mode != "reflectance") {
                        return PreprocessResult.Failure("$token requires reflectance input, not $mode.")
                    }
                    steps += token
                }
                token == "snv" -> {
                    val vector = values
                        ?: return PreprocessResult.Failure("SNV appears before a spectral vector is selected.")
                    val standardised = snv(vector)
                        ?: return PreprocessResult.Failure("SNV is undefined because the spectrum has zero variance.")
                    values = standardised
                    steps += token
                }
                SG_PATTERN.matches(token) -> {
                    val vector = values
                        ?: return PreprocessResult.Failure("$token appears before a spectral vector is selected.")
                    val match = SG_PATTERN.matchEntire(token)!!
                    val derivative = match.groupValues[1].toInt()
                    val window = match.groupValues[2].toInt()
                    val polyOrder = match.groupValues[3].toInt()
                    val derived = savitzkyGolay(vector, window, polyOrder, derivative)
                        ?: return PreprocessResult.Failure(
                            "Invalid Savitzky-Golay parameters in $token (window $window, order $polyOrder, derivative $derivative).",
                        )
                    values = derived
                    steps += token
                }
                else -> return PreprocessResult.Failure("Unsupported preprocessing token '$rawToken'.")
            }
        }
        val vector = values ?: return PreprocessResult.Failure("Manifest does not select raw or reflectance input.")
        if (vector.size != SensorSpec.CHANNEL_COUNT) {
            return PreprocessResult.Failure("Preprocessed vector has ${vector.size} values, expected 18.")
        }
        if (vector.any { !it.isFinite() }) {
            return PreprocessResult.Failure("Preprocessing produced a non-finite value.")
        }
        return PreprocessResult.Success(vector, mode ?: "unknown", steps)
    }

    fun snv(values: DoubleArray): DoubleArray? {
        if (values.isEmpty()) return null
        val mean = values.average()
        val variance = values.sumOf { (it - mean) * (it - mean) } / values.size
        if (variance <= 1e-12) return null
        val sd = sqrt(variance)
        return DoubleArray(values.size) { (values[it] - mean) / sd }
    }

    /**
     * Savitzky-Golay derivative at each point with symmetric edge reflection.
     * The kernel is solved from the local polynomial normal equations; no
     * external numeric library is used.
     */
    fun savitzkyGolay(
        values: DoubleArray,
        window: Int,
        polyOrder: Int,
        derivative: Int,
    ): DoubleArray? {
        if (window < 3 || window % 2 == 0) return null
        if (polyOrder < 0 || polyOrder >= window) return null
        if (derivative < 0 || derivative > polyOrder) return null
        val half = window / 2
        if (values.size < window) return null
        val kernel = sgKernel(half, polyOrder, derivative) ?: return null
        return DoubleArray(values.size) { index ->
            var sum = 0.0
            for (offset in -half..half) {
                val source = reflect(index + offset, values.size)
                sum += kernel[offset + half] * values[source]
            }
            sum
        }
    }

    private fun sgKernel(half: Int, polyOrder: Int, derivative: Int): DoubleArray? {
        val size = polyOrder + 1
        val normal = Array(size) { DoubleArray(size) }
        val target = DoubleArray(size)
        for (offset in -half..half) {
            for (row in 0 until size) {
                val left = Math.pow(offset.toDouble(), row.toDouble())
                for (column in 0 until size) {
                    val right = Math.pow(offset.toDouble(), column.toDouble())
                    normal[row][column] += left * right
                }
            }
        }
        target[derivative] = factorial(derivative).toDouble()
        val solution = solve(normal, target) ?: return null
        return DoubleArray(2 * half + 1) { index ->
            val offset = index - half
            var weight = 0.0
            for (power in 0 until size) {
                weight += solution[power] * Math.pow(offset.toDouble(), power.toDouble())
            }
            weight
        }
    }

    private fun solve(matrix: Array<DoubleArray>, vector: DoubleArray): DoubleArray? {
        val n = vector.size
        val a = Array(n) { row -> DoubleArray(n + 1) { col ->
            if (col < n) matrix[row][col] else vector[row]
        } }
        for (pivot in 0 until n) {
            var best = pivot
            for (row in pivot + 1 until n) {
                if (abs(a[row][pivot]) > abs(a[best][pivot])) best = row
            }
            if (abs(a[best][pivot]) < 1e-12) return null
            if (best != pivot) {
                val tmp = a[pivot]
                a[pivot] = a[best]
                a[best] = tmp
            }
            val divisor = a[pivot][pivot]
            for (col in pivot until n + 1) a[pivot][col] /= divisor
            for (row in 0 until n) {
                if (row == pivot) continue
                val factor = a[row][pivot]
                if (factor == 0.0) continue
                for (col in pivot until n + 1) {
                    a[row][col] -= factor * a[pivot][col]
                }
            }
        }
        return DoubleArray(n) { a[it][n] }
    }

    private fun reflect(index: Int, size: Int): Int {
        var value = index
        while (value < 0 || value >= size) {
            value = if (value < 0) -value - 1 else 2 * size - value - 1
        }
        return value
    }

    private fun factorial(value: Int): Long {
        var result = 1L
        for (i in 2..value) result *= i
        return result
    }

    private fun channelMeans(
        channels: List<ScanChannel>,
        values: (ScanChannel) -> List<Double>?,
    ): DoubleArray? {
        val result = DoubleArray(channels.size)
        channels.forEachIndexed { index, channel ->
            val channelValues = values(channel) ?: return null
            if (channelValues.isEmpty()) return null
            result[index] = channelValues.average()
        }
        return result
    }

    private val SG_PATTERN = Regex("^sg(\\d+)_(\\d+)_(\\d+)$")
}
