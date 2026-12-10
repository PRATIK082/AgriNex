package com.rs485npk.presentation.screens.charts

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.rs485npk.data.remote.LiveReading
import com.rs485npk.domain.model.SensorReading
import com.rs485npk.presentation.theme.AppThemeHelper
import java.text.SimpleDateFormat
import java.util.*

enum class TrendDataSource {
    LIVE_POLL, HISTORY
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ChartScreen(
    onNavigateBack: () -> Unit,
    readings: List<SensorReading>,
    liveReadings: List<LiveReading>,
    sensorNames: Map<String, String>
) {
    var selectedParameter by remember { mutableStateOf("moisture") }
    var expanded by remember { mutableStateOf(false) }
    var timeRange by remember { mutableStateOf("1h") }
    var dataSource by remember { mutableStateOf(TrendDataSource.HISTORY) }

    val colors = AppThemeHelper.getAppColors()
    
    val allReadings = remember(dataSource, readings, liveReadings) {
        when (dataSource) {
            TrendDataSource.LIVE_POLL -> {
                liveReadings.map { live ->
                    SensorReading(
                        sensorId = live.sensorId,
                        sensorName = live.sensorName,
                        values = live.values,
                        timestamp = live.timestamp
                    )
                }
            }
            TrendDataSource.HISTORY -> readings
        }
    }

    val availableParameters = remember(allReadings) {
        allReadings.flatMap { it.values.keys }.distinct().sorted()
    }

    val timeRanges = listOf("1h", "6h", "24h", "7d", "All")

    val paramColors = mapOf(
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

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Trends", fontWeight = FontWeight.Bold) },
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
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                FilterChip(
                    selected = dataSource == TrendDataSource.HISTORY,
                    onClick = { dataSource = TrendDataSource.HISTORY },
                    label = { Text("History") },
                    leadingIcon = {
                        Icon(
                            Icons.Default.History,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                )
                FilterChip(
                    selected = dataSource == TrendDataSource.LIVE_POLL,
                    onClick = { dataSource = TrendDataSource.LIVE_POLL },
                    label = { Text("Live Poll") },
                    leadingIcon = {
                        Icon(
                            Icons.Default.RadioButtonChecked,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                )
            }

            Spacer(modifier = Modifier.height(12.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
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

                Spacer(modifier = Modifier.width(12.dp))

                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    timeRanges.forEach { range ->
                        FilterChip(
                            selected = timeRange == range,
                            onClick = { timeRange = range },
                            label = { Text(range) }
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(16.dp))

            val filteredReadings = remember(allReadings, selectedParameter, timeRange) {
                val cutoff = when (timeRange) {
                    "1h" -> System.currentTimeMillis() - 3600000
                    "6h" -> System.currentTimeMillis() - 21600000
                    "24h" -> System.currentTimeMillis() - 86400000
                    "7d" -> System.currentTimeMillis() - 604800000
                    else -> 0L
                }
                allReadings.filter { it.timestamp >= cutoff }
                    .filter { it.values.containsKey(selectedParameter) }
                    .sortedBy { it.timestamp }
            }

            val chartColor = paramColors[selectedParameter] ?: MaterialTheme.colorScheme.primary

            if (filteredReadings.isEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(200.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Icon(
                            Icons.Default.ShowChart,
                            contentDescription = null,
                            modifier = Modifier.size(64.dp),
                            tint = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.3f)
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        Text(
                            "No ${if (dataSource == TrendDataSource.LIVE_POLL) "live poll" else "history"} data available",
                            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.5f)
                        )
                        if (dataSource == TrendDataSource.LIVE_POLL) {
                            Text(
                                "Start polling to collect live data",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.3f)
                            )
                        }
                    }
                }
            } else {
                val values = filteredReadings.mapNotNull { it.values[selectedParameter] }
                val minVal = values.minOrNull() ?: 0f
                val maxVal = values.maxOrNull() ?: 100f
                val range = (maxVal - minVal).coerceAtLeast(1f)

                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(200.dp)
                ) {
                    Canvas(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(16.dp)
                    ) {
                        if (values.size > 1) {
                            val path = Path()
                            val stepX = size.width / (values.size - 1)

                            values.forEachIndexed { index, value ->
                                val x = index * stepX
                                val normalizedY = (value - minVal) / range
                                val y = size.height - (normalizedY * size.height)

                                if (index == 0) {
                                    path.moveTo(x, y)
                                } else {
                                    path.lineTo(x, y)
                                }
                            }

                            drawPath(
                                path = path,
                                color = chartColor,
                                style = Stroke(width = 3f)
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(16.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceEvenly
                ) {
                    StatCard("Min", String.format("%.2f", minVal), chartColor)
                    StatCard("Max", String.format("%.2f", maxVal), chartColor)
                    StatCard("Avg", String.format("%.2f", values.average()), chartColor)
                    StatCard("Count", values.size.toString(), MaterialTheme.colorScheme.secondary)
                }
            }

            Spacer(modifier = Modifier.height(16.dp))

            Text(
                text = "Recent Readings (${if (dataSource == TrendDataSource.LIVE_POLL) "Live Poll" else "History"})",
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.7f)
            )

            Spacer(modifier = Modifier.height(8.dp))

            LazyColumn(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                items(filteredReadings.takeLast(30).reversed()) { reading ->
                    val value = reading.values[selectedParameter]
                    val sensorName = sensorNames[reading.sensorId] ?: reading.sensorName

                    Card(
                        colors = CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.3f)
                        )
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(12.dp),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column {
                                Text(sensorName, style = MaterialTheme.typography.bodyMedium)
                                Text(
                                    SimpleDateFormat("HH:mm:ss", Locale.getDefault())
                                        .format(Date(reading.timestamp)),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.5f)
                                )
                            }
                            Text(
                                value?.let { String.format("%.2f", it) } ?: "N/A",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                color = chartColor
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun StatCard(label: String, value: String, color: Color) {
    Card(
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)
        )
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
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
}
