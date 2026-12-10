package com.rs485npk.presentation.components

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import com.rs485npk.data.local.SensorProfileManager
import com.rs485npk.domain.model.SensorProfile
import com.rs485npk.presentation.theme.AppThemeHelper

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AddSensorDialog(
    profiles: List<SensorProfileManager.SensorProfileTemplate>,
    existingSlaveIds: List<Int>,
    onDismiss: () -> Unit,
    onAdd: (SensorProfile) -> Unit
) {
    var selectedProfile by remember { mutableStateOf<SensorProfileManager.SensorProfileTemplate?>(null) }
    var slaveId by remember { mutableStateOf("1") }
    var sensorName by remember { mutableStateOf("") }
    var expanded by remember { mutableStateOf(false) }

    Dialog(onDismissRequest = onDismiss) {
        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(16.dp)
        ) {
            Column(
                modifier = Modifier.padding(24.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                Text(
                    text = "Add Sensor",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold
                )

                ExposedDropdownMenuBox(
                    expanded = expanded,
                    onExpandedChange = { expanded = !expanded }
                ) {
                    OutlinedTextField(
                        value = selectedProfile?.name ?: "Select Profile",
                        onValueChange = {},
                        readOnly = true,
                        label = { Text("Sensor Type") },
                        trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = expanded) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .menuAnchor()
                    )

                    ExposedDropdownMenu(
                        expanded = expanded,
                        onDismissRequest = { expanded = false }
                    ) {
                        profiles.forEach { profile ->
                            DropdownMenuItem(
                                text = {
                                    Column {
                                        Text(profile.name, fontWeight = FontWeight.Medium)
                                        Text(
                                            profile.description,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f)
                                        )
                                    }
                                },
                                onClick = {
                                    selectedProfile = profile
                                    expanded = false
                                }
                            )
                        }
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedTextField(
                        value = sensorName,
                        onValueChange = { sensorName = it },
                        label = { Text("Name") },
                        modifier = Modifier.weight(1f),
                        singleLine = true,
                        placeholder = { Text("Sensor name") }
                    )

                    OutlinedTextField(
                        value = slaveId,
                        onValueChange = { slaveId = it.filter { c -> c.isDigit() }.take(3) },
                        label = { Text("Slave ID") },
                        modifier = Modifier.width(100.dp),
                        singleLine = true
                    )
                }

                selectedProfile?.let { profile ->
                    Card(
                        colors = CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.3f)
                        )
                    ) {
                        Column(modifier = Modifier.padding(12.dp)) {
                            Text("Parameters:", style = MaterialTheme.typography.labelMedium)
                            Row(
                                modifier = Modifier.padding(top = 4.dp),
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                profile.defaultParameters.filter { it.enabled }.forEach { param ->
                                    SuggestionChip(
                                        onClick = { },
                                        label = { Text(param.label) }
                                    )
                                }
                            }
                        }
                    }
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
                            selectedProfile?.let { profile ->
                                val id = slaveId.toIntOrNull() ?: 1
                                if (id in 1..247 && id !in existingSlaveIds) {
                                    val name = sensorName.ifBlank { "${profile.name} #$id" }
                                    val newSensor = SensorProfile(
                                        id = "${profile.id}_${System.currentTimeMillis()}",
                                        name = name,
                                        slaveId = id,
                                        parameters = profile.defaultParameters,
                                        serialConfig = profile.defaultSerial
                                    )
                                    onAdd(newSensor)
                                }
                            }
                        },
                        enabled = selectedProfile != null &&
                                slaveId.toIntOrNull()?.let { it in 1..247 && it !in existingSlaveIds } == true
                    ) {
                        Icon(Icons.Default.Add, contentDescription = null)
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Add")
                    }
                }
            }
        }
    }
}

@Composable
fun SensorListCard(
    sensors: List<SensorProfile>,
    onRemove: (SensorProfile) -> Unit,
    onEdit: (SensorProfile) -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = AppThemeHelper.getAppColors()

    Card(modifier = modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Configured Sensors (${sensors.size})",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )
            }

            if (sensors.isEmpty()) {
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = "No sensors configured",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.5f)
                )
            } else {
                Spacer(modifier = Modifier.height(12.dp))
                sensors.forEach { sensor ->
                    Card(
                        colors = CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.3f)
                        ),
                        modifier = Modifier.padding(vertical = 4.dp)
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(12.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = sensor.name,
                                    style = MaterialTheme.typography.bodyLarge,
                                    fontWeight = FontWeight.Medium
                                )
                                Row(
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    modifier = Modifier.padding(top = 2.dp)
                                ) {
                                    Text(
                                        text = "ID: ${sensor.slaveId}",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f)
                                    )
                                    Text(
                                        text = "| ${sensor.parameters.count { it.enabled }} params",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f)
                                    )
                                }
                                Row(
                                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                                    modifier = Modifier.padding(top = 4.dp)
                                ) {
                                    sensor.parameters.filter { it.enabled }.take(4).forEach { param ->
                                        val color = when (param.key) {
                                            "nitrogen" -> colors.nitrogen
                                            "phosphorus" -> colors.phosphorus
                                            "potassium" -> colors.potassium
                                            "moisture" -> colors.moisture
                                            "temperature" -> colors.temperature
                                            else -> MaterialTheme.colorScheme.primary
                                        }
                                        Surface(
                                            color = color.copy(alpha = 0.15f),
                                            shape = RoundedCornerShape(4.dp)
                                        ) {
                                            Text(
                                                text = param.key.take(3).uppercase(),
                                                style = MaterialTheme.typography.labelSmall,
                                                color = color,
                                                modifier = Modifier.padding(horizontal = 4.dp, vertical = 2.dp)
                                            )
                                        }
                                    }
                                }
                            }
                            Row {
                                IconButton(onClick = { onEdit(sensor) }) {
                                    Icon(
                                        Icons.Default.Edit,
                                        contentDescription = "Edit",
                                        modifier = Modifier.size(20.dp)
                                    )
                                }
                                IconButton(onClick = { onRemove(sensor) }) {
                                    Icon(
                                        Icons.Default.Close,
                                        contentDescription = "Remove",
                                        tint = MaterialTheme.colorScheme.error,
                                        modifier = Modifier.size(20.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
