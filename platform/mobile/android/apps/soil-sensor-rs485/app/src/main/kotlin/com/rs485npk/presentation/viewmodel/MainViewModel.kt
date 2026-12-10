package com.rs485npk.presentation.viewmodel

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.rs485npk.data.remote.CommLog
import com.rs485npk.data.remote.LiveReading
import com.rs485npk.data.remote.ModbusManager
import com.rs485npk.domain.model.*
import com.rs485npk.domain.repository.NPKRepository
import com.rs485npk.util.ConfigManager
import com.rs485npk.util.ExportUtils
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class MainViewModel @Inject constructor(
    application: Application,
    private val repository: NPKRepository,
    private val modbusManager: ModbusManager
) : AndroidViewModel(application) {

    val theme = repository.getTheme()
    val sensorProfiles = repository.getSensorProfiles()
    val serialSettings = repository.getSerialSettings()
    val pollingMode = repository.getPollingMode()
    val appSettings = repository.getAppSettings()

    val isConnected = modbusManager.isConnected
    val connectionError = modbusManager.connectionError
    val latestReading = modbusManager.latestReading
    val availableDevices = modbusManager.availableDevices
    val commLogs = modbusManager.commLogs
    val isLoggingEnabled = modbusManager.isLoggingEnabled
    val liveReadings = modbusManager.liveReadings

    private val _isPolling = MutableStateFlow(false)
    val isPolling: StateFlow<Boolean> = _isPolling.asStateFlow()

    private val _exportStatus = MutableStateFlow<ExportStatus>(ExportStatus.Idle)
    val exportStatus: StateFlow<ExportStatus> = _exportStatus.asStateFlow()

    private val _exportedFiles = MutableStateFlow<List<ExportedFile>>(emptyList())
    val exportedFiles: StateFlow<List<ExportedFile>> = _exportedFiles.asStateFlow()

    private val _importStatus = MutableStateFlow<ImportStatus>(ImportStatus.Idle)
    val importStatus: StateFlow<ImportStatus> = _importStatus.asStateFlow()

    private val _selectedSensorId = MutableStateFlow<String?>(null)
    val selectedSensorId: StateFlow<String?> = _selectedSensorId.asStateFlow()

    private val _readings = MutableStateFlow<List<SensorReading>>(emptyList())
    val readings: StateFlow<List<SensorReading>> = _readings.asStateFlow()

    private val _isReading = MutableStateFlow(false)
    val isReading: StateFlow<Boolean> = _isReading.asStateFlow()

    init {
        viewModelScope.launch {
            repository.getReadings().collect { allReadings ->
                _readings.value = allReadings
            }
        }
    }

    fun setTheme(theme: ThemeType) {
        viewModelScope.launch {
            repository.saveTheme(theme)
        }
    }

    fun saveSerialSettings(settings: SerialSettings) {
        viewModelScope.launch {
            repository.saveSerialSettings(settings)
        }
    }

    fun setPollingMode(mode: PollingMode) {
        viewModelScope.launch {
            repository.savePollingMode(mode)
        }
    }

    fun saveAppSettings(settings: AppSettings) {
        viewModelScope.launch {
            repository.saveAppSettings(settings)
        }
    }

    fun selectSensor(sensorId: String?) {
        _selectedSensorId.value = sensorId
    }

    fun saveSensorProfile(profile: SensorProfile) {
        viewModelScope.launch {
            repository.saveSensorProfile(profile)
        }
    }

    fun deleteSensorProfile(sensorId: String) {
        viewModelScope.launch {
            repository.deleteSensorProfile(sensorId)
        }
    }

    fun createDefaultProfile(name: String, slaveId: Int): SensorProfile {
        return ConfigManager.createDefaultProfile(name, slaveId)
    }

    fun scanForDevices() {
        modbusManager.scanForDevices()
    }

    fun connectDevice(
        driver: com.hoho.android.usbserial.driver.UsbSerialDriver,
        baudRate: Int = 9600,
        dataBits: Int = 8,
        stopBits: Int = 1,
        parity: Int = 0
    ): Boolean {
        return modbusManager.connect(driver, baudRate, dataBits, stopBits, parity)
    }

    fun disconnectDevice() {
        stopPolling()
        modbusManager.disconnect()
    }

    fun startPolling(sensors: List<SensorProfile>, mode: PollingMode) {
        if (!isConnected.value) {
            return
        }
        modbusManager.startPolling(
            profiles = sensors,
            interval = sensors.firstOrNull()?.pollingInterval ?: 5000,
            simultaneous = mode == PollingMode.SIMULTANEOUS
        )
        _isPolling.value = true
    }

    fun stopPolling() {
        modbusManager.stopPolling()
        _isPolling.value = false
    }

    fun startAutoPolling() {
        if (!isConnected.value) return
        viewModelScope.launch {
            val profiles = sensorProfiles.first()
            val mode = pollingMode.first()
            if (profiles.isNotEmpty()) {
                startPolling(profiles, mode)
            }
        }
    }

    suspend fun readSingleSensor(profile: SensorProfile): SensorReading? {
        if (!isConnected.value) return null
        
        _isReading.value = true
        try {
            val reading = modbusManager.readSingleSensor(profile)
            reading?.let {
                repository.saveReading(it)
            }
            return reading
        } finally {
            _isReading.value = false
        }
    }

    fun setLoggingEnabled(enabled: Boolean) {
        modbusManager.setLoggingEnabled(enabled)
    }

    fun clearLogs() {
        modbusManager.clearLogs()
    }

    fun getLogSizeBytes(): Int = modbusManager.getLogSizeBytes()

    fun exportConfig(): String {
        var configJson = ""
        viewModelScope.launch {
            configJson = repository.exportConfig()
        }
        return configJson
    }

    fun importConfig(json: String) {
        viewModelScope.launch {
            val success = repository.importConfig(json)
            _importStatus.value = if (success) ImportStatus.Success else ImportStatus.Error("Invalid config file")
        }
    }

    fun exportToCsv(readings: List<SensorReading>, sensorIds: List<String> = emptyList()) {
        viewModelScope.launch {
            _exportStatus.value = ExportStatus.Loading
            val result = ExportUtils.exportToCsv(readings)
            result.onSuccess { file ->
                val exportedFile = ExportedFile(
                    fileName = file.name,
                    filePath = file.absolutePath,
                    format = ReportFormat.CSV,
                    timestamp = System.currentTimeMillis(),
                    sensorIds = sensorIds
                )
                _exportedFiles.value = (_exportedFiles.value + exportedFile).takeLast(50)
                _exportStatus.value = ExportStatus.Success(file.absolutePath, file.name)
            }.onFailure {
                _exportStatus.value = ExportStatus.Error(it.message ?: "Export failed")
            }
        }
    }

    fun exportToPdf(readings: List<SensorReading>, sensorIds: List<String> = emptyList()) {
        viewModelScope.launch {
            _exportStatus.value = ExportStatus.Loading
            val result = ExportUtils.exportToPdf(readings, getApplication())
            result.onSuccess { file ->
                val exportedFile = ExportedFile(
                    fileName = file.name,
                    filePath = file.absolutePath,
                    format = ReportFormat.PDF,
                    timestamp = System.currentTimeMillis(),
                    sensorIds = sensorIds
                )
                _exportedFiles.value = (_exportedFiles.value + exportedFile).takeLast(50)
                _exportStatus.value = ExportStatus.Success(file.absolutePath, file.name)
            }.onFailure {
                _exportStatus.value = ExportStatus.Error(it.message ?: "Export failed")
            }
        }
    }

    fun exportToHtml(readings: List<SensorReading>, sensorIds: List<String> = emptyList()) {
        viewModelScope.launch {
            _exportStatus.value = ExportStatus.Loading
            val result = ExportUtils.exportToHtml(readings, getApplication())
            result.onSuccess { file ->
                val exportedFile = ExportedFile(
                    fileName = file.name,
                    filePath = file.absolutePath,
                    format = ReportFormat.HTML,
                    timestamp = System.currentTimeMillis(),
                    sensorIds = sensorIds
                )
                _exportedFiles.value = (_exportedFiles.value + exportedFile).takeLast(50)
                _exportStatus.value = ExportStatus.Success(file.absolutePath, file.name)
            }.onFailure {
                _exportStatus.value = ExportStatus.Error(it.message ?: "Export failed")
            }
        }
    }

    fun exportSingleSensorReport(sensorId: String, format: ReportFormat) {
        viewModelScope.launch {
            _exportStatus.value = ExportStatus.Loading
            val sensorReadings = _readings.value.filter { it.sensorId == sensorId }
            if (sensorReadings.isEmpty()) {
                _exportStatus.value = ExportStatus.Error("No data for this sensor")
                return@launch
            }
            
            val result = when (format) {
                ReportFormat.CSV -> ExportUtils.exportToCsv(sensorReadings)
                ReportFormat.PDF -> ExportUtils.exportToPdf(sensorReadings, getApplication())
                ReportFormat.HTML -> ExportUtils.exportToHtml(sensorReadings, getApplication())
            }
            
            result.onSuccess { file ->
                val exportedFile = ExportedFile(
                    fileName = file.name,
                    filePath = file.absolutePath,
                    format = format,
                    timestamp = System.currentTimeMillis(),
                    sensorIds = listOf(sensorId)
                )
                _exportedFiles.value = (_exportedFiles.value + exportedFile).takeLast(50)
                _exportStatus.value = ExportStatus.Success(file.absolutePath, file.name)
            }.onFailure {
                _exportStatus.value = ExportStatus.Error(it.message ?: "Export failed")
            }
        }
    }

    fun exportMultipleSensorReport(sensorIds: List<String>, format: ReportFormat) {
        viewModelScope.launch {
            _exportStatus.value = ExportStatus.Loading
            val sensorReadings = _readings.value.filter { it.sensorId in sensorIds }
            if (sensorReadings.isEmpty()) {
                _exportStatus.value = ExportStatus.Error("No data for selected sensors")
                return@launch
            }
            
            val result = when (format) {
                ReportFormat.CSV -> ExportUtils.exportToCsv(sensorReadings)
                ReportFormat.PDF -> ExportUtils.exportToPdf(sensorReadings, getApplication())
                ReportFormat.HTML -> ExportUtils.exportToHtml(sensorReadings, getApplication())
            }
            
            result.onSuccess { file ->
                val exportedFile = ExportedFile(
                    fileName = file.name,
                    filePath = file.absolutePath,
                    format = format,
                    timestamp = System.currentTimeMillis(),
                    sensorIds = sensorIds
                )
                _exportedFiles.value = (_exportedFiles.value + exportedFile).takeLast(50)
                _exportStatus.value = ExportStatus.Success(file.absolutePath, file.name)
            }.onFailure {
                _exportStatus.value = ExportStatus.Error(it.message ?: "Export failed")
            }
        }
    }

    fun exportAllSensorsReport(format: ReportFormat) {
        viewModelScope.launch {
            _exportStatus.value = ExportStatus.Loading
            if (_readings.value.isEmpty()) {
                _exportStatus.value = ExportStatus.Error("No data available")
                return@launch
            }
            
            val result = when (format) {
                ReportFormat.CSV -> ExportUtils.exportToCsv(_readings.value)
                ReportFormat.PDF -> ExportUtils.exportToPdf(_readings.value, getApplication())
                ReportFormat.HTML -> ExportUtils.exportToHtml(_readings.value, getApplication())
            }
            
            result.onSuccess { file ->
                val exportedFile = ExportedFile(
                    fileName = file.name,
                    filePath = file.absolutePath,
                    format = format,
                    timestamp = System.currentTimeMillis(),
                    sensorIds = _readings.value.map { it.sensorId }.distinct()
                )
                _exportedFiles.value = (_exportedFiles.value + exportedFile).takeLast(50)
                _exportStatus.value = ExportStatus.Success(file.absolutePath, file.name)
            }.onFailure {
                _exportStatus.value = ExportStatus.Error(it.message ?: "Export failed")
            }
        }
    }

    fun clearExportStatus() {
        _exportStatus.value = ExportStatus.Idle
    }

    fun clearImportStatus() {
        _importStatus.value = ImportStatus.Idle
    }

    fun clearAllReadings() {
        viewModelScope.launch {
            repository.clearAllReadings()
        }
    }

    fun clearLiveReadings() {
        modbusManager.clearLiveReadings()
    }

    fun getReadings() = repository.getReadings()
    fun getReadingsByDateRange(sensorId: String?, start: Long, end: Long) =
        repository.getReadingsByDateRange(sensorId, start, end)
}

data class ExportedFile(
    val fileName: String,
    val filePath: String,
    val format: ReportFormat,
    val timestamp: Long,
    val sensorIds: List<String>
)

sealed class ExportStatus {
    data object Idle : ExportStatus()
    data object Loading : ExportStatus()
    data class Success(val filePath: String, val fileName: String) : ExportStatus()
    data class Error(val message: String) : ExportStatus()
}

sealed class ImportStatus {
    data object Idle : ImportStatus()
    data object Success : ImportStatus()
    data class Error(val message: String) : ImportStatus()
}

enum class ReportFormat {
    CSV, PDF, HTML
}
