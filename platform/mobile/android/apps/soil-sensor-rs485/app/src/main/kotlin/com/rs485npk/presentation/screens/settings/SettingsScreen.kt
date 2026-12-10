package com.rs485npk.presentation.screens.settings

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import com.rs485npk.domain.model.*
import com.rs485npk.presentation.components.*
import com.rs485npk.presentation.viewmodel.MainViewModel
import com.rs485npk.presentation.viewmodel.SettingsViewModel
import com.rs485npk.util.ConfigManager

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    viewModel: MainViewModel,
    onNavigateBack: () -> Unit,
    settingsViewModel: SettingsViewModel = hiltViewModel()
) {
    val context = LocalContext.current
    val sensorProfiles by settingsViewModel.sensorProfiles.collectAsState(initial = emptyList())
    val serialSettings by settingsViewModel.serialSettings.collectAsState(initial = SerialSettings())
    val pollingMode by settingsViewModel.pollingMode.collectAsState(initial = PollingMode.SEQUENTIAL)
    val currentTheme by viewModel.theme.collectAsState(initial = ThemeType.MODERN)
    val appSettings by viewModel.appSettings.collectAsState(initial = AppSettings())

    val importStatus by viewModel.importStatus.collectAsState()

    var showAddSensorDialog by remember { mutableStateOf(false) }
    var showDeleteDialog by remember { mutableStateOf<SensorProfile?>(null) }
    var showEditDialog by remember { mutableStateOf<SensorProfile?>(null) }
    var showImportSuccessDialog by remember { mutableStateOf(false) }
    var showImportErrorDialog by remember { mutableStateOf(false) }
    var profileTemplates by remember { mutableStateOf<List<com.rs485npk.data.local.SensorProfileManager.SensorProfileTemplate>>(emptyList()) }
    var showPollingIntervalDialog by remember { mutableStateOf(false) }

    val jsonLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.GetContent()
    ) { uri: Uri? ->
        uri?.let {
            context.contentResolver.openInputStream(it)?.use { inputStream ->
                val content = inputStream.bufferedReader().readText()
                viewModel.importConfig(content)
            }
        }
    }

    LaunchedEffect(Unit) {
        try {
            val manager = com.rs485npk.data.local.SensorProfileManager(context)
            profileTemplates = manager.loadProfileTemplates().profiles
        } catch (e: Exception) {
            profileTemplates = emptyList()
        }
    }

    LaunchedEffect(importStatus) {
        when (importStatus) {
            is com.rs485npk.presentation.viewmodel.ImportStatus.Success -> {
                showImportSuccessDialog = true
                viewModel.clearImportStatus()
            }
            is com.rs485npk.presentation.viewmodel.ImportStatus.Error -> {
                showImportErrorDialog = true
                viewModel.clearImportStatus()
            }
            else -> {}
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Settings", fontWeight = FontWeight.Bold) },
                navigationIcon = {
                    IconButton(onClick = onNavigateBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                }
            )
        }
    ) { paddingValues ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(paddingValues)
                .padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
            contentPadding = PaddingValues(vertical = 16.dp)
        ) {
            item {
                SectionHeader(title = "Theme")
                Card(modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column {
                            Text("App Theme", style = MaterialTheme.typography.bodyLarge)
                            Text(
                                "Switch between Modern and Industrial UI",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f)
                            )
                        }
                        Switch(
                            checked = currentTheme == ThemeType.INDUSTRIAL,
                            onCheckedChange = { isIndustrial ->
                                viewModel.setTheme(if (isIndustrial) ThemeType.INDUSTRIAL else ThemeType.MODERN)
                            }
                        )
                    }
                }
            }

            item {
                SectionHeader(title = "General Settings")
                Card(modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text("Polling Interval", style = MaterialTheme.typography.bodyLarge)
                                Text(
                                    "Time between data fetches: ${appSettings.pollingInterval}ms",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f)
                                )
                            }
                            TextButton(onClick = { showPollingIntervalDialog = true }) {
                                Text("Change")
                            }
                        }

                        HorizontalDivider(modifier = Modifier.padding(vertical = 12.dp))

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text("Auto Start Polling", style = MaterialTheme.typography.bodyLarge)
                                Text(
                                    "Start polling when connected",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f)
                                )
                            }
                            Switch(
                                checked = appSettings.autoStartPolling,
                                onCheckedChange = { enabled ->
                                    viewModel.saveAppSettings(appSettings.copy(autoStartPolling = enabled))
                                }
                            )
                        }

                        HorizontalDivider(modifier = Modifier.padding(vertical = 12.dp))

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text("Auto Save Readings", style = MaterialTheme.typography.bodyLarge)
                                Text(
                                    "Save readings to history automatically",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f)
                                )
                            }
                            Switch(
                                checked = appSettings.autoSaveReadings,
                                onCheckedChange = { enabled ->
                                    viewModel.saveAppSettings(appSettings.copy(autoSaveReadings = enabled))
                                }
                            )
                        }
                    }
                }
            }

            item {
                SectionHeader(title = "Sensors (${sensorProfiles.size})")
                SensorListCard(
                    sensors = sensorProfiles,
                    onRemove = { showDeleteDialog = it },
                    onEdit = { showEditDialog = it }
                )
                Spacer(modifier = Modifier.height(8.dp))
                OutlinedButton(
                    onClick = { showAddSensorDialog = true },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(Icons.Default.Add, contentDescription = null)
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Add Sensor")
                }
            }

            item {
                SectionHeader(title = "Serial Settings")
                Card(modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        val baudRates = listOf(9600, 19200, 38400, 57600, 115200)
                        var showBaudDialog by remember { mutableStateOf(false) }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("Baud Rate", style = MaterialTheme.typography.bodyLarge)
                            TextButton(onClick = { showBaudDialog = true }) {
                                Text("${serialSettings.baudRate} bps")
                                Icon(Icons.Default.ArrowDropDown, contentDescription = null)
                            }
                        }

                        if (showBaudDialog) {
                            AlertDialog(
                                onDismissRequest = { showBaudDialog = false },
                                title = { Text("Select Baud Rate") },
                                text = {
                                    Column {
                                        baudRates.forEach { rate ->
                                            TextButton(
                                                onClick = {
                                                    viewModel.saveSerialSettings(serialSettings.copy(baudRate = rate))
                                                    showBaudDialog = false
                                                },
                                                modifier = Modifier.fillMaxWidth()
                                            ) {
                                                Text("$rate bps")
                                            }
                                        }
                                    }
                                },
                                confirmButton = {},
                                dismissButton = {
                                    TextButton(onClick = { showBaudDialog = false }) {
                                        Text("Cancel")
                                    }
                                }
                            )
                        }

                        HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp))

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text("Data Bits")
                            Text("${serialSettings.dataBits}", color = MaterialTheme.colorScheme.primary)
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text("Stop Bits")
                            Text("${serialSettings.stopBits}", color = MaterialTheme.colorScheme.primary)
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text("Parity")
                            Text(serialSettings.parity, color = MaterialTheme.colorScheme.primary)
                        }
                    }
                }
            }

            item {
                SectionHeader(title = "Polling Mode")
                Card(modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        PollingMode.values().forEach { mode ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                RadioButton(
                                    selected = pollingMode == mode,
                                    onClick = { viewModel.setPollingMode(mode) }
                                )
                                Column(modifier = Modifier.padding(start = 8.dp)) {
                                    Text(
                                        text = when (mode) {
                                            PollingMode.SEQUENTIAL -> "Sequential"
                                            PollingMode.SIMULTANEOUS -> "Simultaneous"
                                        },
                                        style = MaterialTheme.typography.bodyLarge
                                    )
                                    Text(
                                        text = when (mode) {
                                            PollingMode.SEQUENTIAL -> "Poll one sensor at a time"
                                            PollingMode.SIMULTANEOUS -> "Poll all sensors at once"
                                        },
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f)
                                    )
                                }
                            }
                        }
                    }
                }
            }

            item {
                SectionHeader(title = "Configuration")
                Card(modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            OutlinedButton(
                                onClick = { jsonLauncher.launch("application/json") },
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(Icons.Default.FileUpload, contentDescription = null)
                                Spacer(modifier = Modifier.width(8.dp))
                                Text("Import")
                            }

                            OutlinedButton(
                                onClick = {
                                    val configJson = viewModel.exportConfig()
                                    ConfigManager.saveConfigToFile(context, configJson)
                                },
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(Icons.Default.FileDownload, contentDescription = null)
                                Spacer(modifier = Modifier.width(8.dp))
                                Text("Export")
                            }
                        }
                        Text(
                            text = "Import/export sensor configurations as JSON",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f),
                            modifier = Modifier.padding(top = 8.dp)
                        )
                    }
                }
            }

            item {
                SectionHeader(title = "About")
                Card(modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        Text("Rs485 NPK Monitor", style = MaterialTheme.typography.titleMedium)
                        Text("Version 1.0.0", style = MaterialTheme.typography.bodySmall)
                        Spacer(modifier = Modifier.height(8.dp))
                        Text(
                            "Supports Modbus RTU sensors with configurable register addresses.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f)
                        )
                    }
                }
            }
        }
    }

    if (showPollingIntervalDialog) {
        PollingIntervalDialog(
            currentInterval = appSettings.pollingInterval,
            onDismiss = { showPollingIntervalDialog = false },
            onConfirm = { interval ->
                viewModel.saveAppSettings(appSettings.copy(pollingInterval = interval))
                showPollingIntervalDialog = false
            }
        )
    }

    if (showAddSensorDialog) {
        AddSensorDialog(
            profiles = profileTemplates,
            existingSlaveIds = sensorProfiles.map { it.slaveId },
            onDismiss = { showAddSensorDialog = false },
            onAdd = { profile ->
                viewModel.saveSensorProfile(profile)
                showAddSensorDialog = false
            }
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

    if (showImportSuccessDialog) {
        AlertDialog(
            onDismissRequest = { showImportSuccessDialog = false },
            title = { Text("Import Successful") },
            text = { Text("Configuration imported successfully.") },
            confirmButton = {
                Button(onClick = { showImportSuccessDialog = false }) {
                    Text("OK")
                }
            }
        )
    }

    if (showImportErrorDialog) {
        AlertDialog(
            onDismissRequest = { showImportErrorDialog = false },
            title = { Text("Import Failed") },
            text = { Text("Invalid configuration file. Please check the format.") },
            confirmButton = {
                Button(onClick = { showImportErrorDialog = false }) {
                    Text("OK")
                }
            }
        )
    }
}

@Composable
fun PollingIntervalDialog(
    currentInterval: Int,
    onDismiss: () -> Unit,
    onConfirm: (Int) -> Unit
) {
    var intervalText by remember { mutableStateOf(currentInterval.toString()) }
    
    val presetIntervals = listOf(
        1000 to "1 second",
        2000 to "2 seconds",
        5000 to "5 seconds",
        10000 to "10 seconds",
        30000 to "30 seconds",
        60000 to "1 minute"
    )

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Polling Interval") },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text(
                    "Set the time interval between data fetches",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f)
                )

                OutlinedTextField(
                    value = intervalText,
                    onValueChange = { intervalText = it.filter { c -> c.isDigit() }.take(5) },
                    label = { Text("Interval (ms)") },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number)
                )

                Text(
                    "Quick Presets:",
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Bold
                )

                presetIntervals.forEach { (ms, label) ->
                    TextButton(
                        onClick = { intervalText = ms.toString() },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(label)
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val interval = intervalText.toIntOrNull() ?: 5000
                    onConfirm(interval.coerceIn(500, 300000))
                }
            ) {
                Text("Save")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel")
            }
        }
    )
}

@Composable
fun SectionHeader(title: String) {
    Text(
        text = title,
        style = MaterialTheme.typography.titleMedium,
        fontWeight = FontWeight.Bold,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(vertical = 8.dp)
    )
}
