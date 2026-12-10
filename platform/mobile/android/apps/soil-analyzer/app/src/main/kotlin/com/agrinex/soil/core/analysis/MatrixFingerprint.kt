package com.agrinex.soil.core.analysis

import com.agrinex.soil.core.protocol.ChannelValidity
import com.agrinex.soil.core.protocol.Illumination
import com.agrinex.soil.core.protocol.Scan
import com.agrinex.soil.core.protocol.ScanState
import kotlin.math.abs

/**
 * One cell of the 18 x 8 optical fingerprint: the mean of the valid
 * replicates for a single wavelength under a single LED state.
 *
 * Values are instrument-relative. A cell is not a laboratory measurement and
 * carries no soil-property claim.
 */
data class MatrixCell(
    val illumination: Illumination,
    val wavelengthNm: Int,
    val meanRawCounts: Double?,
    val meanReflectance: Double?,
    val validity: ChannelValidity,
    val replicates: Int,
)

/** A named feature computed from the fingerprint. Always evidence class derived. */
data class DerivedFeature(
    val id: String,
    val label: String,
    val value: Double?,
    val unit: String,
    val formula: String,
    val reason: String? = null,
)

/**
 * 18 channels x 8 LED states. Missing scans leave cells absent rather than
 * zero, and derived features that need a missing cell return null with a
 * reason. Order is fixed so reports and tests are deterministic.
 */
data class MatrixFingerprint(
    val sampleId: String,
    val cells: Map<Illumination, Map<Int, MatrixCell>>,
    val features: List<DerivedFeature>,
    val warnings: List<String>,
) {
    fun raw(illumination: Illumination, wavelengthNm: Int): Double? =
        cells[illumination]?.get(wavelengthNm)?.meanRawCounts

    fun reflectance(illumination: Illumination, wavelengthNm: Int): Double? =
        cells[illumination]?.get(wavelengthNm)?.meanReflectance

    fun isComplete(): Boolean =
        ILLUMINATION_ORDER.all { illumination ->
            WAVELENGTHS_NM.all { cells[illumination]?.containsKey(it) == true }
        }

    companion object {
        val ILLUMINATION_ORDER: List<Illumination> = listOf(
            Illumination.AMBIENT,
            Illumination.UV,
            Illumination.WHITE,
            Illumination.IR,
            Illumination.UV_WHITE,
            Illumination.UV_IR,
            Illumination.WHITE_IR,
            Illumination.ALL,
        )
        val WAVELENGTHS_NM: List<Int> = listOf(
            410, 435, 460, 485, 510, 535, 560, 585, 610,
            645, 680, 705, 730, 760, 810, 860, 900, 940,
        )
    }
}

object MatrixFingerprintBuilder {

    fun build(sampleId: String, scans: List<Scan>): MatrixFingerprint {
        val warnings = mutableListOf<String>()
        val byIllumination = mutableMapOf<Illumination, Scan>()
        for (scan in scans) {
            if (scan.state != ScanState.COMPLETE) continue
            if (scan.channels.size != MatrixFingerprint.WAVELENGTHS_NM.size) {
                warnings += "Scan ${scan.scanId} has ${scan.channels.size} channels and was ignored."
                continue
            }
            val previous = byIllumination[scan.illumination]
            if (previous == null || scan.sequence > previous.sequence) {
                byIllumination[scan.illumination] = scan
            }
        }

        val cells = linkedMapOf<Illumination, Map<Int, MatrixCell>>()
        for (illumination in MatrixFingerprint.ILLUMINATION_ORDER) {
            val scan = byIllumination[illumination]
            if (scan == null) {
                warnings += "No complete ${illumination.wire} scan for this sample."
                continue
            }
            val row = linkedMapOf<Int, MatrixCell>()
            for (wavelength in MatrixFingerprint.WAVELENGTHS_NM) {
                val channel = scan.channels.firstOrNull { it.wavelengthNm == wavelength }
                if (channel == null) {
                    warnings += "Scan ${scan.scanId} is missing ${wavelength} nm."
                    continue
                }
                row[wavelength] = MatrixCell(
                    illumination = illumination,
                    wavelengthNm = wavelength,
                    meanRawCounts = mean(channel.rawCounts.map { it.toDouble() }),
                    meanReflectance = meanOrNull(channel.reflectance.orEmpty().map { it }),
                    validity = channel.validity,
                    replicates = channel.rawCounts.size,
                )
            }
            cells[illumination] = row
        }

        return MatrixFingerprint(
            sampleId = sampleId,
            cells = cells,
            features = features(sampleId, cells),
            warnings = warnings,
        )
    }

    private fun features(
        sampleId: String,
        cells: Map<Illumination, Map<Int, MatrixCell>>,
    ): List<DerivedFeature> {
        fun raw(illumination: Illumination, wavelength: Int): Double? =
            cells[illumination]?.get(wavelength)?.meanRawCounts

        fun meanRange(illumination: Illumination, from: Int, to: Int): Double? {
            val values = MatrixFingerprint.WAVELENGTHS_NM
                .filter { it in from..to }
                .mapNotNull { raw(illumination, it) }
            return if (values.isEmpty()) null else values.average()
        }

        fun ratio(id: String, label: String, numerator: Double?, denominator: Double?, formula: String): DerivedFeature {
            val value = if (numerator != null && denominator != null && abs(denominator) > 1e-9) {
                numerator / denominator
            } else {
                null
            }
            return DerivedFeature(
                id = id,
                label = label,
                value = value,
                unit = "ratio",
                formula = formula,
                reason = if (value == null) "One or both bands are missing or the denominator is zero." else null,
            )
        }

        val uv485 = raw(Illumination.UV, 485)
        val white485 = raw(Illumination.WHITE, 485)
        val uv535 = raw(Illumination.UV, 535)
        val white535 = raw(Illumination.WHITE, 535)
        val vis = meanRange(Illumination.WHITE, 410, 705)
        val nir = meanRange(Illumination.WHITE, 730, 940)
        val uvWhite485 = raw(Illumination.UV_WHITE, 485)
        val whiteIr810 = raw(Illumination.WHITE_IR, 810)
        val white810 = raw(Illumination.WHITE, 810)
        val ambient = meanRange(Illumination.AMBIENT, 410, 940)
        val white460 = raw(Illumination.WHITE, 460)
        val white680 = raw(Illumination.WHITE, 680)

        return listOf(
            ratio(
                "uv_fluorescence_485",
                "UV fluorescence ratio at 485 nm",
                uv485,
                white485,
                "UV(485) / White(485)",
            ),
            ratio(
                "uv_fluorescence_535",
                "UV fluorescence ratio at 535 nm",
                uv535,
                white535,
                "UV(535) / White(535)",
            ),
            ratio(
                "nir_vis_brightness",
                "NIR / visible brightness",
                nir,
                vis,
                "mean White(730..940) / mean White(410..705)",
            ),
            DerivedFeature(
                id = "visible_brightness",
                label = "Mean visible raw counts (410–705 nm)",
                value = vis,
                unit = "counts",
                formula = "mean White(410..705)",
                reason = if (vis == null) "White scan is missing." else null,
            ),
            DerivedFeature(
                id = "nir_brightness",
                label = "Mean NIR raw counts (730–940 nm)",
                value = nir,
                unit = "counts",
                formula = "mean White(730..940)",
                reason = if (nir == null) "White scan is missing." else null,
            ),
            ratio(
                "uv_white_delta_485",
                "UV+White excess at 485 nm",
                uvWhite485?.minus(white485 ?: Double.NaN)?.takeIf { !it.isNaN() },
                white485,
                "(UV+White(485) - White(485)) / White(485)",
            ),
            ratio(
                "white_ir_delta_810",
                "White+IR excess at 810 nm",
                whiteIr810?.minus(white810 ?: Double.NaN)?.takeIf { !it.isNaN() },
                white810,
                "(White+IR(810) - White(810)) / White(810)",
            ),
            ratio(
                "visible_slope_460_680",
                "Visible slope 460–680 nm",
                white680?.minus(white460 ?: Double.NaN)?.takeIf { !it.isNaN() },
                white460,
                "(White(680) - White(460)) / White(460)",
            ),
            DerivedFeature(
                id = "ambient_background",
                label = "Ambient background (410–940 nm)",
                value = ambient,
                unit = "counts",
                formula = "mean Ambient(410..940)",
                reason = if (ambient == null) "Ambient scan is missing." else null,
            ),
            DerivedFeature(
                id = "matrix_completeness",
                label = "Optical fingerprint completeness",
                value = cells.count { it.value.isNotEmpty() } / 8.0,
                unit = "fraction",
                formula = "states captured / 8",
            ),
        ).map { feature ->
            // The fingerprint is instrument-relative until a validated model
            // exists; keep the reason explicit for every derived feature.
            if (feature.value == null) feature else feature.copy(
                reason = "Derived from instrument counts; not a soil-property measurement.",
            )
        }
    }

    private fun mean(values: List<Double>): Double? =
        if (values.isEmpty()) null else values.average()

    private fun meanOrNull(values: List<Double?>): Double? {
        val present = values.filterNotNull()
        return if (present.isEmpty()) null else present.average()
    }
}
