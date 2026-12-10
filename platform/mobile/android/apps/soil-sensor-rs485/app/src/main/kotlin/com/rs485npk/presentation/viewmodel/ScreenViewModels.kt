package com.rs485npk.presentation.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.rs485npk.domain.model.SensorProfile
import com.rs485npk.domain.model.SensorReading
import com.rs485npk.domain.repository.NPKRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import java.util.*
import javax.inject.Inject

@HiltViewModel
class DashboardViewModel @Inject constructor(
    private val repository: NPKRepository
) : ViewModel() {

    val sensorProfiles = repository.getSensorProfiles()

    private val _sensorReadings = MutableStateFlow<Map<String, SensorReading>>(emptyMap())
    val sensorReadings: StateFlow<Map<String, SensorReading>> = _sensorReadings.asStateFlow()

    private val _lastUpdateTime = MutableStateFlow<Long>(0L)
    val lastUpdateTime: StateFlow<Long> = _lastUpdateTime.asStateFlow()

    fun saveReading(reading: SensorReading) {
        viewModelScope.launch {
            repository.saveReading(reading)
            _sensorReadings.value = _sensorReadings.value + (reading.sensorId to reading)
            _lastUpdateTime.value = System.currentTimeMillis()
        }
    }

    fun updateReadings(readings: Map<String, SensorReading>) {
        _sensorReadings.value = readings
        _lastUpdateTime.value = System.currentTimeMillis()

        readings.values.forEach { reading ->
            viewModelScope.launch {
                repository.saveReading(reading)
            }
        }
    }

    fun deleteProfile(sensorId: String) {
        viewModelScope.launch {
            repository.deleteSensorProfile(sensorId)
        }
    }
}

@HiltViewModel
class HistoryViewModel @Inject constructor(
    private val repository: NPKRepository
) : ViewModel() {

    private val _selectedSensorId = MutableStateFlow<String?>(null)
    val selectedSensorId: StateFlow<String?> = _selectedSensorId.asStateFlow()

    private val _dateRange = MutableStateFlow<Pair<Long, Long>?>(null)
    val dateRange: StateFlow<Pair<Long, Long>?> = _dateRange.asStateFlow()

    val readings: Flow<List<SensorReading>> = combine(
        _selectedSensorId,
        _dateRange
    ) { sensorId, range ->
        Pair(sensorId, range)
    }.flatMapLatest { (sensorId, range) ->
        if (range != null) {
            repository.getReadingsByDateRange(sensorId, range.first, range.second)
        } else {
            repository.getReadings(sensorId)
        }
    }

    val sensorProfiles = repository.getSensorProfiles()

    fun setSelectedSensor(sensorId: String?) {
        _selectedSensorId.value = sensorId
    }

    fun setDateRange(startTime: Long, endTime: Long) {
        _dateRange.value = Pair(startTime, endTime)
    }

    fun clearDateRange() {
        _dateRange.value = null
    }

    fun deleteReadings(readingIds: List<Long>) {
        viewModelScope.launch {
            repository.deleteReadings(readingIds)
        }
    }

    fun clearAllReadings() {
        viewModelScope.launch {
            repository.clearAllReadings()
        }
    }
}

@HiltViewModel
class SettingsViewModel @Inject constructor(
    private val repository: NPKRepository
) : ViewModel() {

    val sensorProfiles = repository.getSensorProfiles()
    val serialSettings = repository.getSerialSettings()
    val pollingMode = repository.getPollingMode()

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

    fun saveSerialSettings(settings: com.rs485npk.domain.model.SerialSettings) {
        viewModelScope.launch {
            repository.saveSerialSettings(settings)
        }
    }

    fun setPollingMode(mode: com.rs485npk.domain.model.PollingMode) {
        viewModelScope.launch {
            repository.savePollingMode(mode)
        }
    }

    suspend fun exportConfig(): String {
        return repository.exportConfig()
    }

    fun importConfig(json: String, onResult: (Boolean) -> Unit) {
        viewModelScope.launch {
            val success = repository.importConfig(json)
            onResult(success)
        }
    }
}
