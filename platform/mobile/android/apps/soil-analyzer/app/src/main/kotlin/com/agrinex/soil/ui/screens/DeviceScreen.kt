package com.agrinex.soil.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.agrinex.soil.BuildConfig
import com.agrinex.soil.R
import com.agrinex.soil.core.net.ConnectionState
import com.agrinex.soil.core.net.LiveLink
import com.agrinex.soil.ui.SoilViewModel
import com.agrinex.soil.ui.components.KeyValue
import com.agrinex.soil.ui.components.MessageCard
import com.agrinex.soil.ui.components.PillTone
import com.agrinex.soil.ui.components.ScreenList
import com.agrinex.soil.ui.components.SectionCard
import com.agrinex.soil.ui.components.StatusPill
import com.agrinex.soil.util.displayDateTime
import com.agrinex.soil.util.formatNumber
import com.agrinex.soil.util.formatUptime

@Composable
fun DeviceScreen(viewModel: SoilViewModel) {
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val connection by viewModel.connectionState.collectAsStateWithLifecycle()
    val extras by viewModel.deviceExtras.collectAsStateWithLifecycle()
    var address by rememberSaveable(settings.baseUrl) { mutableStateOf(settings.baseUrl) }
    val connected = connection is ConnectionState.Ready || connection is ConnectionState.Scanning

    ScreenList(
        title = stringResource(R.string.device_title),
        subtitle = stringResource(R.string.device_connection),
    ) {
        item {
            SectionCard(title = stringResource(R.string.device_manual_address)) {
                OutlinedTextField(
                    value = address,
                    onValueChange = { address = it },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    label = { Text(stringResource(R.string.device_address_hint)) },
                    keyboardOptions = KeyboardOptions(
                        keyboardType = KeyboardType.Uri,
                        imeAction = ImeAction.Done,
                    ),
                )
                Text(
                    text = stringResource(R.string.device_connect_hint),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Button(
                        onClick = { viewModel.connect(address) },
                        enabled = !connected && connection !is ConnectionState.Connecting,
                        modifier = Modifier.weight(1f),
                    ) {
                        Text(stringResource(R.string.action_save_and_connect))
                    }
                    OutlinedButton(
                        onClick = viewModel::disconnect,
                        enabled = connected || connection is ConnectionState.Error,
                        modifier = Modifier.weight(1f),
                    ) {
                        Text(stringResource(R.string.action_disconnect))
                    }
                }
                if (BuildConfig.DEBUG) {
                    Text(
                        text = stringResource(R.string.device_simulator_hint),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
        item {
            when (val state = connection) {
                is ConnectionState.Ready -> {
                    SectionCard(title = stringResource(R.string.device_status)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            StatusPill(
                                text = stringResource(R.string.conn_ready),
                                tone = PillTone.GOOD,
                            )
                            LiveLinkPill(state.liveLink)
                        }
                        KeyValue(stringResource(R.string.device_state), state.status.state)
                        KeyValue(
                            stringResource(R.string.device_fault),
                            state.status.fault ?: stringResource(R.string.device_no_fault),
                        )
                        KeyValue(
                            stringResource(R.string.device_calibration),
                            state.status.calibrationRevision.toString(),
                        )
                        KeyValue(
                            stringResource(R.string.device_temperature),
                            if (state.status.temperaturesC.isEmpty()) {
                                stringResource(R.string.common_not_available)
                            } else {
                                state.status.temperaturesC.joinToString("  ") {
                                    formatNumber(it, 1) + " °C"
                                }
                            },
                        )
                        KeyValue(
                            stringResource(R.string.device_uptime),
                            formatUptime(state.status.uptimeMs),
                        )
                        state.status.wifiClients?.let {
                            KeyValue(stringResource(R.string.device_wifi_clients), it.toString())
                        }
                        state.notice?.let { MessageCard(text = it, tone = PillTone.INFO) }
                        OutlinedButton(
                            onClick = viewModel::refreshStatus,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text(stringResource(R.string.action_refresh_status))
                        }
                    }
                    SectionCard(title = stringResource(R.string.device_identity)) {
                        KeyValue(stringResource(R.string.device_identity), state.device.deviceId)
                        KeyValue(
                            stringResource(R.string.device_hardware),
                            state.device.hardwareRevision,
                        )
                        KeyValue(
                            stringResource(R.string.device_firmware),
                            state.device.firmwareVersion,
                        )
                        KeyValue(
                            stringResource(R.string.device_sensor),
                            state.device.sensor.model + " · " +
                                stringResource(
                                    R.string.device_sensor_channels,
                                    state.device.sensor.channels,
                                ),
                        )
                        KeyValue(
                            stringResource(R.string.device_wavelengths),
                            state.device.sensor.wavelengthsNm.joinToString(", ") { "$it nm" },
                        )
                        KeyValue(
                            stringResource(R.string.device_calibration),
                            state.device.calibrationRevision.toString(),
                        )
                        KeyValue(
                            stringResource(R.string.device_illumination),
                            state.device.capabilities.illumination.joinToString(", ") {
                                it.name.lowercase()
                            },
                        )
                        KeyValue(
                            stringResource(R.string.device_softap),
                            if (state.device.capabilities.softap) {
                                stringResource(R.string.common_yes)
                            } else {
                                stringResource(R.string.common_no)
                            },
                        )
                        KeyValue(stringResource(R.string.device_mdns), state.device.capabilities.mdns)
                        KeyValue(
                            stringResource(R.string.device_max_replicates),
                            state.device.capabilities.maxReplicates.toString(),
                        )
                    }
                    SectionCard(title = stringResource(R.string.device_calibration_info)) {
                        Button(
                            onClick = viewModel::fetchCalibration,
                            enabled = !extras.loadingCalibration,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text(stringResource(R.string.device_calibration_info))
                        }
                        if (extras.loadingCalibration) {
                            LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                        }
                        extras.calibrationError?.let { MessageCard(it, isError = true) }
                        extras.calibration?.let { calibration ->
                            KeyValue(
                                stringResource(R.string.device_calibration),
                                calibration.revision?.toString()
                                    ?: stringResource(R.string.common_not_available),
                            )
                            KeyValue(
                                stringResource(R.string.device_created_at),
                                displayDateTime(calibration.createdAtUtc),
                            )
                            KeyValue(
                                stringResource(R.string.device_coefficients_sha),
                                calibration.coefficientsSha256
                                    ?: stringResource(R.string.common_not_available),
                                monospace = true,
                            )
                            KeyValue(
                                stringResource(R.string.device_calibration_valid),
                                when (calibration.valid) {
                                    true -> stringResource(R.string.common_yes)
                                    false -> stringResource(R.string.device_calibration_invalid)
                                    null -> stringResource(R.string.common_unknown)
                                },
                            )
                        }
                    }
                    SectionCard(title = stringResource(R.string.device_diagnostics)) {
                        Button(
                            onClick = viewModel::fetchDiagnostics,
                            enabled = !extras.loadingDiagnostics,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text(stringResource(R.string.device_load_diagnostics))
                        }
                        if (extras.loadingDiagnostics) {
                            LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                        }
                        extras.diagnosticsError?.let { MessageCard(it, isError = true) }
                        extras.diagnostics?.let { diagnostics ->
                            KeyValue(
                                stringResource(R.string.device_resets),
                                diagnostics.resets?.toString() ?: "—",
                            )
                            KeyValue(
                                stringResource(R.string.device_scan_count),
                                diagnostics.scanCount?.toString() ?: "—",
                            )
                            KeyValue(
                                stringResource(R.string.device_crc_errors),
                                diagnostics.crcErrors?.toString() ?: "—",
                            )
                            KeyValue(
                                stringResource(R.string.device_dropped_frames),
                                diagnostics.droppedFrames?.toString() ?: "—",
                            )
                            KeyValue(
                                stringResource(R.string.device_i2c_errors),
                                diagnostics.i2cErrors?.toString() ?: "—",
                            )
                            KeyValue(
                                stringResource(R.string.device_free_heap),
                                diagnostics.freeHeapBytes?.toString() ?: "—",
                            )
                            KeyValue(
                                stringResource(R.string.device_last_fault),
                                diagnostics.lastFault ?: stringResource(R.string.device_no_fault),
                            )
                            diagnostics.wifiRssiDbm?.let {
                                KeyValue(stringResource(R.string.device_rssi), "$it dBm")
                            }
                            diagnostics.ledHours?.toSortedMap()?.forEach { (led, hours) ->
                                KeyValue(
                                    stringResource(R.string.device_led_hours) + " · $led",
                                    formatNumber(hours, 1) + " h",
                                )
                            }
                        }
                    }
                }
                is ConnectionState.Scanning -> {
                    SectionCard(title = stringResource(R.string.device_status)) {
                        Text(
                            text = stringResource(R.string.device_scan_running),
                            style = MaterialTheme.typography.bodySmall,
                        )
                        Text(
                            text = state.phase,
                            style = MaterialTheme.typography.titleSmall,
                        )
                        if (state.progress != null) {
                            val progress = state.progress
                            LinearProgressIndicator(
                                progress = { (progress ?: 0) / 100f },
                                modifier = Modifier.fillMaxWidth(),
                            )
                        } else {
                            LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                        }
                        state.notice?.let { MessageCard(it, tone = PillTone.INFO) }
                    }
                }
                is ConnectionState.Error -> {
                    MessageCard(text = state.message, isError = true)
                    MessageCard(text = stringResource(R.string.device_not_connected))
                }
                is ConnectionState.Connecting -> {
                    SectionCard(title = stringResource(R.string.device_connection)) {
                        Text(stringResource(R.string.conn_connecting))
                        Text(
                            text = state.target,
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                }
                is ConnectionState.Disconnected -> {
                    MessageCard(text = stringResource(R.string.device_not_connected))
                    if (state.reason != "Not connected.") {
                        MessageCard(text = state.reason, tone = PillTone.WARN)
                    }
                }
            }
        }
        item {
            MessageCard(
                text = stringResource(R.string.conn_unauthenticated_note),
                tone = PillTone.WARN,
            )
        }
    }
}

@Composable
private fun LiveLinkPill(link: LiveLink) {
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
    StatusPill(text = text, tone = tone)
}
