package com.agrinex.soil.report

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import com.agrinex.soil.R
import com.agrinex.soil.core.protocol.ParameterRecord
import com.agrinex.soil.core.protocol.Sample
import com.agrinex.soil.core.protocol.Scan
import com.agrinex.soil.core.protocol.ScanChannel
import com.agrinex.soil.core.protocol.ScanState
import com.agrinex.soil.util.CategorySection
import com.agrinex.soil.util.domainRes
import com.agrinex.soil.util.evidenceRes
import com.agrinex.soil.util.formatNumber
import com.agrinex.soil.util.moistureRes
import com.agrinex.soil.util.preparationRes
import com.agrinex.soil.util.sectionFor
import java.io.File
import java.io.FileOutputStream
import kotlin.math.ceil
import kotlin.math.max

/**
 * Native, deterministic PDF report. Layout is content driven: the same stored
 * sample, scan and records always produce the same pages. No current timestamp,
 * random id, network call or device access is involved.
 */
class SoilReportGenerator(private val context: Context) {

    fun generate(
        sample: Sample,
        scan: Scan?,
        records: List<ParameterRecord>,
        integrityWarnings: List<String>,
        rawJsonPath: String? = null,
    ): File {
        val directory = File(context.cacheDir, "reports")
        if (!directory.exists() && !directory.mkdirs()) {
            throw IllegalStateException("Could not create the report directory.")
        }
        val safeId = sample.sampleId.replace(Regex("[^A-Za-z0-9._-]"), "_")
        val file = File(directory, "report-$safeId.pdf")
        val layout = Layout(sample.sampleId)
        try {
            layout.title()
            layout.site(sample)
            layout.qualityControl(scan)
            if (scan != null) {
                layout.spectrum(scan)
                layout.parameterSections(records)
                layout.limitations(records, integrityWarnings)
                layout.rawAppendix(scan, rawJsonPath)
            } else {
                layout.paragraph(context.getString(R.string.report_no_scan))
                layout.parameterSections(records)
                layout.limitations(records, integrityWarnings)
            }
            layout.finish()
            FileOutputStream(file).use { out -> layout.document.writeTo(out) }
        } finally {
            layout.close()
        }
        return file
    }

    private inner class Layout(private val sampleId: String) {
        val document = PdfDocument()
        private var page: PdfDocument.Page? = null
        private var canvas: Canvas? = null
        private var pageNumber = 0
        private var y = 0f

        private val titlePaint = textPaint(19f, true)
        private val h1Paint = textPaint(12.5f, true)
        private val h2Paint = textPaint(10.5f, true)
        private val bodyPaint = textPaint(9f, false)
        private val smallPaint = textPaint(8f, false)
        private val tinyPaint = textPaint(7.2f, false)
        private val monoPaint = textPaint(6.9f, false).apply {
            typeface = Typeface.create(Typeface.MONOSPACE, Typeface.NORMAL)
        }
        private val labelPaint = textPaint(8f, true)
        private val linePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(180, 180, 172)
            strokeWidth = 0.7f
            style = Paint.Style.STROKE
        }
        private val rulePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(205, 205, 196)
            strokeWidth = 0.5f
        }
        private val barPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.FILL
            color = Color.rgb(27, 94, 58)
        }
        private val barInvalidPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.FILL
            color = Color.rgb(150, 146, 136)
        }

        fun title() {
            startPage()
            y += 4f
            drawText(context.getString(R.string.report_header), MARGIN, titlePaint)
            y += lineHeight(titlePaint) + 4f
            drawText(sampleId, MARGIN, h2Paint, MUTED)
            y += lineHeight(h2Paint) + 8f
            paragraph(context.getString(R.string.report_evidence_statement), smallPaint, MUTED)
            rule()
        }

        fun site(sample: Sample) {
            heading(context.getString(R.string.report_section_site))
            keyValue(context.getString(R.string.history_sample_id), sample.sampleId)
            if (!sample.farmId.isNullOrBlank()) {
                keyValue(context.getString(R.string.history_farm), sample.farmId)
            }
            if (!sample.fieldId.isNullOrBlank()) {
                keyValue(context.getString(R.string.history_field), sample.fieldId)
            }
            keyValue(context.getString(R.string.history_collected), sample.collectedAtUtc.take(10))
            val depth = formatNumber(sample.depthCm, 1) + " " + context.getString(R.string.unit_cm)
            keyValue(context.getString(R.string.history_depth), depth)
            keyValue(
                context.getString(R.string.history_preparation),
                context.getString(preparationRes(sample.preparation)),
            )
            keyValue(
                context.getString(R.string.history_moisture),
                context.getString(moistureRes(sample.moistureState)),
            )
            if (!sample.operator.isNullOrBlank()) {
                keyValue(context.getString(R.string.history_operator), sample.operator)
            }
            sample.location?.let { location ->
                val accuracy = location.accuracyM?.let { " ±${formatNumber(it, 0)} m" }.orEmpty()
                keyValue(
                    context.getString(R.string.history_location),
                    "${formatNumber(location.lat, 6)}, ${formatNumber(location.lon, 6)}$accuracy",
                )
            }
            if (!sample.notes.isNullOrBlank()) {
                keyValue(context.getString(R.string.history_notes), sample.notes)
            }
        }

        fun qualityControl(scan: Scan?) {
            heading(context.getString(R.string.report_section_qc))
            if (scan == null) {
                paragraph(context.getString(R.string.report_no_scan), bodyPaint)
                return
            }
            keyValue(
                context.getString(R.string.report_label_qc),
                if (scan.qc.passed) {
                    context.getString(R.string.spectrum_qc_passed)
                } else {
                    context.getString(R.string.spectrum_qc_failed)
                },
            )
            keyValue(context.getString(R.string.common_scan), scan.scanId)
            keyValue(
                context.getString(R.string.spectrum_qc),
                context.getString(R.string.spectrum_valid_channels, scan.qc.validChannels),
            )
            keyValue(
                context.getString(R.string.spectrum_saturated),
                scan.qc.saturatedChannels.takeIf { it.isNotEmpty() }
                    ?.joinToString(", ") { "$it nm" }
                    ?: context.getString(R.string.report_none),
            )
            keyValue(
                context.getString(R.string.spectrum_low_signal),
                scan.qc.lowSignalChannels.takeIf { it.isNotEmpty() }
                    ?.joinToString(", ") { "$it nm" }
                    ?: context.getString(R.string.report_none),
            )
            scan.qc.meanSnr?.let {
                keyValue(context.getString(R.string.spectrum_snr), formatNumber(it, 1))
            }
            scan.qc.whiteDeltaMin?.let {
                keyValue(
                    context.getString(R.string.report_label_white_delta),
                    formatNumber(it, 1),
                )
            }
            val dark = scan.references?.dark
            val white = scan.references?.white
            keyValue(
                context.getString(R.string.spectrum_reference_dark),
                dark?.validity?.name?.lowercase() ?: context.getString(R.string.report_none),
            )
            keyValue(
                context.getString(R.string.spectrum_reference_white),
                white?.validity?.name?.lowercase() ?: context.getString(R.string.report_none),
            )
            keyValue(context.getString(R.string.device_state), scan.state.name.lowercase())
            keyValue(context.getString(R.string.scan_replicates), scan.replicates.toString())
            keyValue(
                context.getString(R.string.scan_integration),
                formatNumber(scan.integrationMs, 2) + " ms",
            )
            keyValue(context.getString(R.string.scan_gain), "${scan.gain}×")
            keyValue(context.getString(R.string.device_firmware), scan.firmwareVersion)
            keyValue(
                context.getString(R.string.device_calibration),
                scan.calibrationRevision.toString(),
            )
            scan.rawChecksum?.let {
                keyValue(context.getString(R.string.report_raw_checksum), it, mono = true)
            }
        }

        fun spectrum(scan: Scan) {
            heading(context.getString(R.string.report_section_spectrum))
            if (scan.state != ScanState.COMPLETE || scan.channels.isEmpty()) {
                paragraph(context.getString(R.string.spectrum_scan_missing), bodyPaint)
                return
            }
            drawSpectrum(scan)
            paragraph(context.getString(R.string.spectrum_no_interpolation), smallPaint, MUTED)
        }

        fun parameterSections(records: List<ParameterRecord>) {
            if (records.isEmpty()) {
                paragraph(context.getString(R.string.report_no_records), bodyPaint)
                return
            }
            val grouped = records
                .sortedBy { it.parameterId }
                .groupBy { sectionFor(it.category) }
            listOf(
                CategorySection.CHEMICAL to R.string.report_section_chemical,
                CategorySection.PHYSICAL to R.string.report_section_physical,
                CategorySection.BIOLOGICAL to R.string.report_section_biological,
                CategorySection.OTHER to R.string.report_section_other,
            ).forEach { (section, titleRes) ->
                val sectionRecords = grouped[section].orEmpty()
                if (sectionRecords.isEmpty()) return@forEach
                heading(context.getString(titleRes))
                sectionRecords.forEach { record -> parameter(record) }
            }
        }

        fun limitations(records: List<ParameterRecord>, warnings: List<String>) {
            heading(context.getString(R.string.report_section_limitations))
            val limitations = buildList {
                addAll(warnings)
                records.forEach { record ->
                    record.limitations?.trim()?.takeIf { it.isNotEmpty() }?.let { add(it) }
                    record.reason?.trim()?.takeIf { it.isNotEmpty() }?.let { add(it) }
                }
                add(context.getString(R.string.analysis_disclaimer))
                add(context.getString(R.string.home_disclaimer))
            }.distinct()
            limitations.forEach { limitation ->
                bullet(limitation)
            }
            if (limitations.isEmpty()) {
                paragraph(context.getString(R.string.report_none), bodyPaint)
            }
        }

        fun rawAppendix(scan: Scan, rawJsonPath: String?) {
            heading(context.getString(R.string.report_section_raw))
            keyValue(context.getString(R.string.common_scan), scan.scanId)
            keyValue(context.getString(R.string.device_state), scan.state.name.lowercase())
            scan.rawChecksum?.let {
                keyValue(context.getString(R.string.report_raw_checksum), it, mono = true)
            }
            if (!rawJsonPath.isNullOrBlank()) {
                keyValue(context.getString(R.string.report_stored_raw), rawJsonPath, mono = true)
            }
            tableHeader(
                listOf(
                    context.getString(R.string.report_band_header) to 0.16f,
                    context.getString(R.string.report_raw_header) to 0.46f,
                    context.getString(R.string.report_refl_header) to 0.22f,
                    context.getString(R.string.report_validity_header) to 0.16f,
                ),
                monoPaint,
            )
            scan.channels.sortedBy { it.wavelengthNm }.forEach { channel ->
                tableRow(
                    listOf(
                        Cell(channel.wavelengthNm.toString(), 0.16f, monoPaint),
                        Cell(channel.rawCounts.joinToString(", "), 0.46f, monoPaint),
                        Cell(reflectanceText(channel), 0.22f, monoPaint),
                        Cell(channel.validity.name.lowercase(), 0.16f, monoPaint),
                    ),
                )
            }
            y += 6f
            paragraph(
                context.getString(R.string.spectrum_csv_hint),
                tinyPaint,
                MUTED,
            )
        }

        fun paragraph(
            text: String,
            paint: Paint = bodyPaint,
            color: Int = TEXT,
            spacing: Float = 4f,
            indent: Float = 0f,
        ) {
            if (text.isEmpty()) return
            val width = CONTENT_WIDTH - indent
            val lines = wrap(text, paint, width)
            val lineH = lineHeight(paint)
            lines.forEach { line ->
                ensure(lineH + 2f)
                drawText(line, MARGIN + indent, paint, color)
                y += lineH
            }
            y += spacing
        }

        fun finish() {
            finishPage()
        }

        fun close() {
            if (page != null) {
                runCatching { finishPage() }
            }
            document.close()
        }

        private fun parameter(record: ParameterRecord) {
            val evidence = context.getString(evidenceRes(record.evidenceClass))
            val headingText = "${record.displayName ?: record.parameterId} [$evidence]"
            val lines = wrap(headingText, h2Paint, CONTENT_WIDTH)
            ensure(lineHeight(h2Paint) * lines.size + 6f)
            lines.forEach { line ->
                drawText(line, MARGIN, h2Paint)
                y += lineHeight(h2Paint)
            }
            y += 2f
            val valueText = buildString {
                if (record.value != null) {
                    append(formatNumber(record.value, 3))
                    if (!record.unit.isNullOrBlank()) append(" ").append(record.unit)
                    if (!record.basis.isNullOrBlank()) {
                        append(" · ")
                        append(context.getString(R.string.analysis_basis))
                        append(": ")
                        append(record.basis)
                    }
                    val uncertainty = record.uncertainty
                    if (uncertainty?.low != null && uncertainty.high != null) {
                        append(" · ")
                        append(context.getString(R.string.report_label_uncertainty))
                        append(" ")
                        append(formatNumber(uncertainty.low, 3))
                        append(" to ")
                        append(formatNumber(uncertainty.high, 3))
                    } else if (uncertainty?.sd != null) {
                        append(" · SD ")
                        append(formatNumber(uncertainty.sd, 3))
                    }
                } else {
                    append(context.getString(R.string.report_text_not_measured))
                    record.reason?.takeIf { it.isNotBlank() }?.let {
                        append(" — ")
                        append(it)
                    }
                }
            }
            paragraph(valueText, bodyPaint)
            record.domainStatus?.let {
                paragraph(
                    context.getString(R.string.report_label_domain) + ": " +
                        context.getString(domainRes(it)),
                    smallPaint,
                    MUTED,
                    spacing = 2f,
                )
            }
            paragraph(
                context.getString(R.string.report_label_method) + ": " + record.method,
                smallPaint,
                MUTED,
                spacing = 8f,
            )
        }

        private fun drawSpectrum(scan: Scan) {
            val channels = scan.channels.sortedBy { it.wavelengthNm }
            val values = channels.map { channel ->
                if (channel.rawCounts.isEmpty()) Double.NaN else channel.rawCounts.average()
            }
            val finite = values.filter { it.isFinite() }
            val maximum = max(finite.maxOrNull() ?: 1.0, 1.0)
            val chartHeight = 128f
            ensure(chartHeight + 34f)
            val top = y + 6f
            val bottom = top + chartHeight
            val left = MARGIN + 42f
            val right = MARGIN + CONTENT_WIDTH
            canvas?.let { canvas ->
                val border = RectF(left, top, right, bottom)
                canvas.drawRect(border, linePaint)
                val gridPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = Color.rgb(225, 225, 218)
                    strokeWidth = 0.5f
                }
                for (tick in 0..4) {
                    val yy = bottom - chartHeight * tick / 4f
                    canvas.drawLine(left, yy, right, yy, gridPaint)
                    val label = if (maximum > 100) {
                        formatNumber(maximum * tick / 4f, 0)
                    } else {
                        formatNumber(maximum * tick / 4f, 2)
                    }
                    drawTextRight(label, left - 4f, yy + 2.5f, tinyPaint, MUTED)
                }
                val base = bottom - 12f
                val barWidth = 7f
                channels.forEachIndexed { index, channel ->
                    val value = values[index]
                    val x = left + (right - left) * ((channel.wavelengthNm - 410f) / (940f - 410f))
                    if (value.isFinite()) {
                        val barTop = base - (base - top - 4f) * (value / maximum).toFloat()
                        canvas.drawRect(
                            x - barWidth / 2f,
                            barTop,
                            x + barWidth / 2f,
                            base,
                            if (channel.validity == com.agrinex.soil.core.protocol.ChannelValidity.VALID) {
                                barPaint
                            } else {
                                barInvalidPaint
                            },
                        )
                    }
                }
                canvas.drawLine(left, base, right, base, rulePaint)
                listOf(410, 535, 680, 810, 940).forEach { wavelength ->
                    val x = left + (right - left) * ((wavelength - 410f) / (940f - 410f))
                    drawTextCentered(wavelength.toString(), x, bottom + 9f, tinyPaint, MUTED)
                }
            }
            y = bottom + 20f
        }

        private fun tableHeader(cells: List<Pair<String, Float>>, paint: Paint) {
            val rowHeight = lineHeight(paint) + 6f
            ensure(rowHeight)
            var x = MARGIN
            cells.forEach { (text, fraction) ->
                val width = CONTENT_WIDTH * fraction
                drawText(text, x, paint, MUTED)
                x += width
            }
            y += lineHeight(paint) + 2f
            rule()
            y += 2f
        }

        private fun tableRow(cells: List<Cell>) {
            val lineH = lineHeight(monoPaint)
            val wrapped = cells.map { cell ->
                wrap(cell.text, cell.paint, CONTENT_WIDTH * cell.fraction)
            }
            val rowLines = wrapped.maxOfOrNull { it.size } ?: 1
            val rowHeight = rowLines * lineH + 4f
            ensure(rowHeight)
            var x = MARGIN
            wrapped.forEachIndexed { index, lines ->
                val width = CONTENT_WIDTH * cells[index].fraction
                lines.forEach { line ->
                    drawText(line, x, cells[index].paint)
                }
                x += width
            }
            y += rowHeight
        }

        private fun heading(text: String) {
            y += 6f
            ensure(lineHeight(h1Paint) + 8f)
            drawText(text, MARGIN, h1Paint, GREEN)
            y += lineHeight(h1Paint) + 2f
            rule()
            y += 3f
        }

        private fun keyValue(label: String, value: String?, mono: Boolean = false) {
            if (value == null) return
            val paint = if (mono) monoPaint else bodyPaint
            val labelWidth = CONTENT_WIDTH * 0.36f
            val valueWidth = CONTENT_WIDTH - labelWidth
            val lines = wrap(value, paint, valueWidth)
            val lineH = lineHeight(paint)
            val total = max(1, lines.size) * lineH + 2f
            ensure(total)
            drawText(label, MARGIN, labelPaint, MUTED)
            var offset = 0f
            lines.forEach { line ->
                drawText(line, MARGIN + labelWidth, paint, TEXT, offset)
                offset += lineH
            }
            y += total
        }

        private fun bullet(text: String) {
            val lines = wrap(text, smallPaint, CONTENT_WIDTH - 12f)
            val lineH = lineHeight(smallPaint)
            lines.forEachIndexed { index, line ->
                ensure(lineH + 2f)
                if (index == 0) drawText("•", MARGIN, smallPaint)
                drawText(line, MARGIN + 12f, smallPaint)
                y += lineH
            }
            y += 2f
        }

        private fun startPage() {
            finishPage()
            pageNumber++
            val info = PdfDocument.PageInfo.Builder(PAGE_WIDTH, PAGE_HEIGHT, pageNumber).create()
            val newPage = document.startPage(info)
            page = newPage
            canvas = newPage.canvas
            y = MARGIN + 22f
            drawText(
                context.getString(R.string.report_header) + " · " + sampleId,
                MARGIN,
                tinyPaint,
                MUTED,
            )
            y += lineHeight(tinyPaint) + 3f
            rule()
            y += 6f
        }

        private fun finishPage() {
            val current = page ?: return
            val footerPaint = tinyPaint
            current.canvas.drawLine(
                MARGIN,
                PAGE_HEIGHT - MARGIN + 4f,
                PAGE_WIDTH - MARGIN,
                PAGE_HEIGHT - MARGIN + 4f,
                rulePaint,
            )
            val footerText = context.getString(R.string.report_page_footer, pageNumber)
            current.canvas.drawText(
                footerText,
                MARGIN,
                PAGE_HEIGHT - MARGIN + 14f,
                footerPaint,
            )
            current.canvas.drawText(
                context.getString(R.string.report_footer),
                PAGE_WIDTH / 2f,
                PAGE_HEIGHT - MARGIN + 14f,
                footerPaint.apply {
                    textAlign = Paint.Align.CENTER
                },
            )
            footerPaint.textAlign = Paint.Align.LEFT
            document.finishPage(current)
            page = null
            canvas = null
        }

        private fun ensure(space: Float) {
            if (page == null) {
                startPage()
                return
            }
            if (y + space > CONTENT_BOTTOM) startPage()
        }

        private fun rule() {
            canvas?.drawLine(MARGIN, y, MARGIN + CONTENT_WIDTH, y, rulePaint)
        }

        private fun drawText(
            text: String,
            x: Float,
            paint: Paint,
            color: Int = TEXT,
            offset: Float = 0f,
        ) {
            paint.color = color
            canvas?.drawText(text, x, y + offset - paint.ascent(), paint)
        }

        private fun drawTextRight(text: String, x: Float, top: Float, paint: Paint, color: Int) {
            paint.color = color
            paint.textAlign = Paint.Align.RIGHT
            canvas?.drawText(text, x, top - paint.ascent(), paint)
            paint.textAlign = Paint.Align.LEFT
        }

        private fun drawTextCentered(text: String, x: Float, top: Float, paint: Paint, color: Int) {
            paint.color = color
            paint.textAlign = Paint.Align.CENTER
            canvas?.drawText(text, x, top - paint.ascent(), paint)
            paint.textAlign = Paint.Align.LEFT
        }

        private fun lineHeight(paint: Paint): Float = ceil(paint.descent() - paint.ascent()) + 1f

        private fun wrap(text: String, paint: Paint, maxWidth: Float): List<String> {
            if (text.isEmpty()) return listOf("")
            val lines = mutableListOf<String>()
            text.split('\n').forEach { paragraph ->
                if (paragraph.isEmpty()) {
                    lines += ""
                    return@forEach
                }
                var line = StringBuilder()
                paragraph.split(' ').forEach { word ->
                    if (word.isEmpty()) return@forEach
                    val candidate = if (line.isEmpty()) word else "$line $word"
                    if (paint.measureText(candidate) <= maxWidth) {
                        line = StringBuilder(candidate)
                    } else {
                        if (line.isNotEmpty()) {
                            lines += line.toString()
                            line = StringBuilder()
                        }
                        if (paint.measureText(word) <= maxWidth) {
                            line = StringBuilder(word)
                        } else {
                            var start = 0
                            while (start < word.length) {
                                var end = word.length
                                while (end > start + 1 &&
                                    paint.measureText(word.substring(start, end)) > maxWidth
                                ) {
                                    end--
                                }
                                val chunk = word.substring(start, end)
                                if (end < word.length) {
                                    lines += chunk
                                    start = end
                                } else {
                                    line = StringBuilder(chunk)
                                    start = end
                                }
                            }
                        }
                    }
                }
                if (line.isNotEmpty()) lines += line.toString()
            }
            return if (lines.isEmpty()) listOf("") else lines
        }

        private fun reflectanceText(channel: ScanChannel): String {
            val values = channel.reflectance ?: return "—"
            if (values.isEmpty()) return "—"
            return values.joinToString(", ") { value ->
                value?.let { formatNumber(it, 4) } ?: "null"
            }
        }
    }

    private data class Cell(val text: String, val fraction: Float, val paint: Paint)

    private fun textPaint(size: Float, bold: Boolean): Paint =
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            textSize = size
            color = TEXT
            typeface = Typeface.create(
                Typeface.SANS_SERIF,
                if (bold) Typeface.BOLD else Typeface.NORMAL,
            )
        }

    private companion object {
        const val PAGE_WIDTH = 595
        const val PAGE_HEIGHT = 842
        const val MARGIN = 40f
        const val CONTENT_WIDTH = PAGE_WIDTH - MARGIN * 2
        const val CONTENT_BOTTOM = PAGE_HEIGHT - MARGIN - 10f
        const val TEXT = 0xFF171C18.toInt()
        const val MUTED = 0xFF55524A.toInt()
        const val GREEN = 0xFF1B5E3A.toInt()
    }
}
