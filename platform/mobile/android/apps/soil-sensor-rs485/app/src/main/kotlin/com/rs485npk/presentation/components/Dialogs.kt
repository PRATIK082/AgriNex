package com.rs485npk.presentation.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import com.rs485npk.domain.model.DataType
import com.rs485npk.domain.model.ParameterConfig
import com.rs485npk.domain.model.SensorProfile
import com.rs485npk.presentation.theme.AppThemeHelper

@Composable
fun AddSensorDialog(
    onDismiss: () -> Unit,
    onConfirm: (name: String, slaveId: Int) -> Unit
) {
    var name by remember { mutableStateOf("") }
    var slaveId by remember { mutableStateOf("1") }

    Dialog(onDismissRequest = onDismiss) {
        Card(
            shape = RoundedCornerShape(16.dp),
            colors = CardDefaults.cardColors(
                containerColor = MaterialTheme.colorScheme.surface
            )
        ) {
            Column(
                modifier = Modifier.padding(24.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                Text(
                    text = "Add New Sensor",
                    style = MaterialTheme.typography.titleLarge
                )

                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Sensor Name") },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true
                )

                OutlinedTextField(
                    value = slaveId,
                    onValueChange = { slaveId = it.filter { c -> c.isDigit() }.take(3) },
                    label = { Text("Slave ID (1-247)") },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number)
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    TextButton(onClick = onDismiss) {
                        Text("Cancel")
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                    Button(
                        onClick = {
                            val id = slaveId.toIntOrNull() ?: 1
                            if (name.isNotBlank() && id in 1..247) {
                                onConfirm(name, id)
                            }
                        },
                        enabled = name.isNotBlank() && slaveId.toIntOrNull() in 1..247
                    ) {
                        Text("Add")
                    }
                }
            }
        }
    }
}

@Composable
fun EditSensorDialog(
    sensor: SensorProfile,
    onDismiss: () -> Unit,
    onConfirm: (SensorProfile) -> Unit
) {
    var name by remember { mutableStateOf(sensor.name) }
    var slaveId by remember { mutableStateOf(sensor.slaveId.toString()) }
    var pollingInterval by remember { mutableStateOf(sensor.pollingInterval.toString()) }
    var showParamDialog by remember { mutableStateOf(false) }

    Dialog(onDismissRequest = onDismiss) {
        Card(
            shape = RoundedCornerShape(16.dp),
            colors = CardDefaults.cardColors(
                containerColor = MaterialTheme.colorScheme.surface
            )
        ) {
            Column(
                modifier = Modifier
                    .padding(24.dp)
                    .fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                Text(
                    text = "Edit Sensor",
                    style = MaterialTheme.typography.titleLarge
                )

                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Sensor Name") },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true
                )

                OutlinedTextField(
                    value = slaveId,
                    onValueChange = { slaveId = it.filter { c -> c.isDigit() }.take(3) },
                    label = { Text("Slave ID (1-247)") },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number)
                )

                OutlinedTextField(
                    value = pollingInterval,
                    onValueChange = { pollingInterval = it.filter { c -> c.isDigit() }.take(5) },
                    label = { Text("Polling Interval (ms)") },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number)
                )

                Text(
                    text = "Parameters (${sensor.parameters.size})",
                    style = MaterialTheme.typography.titleSmall
                )

                OutlinedButton(
                    onClick = { showParamDialog = true },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("Configure Parameters")
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End
                ) {
                    TextButton(onClick = onDismiss) {
                        Text("Cancel")
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                    Button(
                        onClick = {
                            onConfirm(
                                sensor.copy(
                                    name = name,
                                    slaveId = slaveId.toIntOrNull() ?: sensor.slaveId,
                                    pollingInterval = pollingInterval.toIntOrNull() ?: sensor.pollingInterval,
                                    updatedAt = System.currentTimeMillis()
                                )
                            )
                        },
                        enabled = name.isNotBlank() && slaveId.toIntOrNull() in 1..247
                    ) {
                        Text("Save")
                    }
                }
            }
        }
    }

    if (showParamDialog) {
        ParameterConfigDialog(
            parameters = sensor.parameters,
            onDismiss = { showParamDialog = false },
            onConfirm = { updatedParams ->
                onConfirm(
                    sensor.copy(
                        name = name,
                        slaveId = slaveId.toIntOrNull() ?: sensor.slaveId,
                        pollingInterval = pollingInterval.toIntOrNull() ?: sensor.pollingInterval,
                        parameters = updatedParams,
                        updatedAt = System.currentTimeMillis()
                    )
                )
                showParamDialog = false
            }
        )
    }
}

@Composable
fun ParameterConfigDialog(
    parameters: List<ParameterConfig>,
    onDismiss: () -> Unit,
    onConfirm: (List<ParameterConfig>) -> Unit
) {
    var editedParams by remember { mutableStateOf(parameters) }

    Dialog(onDismissRequest = onDismiss) {
        Card(
            shape = RoundedCornerShape(16.dp),
            colors = CardDefaults.cardColors(
                containerColor = MaterialTheme.colorScheme.surface
            ),
            modifier = Modifier.fillMaxWidth(0.95f)
        ) {
            Column(
                modifier = Modifier
                    .padding(24.dp)
                    .fillMaxWidth()
                    .heightIn(max = 600.dp)
            ) {
                Text(
                    text = "Configure Parameters",
                    style = MaterialTheme.typography.titleLarge,
                    modifier = Modifier.padding(bottom = 16.dp)
                )

                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                ) {
                    LazyColumn(
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        items(editedParams) { param ->
                            val index = editedParams.indexOf(param)
                            ParameterConfigItem(
                                parameter = param,
                                onParameterChange = { updated ->
                                    editedParams = editedParams.toMutableList().apply {
                                        set(index, updated)
                                    }
                                }
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(16.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End
                ) {
                    TextButton(onClick = onDismiss) {
                        Text("Cancel")
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                    Button(onClick = { onConfirm(editedParams) }) {
                        Text("Apply")
                    }
                }
            }
        }
    }
}

@Composable
fun ParameterConfigItem(
    parameter: ParameterConfig,
    onParameterChange: (ParameterConfig) -> Unit
) {
    val colors = AppThemeHelper.getAppColors()
    val paramColor = when (parameter.key) {
        "nitrogen" -> colors.nitrogen
        "phosphorus" -> colors.phosphorus
        "potassium" -> colors.potassium
        "moisture" -> colors.moisture
        "temperature" -> colors.temperature
        "conductivity" -> colors.conductivity
        "ph" -> colors.ph
        "salinity" -> colors.salinity
        "tds" -> colors.tds
        else -> MaterialTheme.colorScheme.primary
    }

    Card(
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)
        )
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = parameter.label,
                    style = MaterialTheme.typography.bodyMedium,
                    color = paramColor
                )
                Switch(
                    checked = parameter.enabled,
                    onCheckedChange = {
                        onParameterChange(parameter.copy(enabled = it))
                    }
                )
            }

            if (parameter.enabled) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedTextField(
                        value = parameter.registerAddress?.let { "0x${it.toString(16).uppercase()}" } ?: "",
                        onValueChange = { value ->
                            val address = value.removePrefix("0x").removePrefix("0X")
                            val intValue = address.toIntOrNull(16)
                            onParameterChange(parameter.copy(registerAddress = intValue))
                        },
                        label = { Text("Address") },
                        modifier = Modifier.weight(1f),
                        singleLine = true
                    )

                    Column(modifier = Modifier.width(100.dp)) {
                        Text("Type", style = MaterialTheme.typography.labelSmall)
                        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            FilterChip(
                                selected = parameter.dataType == DataType.INTEGER,
                                onClick = { onParameterChange(parameter.copy(dataType = DataType.INTEGER)) },
                                label = { Text("INT") }
                            )
                        }
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedTextField(
                        value = parameter.scale.toString(),
                        onValueChange = { value ->
                            val scale = value.toFloatOrNull() ?: 1f
                            onParameterChange(parameter.copy(scale = scale))
                        },
                        label = { Text("Scale") },
                        modifier = Modifier.weight(1f),
                        singleLine = true
                    )

                    OutlinedTextField(
                        value = parameter.unit,
                        onValueChange = { value ->
                            onParameterChange(parameter.copy(unit = value))
                        },
                        label = { Text("Unit") },
                        modifier = Modifier.weight(1f),
                        singleLine = true
                    )
                }
            }
        }
    }
}

@Composable
fun DeleteConfirmationDialog(
    title: String,
    message: String,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = { Text(message) },
        confirmButton = {
            Button(
                onClick = onConfirm,
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.error
                )
            ) {
                Text("Delete")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel")
            }
        }
    )
}
