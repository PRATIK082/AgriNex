package com.agrinex.soil.export

import android.content.Context
import com.agrinex.soil.core.protocol.Scan
import java.io.File
import java.util.Locale

/**
 * Writes one row per measured band. No band is synthesised: the file always has
 * exactly the channels the device reported, and missing reflectance is an empty
 * cell rather than a substituted number.
 */
object CsvExporter {
    private const val HEADER =
        "scan_id,sample_id,mode,state,wavelength_nm,raw_replicates,raw_mean," +
            "calibrated_replicates,calibrated_mean,reflectance_replicates,reflectance_mean," +
            "validity,snr"

    fun write(context: Context, sampleId: String?, scan: Scan): File {
        val directory = File(context.cacheDir, "exports")
        if (!directory.exists() && !directory.mkdirs()) {
            throw IllegalStateException("Could not create the export directory.")
        }
        val safeId = scan.scanId.replace(Regex("[^A-Za-z0-9._-]"), "_")
        val file = File(directory, "spectrum-$safeId.csv")
        file.bufferedWriter(Charsets.UTF_8).use { writer ->
            writer.appendLine(HEADER)
            scan.channels.sortedBy { it.wavelengthNm }.forEach { channel ->
                val reflectance = channel.reflectance
                val row = listOf(
                    scan.scanId,
                    sampleId.orEmpty(),
                    scan.mode.name.lowercase(Locale.ROOT),
                    scan.state.name.lowercase(Locale.ROOT),
                    channel.wavelengthNm.toString(),
                    channel.rawCounts.joinToString("|"),
                    mean(channel.rawCounts.map { it.toDouble() }),
                    channel.calibrated?.joinToString("|").orEmpty(),
                    channel.calibrated?.let { mean(it) }.orEmpty(),
                    reflectance?.joinToString("|") { it?.let(::number) ?: "null" }.orEmpty(),
                    reflectance?.let { values ->
                        if (values.isEmpty() || values.any { it == null }) {
                            ""
                        } else {
                            mean(values.filterNotNull())
                        }
                    }.orEmpty(),
                    channel.validity.name.lowercase(Locale.ROOT),
                    channel.snr?.let(::number).orEmpty(),
                )
                writer.appendLine(row.joinToString(",") { cell(it) })
            }
        }
        return file
    }

    private fun mean(values: List<Double>): String {
        if (values.isEmpty() || values.any { !it.isFinite() }) return ""
        return number(values.average())
    }

    private fun number(value: Double): String =
        String.format(Locale.ROOT, "%.10g", value)

    private fun cell(value: String): String {
        val needsQuotes = value.any { it == ',' || it == '"' || it == '\n' || it == '\r' }
        if (!needsQuotes) return value
        return "\"" + value.replace("\"", "\"\"") + "\""
    }
}
