package com.rs485npk.presentation.screens.dashboard

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.viewModelScope
import com.rs485npk.data.remote.CommLog
import com.rs485npk.domain.model.PollingMode
import com.rs485npk.domain.model.SensorProfile
import com.rs485npk.presentation.components.*
import com.rs485npk.presentation.theme.AppThemeHelper
import com.rs485npk.presentation.viewmodel.DashboardViewModel
import com.rs485npk.presentation.viewmodel.MainViewModel
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.*

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DashboardScreen(
    viewModel: MainViewModel,
    onNavigateToSettings: () -> Unit,
    onNavigateToCharts: () -> Unit,
    onNavigateToComparison: () -> Unit,
    onNavigateToHistory: () -> Unit,
    dashboardViewModel: DashboardViewModel = hiltViewModel()
) {
    val sensorProfiles by viewModel.sensorProfiles.collectAsState(initial = emptyList())
    val isConnected by viewModel.isConnected.collectAsState()
    val connectionError by viewModel.connectionError.collectAsState()
    val latestReading by viewModel.latestReading.collectAsState()
    val pollingMode by viewModel.pollingMode.collectAsState(initial = PollingMode.SEQUENTIAL)
    val isPolling by viewModel.isPolling.collectAsState()
    val isReading by viewModel.isReading.collectAsState()
    val commLogs by viewModel.commLogs.collectAsState(initial = emptyList())
    val isLoggingEnabled by viewModel.isLoggingEnabled.collectAsState()

    var showConnectionDialog by remember { mutableStateOf(false) }
    var showDeleteDialog by remember { mutableStateOf<SensorProfile?>(null) }
    var showEditDialog by remember { mutableStateOf<SensorProfile?>(null) }
    var expandedSensorId by remember { mutableStateOf<String?>(null) }
    var showLogPanel by remember { mutableStateOf(false) }
    var showManualReadDialog by remember { mutableStateOf(false) }

    val colors = AppThemeHelper.getAppColors()
    val dateFormat = remember { SimpleDateFormat("HH:mm:ss", Locale.getDefault()) }
    val logTimeFormat = remember { SimpleDateFormat("HH:mm:ss.SSS", Locale.getDefault()) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text("Rs485 NPK", fontWeight = FontWeight.Bold)
                        Text(
                            text = when {
                                isReading -> "Reading..."
                                isPolling -> "Polling Active"
                                isConnected -> "Connected - Idle"
                                else -> "Disconnected"
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = when {
                                isReading -> colors.nitrogen
                                isPolling -> colors.nitrogen
                                isConnected -> colors.nitrogen
                                else -> MaterialTheme.colorScheme.error
                            }
                        )
                    }
                },
                actions = {
                    IconButton(onClick = { showLogPanel = !showLogPanel }) {
                        Badge(
                            containerColor = if (commLogs.isNotEmpty()) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.surface
                        ) {
                            if (commLogs.isNotEmpty()) {
                                Text("${commLogs.size}")
                            }
                        }
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.List,
                            contentDescription = "Communication Log",
                            tint = if (showLogPanel) colors.nitrogen else MaterialTheme.colorScheme.onSurface
                        )
                    }
                    IconButton(onClick = { showConnectionDialog = true }) {
                        Icon(
                            imageVector = if (isConnected) Icons.Default.Usb else Icons.Default.UsbOff,
                            contentDescription = "USB Connection",
                            tint = if (isConnected) colors.nitrogen else MaterialTheme.colorScheme.onSurface
                        )
                    }
                    IconButton(onClick = onNavigateToCharts) {
                        Icon(Icons.Default.ShowChart, contentDescription = "Charts")
                    }
                    IconButton(onClick = onNavigateToHistory) {
                        Icon(Icons.Default.History, contentDescription = "History/Export")
                    }
                    IconButton(onClick = onNavigateToSettings) {
                        Icon(Icons.Default.Settings, contentDescription = "Settings")
                    }
                }
            )
        }
    ) { paddingValues ->
        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(paddingValues)
        ) {
            Column(
                modifier = Modifier
                    .weight(if (showLogPanel) 0.6f else 1f)
                    .fillMaxHeight()
            ) {
                if (connectionError != null) {
                    Card(
                        colors = CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.errorContainer
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 8.dp)
                    ) {
                        Row(
                            modifier = Modifier.padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                Icons.Default.Warning,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.error
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = connectionError ?: "",
                                color = MaterialTheme.colorScheme.error,
                                modifier = Modifier.weight(1f)
                            )
                            IconButton(onClick = { viewModel.stopPolling() }) {
                                Icon(Icons.Default.Close, contentDescription = "Dismiss")
                            }
                        }
                    }
                }

                if (sensorProfiles.isEmpty()) {
                    EmptyStateMessage(
                        message = "No sensors configured.\nGo to Settings to add sensors."
                    )
                } else {
                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp)
                    ) {
                        item {
                            ControlPanel(
                                isConnected = isConnected,
                                isPolling = isPolling,
                                isReading = isReading,
                                pollingMode = pollingMode,
                                onStartPolling = { viewModel.startPolling(sensorProfiles, pollingMode) },
                                onStopPolling = { viewModel.stopPolling() },
                                onManualRead = { showManualReadDialog = true },
                                onToggleLogging = { viewModel.setLoggingEnabled(!isLoggingEnabled) },
                                isLoggingEnabled = isLoggingEnabled
                            )
                        }

                        items(sensorProfiles, key = { it.id }) { profile ->
                            ExpandableSensorCard(
                                profile = profile,
                                isExpanded = expandedSensorId == profile.id,
                                onExpandToggle = {
                                    expandedSensorId = if (expandedSensorId == profile.id) null else profile.id
                                },
                                latestReading = latestReading,
                                isConnected = isConnected,
                                dateFormat = dateFormat,
                                colors = colors,
                                onEdit = { showEditDialog = profile },
                                onDelete = { showDeleteDialog = profile },
                                onReadSingle = {
                                    kotlinx.coroutines.GlobalScope.launch {
                                        viewModel.readSingleSensor(profile)
                                    }
                                }
                            )
                        }
                    }
                }
            }

            AnimatedVisibility(visible = showLogPanel) {
                CommLogPanel(
                    logs = commLogs,
                    logTimeFormat = logTimeFormat,
                    logSizeBytes = viewModel.getLogSizeBytes(),
                    onClearLogs = { viewModel.clearLogs() },
                    onClose = { showLogPanel = false }
                )
            }
        }
    }

    if (showConnectionDialog) {
        USBConnectionDialog(
            viewModel = viewModel,
            sensors = sensorProfiles,
            onDismiss = { showConnectionDialog = false }
        )
    }

    showDeleteDialog?.let { profile ->
        DeleteConfirmationDialog(
            title = "Delete Sensor",
            message = "Delete '${profile.name}'?",
            onDismiss = { showDeleteDialog = null },
            onConfirm = {
                viewModel.deleteSensorProfile(profile.id)
                showDeleteDialog = null
            }
        )
    }

    showEditDialog?.let { profile ->
        EditSensorDialog(
            sensor = profile,
            onDismiss = { showEditDialog = null },
            onConfirm = { updatedProfile ->
                viewModel.saveSensorProfile(updatedProfile)
                showEditDialog = null
            }
        )
    }

    if (showManualReadDialog && sensorProfiles.isNotEmpty()) {
        ManualReadDialog(
            sensors = sensorProfiles,
            onDismiss = { showManualReadDialog = false },
            onReadSensor = { sensor ->
                viewModel.readSingleSensor(sensor)
                showManualReadDialog = false
            }
        )
    }
}

@Composable
fun ControlPanel(
    isConnected: Boolean,
    isPolling: Boolean,
    isReading: Boolean,
    pollingMode: PollingMode,
    onStartPolling: () -> Unit,
    onStopPolling: () -> Unit,
    onManualRead: () -> Unit,
    onToggleLogging: () -> Unit,
    isLoggingEnabled: Boolean
) {
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(16.dp)) {
            Text(
                text = "Controls",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold
            )
            
            Spacer(modifier = Modifier.height(12.dp))
            
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Button(
                    onClick = onStartPolling,
                    enabled = isConnected && !isPolling && !isReading,
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(Icons.Default.PlayArrow, contentDescription = null)
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("Start")
                }
                
                Button(
                    onClick = onStopPolling,
                    enabled = isPolling,
                    modifier = Modifier.weight(1f),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error
                    )
                ) {
                    Icon(Icons.Default.Stop, contentDescription = null)
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("Stop")
                }
                
                OutlinedButton(
                    onClick = onManualRead,
                    enabled = isConnected && !isPolling && !isReading
                ) {
                    Icon(Icons.Default.Refresh, contentDescription = null)
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("Read")
                }
            }
            
            Spacer(modifier = Modifier.height(8.dp))
            
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Logging: ${if (isLoggingEnabled) "ON" else "OFF"}",
                    style = MaterialTheme.typography.bodyMedium
                )
                Switch(
                    checked = isLoggingEnabled,
                    onCheckedChange = { onToggleLogging() }
                )
            }
            
            if (isPolling) {
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = "Mode: ${if (pollingMode == PollingMode.SEQUENTIAL) "Sequential" else "Simultaneous"}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f)
                )
            }
        }
    }
}

@Composable
fun CommLogPanel(
    logs: List<CommLog>,
    logTimeFormat: SimpleDateFormat,
    logSizeBytes: Int,
    onClearLogs: () -> Unit,
    onClose: () -> Unit
) {
    val listState = rememberLazyListState()
    
    LaunchedEffect(logs.size) {
        if (logs.isNotEmpty()) {
            listState.animateScrollToItem(logs.size - 1)
        }
    }

    Card(
        modifier = Modifier
            .fillMaxHeight()
            .padding(end = 8.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.3f)
        )
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(MaterialTheme.colorScheme.surfaceVariant)
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text(
                        text = "Communication Log",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "${logs.size} entries | ${formatLogSize(logSizeBytes)}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f)
                    )
                }
                Row {
                    TextButton(onClick = onClearLogs) {
                        Icon(Icons.Default.DeleteSweep, contentDescription = "Clear", modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Clear", style = MaterialTheme.typography.labelSmall)
                    }
                    IconButton(onClick = onClose, modifier = Modifier.size(32.dp)) {
                        Icon(Icons.Default.Close, contentDescription = "Close", modifier = Modifier.size(18.dp))
                    }
                }
            }
            
            if (logs.isEmpty()) {
                Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "No logs yet",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.5f)
                    )
                }
            } else {
                LazyColumn(
                    state = listState,
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(8.dp),
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    items(logs) { log ->
                        LogEntry(log = log, timeFormat = logTimeFormat)
                    }
                }
            }
        }
    }
}

@Composable
fun LogEntry(log: CommLog, timeFormat: SimpleDateFormat) {
    val colors = AppThemeHelper.getAppColors()
    
    val sensorColor = when {
        log.sensorName.contains("Nitrogen", ignoreCase = true) -> colors.nitrogen
        log.sensorName.contains("Phosphorus", ignoreCase = true) -> colors.phosphorus
        log.sensorName.contains("Potassium", ignoreCase = true) -> colors.potassium
        log.sensorName.contains("Moisture", ignoreCase = true) -> colors.moisture
        log.sensorName.contains("Temperature", ignoreCase = true) -> colors.temperature
        else -> MaterialTheme.colorScheme.onSurface
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(
                if (log.isSent) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.2f)
                else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.3f)
            )
            .padding(horizontal = 8.dp, vertical = 4.dp),
        verticalAlignment = Alignment.Top
    ) {
        Text(
            text = timeFormat.format(Date(log.timestamp)),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.5f),
            modifier = Modifier.width(80.dp)
        )
        
        Icon(
            imageVector = if (log.isSent) Icons.Default.ArrowUpward else Icons.Default.ArrowDownward,
            contentDescription = null,
            modifier = Modifier.size(12.dp),
            tint = if (log.isSent) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.tertiary
        )
        
        Spacer(modifier = Modifier.width(4.dp))
        
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = log.sensorName,
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.Bold,
                color = sensorColor
            )
            Text(
                text = log.message,
                style = MaterialTheme.typography.labelSmall,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            if (log.rawData.isNotEmpty()) {
                Text(
                    text = log.rawData,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.5f),
                    fontFamily = androidx.compose.ui.text.font.FontFamily.Monospace,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
fun ExpandableSensorCard(
    profile: SensorProfile,
    isExpanded: Boolean,
    onExpandToggle: () -> Unit,
    latestReading: com.rs485npk.domain.model.SensorReading?,
    isConnected: Boolean,
    dateFormat: SimpleDateFormat,
    colors: com.rs485npk.presentation.theme.AppColors,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
    onReadSingle: () -> Unit
) {
    val paramColors = mapOf(
        "nitrogen" to colors.nitrogen,
        "phosphorus" to colors.phosphorus,
        "potassium" to colors.potassium,
        "moisture" to colors.moisture,
        "temperature" to colors.temperature,
        "conductivity" to colors.conductivity,
        "ph" to colors.ph,
        "salinity" to colors.salinity,
        "tds" to colors.tds
    )

    val relevantValues = remember(latestReading, profile) {
        when {
            latestReading == null -> emptyMap()
            latestReading.sensorId == profile.id -> latestReading.values
            latestReading.sensorId == "all" -> latestReading.values
                .filterKeys { it.startsWith("${profile.id}_") }
                .mapKeys { it.key.removePrefix("${profile.id}_") }
            else -> emptyMap()
        }
    }

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onExpandToggle() }
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = if (isExpanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                            contentDescription = null,
                            modifier = Modifier.size(20.dp)
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(
                            text = profile.name,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold
                        )
                    }
                    Text(
                        text = "ID: ${profile.slaveId} | ${profile.parameters.count { it.enabled }} params",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f)
                    )
                }

                Row {
                    val context = LocalContext.current
                    IconButton(
                        onClick = {
                            kotlinx.coroutines.GlobalScope.launch {
                                onReadSingle()
                            }
                        },
                        modifier = Modifier.size(32.dp)
                    ) {
                        Icon(Icons.Default.Refresh, contentDescription = "Read", modifier = Modifier.size(18.dp))
                    }
                    IconButton(onClick = onEdit, modifier = Modifier.size(32.dp)) {
                        Icon(Icons.Default.Edit, contentDescription = "Edit", modifier = Modifier.size(18.dp))
                    }
                    IconButton(onClick = onDelete, modifier = Modifier.size(32.dp)) {
                        Icon(
                            Icons.Default.Delete,
                            contentDescription = "Delete",
                            modifier = Modifier.size(18.dp),
                            tint = MaterialTheme.colorScheme.error
                        )
                    }
                }
            }

            AnimatedVisibility(
                visible = isExpanded,
                enter = expandVertically(),
                exit = shrinkVertically()
            ) {
                Column {
                    Spacer(modifier = Modifier.height(12.dp))
                    HorizontalDivider()
                    Spacer(modifier = Modifier.height(12.dp))

                    if (relevantValues.isNotEmpty()) {
                        relevantValues.forEach { (key, value) ->
                            val param = profile.parameters.find { it.key == key }
                            val color = paramColors[key] ?: MaterialTheme.colorScheme.primary
                            val isWarning = param?.isValueInWarningRange(value) == true
                            val isCritical = param?.isValueCritical(value) == true
                            ParameterValue(
                                label = param?.label ?: key,
                                value = value,
                                unit = param?.unit ?: "",
                                color = color,
                                isWarning = isWarning,
                                isCritical = isCritical
                            )
                        }

                        Spacer(modifier = Modifier.height(8.dp))
                        Text(
                            text = "Updated: ${dateFormat.format(Date(latestReading?.timestamp ?: System.currentTimeMillis()))}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.5f)
                        )
                    } else {
                        Text(
                            text = if (isConnected) "Waiting for data..." else "Connect to start reading",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.5f)
                        )
                    }

                    Spacer(modifier = Modifier.height(8.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        profile.parameters.filter { it.enabled }.take(5).forEach { param ->
                            val color = paramColors[param.key] ?: MaterialTheme.colorScheme.primary
                            Surface(
                                color = color.copy(alpha = 0.15f),
                                shape = MaterialTheme.shapes.small
                            ) {
                                Text(
                                    text = param.key.take(3).uppercase(),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = color,
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                )
                            }
                        }
                    }
                }
            }

            if (!isExpanded && relevantValues.isNotEmpty()) {
                Spacer(modifier = Modifier.height(8.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    relevantValues.entries.take(3).forEach { (key, value) ->
                        val param = profile.parameters.find { it.key == key }
                        val color = paramColors[key] ?: MaterialTheme.colorScheme.primary
                        val isWarning = param?.isValueInWarningRange(value) == true
                        val isCritical = param?.isValueCritical(value) == true
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            if (isWarning || isCritical) {
                                Icon(
                                    imageVector = Icons.Default.Warning,
                                    contentDescription = "Warning",
                                    modifier = Modifier.size(14.dp),
                                    tint = if (isCritical) Color(0xFF8B0000) else Color(0xFFFF6B00)
                                )
                                Spacer(modifier = Modifier.width(2.dp))
                            }
                            Text(
                                text = "${param?.label?.take(3) ?: key}: ",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f)
                            )
                            Text(
                                text = value?.let { String.format("%.1f", it) } ?: "N/A",
                                style = MaterialTheme.typography.bodySmall,
                                fontWeight = FontWeight.Bold,
                                color = if (isCritical) Color(0xFF8B0000) else if (isWarning) Color(0xFFFF6B00) else color
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun ManualReadDialog(
    sensors: List<SensorProfile>,
    onDismiss: () -> Unit,
    onReadSensor: suspend (SensorProfile) -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Manual Read") },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text("Select a sensor to read:")
                sensors.forEach { sensor ->
                    Card(
                        onClick = {
                            kotlinx.coroutines.GlobalScope.launch {
                                onReadSensor(sensor)
                            }
                            onDismiss()
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(12.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column {
                                Text(sensor.name, fontWeight = FontWeight.Medium)
                                Text(
                                    "Slave ID: ${sensor.slaveId}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f)
                                )
                            }
                            Icon(Icons.Default.ChevronRight, contentDescription = null)
                        }
                    }
                }
            }
        },
        confirmButton = {},
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel")
            }
        }
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun USBConnectionDialog(
    viewModel: MainViewModel,
    sensors: List<SensorProfile>,
    onDismiss: () -> Unit
) {
    val isConnected by viewModel.isConnected.collectAsState()
    val connectionError by viewModel.connectionError.collectAsState()
    val availableDevices by viewModel.availableDevices.collectAsState()

    var selectedBaudRate by remember { mutableStateOf(9600) }
    var selectedDataBits by remember { mutableStateOf(8) }
    var selectedStopBits by remember { mutableStateOf(1) }
    var selectedParity by remember { mutableStateOf(0) }
    var selectedDeviceIndex by remember { mutableIntStateOf(-1) }

    val baudRates = listOf(9600, 19200, 38400, 57600, 115200)
    val parityOptions = listOf("NONE", "ODD", "EVEN")

    LaunchedEffect(Unit) {
        viewModel.scanForDevices()
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("USB Connection")
                Icon(
                    imageVector = if (isConnected) Icons.Default.Usb else Icons.Default.UsbOff,
                    contentDescription = null,
                    tint = if (isConnected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error
                )
            }
        },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                if (isConnected) {
                    Card(
                        colors = CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.primaryContainer
                        )
                    ) {
                        Row(
                            modifier = Modifier.padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(Icons.Default.CheckCircle, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("Connected successfully")
                        }
                    }
                } else {
                    if (availableDevices.isEmpty()) {
                        OutlinedButton(
                            onClick = { viewModel.scanForDevices() },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Icon(Icons.Default.Search, contentDescription = null)
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("Scan for USB Devices")
                        }
                        Text(
                            "No USB devices found.\nConnect your RS485 adapter.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f)
                        )
                    } else {
                        Text("Select Device:", style = MaterialTheme.typography.titleSmall)
                        availableDevices.forEachIndexed { index, driver ->
                            Card(
                                onClick = { selectedDeviceIndex = index },
                                colors = CardDefaults.cardColors(
                                    containerColor = if (selectedDeviceIndex == index)
                                        MaterialTheme.colorScheme.primaryContainer
                                    else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)
                                )
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(12.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    RadioButton(
                                        selected = selectedDeviceIndex == index,
                                        onClick = { selectedDeviceIndex = index }
                                    )
                                    Column {
                                        Text(driver.javaClass.simpleName.replace("Driver", ""), fontWeight = FontWeight.Medium)
                                        Text(
                                            "VID:${driver.device.vendorId} PID:${driver.device.productId}",
                                            style = MaterialTheme.typography.bodySmall
                                        )
                                    }
                                }
                            }
                        }
                    }

                    if (selectedDeviceIndex >= 0) {
                        HorizontalDivider()

                        Text("Serial Settings:", style = MaterialTheme.typography.titleSmall)

                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text("Baud Rate:")
                            Spacer(modifier = Modifier.width(8.dp))
                            baudRates.forEach { rate ->
                                FilterChip(
                                    selected = selectedBaudRate == rate,
                                    onClick = { selectedBaudRate = rate },
                                    label = { Text("$rate") },
                                    modifier = Modifier.padding(end = 4.dp)
                                )
                            }
                        }

                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text("Parity:")
                            Spacer(modifier = Modifier.width(8.dp))
                            parityOptions.forEachIndexed { index, parity ->
                                FilterChip(
                                    selected = selectedParity == index,
                                    onClick = { selectedParity = index },
                                    label = { Text(parity) },
                                    modifier = Modifier.padding(end = 4.dp)
                                )
                            }
                        }
                    }
                }

                connectionError?.let { error ->
                    Card(
                        colors = CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.errorContainer
                        )
                    ) {
                        Row(
                            modifier = Modifier.padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(Icons.Default.Error, contentDescription = null, tint = MaterialTheme.colorScheme.error)
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(error, color = MaterialTheme.colorScheme.error)
                        }
                    }
                }
            }
        },
        confirmButton = {
            if (isConnected) {
                Button(
                    onClick = {
                        viewModel.disconnectDevice()
                        onDismiss()
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)
                ) {
                    Text("Disconnect")
                }
            } else {
                Button(
                    onClick = {
                        if (selectedDeviceIndex >= 0 && selectedDeviceIndex < availableDevices.size) {
                            val driver = availableDevices[selectedDeviceIndex]
                            viewModel.connectDevice(driver, selectedBaudRate, selectedDataBits, selectedStopBits, selectedParity)
                        }
                    },
                    enabled = selectedDeviceIndex >= 0
                ) {
                    Icon(Icons.Default.Link, contentDescription = null)
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Connect")
                }
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Close")
            }
        }
    )
}

fun formatLogSize(bytes: Int): String {
    return when {
        bytes < 1024 -> "$bytes B"
        bytes < 1024 * 1024 -> "${bytes / 1024} KB"
        else -> String.format("%.1f MB", bytes / (1024.0 * 1024.0))
    }
}
