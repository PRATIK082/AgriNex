package com.agrinex.soil.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.agrinex.soil.R
import com.agrinex.soil.core.data.db.ScanEntity
import com.agrinex.soil.core.protocol.EvidenceClass
import com.agrinex.soil.core.protocol.ScanState
import com.agrinex.soil.ui.SoilViewModel
import com.agrinex.soil.ui.components.EmptyState
import com.agrinex.soil.ui.components.KeyValue
import com.agrinex.soil.ui.components.MessageCard
import com.agrinex.soil.ui.components.PillTone
import com.agrinex.soil.ui.components.ScreenList
import com.agrinex.soil.ui.components.SectionCard
import com.agrinex.soil.ui.components.StatusPill
import com.agrinex.soil.util.displayDate
import com.agrinex.soil.util.displayDateTime
import com.agrinex.soil.util.formatNumber
import com.agrinex.soil.util.moistureRes
import com.agrinex.soil.util.preparationRes

@Composable
fun SampleDetailScreen(
    viewModel: SoilViewModel,
    sampleId: String,
    onBack: () -> Unit,
    onNewScan: () -> Unit,
    onOpenSpectrum: (String) -> Unit,
    onOpenAnalysis: () -> Unit,
    onOpenReport: () -> Unit,
) {
    val sampleFlow = remember(sampleId) { viewModel.sampleFlow(sampleId) }
    val recordsFlow = remember(sampleId) { viewModel.recordsFlow(sampleId) }
    val sample by sampleFlow.collectAsStateWithLifecycle(initialValue = null)
    val records by recordsFlow.collectAsStateWithLifecycle(initialValue = emptyList())
    val estimated = records.count { it.evidenceClass == EvidenceClass.ESTIMATED }
    val notMeasured = records.count { it.evidenceClass == EvidenceClass.NOT_MEASURED }

    ScreenList(
        title = sample?.sample?.fieldId ?: stringResource(R.string.history_detail_title),
        subtitle = sampleId,
        onBack = onBack,
    ) {
        if (sample == null) {
            item { EmptyState(stringResource(R.string.common_loading)) }
            return@ScreenList
        }
        val entity = sample!!.sample
        item {
            SectionCard(title = stringResource(R.string.report_section_site)) {
                KeyValue(stringResource(R.string.history_sample_id), entity.sampleId)
                KeyValue(stringResource(R.string.history_field), entity.fieldId)
                KeyValue(stringResource(R.string.history_farm), entity.farmId)
                KeyValue(stringResource(R.string.history_collected), displayDate(entity.collectedAtUtc))
                KeyValue(
                    stringResource(R.string.history_depth),
                    formatNumber(entity.depthCm, 1) + " " + stringResource(R.string.unit_cm),
                )
                KeyValue(
                    stringResource(R.string.history_preparation),
                    stringResource(preparationRes(entity.preparation)),
                )
                KeyValue(
                    stringResource(R.string.history_moisture),
                    stringResource(moistureRes(entity.moistureState)),
                )
                KeyValue(stringResource(R.string.history_method), entity.samplingMethod)
                KeyValue(stringResource(R.string.history_operator), entity.operator)
                KeyValue(
                    stringResource(R.string.history_location),
                    if (entity.lat != null && entity.lon != null) {
                        "${formatNumber(entity.lat, 6)}, ${formatNumber(entity.lon, 6)}"
                    } else {
                        null
                    },
                )
                KeyValue(stringResource(R.string.history_notes), entity.notes)
            }
        }
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Button(onClick = onNewScan, modifier = Modifier.weight(1f)) {
                    Text(stringResource(R.string.history_new_scan))
                }
                OutlinedButton(onClick = onOpenAnalysis, modifier = Modifier.weight(1f)) {
                    Text(stringResource(R.string.action_view_analysis))
                }
                OutlinedButton(
                    onClick = onOpenReport,
                    enabled = records.isNotEmpty(),
                    modifier = Modifier.weight(1f),
                ) {
                    Text(stringResource(R.string.history_view_report))
                }
            }
        }
        item {
            SectionCard(title = stringResource(R.string.analysis_records_title)) {
                if (records.isEmpty()) {
                    Text(
                        text = stringResource(R.string.history_not_analyzed),
                        style = MaterialTheme.typography.bodySmall,
                    )
                } else {
                    Text(
                        text = stringResource(
                            R.string.history_records_summary,
                            estimated,
                            notMeasured,
                        ),
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
            }
        }
        item {
            SectionCard(title = stringResource(R.string.common_scans)) {
                if (sample!!.scans.isEmpty()) {
                    EmptyState(stringResource(R.string.history_no_scans))
                } else {
                    sample!!.scans.sortedBy { it.sequence }.forEach { scan ->
                        ScanRow(scan = scan, onOpenSpectrum = onOpenSpectrum)
                    }
                }
            }
        }
        if (sample!!.scans.isNotEmpty()) {
            item {
                MessageCard(
                    text = stringResource(R.string.scan_offline_note),
                    tone = PillTone.INFO,
                )
            }
        }
    }
}

@Composable
private fun ScanRow(scan: ScanEntity, onOpenSpectrum: (String) -> Unit) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f),
        ),
    ) {
        Column(
            modifier = Modifier.padding(10.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = stringResource(R.string.history_scan_sequence, scan.sequence),
                    style = MaterialTheme.typography.titleSmall,
                )
                StatusPill(
                    text = when {
                        scan.state == ScanState.COMPLETE && scan.qcPassed ->
                            stringResource(R.string.spectrum_qc_passed)
                        scan.state == ScanState.COMPLETE ->
                            stringResource(R.string.spectrum_qc_failed)
                        else -> stringResource(R.string.history_scan_incomplete)
                    },
                    tone = when {
                        scan.state == ScanState.COMPLETE && scan.qcPassed -> PillTone.GOOD
                        scan.state == ScanState.COMPLETE -> PillTone.BAD
                        else -> PillTone.WARN
                    },
                )
            }
            Text(
                text = scan.scanId,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            scan.receivedAtUtc?.let {
                Text(
                    text = displayDateTime(it),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    text = scan.mode.name.lowercase() + " · " + scan.state.name.lowercase(),
                    style = MaterialTheme.typography.bodySmall,
                )
                Text(
                    text = stringResource(
                        R.string.spectrum_valid_channels,
                        scan.qcValidChannels,
                    ),
                    style = MaterialTheme.typography.bodySmall,
                )
            }
            OutlinedButton(
                onClick = { onOpenSpectrum(scan.scanId) },
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(stringResource(R.string.action_view_spectrum))
            }
        }
    }
}
