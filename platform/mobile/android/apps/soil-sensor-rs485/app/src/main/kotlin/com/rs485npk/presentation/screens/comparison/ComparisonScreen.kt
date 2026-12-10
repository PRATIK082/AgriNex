package com.rs485npk.presentation.screens.comparison

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.rs485npk.domain.model.SensorProfile
import com.rs485npk.domain.model.SensorReading
import com.rs485npk.presentation.theme.AppThemeHelper
import java.text.SimpleDateFormat
import java.util.*

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ComparisonScreen(
    onNavigateBack: () -> Unit,
    sensors: List<SensorProfile>,
    latestReadings: Map<String, SensorReading>
) {
    var selectedParameter by remember { mutableStateOf("moisture") }
    var sortBy by remember { mutableStateOf("value") }

    val colors = AppThemeHelper.getAppColors()
    val parameterColors = mapOf(
        "moisture" to colors.moisture,
        "temperature" to colors.temperature,
        "ph" to colors.ph,
        "nitrogen" to colors.nitrogen,
        "phosphorus" to colors.phosphorus,
        "potassium" to colors.potassium,
        "conductivity" to colors.conductivity,
        "salinity" to colors.salinity,
        "tds" to colors.tds
    )

    val availableParameters = remember(sensors) {
        sensors.flatMap { it.parameters.filter { p -> p.enabled }.map { p -> p.key } }
            .distinct()
            .sorted()
    }

    val comparisonData = remember(sensors, latestReadings, selectedParameter, sortBy) {
        sensors.mapNotNull { sensor ->
            val reading = latestReadings[sensor.id]
            val value = reading?.values?.get(selectedParameter)
            Triple(sensor, value, reading?.timestamp ?: 0L)
        }.let { data ->
            when (sortBy) {
                "value" -> data.sortedByDescending { it.second ?: Float.MIN_VALUE }
                "name" -> data.sortedBy { it.first.name }
                "id" -> data.sortedBy { it.first.slaveId }
                else -> data
            }
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Compare Sensors", fontWeight = FontWeight.Bold) },
                navigationIcon = {
                    IconButton(onClick = onNavigateBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                }
            )
        }
    ) { paddingValues ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(paddingValues)
                .padding(16.dp)
        ) {
            if (sensors.size < 2) {
                Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.Center
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Icon(
                            Icons.Default.Compare,
                            contentDescription = null,
                            modifier = Modifier.size(64.dp),
                            tint = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.3f)
                        )
                        Spacer(modifier = Modifier.height(16.dp))
                        Text(
                            "Add at least 2 sensors to compare",
                            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.5f)
                        )
                        Text(
                            "Current: ${sensors.size} sensor(s)",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.4f)
                        )
                    }
                }
            } else {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    var expanded by remember { mutableStateOf(false) }
                    ExposedDropdownMenuBox(
                        expanded = expanded,
                        onExpandedChange = { expanded = !expanded },
                        modifier = Modifier.weight(1f)
                    ) {
                        OutlinedTextField(
                            value = selectedParameter.uppercase(),
                            onValueChange = {},
                            readOnly = true,
                            label = { Text("Parameter") },
                            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = expanded) },
                            modifier = Modifier.menuAnchor()
                        )

                        ExposedDropdownMenu(
                            expanded = expanded,
                            onDismissRequest = { expanded = false }
                        ) {
                            availableParameters.forEach { param ->
                                DropdownMenuItem(
                                    text = { Text(param.uppercase()) },
                                    onClick = {
                                        selectedParameter = param
                                        expanded = false
                                    }
                                )
                            }
                        }
                    }

                    var sortExpanded by remember { mutableStateOf(false) }
                    ExposedDropdownMenuBox(
                        expanded = sortExpanded,
                        onExpandedChange = { sortExpanded = !sortExpanded }
                    ) {
                        OutlinedButton(
                            onClick = { sortExpanded = true },
                            modifier = Modifier.menuAnchor()
                        ) {
                            Icon(Icons.Default.Sort, contentDescription = null)
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(sortBy.replaceFirstChar { it.uppercase() })
                        }

                        ExposedDropdownMenu(
                            expanded = sortExpanded,
                            onDismissRequest = { sortExpanded = false }
                        ) {
                            listOf("value", "name", "id").forEach { option ->
                                DropdownMenuItem(
                                    text = { Text(option.replaceFirstChar { it.uppercase() }) },
                                    onClick = {
                                        sortBy = option
                                        sortExpanded = false
                                    }
                                )
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(16.dp))

                val color = parameterColors[selectedParameter] ?: MaterialTheme.colorScheme.primary

                Card(
                    colors = CardDefaults.cardColors(containerColor = color.copy(alpha = 0.1f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState())
                            .padding(12.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        sensors.forEach { sensor ->
                            val reading = latestReadings[sensor.id]
                            val value = reading?.values?.get(selectedParameter)
                            val unit = sensor.parameters.find { it.key == selectedParameter }?.unit ?: ""

                            Card(
                                modifier = Modifier.width(120.dp)
                            ) {
                                Column(
                                    modifier = Modifier.padding(12.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally
                                ) {
                                    Text(
                                        text = sensor.name.take(10),
                                        style = MaterialTheme.typography.labelMedium,
                                        textAlign = TextAlign.Center,
                                        maxLines = 1
                                    )
                                    Text(
                                        text = "ID: ${sensor.slaveId}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.5f)
                                    )
                                    Spacer(modifier = Modifier.height(8.dp))
                                    Text(
                                        text = value?.let { String.format("%.1f", it) } ?: "N/A",
                                        style = MaterialTheme.typography.headlineMedium,
                                        fontWeight = FontWeight.Bold,
                                        color = color
                                    )
                                    Text(
                                        text = unit,
                                        style = MaterialTheme.typography.labelSmall
                                    )
                                }
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(16.dp))

                val values = comparisonData.mapNotNull { it.second }
                if (values.isNotEmpty()) {
                    val min = values.minOrNull() ?: 0f
                    val max = values.maxOrNull() ?: 0f
                    val avg = values.average().toFloat()

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceEvenly
                    ) {
                        ComparisonStat("Min", String.format("%.2f", min), color.copy(alpha = 0.7f))
                        ComparisonStat("Avg", String.format("%.2f", avg), color)
                        ComparisonStat("Max", String.format("%.2f", max), color.copy(alpha = 0.7f))
                        ComparisonStat("Range", String.format("%.2f", max - min), MaterialTheme.colorScheme.secondary)
                    }

                    Spacer(modifier = Modifier.height(16.dp))
                }

                HorizontalDivider()

                Spacer(modifier = Modifier.height(8.dp))

                Text(
                    text = "All Parameters (${sensors.size} sensors)",
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.7f)
                )

                Spacer(modifier = Modifier.height(8.dp))

                LazyColumn(
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(availableParameters) { param ->
                        val paramColor = parameterColors[param] ?: MaterialTheme.colorScheme.primary
                        val paramUnit = sensors.firstOrNull()?.parameters?.find { it.key == param }?.unit ?: ""
                        val paramValues = comparisonData.map { (sensor, value, _) ->
                            val reading = latestReadings[sensor.id]
                            reading?.values?.get(param)
                        }

                        Card(
                            colors = CardDefaults.cardColors(
                                containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.3f)
                            )
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(12.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = param.uppercase(),
                                        fontWeight = FontWeight.Medium,
                                        color = paramColor
                                    )
                                    Text(
                                        text = paramUnit,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.5f)
                                    )
                                }

                                Spacer(modifier = Modifier.height(8.dp))

                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .horizontalScroll(rememberScrollState()),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    comparisonData.forEach { (sensor, value, timestamp) ->
                                        val reading = latestReadings[sensor.id]
                                        val actualValue = reading?.values?.get(param)

                                        Column(
                                            modifier = Modifier.width(100.dp),
                                            horizontalAlignment = Alignment.CenterHorizontally
                                        ) {
                                            Text(
                                                text = sensor.name.take(8),
                                                style = MaterialTheme.typography.labelSmall,
                                                maxLines = 1
                                            )
                                            Text(
                                                text = actualValue?.let { String.format("%.1f", it) } ?: "N/A",
                                                style = MaterialTheme.typography.bodyLarge,
                                                fontWeight = FontWeight.Bold,
                                                color = paramColor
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
    }
}

@Composable
fun ComparisonStat(label: String, value: String, color: Color) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f)
        )
        Text(
            text = value,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold,
            color = color
        )
    }
}
