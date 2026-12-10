package com.agrinex.soil.report

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import com.agrinex.soil.core.analysis.MatrixFingerprint
import com.agrinex.soil.core.protocol.Illumination
import java.io.File
import java.io.FileOutputStream
import java.util.Locale

/**
 * Deterministic matrix report: the 18x8 optical fingerprint, derived features and the list of
 * soil parameters that still require laboratory analysis. No timestamp or random value is added,
 * so the same fingerprint always produces the same bytes.
 */
object MatrixReportGenerator {

    data class Row(
        val parameter: String,
        val value: String?,
        val minimum: String,
        val maximum: String,
        val unit: String,
        val evidence: String,
        val note: String,
    )

    private data class LabExpectation(val name: String, val unit: String)

    private val LAB_EXPECTATIONS = listOf(
        LabExpectation("pH", "pH"),
        LabExpectation("Organic carbon", "g/kg"),
        LabExpectation("Available nitrogen", "mg/kg"),
        LabExpectation("Available phosphorus", "mg/kg"),
        LabExpectation("Available sulphur", "mg/kg"),
        LabExpectation("Boron", "mg/kg"),
        LabExpectation("Copper", "mg/kg"),
        LabExpectation("Iron", "mg/kg"),
        LabExpectation("Magnesium", "cmol(+)/kg"),
        LabExpectation("Zinc", "mg/kg"),
        LabExpectation("Microbial activity", "index"),
    )

    /** Pure row builder so the table content can be unit-tested without Android graphics. */
    fun buildRows(fingerprint: MatrixFingerprint): List<Row> {
        val derived = fingerprint.features.map { feature ->
            Row(
                parameter = feature.label,
                value = feature.value?.let { format(it) },
                minimum = "not established",
                maximum = "not established",
                unit = feature.unit.ifBlank { "ratio" },
                evidence = "derived",
                note = feature.reason ?: "Derived from instrument counts.",
            )
        }
        val lab = LAB_EXPECTATIONS.map { expectation ->
            Row(
                parameter = expectation.name,
                value = null,
                minimum = "not established",
                maximum = "not established",
                unit = expectation.unit,
                evidence = "not measured",
                note = "Requires a laboratory method; the 18-band sensor is not an elemental assay.",
            )
        }
        return derived + lab
    }

    fun generate(context: Context, fingerprint: MatrixFingerprint): Result<File> = runCatching {
        val safeId = fingerprint.sampleId.replace(Regex("[^A-Za-z0-9._-]"), "_")
        val dir = File(context.cacheDir, "reports").apply { mkdirs() }
        val file = File(dir, "matrix-$safeId.pdf")
        val document = PdfDocument()
        val layout = Layout(document)
        try {
            layout.title("AgriNex Soil Matrix Report")
            layout.line("Sample: ${fingerprint.sampleId}")
            layout.line("Measured states: ${fingerprint.cells.size} of 8")
            layout.line("Fingerprint complete: ${if (fingerprint.isComplete()) "yes" else "no"}")
            layout.line(
                "Evidence: every value below is either a derived instrument index or explicitly " +
                    "not measured. The sensor does not measure soil chemistry directly.",
            )
            if (fingerprint.warnings.isNotEmpty()) {
                layout.section("Warnings")
                fingerprint.warnings.forEach { layout.line("- $it") }
            }

            layout.section("Reported parameters (value / minimum / maximum / unit)")
            layout.tableHeader()
            buildRows(fingerprint).forEach { row -> layout.row(row) }

            layout.section("Derived feature formulas")
            fingerprint.features.forEach { feature ->
                layout.line("${feature.label}: ${feature.formula}")
            }

            layout.section("18 x 8 raw-count fingerprint")
            layout.matrixHeader()
            MatrixFingerprint.WAVELENGTHS_NM.forEach { wavelength ->
                layout.matrixRow(wavelength, fingerprint)
            }

            layout.section("Limitations")
            layout.line(
                "Ambient and LED combinations are instrument states, not soil-property measurements. " +
                    "Minimum and maximum reference values are not established for this device and are " +
                    "never filled with guessed numbers.",
            )
            layout.line(
                "pH, organic carbon, nitrogen, phosphorus, sulphur, boron, copper, iron, magnesium, " +
                    "zinc and microbial activity require validated laboratory methods and site-specific " +
                    "calibration.",
            )
            layout.line("No fertiliser, irrigation or land-management decision may be derived from this report.")
            layout.finish()
            FileOutputStream(file).use { document.writeTo(it) }
        } finally {
            document.close()
        }
        file
    }

    private fun format(value: Double): String = String.format(Locale.US, "%.4f", value)

    private class Layout(private val document: PdfDocument) {
        private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        private val pageWidth = 595
        private val pageHeight = 842
        private val margin = 40f
        private val bottom = pageHeight - 40f
        private var page: PdfDocument.Page = newPage(1)
        private var canvas: Canvas = page.canvas
        private var y = margin
        private var pageNumber = 1

        init {
            paint.color = Color.BLACK
            paint.textSize = 10f
        }

        private fun newPage(number: Int): PdfDocument.Page {
            val info = PdfDocument.PageInfo.Builder(pageWidth, pageHeight, number).create()
            return document.startPage(info)
        }

        private fun ensure(height: Float) {
            if (y + height <= bottom) return
            drawFooter()
            document.finishPage(page)
            pageNumber += 1
            page = newPage(pageNumber)
            canvas = page.canvas
            y = margin
        }

        private fun drawFooter() {
            paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.NORMAL)
            paint.textSize = 8f
            paint.color = Color.DKGRAY
            canvas.drawText("AgriNex Soil Analyser - page $pageNumber", margin, pageHeight - 20f, paint)
            paint.color = Color.BLACK
            paint.textSize = 10f
        }

        fun title(text: String) {
            ensure(30f)
            paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            paint.textSize = 16f
            canvas.drawText(text, margin, y, paint)
            y += 24f
            paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.NORMAL)
            paint.textSize = 10f
        }

        fun section(text: String) {
            ensure(26f)
            y += 8f
            paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            paint.textSize = 12f
            canvas.drawText(text, margin, y, paint)
            y += 16f
            paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.NORMAL)
            paint.textSize = 10f
        }

        fun line(text: String) {
            val lines = wrap(text, pageWidth - margin * 2)
            lines.forEach { part ->
                ensure(14f)
                canvas.drawText(part, margin, y, paint)
                y += 14f
            }
        }

        private fun wrap(text: String, width: Float): List<String> {
            val words = text.split(' ')
            val result = mutableListOf<String>()
            var current = ""
            words.forEach { word ->
                val candidate = if (current.isEmpty()) word else "$current $word"
                if (paint.measureText(candidate) <= width) {
                    current = candidate
                } else {
                    if (current.isNotEmpty()) result.add(current)
                    current = word
                }
            }
            if (current.isNotEmpty()) result.add(current)
            return result.ifEmpty { listOf("") }
        }

        private fun columns(): FloatArray =
            floatArrayOf(margin, margin + 125f, margin + 205f, margin + 275f, margin + 345f, margin + 430f)

        fun tableHeader() {
            ensure(16f)
            paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            paint.textSize = 8f
            val x = columns()
            canvas.drawText("Parameter", x[0], y, paint)
            canvas.drawText("Value", x[1], y, paint)
            canvas.drawText("Minimum", x[2], y, paint)
            canvas.drawText("Maximum", x[3], y, paint)
            canvas.drawText("Unit", x[4], y, paint)
            canvas.drawText("Evidence", x[5], y, paint)
            paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.NORMAL)
            paint.textSize = 9f
            y += 14f
        }

        fun row(row: Row) {
            ensure(26f)
            val x = columns()
            val value = row.value ?: "-"
            canvas.drawText(clip(row.parameter, 120f), x[0], y, paint)
            canvas.drawText(value, x[1], y, paint)
            canvas.drawText(row.minimum, x[2], y, paint)
            canvas.drawText(row.maximum, x[3], y, paint)
            canvas.drawText(row.unit, x[4], y, paint)
            canvas.drawText(row.evidence, x[5], y, paint)
            y += 12f
            canvas.drawText(clip(row.note, pageWidth - margin * 2 - 8f), margin + 8f, y, paint)
            y += 14f
        }

        fun matrixHeader() {
            ensure(16f)
            paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            paint.textSize = 7f
            var x = margin + 34f
            canvas.drawText("nm", margin, y, paint)
            MatrixFingerprint.ILLUMINATION_ORDER.forEach { illumination ->
                canvas.drawText(shortLabel(illumination), x, y, paint)
                x += 62f
            }
            paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.NORMAL)
            paint.textSize = 8f
            y += 13f
        }

        fun matrixRow(wavelength: Int, fingerprint: MatrixFingerprint) {
            ensure(13f)
            canvas.drawText(wavelength.toString(), margin, y, paint)
            var x = margin + 34f
            MatrixFingerprint.ILLUMINATION_ORDER.forEach { illumination ->
                val cell = fingerprint.cells[illumination]?.get(wavelength)
                val text = cell?.meanRawCounts?.let { String.format(Locale.US, "%.0f", it) } ?: "-"
                canvas.drawText(text, x, y, paint)
                x += 62f
            }
            y += 12f
        }

        private fun shortLabel(illumination: Illumination): String = when (illumination) {
            Illumination.AMBIENT -> "Amb"
            Illumination.UV -> "UV"
            Illumination.WHITE -> "White"
            Illumination.IR -> "IR"
            Illumination.UV_WHITE -> "UV+W"
            Illumination.UV_IR -> "UV+IR"
            Illumination.WHITE_IR -> "W+IR"
            Illumination.ALL -> "All"
        }

        private fun clip(text: String, width: Float): String {
            if (paint.measureText(text) <= width) return text
            var cut = text
            while (cut.length > 4 && paint.measureText("$cut...") > width) {
                cut = cut.dropLast(1)
            }
            return "$cut..."
        }

        fun finish() {
            drawFooter()
            document.finishPage(page)
        }
    }
}
