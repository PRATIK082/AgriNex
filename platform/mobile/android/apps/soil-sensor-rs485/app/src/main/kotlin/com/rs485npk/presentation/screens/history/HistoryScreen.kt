package com.rs485npk.presentation.screens.history

import android.app.DatePickerDialog
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import com.rs485npk.domain.model.SensorProfile
import com.rs485npk.domain.model.SensorReading
import com.rs485npk.presentation.components.*
import com.rs485npk.presentation.theme.AppThemeHelper
import com.rs485npk.presentation.viewmodel.HistoryViewModel
import com.rs485npk.presentation.viewmodel.MainViewModel
import com.rs485npk.presentation.viewmodel.ReportFormat
import java.text.SimpleDateFormat
import java.util.*

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HistoryScreen(
    viewModel: MainViewModel,
    onNavigateBack: () -> Unit,
    historyViewModel: HistoryViewModel = hiltViewModel()
) {
    val readings by historyViewModel.readings.collectAsState(initial = emptyList())
    val sensorProfiles by historyViewModel.sensorProfiles.collectAsState(initial = emptyList())
    val selectedSensorId by historyViewModel.selectedSensorId.collectAsState()
    val dateRange by historyViewModel.dateRange.collectAsState()
    val exportedFiles by viewModel.exportedFiles.collectAsState(initial = emptyList())

    val context = LocalContext.current
    val colors = AppThemeHelper.getAppColors()
    val dateFormat = remember { SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.getDefault()) }

    var showFilterDialog by remember { mutableStateOf(false) }
    var showExportDialog by remember { mutableStateOf(false) }
    var showDeleteAllDialog by remember { mutableStateOf(false) }
    var showExportedFilesDialog by remember { mutableStateOf(false) }

    val exportStatus by viewModel.exportStatus.collectAsState()

    LaunchedEffect(exportStatus) {
        when (exportStatus) {
            is com.rs485npk.presentation.viewmodel.ExportStatus.Success -> {
                showExportDialog = false
            }
            is com.rs485npk.presentation.viewmodel.ExportStatus.Error -> {
                viewModel.clearExportStatus()
            }
            else -> {}
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("History & Reports", fontWeight = FontWeight.Bold) },
                navigationIcon = {
                    IconButton(onClick = onNavigateBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                },
                actions = {
                    IconButton(onClick = { showExportedFilesDialog = true }) {
                        Badge(containerColor = if (exportedFiles.isNotEmpty()) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surface) {
                            if (exportedFiles.isNotEmpty()) {
                                Text("${exportedFiles.size}")
                            }
                        }
                        Icon(Icons.Default.Folder, contentDescription = "Exported Files")
                    }
                    IconButton(onClick = { showFilterDialog = true }) {
                        Icon(Icons.Default.FilterList, contentDescription = "Filter")
                    }
                    IconButton(
                        onClick = { showExportDialog = true },
                        enabled = readings.isNotEmpty()
                    ) {
                        Icon(Icons.Default.Description, contentDescription = "Generate Report")
                    }
                    IconButton(
                        onClick = { showDeleteAllDialog = true },
                        enabled = readings.isNotEmpty()
                    ) {
                        Icon(
                            Icons.Default.DeleteSweep,
                            contentDescription = "Clear All",
                            tint = MaterialTheme.colorScheme.error
                        )
                    }
                }
            )
        }
    ) { paddingValues ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(paddingValues)
                .padding(horizontal = 16.dp)
        ) {
            if (dateRange != null) {
                val startDate = SimpleDateFormat("MMM dd", Locale.getDefault())
                    .format(Date(dateRange!!.first))
                val endDate = SimpleDateFormat("MMM dd", Locale.getDefault())
                    .format(Date(dateRange!!.second))

                Card(
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.primaryContainer
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 8.dp)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(12.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Filtered: $startDate - $endDate",
                            style = MaterialTheme.typography.bodySmall
                        )
                        TextButton(onClick = { historyViewModel.clearDateRange() }) {
                            Text("Clear")
                        }
                    }
                }
            }

            if (readings.isEmpty()) {
                EmptyStateMessage(
                    message = "No readings recorded yet.\nStart polling to collect data."
                )
            } else {
                val groupedReadings = readings.groupBy { it.sensorId }
                
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.surfaceVariant
                    )
                ) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        Text(
                            text = "Data Summary",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        
                        groupedReadings.forEach { (sensorId, sensorReadings) ->
                            val profile = sensorProfiles.find { it.id == sensorId }
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 4.dp),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    text = profile?.name ?: sensorId,
                                    style = MaterialTheme.typography.bodyMedium
                                )
                                Text(
                                    text = "${sensorReadings.size} readings",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f)
                                )
                            }
                        }
                        
                        Spacer(modifier = Modifier.height(8.dp))
                        Text(
                            text = "Total: ${readings.size} readings",
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                }

                Spacer(modifier = Modifier.height(8.dp))

                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    contentPadding = PaddingValues(vertical = 8.dp)
                ) {
                    items(readings, key = { it.id }) { reading ->
                        ReadingCard(
                            reading = reading,
                            sensorProfiles = sensorProfiles,
                            dateFormat = dateFormat,
                            colors = colors
                        )
                    }
                }
            }
        }
    }

    if (showFilterDialog) {
        FilterDialog(
            sensorProfiles = sensorProfiles,
            selectedSensorId = selectedSensorId,
            onSensorSelected = { sensorId ->
                historyViewModel.setSelectedSensor(sensorId)
            },
            onDateRangeSet = { start, end ->
                historyViewModel.setDateRange(start, end)
            },
            onDismiss = { showFilterDialog = false }
        )
    }

    if (showExportDialog) {
        ReportGenerationDialog(
            readings = readings,
            sensorProfiles = sensorProfiles,
            selectedSensorId = selectedSensorId,
            viewModel = viewModel,
            onDismiss = { showExportDialog = false }
        )
    }

    if (showDeleteAllDialog) {
        DeleteConfirmationDialog(
            title = "Clear All History",
            message = "Are you sure you want to delete all readings? This action cannot be undone.",
            onDismiss = { showDeleteAllDialog = false },
            onConfirm = {
                historyViewModel.clearAllReadings()
                showDeleteAllDialog = false
            }
        )
    }

    if (showExportedFilesDialog) {
        ExportedFilesDialog(
            exportedFiles = exportedFiles,
            onDismiss = { showExportedFilesDialog = false },
            onOpenFile = { filePath ->
                try {
                    val file = java.io.File(filePath)
                    if (file.exists()) {
                        val uri = androidx.core.content.FileProvider.getUriForFile(
                            context,
                            "${context.packageName}.fileprovider",
                            file
                        )
                        val intent = android.content.Intent(android.content.Intent.ACTION_VIEW).apply {
                            setDataAndType(uri, when {
                                filePath.endsWith(".pdf") -> "application/pdf"
                                filePath.endsWith(".csv") -> "text/csv"
                                filePath.endsWith(".html") -> "text/html"
                                else -> "*/*"
                            })
                            addFlags(android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION)
                        }
                        context.startActivity(intent)
                    }
                } catch (e: Exception) {
                    e.printStackTrace()
                }
            }
        )
    }
}

@Composable
fun ReadingCard(
    reading: SensorReading,
    sensorProfiles: List<SensorProfile>,
    dateFormat: SimpleDateFormat,
    colors: com.rs485npk.presentation.theme.AppColors
) {
    val profile = sensorProfiles.find { it.id == reading.sensorId }

    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(12.dp),
        border = BorderStroke(1.dp, colors.cardBorder)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = profile?.name ?: reading.sensorId,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary
                )
                Text(
                    text = dateFormat.format(Date(reading.timestamp)),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f)
                )
            }

            Spacer(modifier = Modifier.height(8.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                reading.values.entries.take(3).forEach { (key, value) ->
                    val param = profile?.parameters?.find { it.key == key }
                    val paramColor = when (key) {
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
                    Column {
                        Text(
                            text = param?.label ?: key,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f)
                        )
                        Text(
                            text = value?.let { String.format("%.1f", it) } ?: "N/A",
                            style = MaterialTheme.typography.bodyLarge,
                            fontWeight = FontWeight.Bold,
                            color = paramColor
                        )
                        param?.unit?.let {
                            Text(
                                text = it,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.5f)
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun FilterDialog(
    sensorProfiles: List<SensorProfile>,
    selectedSensorId: String?,
    onSensorSelected: (String?) -> Unit,
    onDateRangeSet: (Long, Long) -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    var sensorFilter by remember { mutableStateOf(selectedSensorId) }
    var startDate by remember { mutableStateOf<Long?>(null) }
    var endDate by remember { mutableStateOf<Long?>(null) }

    val dateFormat = remember { SimpleDateFormat("MMM dd, yyyy", Locale.getDefault()) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Filter Data") },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                Text("Sensor", style = MaterialTheme.typography.titleSmall)

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    FilterChip(
                        selected = sensorFilter == null,
                        onClick = { sensorFilter = null },
                        label = { Text("All") }
                    )
                }

                sensorProfiles.forEach { profile ->
                    FilterChip(
                        selected = sensorFilter == profile.id,
                        onClick = { sensorFilter = profile.id },
                        label = { Text(profile.name) }
                    )
                }

                HorizontalDivider()

                Text("Date Range", style = MaterialTheme.typography.titleSmall)

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedButton(
                        onClick = {
                            val calendar = Calendar.getInstance()
                            DatePickerDialog(
                                context,
                                { _, year, month, day ->
                                    calendar.set(year, month, day, 0, 0, 0)
                                    startDate = calendar.timeInMillis
                                },
                                calendar.get(Calendar.YEAR),
                                calendar.get(Calendar.MONTH),
                                calendar.get(Calendar.DAY_OF_MONTH)
                            ).show()
                        },
                        modifier = Modifier.weight(1f)
                    ) {
                        Text(startDate?.let { dateFormat.format(Date(it)) } ?: "Start Date")
                    }

                    OutlinedButton(
                        onClick = {
                            val calendar = Calendar.getInstance()
                            DatePickerDialog(
                                context,
                                { _, year, month, day ->
                                    calendar.set(year, month, day, 23, 59, 59)
                                    endDate = calendar.timeInMillis
                                },
                                calendar.get(Calendar.YEAR),
                                calendar.get(Calendar.MONTH),
                                calendar.get(Calendar.DAY_OF_MONTH)
                            ).show()
                        },
                        modifier = Modifier.weight(1f)
                    ) {
                        Text(endDate?.let { dateFormat.format(Date(it)) } ?: "End Date")
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    onSensorSelected(sensorFilter)
                    if (startDate != null && endDate != null) {
                        onDateRangeSet(startDate!!, endDate!!)
                    }
                    onDismiss()
                }
            ) {
                Text("Apply")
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
fun ReportGenerationDialog(
    readings: List<SensorReading>,
    sensorProfiles: List<SensorProfile>,
    selectedSensorId: String?,
    viewModel: MainViewModel,
    onDismiss: () -> Unit
) {
    var selectedSensorIds by remember { mutableStateOf<Set<String>>(emptySet()) }
    var selectedFormat by remember { mutableStateOf(ReportFormat.PDF) }
    var reportType by remember { mutableStateOf("single") }

    val exportStatus by viewModel.exportStatus.collectAsState()
    val isExporting = exportStatus is com.rs485npk.presentation.viewmodel.ExportStatus.Loading

    AlertDialog(
        onDismissRequest = { if (!isExporting) onDismiss() },
        title = { Text("Generate Report") },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                Text(
                    text = "Select sensors to include in report:",
                    style = MaterialTheme.typography.titleSmall
                )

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
                        val groupedReadings = readings.groupBy { it.sensorId }
                        
                        groupedReadings.forEach { (sensorId, sensorReadings) ->
                            val profile = sensorProfiles.find { it.id == sensorId }
                            val isSelected = sensorId in selectedSensorIds
                            
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Checkbox(
                                        checked = isSelected,
                                        onCheckedChange = { checked ->
                                            selectedSensorIds = if (checked) {
                                                selectedSensorIds + sensorId
                                            } else {
                                                selectedSensorIds - sensorId
                                            }
                                        }
                                    )
                                    Column {
                                        Text(
                                            text = profile?.name ?: sensorId,
                                            style = MaterialTheme.typography.bodyMedium
                                        )
                                        Text(
                                            text = "${sensorReadings.size} readings",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                HorizontalDivider()

                Text(
                    text = "Export Format:",
                    style = MaterialTheme.typography.titleSmall
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    ReportFormat.entries.forEach { format ->
                        FilterChip(
                            selected = selectedFormat == format,
                            onClick = { selectedFormat = format },
                            label = { Text(format.name) }
                        )
                    }
                }

                if (isExporting) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        CircularProgressIndicator(modifier = Modifier.size(24.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Generating report...")
                    }
                }

                exportStatus.let { status ->
                    when (status) {
                        is com.rs485npk.presentation.viewmodel.ExportStatus.Success -> {
                            Text(
                                text = "Report saved: ${status.filePath.split("/").last()}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                        is com.rs485npk.presentation.viewmodel.ExportStatus.Error -> {
                            Text(
                                text = "Error: ${status.message}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.error
                            )
                        }
                        else -> {}
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    if (selectedSensorIds.isEmpty()) {
                        viewModel.exportAllSensorsReport(selectedFormat)
                    } else if (selectedSensorIds.size == 1) {
                        viewModel.exportSingleSensorReport(selectedSensorIds.first(), selectedFormat)
                    } else {
                        viewModel.exportMultipleSensorReport(selectedSensorIds.toList(), selectedFormat)
                    }
                },
                enabled = !isExporting && readings.isNotEmpty()
            ) {
                Icon(Icons.Default.Download, contentDescription = null)
                Spacer(modifier = Modifier.width(4.dp))
                Text("Generate")
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                enabled = !isExporting
            ) {
                Text("Close")
            }
        }
    )
}

@Composable
fun ExportedFilesDialog(
    exportedFiles: List<com.rs485npk.presentation.viewmodel.ExportedFile>,
    onDismiss: () -> Unit,
    onOpenFile: (String) -> Unit
) {
    val dateFormat = remember { SimpleDateFormat("MMM dd, HH:mm", Locale.getDefault()) }
    
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { 
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Exported Reports")
                Badge {
                    Text("${exportedFiles.size}")
                }
            }
        },
        text = {
            if (exportedFiles.isEmpty()) {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Icon(
                        Icons.Default.FolderOff,
                        contentDescription = null,
                        modifier = Modifier.size(48.dp),
                        tint = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.3f)
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        "No reports exported yet",
                        color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.5f)
                    )
                    Text(
                        "Generate reports from history data",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.3f)
                    )
                }
            } else {
                LazyColumn(
                    modifier = Modifier.heightIn(max = 400.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(exportedFiles.sortedByDescending { it.timestamp }) { file ->
                        Card(
                            onClick = { onOpenFile(file.filePath) },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(12.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        Icon(
                                            imageVector = when (file.format) {
                                                ReportFormat.CSV -> Icons.Default.TableChart
                                                ReportFormat.PDF -> Icons.Default.PictureAsPdf
                                                ReportFormat.HTML -> Icons.Default.Code
                                            },
                                            contentDescription = null,
                                            modifier = Modifier.size(20.dp),
                                            tint = MaterialTheme.colorScheme.primary
                                        )
                                        Text(
                                            text = file.fileName,
                                            style = MaterialTheme.typography.bodyMedium,
                                            fontWeight = FontWeight.Medium
                                        )
                                    }
                                    Spacer(modifier = Modifier.height(4.dp))
                                    Text(
                                        text = file.filePath,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.5f)
                                    )
                                    Text(
                                        text = dateFormat.format(Date(file.timestamp)),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.4f)
                                    )
                                }
                                Icon(
                                    Icons.Default.OpenInNew,
                                    contentDescription = "Open",
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(onClick = onDismiss) {
                Text("Close")
            }
        },
        dismissButton = {}
    )
}
