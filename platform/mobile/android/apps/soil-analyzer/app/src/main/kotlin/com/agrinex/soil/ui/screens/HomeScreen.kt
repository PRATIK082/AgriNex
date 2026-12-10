package com.agrinex.soil.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Build
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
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
import com.agrinex.soil.core.data.db.SampleWithScans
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
import com.agrinex.soil.util.formatUptime

@Composable
fun HomeScreen(
    viewModel: SoilViewModel,
    onNewSample: () -> Unit,
    onOpenDevice: () -> Unit,
    onOpenHistory: () -> Unit,
    onOpenSample: (String) -> Unit,
    onOpenBatch: () -> Unit,
) {
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val connection by viewModel.connectionState.collectAsStateWithLifecycle()
    val samples by viewModel.samples.collectAsStateWithLifecycle()
    val modelStatus by viewModel.modelStatus.collectAsStateWithLifecycle()
    val recent = remember(samples) { samples.take(5) }

    ScreenList(
        title = stringResource(R.string.home_title),
        subtitle = stringResource(R.string.home_subtitle),
    ) {
        item {
            ConnectionCard(
                state = connection,
                address = settings.baseUrl,
                onConnect = { viewModel.connect(settings.baseUrl) },
                onDisconnect = viewModel::disconnect,
                onOpenDevice = onOpenDevice,
            )
        }
        item {
            SectionCard(title = stringResource(R.string.home_quick_start)) {
                Button(onClick = onNewSample, modifier = Modifier.fillMaxWidth()) {
                    Icon(Icons.Filled.Add, contentDescription = null)
                    Text(
                        text = stringResource(R.string.home_new_sample),
                        modifier = Modifier.padding(start = 8.dp),
                    )
                }
                OutlinedButton(onClick = onOpenDevice, modifier = Modifier.fillMaxWidth()) {
                    Icon(Icons.Filled.Build, contentDescription = null)
                    Text(
                        text = stringResource(R.string.home_device),
                        modifier = Modifier.padding(start = 8.dp),
                    )
                }
                OutlinedButton(onClick = onOpenHistory, modifier = Modifier.fillMaxWidth()) {
                    Icon(Icons.AutoMirrored.Filled.List, contentDescription = null)
                    Text(
                        text = stringResource(R.string.home_history),
                        modifier = Modifier.padding(start = 8.dp),
                    )
                }
                OutlinedButton(onClick = onOpenBatch, modifier = Modifier.fillMaxWidth()) {
                    Icon(Icons.AutoMirrored.Filled.List, contentDescription = null)
                    Text(
                        text = "Batch capture (8 states)",
                        modifier = Modifier.padding(start = 8.dp),
                    )
                }
            }
        }
        item {
            SectionCard(title = stringResource(R.string.home_model_status)) {
                if (!modelStatus.loaded) {
                    Text(
                        text = stringResource(R.string.common_loading),
                        style = MaterialTheme.typography.bodySmall,
                    )
                } else if (modelStatus.models.isEmpty()) {
                    Text(
                        text = stringResource(R.string.home_models_none),
                        style = MaterialTheme.typography.bodySmall,
                    )
                } else {
                    Text(
                        text = stringResource(
                            R.string.home_models_loaded,
                            modelStatus.models.size,
                        ),
                        style = MaterialTheme.typography.bodySmall,
                    )
                    modelStatus.models.forEach { model ->
                        KeyValue(
                            label = model.modelId,
                            value = "v${model.version} · ${model.parameterId}",
                        )
                    }
                    if (modelStatus.demoInstalled) {
                        MessageCard(
                            text = stringResource(R.string.analysis_demo_warning),
                            tone = PillTone.WARN,
                        )
                    }
                }
                modelStatus.issues.forEach { issue ->
                    MessageCard(text = issue, isError = true)
                }
            }
        }
        item {
            Text(
                text = stringResource(R.string.home_recent_samples),
                style = MaterialTheme.typography.titleMedium,
            )
        }
        if (recent.isEmpty()) {
            item { EmptyState(stringResource(R.string.home_no_samples)) }
        } else {
            items(recent, key = { it.sample.sampleId }) { sample ->
                SampleRow(sample = sample, onClick = { onOpenSample(sample.sample.sampleId) })
            }
        }
        item {
            MessageCard(
                text = stringResource(R.string.home_disclaimer),
                tone = PillTone.INFO,
            )
        }
    }
}

@Composable
private fun ConnectionCard(
    state: ConnectionState,
    address: String,
    onConnect: () -> Unit,
    onDisconnect: () -> Unit,
    onOpenDevice: () -> Unit,
) {
    val (label, tone) = when (state) {
        is ConnectionState.Disconnected -> stringResource(R.string.conn_disconnected) to PillTone.NEUTRAL
        is ConnectionState.Connecting -> stringResource(R.string.conn_connecting) to PillTone.WARN
        is ConnectionState.Ready -> stringResource(R.string.conn_ready) to PillTone.GOOD
        is ConnectionState.Scanning -> stringResource(R.string.conn_scanning) to PillTone.INFO
        is ConnectionState.Error -> stringResource(R.string.conn_error) to PillTone.BAD
    }
    val active = state is ConnectionState.Ready || state is ConnectionState.Scanning
    SectionCard(title = stringResource(R.string.home_connection)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            StatusPill(text = label, tone = tone)
            Text(
                text = address,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        when (state) {
            is ConnectionState.Ready -> {
                KeyValue(stringResource(R.string.device_identity), state.device.deviceId)
                KeyValue(
                    stringResource(R.string.device_state),
                    state.status.state + (state.status.fault?.let { " · $it" } ?: ""),
                )
                KeyValue(
                    stringResource(R.string.device_uptime),
                    formatUptime(state.status.uptimeMs),
                )
                LiveLinkRow(state.liveLink)
                state.notice?.let {
                    MessageCard(text = it, tone = PillTone.INFO)
                }
            }
            is ConnectionState.Scanning -> {
                KeyValue(stringResource(R.string.device_identity), state.device.deviceId)
                Text(
                    text = state.phase,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                LiveLinkRow(state.liveLink)
                state.notice?.let {
                    MessageCard(text = it, tone = PillTone.INFO)
                }
            }
            is ConnectionState.Error -> {
                MessageCard(text = state.message, isError = true)
            }
            is ConnectionState.Disconnected -> {
                if (state.reason != "Not connected.") {
                    MessageCard(text = state.reason, tone = PillTone.WARN)
                }
            }
            is ConnectionState.Connecting -> {
                Text(
                    text = state.target,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Button(
                onClick = if (active) onDisconnect else onConnect,
                enabled = state !is ConnectionState.Connecting,
                modifier = Modifier.weight(1f),
            ) {
                Text(
                    text = stringResource(
                        if (active) R.string.action_disconnect else R.string.action_connect,
                    ),
                )
            }
            OutlinedButton(
                onClick = onOpenDevice,
                modifier = Modifier.weight(1f),
            ) {
                Text(text = stringResource(R.string.action_open_device))
            }
        }
        Text(
            text = stringResource(R.string.home_connect_hint),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun LiveLinkRow(link: LiveLink) {
    val text = when (link) {
        LiveLink.OPEN -> stringResource(R.string.conn_live)
        LiveLink.CONNECTING -> stringResource(R.string.conn_connecting)
        LiveLink.UNAVAILABLE -> stringResource(R.string.conn_rest_only)
    }
    val tone = when (link) {
        LiveLink.OPEN -> PillTone.GOOD
        LiveLink.CONNECTING -> PillTone.WARN
        LiveLink.UNAVAILABLE -> PillTone.NEUTRAL
    }
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            text = stringResource(R.string.device_live_link),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        StatusPill(text = text, tone = tone)
    }
}

@Composable
private fun SampleRow(sample: SampleWithScans, onClick: () -> Unit) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(3.dp),
        ) {
            Text(
                text = sample.sample.fieldId ?: sample.sample.sampleId,
                style = MaterialTheme.typography.titleSmall,
            )
            Text(
                text = sample.sample.sampleId,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
                text = displayDate(sample.sample.collectedAtUtc) + " · " +
                    stringResource(R.string.history_scan_count, sample.scans.size),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}
