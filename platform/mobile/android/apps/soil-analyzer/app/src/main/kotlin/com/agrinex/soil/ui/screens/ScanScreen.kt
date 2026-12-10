package com.agrinex.soil.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.agrinex.soil.R
import com.agrinex.soil.core.net.ConnectionState
import com.agrinex.soil.core.net.LiveLink
import com.agrinex.soil.ui.SoilViewModel
import com.agrinex.soil.ui.components.EmptyState
import com.agrinex.soil.ui.components.KeyValue
import com.agrinex.soil.ui.components.MessageCard
import com.agrinex.soil.ui.components.PillTone
import com.agrinex.soil.ui.components.ScreenList
import com.agrinex.soil.ui.components.SectionCard
import com.agrinex.soil.ui.components.StatusPill
import com.agrinex.soil.util.displayDate
import com.agrinex.soil.util.formatNumber
import com.agrinex.soil.util.moistureRes
import com.agrinex.soil.util.preparationRes

@Composable
fun ScanScreen(
    viewModel: SoilViewModel,
    sampleId: String,
    onBack: () -> Unit,
    onOpenDevice: () -> Unit,
    onOpenSpectrum: (String) -> Unit,
) {
    val connectedState by viewModel.connectionState.collectAsStateWithLifecycle()
    val runState by viewModel.scanRun.collectAsStateWithLifecycle()
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val sampleFlow = remember(sampleId) { viewModel.sampleFlow(sampleId) }
    val sample by sampleFlow.collectAsStateWithLifecycle(initialValue = null)

    var replicates by rememberSaveable(sampleId) {
        mutableStateOf(settings.replicateCount)
    }
    var captureDark by rememberSaveable(sampleId) { mutableStateOf(true) }
    var captureWhite by rememberSaveable(sampleId) { mutableStateOf(true) }

    LaunchedEffect(sampleId) { viewModel.prepareScan(sampleId) }

    val scanning = connectedState as? ConnectionState.Scanning
    val ready = connectedState as? ConnectionState.Ready
    val canStart = ready != null && !runState.starting && !runState.saving
    val fieldsEnabled = scanning == null && !runState.starting && !runState.saving

    ScreenList(
        title = stringResource(R.string.scan_title),
        subtitle = sample?.sample?.fieldId ?: sampleId,
        onBack = onBack,
    ) {
        item {
            SectionCard(title = stringResource(R.string.scan_sample_label)) {
                if (sample == null) {
                    EmptyState(stringResource(R.string.common_loading))
                } else {
                    val entity = sample!!.sample
                    KeyValue(stringResource(R.string.history_sample_id), entity.sampleId)
                    KeyValue(stringResource(R.string.history_field), entity.fieldId)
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
                }
            }
        }
        item {
            SectionCard(title = stringResource(R.string.device_connection)) {
                when (val state = connectedState) {
                    is ConnectionState.Ready -> {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Text(
                                text = state.device.deviceId,
                                style = MaterialTheme.typography.bodyMedium,
                            )
                            StatusPill(
                                text = stringResource(R.string.conn_ready),
                                tone = PillTone.GOOD,
                            )
                        }
                        if (state.liveLink == LiveLink.UNAVAILABLE) {
                            MessageCard(
                                text = stringResource(R.string.scan_no_live),
                                tone = PillTone.INFO,
                            )
                        }
                        state.notice?.let { MessageCard(text = it, tone = PillTone.INFO) }
                    }
                    is ConnectionState.Scanning -> {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Text(
                                text = state.device.deviceId,
                                style = MaterialTheme.typography.bodyMedium,
                            )
                            StatusPill(
                                text = stringResource(R.string.conn_scanning),
                                tone = PillTone.INFO,
                            )
                        }
                        Text(
                            text = phaseLabel(state.phase),
                            style = MaterialTheme.typography.titleSmall,
                        )
                        if (state.progress != null) {
                            LinearProgressIndicator(
                                progress = { state.progress!! / 100f },
                                modifier = Modifier.fillMaxWidth(),
                            )
                            Text(
                                text = "${state.progress}%",
                                style = MaterialTheme.typography.bodySmall,
                            )
                        } else {
                            LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                        }
                        if (state.liveLink == LiveLink.UNAVAILABLE) {
                            MessageCard(
                                text = stringResource(R.string.scan_no_live),
                                tone = PillTone.INFO,
                            )
                        }
                        state.notice?.let { MessageCard(text = it, tone = PillTone.INFO) }
                    }
                    is ConnectionState.Error -> {
                        MessageCard(text = state.message, isError = true)
                        Button(onClick = onOpenDevice, modifier = Modifier.fillMaxWidth()) {
                            Text(stringResource(R.string.action_open_device))
                        }
                    }
                    is ConnectionState.Connecting -> {
                        Text(stringResource(R.string.conn_connecting))
                    }
                    is ConnectionState.Disconnected -> {
                        MessageCard(text = stringResource(R.string.scan_start_requires_connection))
                        Button(onClick = onOpenDevice, modifier = Modifier.fillMaxWidth()) {
                            Text(stringResource(R.string.action_open_device))
                        }
                    }
                }
            }
        }
        item {
            SectionCard(title = stringResource(R.string.scan_setup)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = stringResource(R.string.scan_replicates),
                            style = MaterialTheme.typography.bodyMedium,
                        )
                        Text(
                            text = stringResource(R.string.scan_replicates_hint),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        OutlinedButton(
                            onClick = { if (replicates > 1) replicates-- },
                            enabled = fieldsEnabled && replicates > 1,
                        ) { Text("−") }
                        Text(
                            text = replicates.toString(),
                            style = MaterialTheme.typography.titleMedium,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 10.dp),
                        )
                        OutlinedButton(
                            onClick = { if (replicates < 5) replicates++ },
                            enabled = fieldsEnabled && replicates < 5,
                        ) { Text("+") }
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        text = stringResource(R.string.scan_capture_dark),
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    Switch(
                        checked = captureDark,
                        onCheckedChange = { captureDark = it },
                        enabled = fieldsEnabled,
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        text = stringResource(R.string.scan_capture_white),
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    Switch(
                        checked = captureWhite,
                        onCheckedChange = { captureWhite = it },
                        enabled = fieldsEnabled,
                    )
                }
                if (!captureDark || !captureWhite) {
                    MessageCard(
                        text = stringResource(R.string.scan_without_refs_warning),
                        tone = PillTone.WARN,
                    )
                }
                KeyValue(
                    stringResource(R.string.scan_integration),
                    stringResource(R.string.scan_integration_value, 27.8),
                )
                KeyValue(
                    stringResource(R.string.scan_gain),
                    stringResource(R.string.scan_gain_value, 16),
                )
                KeyValue(
                    stringResource(R.string.scan_led_current),
                    stringResource(R.string.scan_led_value, 50),
                )
                Text(
                    text = stringResource(R.string.scan_progress_hint),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        item {
            ScanTimeline(
                phase = scanning?.phase,
                running = scanning != null,
            )
        }
        if (runState.starting) {
            item {
                MessageCard(
                    text = stringResource(R.string.scan_phase_requesting),
                    tone = PillTone.INFO,
                )
            }
        }
        if (runState.saving) {
            item {
                SectionCard {
                    Text(stringResource(R.string.scan_pending_save))
                    LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                }
            }
        }
        runState.notice?.let { notice ->
            item { MessageCard(text = notice, tone = PillTone.INFO) }
        }
        runState.error?.let { error ->
            item {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    MessageCard(text = error, isError = true)
                    if (!runState.saving) {
                        OutlinedButton(
                            onClick = viewModel::retryScanSave,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text(stringResource(R.string.scan_retry_save))
                        }
                    }
                }
            }
        }
        if (runState.savedScanId != null) {
            item {
                SectionCard(title = stringResource(R.string.scan_complete_title)) {
                    Text(
                        text = stringResource(
                            R.string.scan_saved_scan,
                            runState.savedScanId ?: "",
                        ),
                    )
                    runState.savedSha256?.let {
                        KeyValue(
                            label = stringResource(R.string.scan_raw_sha),
                            value = it,
                            monospace = true,
                        )
                    }
                    Text(
                        text = stringResource(R.string.scan_offline_note),
                        style = MaterialTheme.typography.bodySmall,
                    )
                    Button(
                        onClick = { runState.savedScanId?.let(onOpenSpectrum) },
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(stringResource(R.string.scan_view_spectrum))
                    }
                }
            }
        }
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Button(
                    onClick = {
                        viewModel.startScan(
                            sampleId = sampleId,
                            replicates = replicates,
                            captureDark = captureDark,
                            captureWhite = captureWhite,
                        )
                    },
                    enabled = canStart,
                    modifier = Modifier.weight(1f),
                ) {
                    Text(stringResource(R.string.scan_start))
                }
                OutlinedButton(
                    onClick = viewModel::abortScan,
                    enabled = scanning != null,
                    modifier = Modifier.weight(1f),
                ) {
                    Text(stringResource(R.string.scan_abort))
                }
            }
        }
    }
}

@Composable
private fun ScanTimeline(phase: String?, running: Boolean) {
    val normalized = phase?.lowercase().orEmpty()
    val active = when {
        !running -> -1
        normalized == "dark" -> 0
        normalized == "white" -> 1
        normalized == "sample" || normalized == "capturing" -> 2
        normalized == "qc" -> 3
        normalized == "complete" -> 4
        else -> -1
    }
    val steps = listOf(
        stringResource(R.string.scan_step_dark),
        stringResource(R.string.scan_step_white),
        stringResource(R.string.scan_step_sample),
        stringResource(R.string.scan_step_qc),
    )
    SectionCard(title = stringResource(R.string.scan_progress)) {
        steps.forEachIndexed { index, label ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(text = label, style = MaterialTheme.typography.bodyMedium)
                StatusPill(
                    text = when {
                        active > index -> stringResource(R.string.scan_step_complete)
                        active == index -> stringResource(R.string.conn_scanning)
                        else -> stringResource(R.string.scan_waiting)
                    },
                    tone = when {
                        active > index -> PillTone.GOOD
                        active == index -> PillTone.INFO
                        else -> PillTone.NEUTRAL
                    },
                )
            }
        }
        val prompt = when (active) {
            0 -> stringResource(R.string.scan_prompt_dark)
            1 -> stringResource(R.string.scan_prompt_white)
            2 -> stringResource(R.string.scan_prompt_sample)
            else -> stringResource(R.string.scan_progress_hint)
        }
        Text(
            text = prompt,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun phaseLabel(phase: String): String {
    val key = phase.lowercase()
    val res = when {
        key == "requesting" -> R.string.scan_phase_requesting
        key == "dark" -> R.string.scan_phase_dark
        key == "white" -> R.string.scan_phase_white
        key == "sample" || key == "capturing" -> R.string.scan_phase_sample
        key == "qc" -> R.string.scan_phase_qc
        key == "complete" -> R.string.scan_phase_complete
        key == "aborted" -> R.string.scan_phase_aborted
        key == "error" -> R.string.scan_phase_error
        else -> null
    }
    return if (res != null) stringResource(res) else stringResource(R.string.scan_unknown_phase, phase)
}
