package com.agrinex.soil.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.agrinex.soil.R
import com.agrinex.soil.core.data.StoredScan
import com.agrinex.soil.core.protocol.ScanChannel
import com.agrinex.soil.ui.SoilViewModel
import com.agrinex.soil.ui.components.EmptyState
import com.agrinex.soil.ui.components.KeyValue
import com.agrinex.soil.ui.components.MessageCard
import com.agrinex.soil.ui.components.PillTone
import com.agrinex.soil.ui.components.ScreenList
import com.agrinex.soil.ui.components.SectionCard
import com.agrinex.soil.ui.components.SpectrumChart
import com.agrinex.soil.ui.components.SpectrumPoint
import com.agrinex.soil.ui.components.StatusPill
import com.agrinex.soil.util.formatCount
import com.agrinex.soil.util.formatNumber
import com.agrinex.soil.util.shareFile
import com.agrinex.soil.util.validityRes

@Composable
fun SpectrumScreen(
    viewModel: SoilViewModel,
    scanId: String,
    onBack: () -> Unit,
) {
    val scanFlow = remember(scanId) { viewModel.scanFlow(scanId) }
    val stored by scanFlow.collectAsStateWithLifecycle(initialValue = null)
    val csv by viewModel.csv.collectAsStateWithLifecycle()
    var showReflectance by rememberSaveable(scanId) { mutableStateOf(false) }
    var shareError by rememberSaveable(scanId) { mutableStateOf<String?>(null) }
    val context = LocalContext.current

    LaunchedEffect(scanId) { viewModel.clearCsv() }

    val scan = stored?.scan
    ScreenList(
        title = stringResource(R.string.spectrum_title),
        subtitle = scan?.scanId,
        onBack = onBack,
        actions = {
            OutlinedButton(
                onClick = {
                    if (stored != null) {
                        viewModel.exportCsv(stored?.sampleId, stored!!.scan)
                    }
                },
                enabled = stored != null && !csv.working,
            ) {
                Text(stringResource(R.string.action_export_csv))
            }
        },
    ) {
        if (stored == null || scan == null) {
            item { EmptyState(stringResource(R.string.spectrum_scan_missing)) }
            return@ScreenList
        }
        val loaded = stored!!
        item {
            SectionCard {
                Text(
                    text = stringResource(R.string.spectrum_no_interpolation),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(
                        selected = !showReflectance,
                        onClick = { showReflectance = false },
                        label = { Text(stringResource(R.string.spectrum_raw)) },
                    )
                    FilterChip(
                        selected = showReflectance,
                        onClick = { showReflectance = true },
                        label = { Text(stringResource(R.string.spectrum_reflectance)) },
                    )
                }
                val rawPoints = scan.channels.sortedBy { it.wavelengthNm }.map { channel ->
                    SpectrumPoint(
                        wavelengthNm = channel.wavelengthNm,
                        value = rawMean(channel),
                        validity = channel.validity,
                    )
                }
                val reflectancePoints = scan.channels.sortedBy { it.wavelengthNm }.map { channel ->
                    SpectrumPoint(
                        wavelengthNm = channel.wavelengthNm,
                        value = reflectanceMean(channel),
                        validity = channel.validity,
                    )
                }
                val points = if (showReflectance) reflectancePoints else rawPoints
                SpectrumChart(
                    points = points,
                    emptyText = stringResource(
                        if (showReflectance) {
                            R.string.spectrum_no_reflectance
                        } else {
                            R.string.spectrum_missing_value
                        },
                    ),
                    valueFormatter = if (showReflectance) {
                        { value -> formatNumber(value, 3) }
                    } else {
                        { value -> formatCount(value) }
                    },
                )
                Text(
                    text = stringResource(
                        if (showReflectance) {
                            R.string.spectrum_reflectance_mean
                        } else {
                            R.string.spectrum_counts_mean
                        },
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (showReflectance && reflectancePoints.all { it.value == null }) {
                    MessageCard(
                        text = stringResource(R.string.spectrum_no_reflectance),
                        tone = PillTone.WARN,
                    )
                }
            }
        }
        item {
            SectionCard(title = stringResource(R.string.spectrum_qc)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    StatusPill(
                        text = stringResource(
                            if (scan.qc.passed) {
                                R.string.spectrum_qc_passed
                            } else {
                                R.string.spectrum_qc_failed
                            },
                        ),
                        tone = if (scan.qc.passed) PillTone.GOOD else PillTone.BAD,
                    )
                    Text(
                        text = stringResource(
                            R.string.spectrum_valid_channels,
                            scan.qc.validChannels,
                        ),
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
                if (!scan.qc.passed) {
                    MessageCard(
                        text = stringResource(R.string.spectrum_qc_not_passed),
                        tone = PillTone.WARN,
                    )
                }
                KeyValue(
                    stringResource(R.string.spectrum_saturated),
                    scan.qc.saturatedChannels.takeIf { it.isNotEmpty() }
                        ?.joinToString(", ") { "$it nm" }
                        ?: "—",
                )
                KeyValue(
                    stringResource(R.string.spectrum_low_signal),
                    scan.qc.lowSignalChannels.takeIf { it.isNotEmpty() }
                        ?.joinToString(", ") { "$it nm" }
                        ?: "—",
                )
                scan.qc.meanSnr?.let {
                    KeyValue(stringResource(R.string.spectrum_snr), formatNumber(it, 1))
                }
                scan.qc.whiteDeltaMin?.let {
                    KeyValue(
                        stringResource(R.string.spectrum_reference_white),
                        formatNumber(it, 1),
                    )
                }
                val dark = scan.references?.dark
                val white = scan.references?.white
                KeyValue(
                    stringResource(R.string.spectrum_reference_dark),
                    dark?.validity?.name?.lowercase() ?: "—",
                )
                KeyValue(
                    stringResource(R.string.spectrum_reference_white),
                    white?.validity?.name?.lowercase() ?: "—",
                )
            }
        }
        if (loaded.integrityWarnings.isNotEmpty()) {
            item {
                SectionCard(title = stringResource(R.string.spectrum_warnings)) {
                    loaded.integrityWarnings.forEach { warning ->
                        Text(
                            text = "• $warning",
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                }
            }
        }
        item {
            SectionCard(title = stringResource(R.string.spectrum_band_table)) {
                BandTableHeader()
                scan.channels.sortedBy { it.wavelengthNm }.forEach { channel ->
                    BandRow(channel)
                }
            }
        }
        if (csv.working) {
            item { MessageCard(text = stringResource(R.string.common_loading)) }
        }
        csv.error?.let { error ->
            item { MessageCard(text = error, isError = true) }
        }
        val csvFile = csv.file
        if (csvFile != null && csv.scanId == scan.scanId) {
            item {
                SectionCard(title = stringResource(R.string.spectrum_exported)) {
                    Text(
                        text = csvFile.name,
                        fontFamily = FontFamily.Monospace,
                        style = MaterialTheme.typography.bodySmall,
                    )
                    Text(
                        text = stringResource(R.string.spectrum_csv_hint),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Button(
                        onClick = {
                            shareError = shareFile(
                                context = context,
                                file = csvFile,
                                mimeType = "text/csv",
                                chooserTitle = context.getString(R.string.spectrum_share_csv_title),
                            ).exceptionOrNull()?.message
                        },
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(stringResource(R.string.action_share_file))
                    }
                }
            }
        }
        shareError?.let { error ->
            item { MessageCard(text = error, isError = true) }
        }
    }
}

@Composable
private fun BandTableHeader() {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        HeaderCell(stringResource(R.string.spectrum_channel), 0.9f)
        HeaderCell(stringResource(R.string.spectrum_raw_counts), 1.3f)
        HeaderCell(stringResource(R.string.spectrum_refl), 1.1f)
        HeaderCell(stringResource(R.string.spectrum_snr), 0.7f)
        HeaderCell(stringResource(R.string.report_validity_header), 1.2f)
    }
}

@Composable
private fun RowScope.HeaderCell(text: String, weight: Float) {
    Text(
        text = text,
        style = MaterialTheme.typography.labelSmall,
        modifier = Modifier.weight(weight),
    )
}

@Composable
private fun BandRow(channel: ScanChannel) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 2.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Text(
            text = channel.wavelengthNm.toString(),
            style = MaterialTheme.typography.bodySmall,
            modifier = Modifier.weight(0.9f),
        )
        Text(
            text = rawMean(channel)?.let(::formatCount) ?: "—",
            style = MaterialTheme.typography.bodySmall,
            modifier = Modifier.weight(1.3f),
        )
        Text(
            text = reflectanceMean(channel)?.let { formatNumber(it, 3) } ?: "—",
            style = MaterialTheme.typography.bodySmall,
            modifier = Modifier.weight(1.1f),
        )
        Text(
            text = channel.snr?.let { formatNumber(it, 1) } ?: "—",
            style = MaterialTheme.typography.bodySmall,
            modifier = Modifier.weight(0.7f),
        )
        Text(
            text = stringResource(validityRes(channel.validity)),
            style = MaterialTheme.typography.bodySmall,
            modifier = Modifier.weight(1.2f),
        )
    }
}

private fun rawMean(channel: ScanChannel): Double? {
    val counts = channel.rawCounts
    if (counts.isEmpty()) return null
    return counts.map { it.toDouble() }.average()
}

private fun reflectanceMean(channel: ScanChannel): Double? {
    val values = channel.reflectance ?: return null
    if (values.isEmpty() || values.any { it == null }) return null
    return values.filterNotNull().average()
}
