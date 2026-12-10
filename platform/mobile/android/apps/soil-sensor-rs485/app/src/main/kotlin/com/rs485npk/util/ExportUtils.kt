package com.rs485npk.util

import android.content.Context
import android.os.Environment
import com.itextpdf.kernel.colors.ColorConstants
import com.itextpdf.kernel.pdf.PdfDocument
import com.itextpdf.kernel.pdf.PdfWriter
import com.itextpdf.layout.Document
import com.itextpdf.layout.element.Cell
import com.itextpdf.layout.element.Paragraph
import com.itextpdf.layout.element.Table
import com.itextpdf.layout.properties.TextAlignment
import com.itextpdf.layout.properties.UnitValue
import com.rs485npk.domain.model.SensorReading
import java.io.File
import java.io.FileWriter
import java.text.SimpleDateFormat
import java.util.*

object ExportUtils {

    private val dateFormat = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.getDefault())
    private val fileNameFormat = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.getDefault())

    fun exportToCsv(
        readings: List<SensorReading>,
        fileName: String = "npk_readings_${fileNameFormat.format(Date())}"
    ): Result<File> {
        return try {
            if (readings.isEmpty()) {
                return Result.failure(Exception("No data to export"))
            }

            val allKeys = readings.flatMap { it.values.keys }.distinct().sorted()

            val header = buildString {
                append("Timestamp,Sensor ID,Sensor Name")
                allKeys.forEach { key ->
                    append(",$key")
                }
                append("\n")
            }

            val rows = readings.map { reading ->
                buildString {
                    append(dateFormat.format(Date(reading.timestamp)))
                    append(",${reading.sensorId}")
                    append(",${reading.sensorName}")
                    allKeys.forEach { key ->
                        append(",${reading.values[key]?.toString() ?: "N/A"}")
                    }
                    append("\n")
                }
            }.joinToString("")

            val csvContent = header + rows

            val downloadsDir = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS)
            if (!downloadsDir.exists()) {
                downloadsDir.mkdirs()
            }

            val file = File(downloadsDir, "$fileName.csv")
            FileWriter(file).use { writer ->
                writer.write(csvContent)
            }

            Result.success(file)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    fun exportToCsvInternal(
        readings: List<SensorReading>,
        context: Context,
        fileName: String = "npk_readings_${fileNameFormat.format(Date())}"
    ): Result<File> {
        return try {
            if (readings.isEmpty()) {
                return Result.failure(Exception("No data to export"))
            }

            val allKeys = readings.flatMap { it.values.keys }.distinct().sorted()

            val header = buildString {
                append("Timestamp,Sensor ID,Sensor Name")
                allKeys.forEach { key ->
                    append(",$key")
                }
                append("\n")
            }

            val rows = readings.map { reading ->
                buildString {
                    append(dateFormat.format(Date(reading.timestamp)))
                    append(",${reading.sensorId}")
                    append(",${reading.sensorName}")
                    allKeys.forEach { key ->
                        append(",${reading.values[key]?.toString() ?: "N/A"}")
                    }
                    append("\n")
                }
            }.joinToString("")

            val csvContent = header + rows

            val file = File(context.filesDir, "$fileName.csv")
            FileWriter(file).use { writer ->
                writer.write(csvContent)
            }

            Result.success(file)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    fun exportToPdf(
        readings: List<SensorReading>,
        context: Context,
        fileName: String = "npk_report_${fileNameFormat.format(Date())}"
    ): Result<File> {
        return try {
            if (readings.isEmpty()) {
                return Result.failure(Exception("No data to export"))
            }

            val file = File(context.filesDir, "$fileName.pdf")

            val writer = PdfWriter(file)
            val pdfDoc = PdfDocument(writer)
            val document = Document(pdfDoc)

            document.add(
                Paragraph("NPK Sensor Report")
                    .setFontSize(24f)
                    .setBold()
                    .setTextAlignment(TextAlignment.CENTER)
            )

            document.add(
                Paragraph("Generated: ${dateFormat.format(Date())}")
                    .setFontSize(12f)
                    .setTextAlignment(TextAlignment.CENTER)
            )

            document.add(Paragraph("\n"))

            val totalReadings = readings.size
            val avgValues = calculateAverages(readings)

            document.add(
                Paragraph("Summary Statistics")
                    .setFontSize(16f)
                    .setBold()
            )

            val summaryTable = Table(UnitValue.createPercentArray(floatArrayOf(1f, 1f)))
                .setWidth(UnitValue.createPercentValue(50f))

            avgValues.forEach { (key, avg) ->
                summaryTable.addCell(Cell().add(Paragraph(key).setBold()))
                summaryTable.addCell(Cell().add(Paragraph(String.format("%.2f", avg))))
            }

            document.add(summaryTable)
            document.add(Paragraph("\nTotal Readings: $totalReadings\n"))

            val allKeys = readings.flatMap { it.values.keys }.distinct().sorted().take(10)

            document.add(
                Paragraph("Recent Readings")
                    .setFontSize(16f)
                    .setBold()
            )

            val columnCount = minOf(allKeys.size + 3, 10)
            val columnWidths = FloatArray(columnCount) { 1f }
            val table = Table(UnitValue.createPercentArray(columnWidths))
                .setWidth(UnitValue.createPercentValue(100f))

            table.addCell(Cell().add(Paragraph("Time").setBold()))
            table.addCell(Cell().add(Paragraph("Sensor").setBold()))
            table.addCell(Cell().add(Paragraph("ID").setBold()))
            allKeys.take(columnCount - 3).forEach { key ->
                table.addCell(Cell().add(Paragraph(key).setBold()))
            }

            readings.take(20).forEach { reading ->
                table.addCell(Cell().add(Paragraph(dateFormat.format(Date(reading.timestamp)).take(16))))
                table.addCell(Cell().add(Paragraph(reading.sensorName.take(15))))
                table.addCell(Cell().add(Paragraph(reading.sensorId.take(8))))
                allKeys.take(columnCount - 3).forEach { key ->
                    val value = reading.values[key]?.let { String.format("%.2f", it) } ?: "N/A"
                    table.addCell(Cell().add(Paragraph(value)))
                }
            }

            document.add(table)
            document.close()

            Result.success(file)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    private fun calculateAverages(readings: List<SensorReading>): Map<String, Float> {
        val allKeys = readings.flatMap { it.values.keys }.distinct()
        val averages = mutableMapOf<String, Float>()

        allKeys.forEach { key ->
            val values = readings.mapNotNull { it.values[key] }
            if (values.isNotEmpty()) {
                averages[key] = values.average().toFloat()
            }
        }

        return averages
    }

    fun exportToHtml(
        readings: List<SensorReading>,
        context: Context,
        fileName: String = "npk_report_${fileNameFormat.format(Date())}"
    ): Result<File> {
        return try {
            if (readings.isEmpty()) {
                return Result.failure(Exception("No data to export"))
            }

            val file = File(context.filesDir, "$fileName.html")
            val avgValues = calculateAverages(readings)
            val allKeys = readings.flatMap { it.values.keys }.distinct().sorted()

            val html = buildString {
                append("<!DOCTYPE html>")
                append("<html><head>")
                append("<meta charset='UTF-8'>")
                append("<meta name='viewport' content='width=device-width, initial-scale=1.0'>")
                append("<title>NPK Sensor Report</title>")
                append("<style>")
                append("body{font-family:Arial,sans-serif;margin:20px;background:#f5f5f5}")
                append("h1{color:#2196F3;text-align:center}")
                append("h2{color:#333;border-bottom:2px solid #2196F3;padding-bottom:5px}")
                append("table{width:100%;border-collapse:collapse;background:#fff;margin:10px 0}")
                append("th{background:#2196F3;color:#fff;padding:10px;text-align:left}")
                append("td{padding:8px;border-bottom:1px solid #ddd}")
                append("tr:hover{background:#f0f8ff}")
                append(".stats{display:flex;gap:20px;margin:20px 0}")
                append(".stat-card{background:#fff;padding:15px;border-radius:8px;flex:1;text-align:center;box-shadow:0 2px 4px rgba(0,0,0,0.1)}")
                append(".stat-value{font-size:24px;font-weight:bold;color:#2196F3}")
                append(".stat-label{color:#666;font-size:12px}")
                append(".footer{text-align:center;color:#999;margin-top:20px;font-size:12px}")
                append("</style>")
                append("</head><body>")

                append("<h1>NPK Sensor Report</h1>")
                append("<p style='text-align:center;color:#666'>Generated: ${dateFormat.format(Date())}</p>")

                append("<h2>Summary Statistics</h2>")
                append("<div class='stats'>")
                append("<div class='stat-card'><div class='stat-value'>${readings.size}</div><div class='stat-label'>Total Readings</div></div>")
                avgValues.forEach { (key, avg) ->
                    append("<div class='stat-card'><div class='stat-value'>${String.format("%.2f", avg)}</div><div class='stat-label'>Avg ${key}</div></div>")
                }
                append("</div>")

                append("<h2>Parameter Averages</h2>")
                append("<table><tr><th>Parameter</th><th>Average</th><th>Min</th><th>Max</th></tr>")
                allKeys.forEach { key ->
                    val values = readings.mapNotNull { it.values[key] }
                    if (values.isNotEmpty()) {
                        append("<tr>")
                        append("<td>${key.uppercase()}</td>")
                        append("<td>${String.format("%.2f", values.average())}</td>")
                        append("<td>${String.format("%.2f", values.minOrNull() ?: 0f)}</td>")
                        append("<td>${String.format("%.2f", values.maxOrNull() ?: 0f)}</td>")
                        append("</tr>")
                    }
                }
                append("</table>")

                append("<h2>Recent Readings (Last ${minOf(readings.size, 50)})</h2>")
                append("<table><tr><th>Time</th><th>Sensor</th>")
                allKeys.take(8).forEach { key ->
                    append("<th>${key.uppercase()}</th>")
                }
                append("</tr>")

                readings.takeLast(50).forEach { reading ->
                    append("<tr>")
                    append("<td>${dateFormat.format(Date(reading.timestamp))}</td>")
                    append("<td>${reading.sensorName}</td>")
                    allKeys.take(8).forEach { key ->
                        val value = reading.values[key]
                        append("<td>${value?.let { String.format("%.2f", it) } ?: "N/A"}</td>")
                    }
                    append("</tr>")
                }
                append("</table>")

                append("<div class='footer'>")
                append("Rs485 NPK Monitor - Generated on ${Date()}")
                append("</div></body></html>")
            }

            file.writeText(html)
            Result.success(file)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }
}
