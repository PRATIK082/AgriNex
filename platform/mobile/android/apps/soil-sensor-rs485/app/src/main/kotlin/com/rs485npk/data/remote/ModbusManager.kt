package com.rs485npk.data.remote

import android.app.Application
import android.content.Context
import android.hardware.usb.UsbDevice
import android.hardware.usb.UsbManager
import com.rs485npk.domain.model.DataType
import com.rs485npk.domain.model.SensorProfile
import com.rs485npk.domain.model.SensorReading
import com.hoho.android.usbserial.driver.UsbSerialDriver
import com.hoho.android.usbserial.driver.UsbSerialPort
import com.hoho.android.usbserial.driver.UsbSerialProber
import com.hoho.android.usbserial.util.SerialInputOutputManager
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.nio.ByteBuffer
import java.nio.ByteOrder
import javax.inject.Inject
import javax.inject.Singleton

data class CommLog(
    val timestamp: Long = System.currentTimeMillis(),
    val sensorName: String,
    val message: String,
    val isSent: Boolean,
    val rawData: String = ""
)

data class LiveReading(
    val sensorId: String,
    val sensorName: String,
    val values: Map<String, Float?>,
    val timestamp: Long
)

@Singleton
class ModbusManager @Inject constructor(
    @ApplicationContext private val context: Context
) {
    private var serialPort: UsbSerialPort? = null
    private var usbDevice: UsbDevice? = null
    private var serialIoManager: SerialInputOutputManager? = null
    private val scope = CoroutineScope(Dispatchers.IO + SupervisorJob())

    private val _isConnected = MutableStateFlow(false)
    val isConnected: StateFlow<Boolean> = _isConnected.asStateFlow()

    private val _connectionError = MutableStateFlow<String?>(null)
    val connectionError: StateFlow<String?> = _connectionError.asStateFlow()

    private val _latestReading = MutableStateFlow<SensorReading?>(null)
    val latestReading: StateFlow<SensorReading?> = _latestReading.asStateFlow()

    private val _availableDevices = MutableStateFlow<List<UsbSerialDriver>>(emptyList())
    val availableDevices: StateFlow<List<UsbSerialDriver>> = _availableDevices.asStateFlow()

    private val _commLogs = MutableStateFlow<List<CommLog>>(emptyList())
    val commLogs: StateFlow<List<CommLog>> = _commLogs.asStateFlow()

    private val _isLoggingEnabled = MutableStateFlow(true)
    val isLoggingEnabled: StateFlow<Boolean> = _isLoggingEnabled.asStateFlow()

    private val _liveReadings = MutableStateFlow<List<LiveReading>>(emptyList())
    val liveReadings: StateFlow<List<LiveReading>> = _liveReadings.asStateFlow()

    private var pollingJob: Job? = null
    private var currentProfiles: List<SensorProfile> = emptyList()
    private var pollingInterval: Int = 5000
    private var isPollingEnabled = false
    private var currentSensorName: String = ""

    private val maxLogSizeBytes = 10 * 1024 * 1024
    private val maxLogEntries = 5000
    private var currentLogSizeBytes = 0

    fun setLoggingEnabled(enabled: Boolean) {
        _isLoggingEnabled.value = enabled
    }

    fun clearLogs() {
        _commLogs.value = emptyList()
        currentLogSizeBytes = 0
    }

    fun getLogSizeBytes(): Int = currentLogSizeBytes

    private fun addLog(sensorName: String, message: String, isSent: Boolean, rawData: ByteArray? = null) {
        if (!_isLoggingEnabled.value) return
        
        val rawDataStr = rawData?.let { bytesToHex(it) } ?: ""
        val logSize = 50 + sensorName.length + message.length + rawDataStr.length
        
        val log = CommLog(
            sensorName = sensorName,
            message = message,
            isSent = isSent,
            rawData = rawDataStr
        )
        
        val currentLogs = _commLogs.value.toMutableList()
        
        if (currentLogSizeBytes + logSize > maxLogSizeBytes || currentLogs.size >= maxLogEntries) {
            var removedSize = 0
            while (currentLogs.isNotEmpty() && (currentLogSizeBytes + logSize > maxLogSizeBytes || currentLogs.size >= maxLogEntries)) {
                val removed = currentLogs.removeAt(0)
                removedSize += 50 + removed.sensorName.length + removed.message.length + removed.rawData.length
            }
            currentLogSizeBytes -= removedSize
        }
        
        currentLogs.add(log)
        currentLogSizeBytes += logSize
        _commLogs.value = currentLogs.toList()
    }

    fun addLiveReading(sensorId: String, sensorName: String, values: Map<String, Float?>) {
        val liveReading = LiveReading(
            sensorId = sensorId,
            sensorName = sensorName,
            values = values,
            timestamp = System.currentTimeMillis()
        )
        _liveReadings.value = (_liveReadings.value + liveReading).takeLast(1000)
    }

    fun clearLiveReadings() {
        _liveReadings.value = emptyList()
    }

    private fun bytesToHex(bytes: ByteArray): String {
        return bytes.joinToString(" ") { "%02X".format(it) }
    }

    fun scanForDevices(): List<UsbSerialDriver> {
        return try {
            val usbManager = context.getSystemService(Context.USB_SERVICE) as UsbManager
            val drivers = UsbSerialProber.getDefaultProber().findAllDrivers(usbManager)
            _availableDevices.value = drivers
            addLog("System", "Scanned devices: ${drivers.size} found", false)
            drivers
        } catch (e: Exception) {
            _connectionError.value = "Scan error: ${e.message}"
            addLog("System", "Scan error: ${e.message}", false)
            emptyList()
        }
    }

    fun connect(driver: UsbSerialDriver, baudRate: Int = 9600, dataBits: Int = 8, stopBits: Int = 1, parity: Int = 0): Boolean {
        return try {
            disconnect()

            val usbManager = context.getSystemService(Context.USB_SERVICE) as UsbManager

            val device = driver.device
            usbDevice = device

            if (!usbManager.hasPermission(device)) {
                _connectionError.value = "USB permission denied"
                addLog("System", "USB permission denied", false)
                return false
            }

            serialPort = driver.ports.firstOrNull() ?: run {
                _connectionError.value = "No serial port available"
                addLog("System", "No serial port available", false)
                return false
            }

            val connection = usbManager.openDevice(device) ?: run {
                _connectionError.value = "Cannot open USB device"
                addLog("System", "Cannot open USB device", false)
                return false
            }

            serialPort?.open(connection)

            serialPort?.let { port ->
                val stopBitsVal = when (stopBits) {
                    1 -> UsbSerialPort.STOPBITS_1
                    2 -> UsbSerialPort.STOPBITS_2
                    else -> UsbSerialPort.STOPBITS_1
                }

                val parityVal = when (parity) {
                    1 -> UsbSerialPort.PARITY_ODD
                    2 -> UsbSerialPort.PARITY_EVEN
                    else -> UsbSerialPort.PARITY_NONE
                }

                port.setParameters(baudRate, dataBits, stopBitsVal, parityVal)
                _isConnected.value = true
                _connectionError.value = null
                addLog("System", "Connected: ${baudRate}/${dataBits}/${stopBits}/${parity}", false)
                addLog("System", "VID: ${String.format("0x%04X", device.vendorId)} PID: ${String.format("0x%04X", device.productId)}", false)
                true
            } ?: run {
                _connectionError.value = "Failed to open serial port"
                addLog("System", "Failed to open serial port", false)
                false
            }
        } catch (e: Exception) {
            _connectionError.value = e.message ?: "Connection failed"
            addLog("System", "Connection failed: ${e.message}", false)
            false
        }
    }

    fun disconnect() {
        stopPolling()
        try {
            serialIoManager?.stop()
        } catch (e: Exception) { }
        try {
            serialPort?.close()
        } catch (e: Exception) { }
        serialPort = null
        usbDevice = null
        _isConnected.value = false
        addLog("System", "Disconnected", false)
    }

    fun close() {
        disconnect()
        scope.cancel()
    }

    fun startPolling(
        profiles: List<SensorProfile>,
        interval: Int = 5000,
        simultaneous: Boolean = false
    ) {
        if (!_isConnected.value) {
            _connectionError.value = "Not connected to device"
            addLog("System", "Cannot start polling: Not connected", false)
            return
        }

        currentProfiles = profiles
        pollingInterval = interval
        isPollingEnabled = true

        addLog("System", "Starting polling: interval=${interval}ms, mode=${if (simultaneous) "SIMULTANEOUS" else "SEQUENTIAL"}", false)

        pollingJob?.cancel()
        pollingJob = scope.launch {
            while (isActive && isPollingEnabled && _isConnected.value) {
                try {
                    if (simultaneous) {
                        pollAllSensors()
                    } else {
                        pollSequentially()
                    }
                } catch (e: Exception) {
                    _connectionError.value = e.message
                    addLog("System", "Polling error: ${e.message}", false)
                }
                delay(pollingInterval.toLong())
            }
        }
    }

    fun stopPolling() {
        isPollingEnabled = false
        pollingJob?.cancel()
        pollingJob = null
        addLog("System", "Polling stopped", false)
    }

    suspend fun readSingleSensor(profile: SensorProfile): SensorReading? {
        if (!_isConnected.value) return null
        
        currentSensorName = profile.name
        val values = readProfileValues(profile)
        
        if (values.isNotEmpty()) {
            addLiveReading(profile.id, profile.name, values)
            _latestReading.value = SensorReading(
                sensorId = profile.id,
                sensorName = profile.name,
                values = values,
                timestamp = System.currentTimeMillis()
            )
            return SensorReading(
                sensorId = profile.id,
                sensorName = profile.name,
                values = values,
                timestamp = System.currentTimeMillis()
            )
        }
        return null
    }

    private suspend fun pollAllSensors() {
        val allResults = mutableMapOf<String, Float?>()

        currentProfiles.forEach { profile ->
            currentSensorName = profile.name
            val profileValues = readProfileValues(profile)
            profileValues.forEach { (key, value) ->
                allResults["${profile.id}_$key"] = value
            }
            if (profileValues.isNotEmpty()) {
                addLiveReading(profile.id, profile.name, profileValues)
            }
        }

        if (allResults.isNotEmpty()) {
            _latestReading.value = SensorReading(
                sensorId = "all",
                sensorName = "All Sensors",
                values = allResults,
                timestamp = System.currentTimeMillis()
            )
        }
    }

    private suspend fun pollSequentially() {
        currentProfiles.forEach { profile ->
            currentSensorName = profile.name
            val values = readProfileValues(profile)
            if (values.isNotEmpty()) {
                addLiveReading(profile.id, profile.name, values)
                _latestReading.value = SensorReading(
                    sensorId = profile.id,
                    sensorName = profile.name,
                    values = values,
                    timestamp = System.currentTimeMillis()
                )
            }
            delay(100)
        }
    }

    suspend fun readProfileValues(profile: SensorProfile): Map<String, Float?> {
        val values = mutableMapOf<String, Float?>()

        profile.parameters.filter { it.enabled && it.registerAddress != null }.forEach { param ->
            val value = readRegister(
                slaveId = profile.slaveId,
                address = param.registerAddress!!,
                dataType = param.dataType,
                sensorName = profile.name
            )
            values[param.key] = value?.let { it * param.scale }
        }

        return values
    }

    suspend fun readRegister(
        slaveId: Int,
        address: Int,
        dataType: DataType,
        sensorName: String = ""
    ): Float? {
        return withContext(Dispatchers.IO) {
            try {
                val port = serialPort ?: return@withContext null
                if (!port.isOpen) {
                    _isConnected.value = false
                    addLog(sensorName, "Port is closed", false)
                    return@withContext null
                }

                when (dataType) {
                    DataType.INTEGER -> readHoldingRegister(port, slaveId, address, sensorName)
                    DataType.FLOAT_IEEE754 -> readFloatRegister(port, slaveId, address, sensorName)
                }
            } catch (e: Exception) {
                _connectionError.value = e.message
                addLog(sensorName, "Read error: ${e.message}", false)
                null
            }
        }
    }

    private fun readHoldingRegister(port: UsbSerialPort, slaveId: Int, address: Int, sensorName: String): Float? {
        val request = buildModbusRequest(slaveId, 0x03, address, 1)
        
        addLog(sensorName, "Read Holding Register: ID=$slaveId Addr=0x${address.toString(16).uppercase()} Reg=1", true, request)
        
                port.write(request, TIMEOUT_MS)
        
        Thread.sleep(INTER_FRAME_DELAY_MS)
        
        val response = ByteArray(256)
        val bytesRead = port.read(response, TIMEOUT_MS)

        if (bytesRead < 5) {
            addLog(sensorName, "Response too short: $bytesRead bytes", false, response.copyOf(bytesRead))
            return null
        }

        val data = response.copyOf(bytesRead)
        addLog(sensorName, "Response received: ${bytesToHex(data)}", false, data)
        
        if (!verifyCRC(data)) {
            addLog(sensorName, "CRC verification failed", false, data)
            return null
        }

        if (data[1] == 0x83.toByte()) {
            val errorCode = data[2].toInt()
            addLog(sensorName, "Modbus error: 0x${errorCode.toString(16)}", false)
            return null
        }

        val value = ((data[3].toInt() and 0xFF) shl 8) or (data[4].toInt() and 0xFF)
        val result = if (data[3].toInt() and 0x80 != 0) {
            (value - 65536).toFloat()
        } else {
            value.toFloat()
        }
        
        addLog(sensorName, "Value: $result", false)
        return result
    }

    private fun readFloatRegister(port: UsbSerialPort, slaveId: Int, address: Int, sensorName: String): Float? {
        val request = buildModbusRequest(slaveId, 0x03, address, 2)
        
        addLog(sensorName, "Read Float Register: ID=$slaveId Addr=0x${address.toString(16).uppercase()} Reg=2", true, request)
        
        port.write(request, TIMEOUT_MS)
        
        Thread.sleep(INTER_FRAME_DELAY_MS)
        
        val response = ByteArray(256)
        val bytesRead = port.read(response, TIMEOUT_MS)

        if (bytesRead < 9) {
            addLog(sensorName, "Response too short: $bytesRead bytes", false, response.copyOf(bytesRead))
            return null
        }

        val data = response.copyOf(bytesRead)
        addLog(sensorName, "Response received: ${bytesToHex(data)}", false, data)
        
        if (!verifyCRC(data)) {
            addLog(sensorName, "CRC verification failed", false, data)
            return null
        }

        if (data[1] == 0x83.toByte()) {
            val errorCode = data[2].toInt()
            addLog(sensorName, "Modbus error: 0x${errorCode.toString(16)}", false)
            return null
        }

        val buffer = ByteBuffer.allocate(4)
        buffer.order(ByteOrder.BIG_ENDIAN)
        buffer.put(data[3])
        buffer.put(data[4])
        buffer.put(data[5])
        buffer.put(data[6])

        buffer.position(0)
        val result = buffer.float
        
        addLog(sensorName, "Float value: $result", false)
        return result
    }

    private fun buildModbusRequest(slaveId: Int, functionCode: Int, address: Int, quantity: Int): ByteArray {
        val frame = ByteArray(8)
        frame[0] = slaveId.toByte()
        frame[1] = functionCode.toByte()
        frame[2] = (address shr 8).toByte()
        frame[3] = address.toByte()
        frame[4] = (quantity shr 8).toByte()
        frame[5] = quantity.toByte()

        val crc = calculateCRC16(frame, 6)
        frame[6] = (crc and 0xFF).toByte()
        frame[7] = (crc shr 8).toByte()

        return frame
    }

    private fun calculateCRC16(data: ByteArray, length: Int): Int {
        var crc = 0xFFFF
        for (i in 0 until length) {
            crc = crc xor (data[i].toInt() and 0xFF)
            for (j in 0 until 8) {
                val carry = (crc and 1) == 1
                crc = crc shr 1
                if (carry) {
                    crc = crc xor 0xA001
                }
            }
        }
        return crc
    }

    private fun verifyCRC(data: ByteArray): Boolean {
        if (data.size < 4) return false
        val receivedCRC = ((data[data.size - 1].toInt() and 0xFF) shl 8) or (data[data.size - 2].toInt() and 0xFF)
        val calculatedCRC = calculateCRC16(data, data.size - 2)
        return receivedCRC == calculatedCRC
    }

    suspend fun writeRegister(slaveId: Int, address: Int, value: Int, sensorName: String = ""): Boolean {
        return withContext(Dispatchers.IO) {
            try {
                val port = serialPort ?: return@withContext false

                val frame = ByteArray(8)
                frame[0] = slaveId.toByte()
                frame[1] = 0x06
                frame[2] = (address shr 8).toByte()
                frame[3] = address.toByte()
                frame[4] = (value shr 8).toByte()
                frame[5] = value.toByte()

                val crc = calculateCRC16(frame, 6)
                frame[6] = (crc and 0xFF).toByte()
                frame[7] = (crc shr 8).toByte()

                addLog(sensorName, "Write Register: ID=$slaveId Addr=0x${address.toString(16).uppercase()} Val=$value", true, frame)
                
                port.write(frame, TIMEOUT_MS)

                Thread.sleep(INTER_FRAME_DELAY_MS)

                val response = ByteArray(8)
                val bytesRead = port.read(response, TIMEOUT_MS)

                addLog(sensorName, "Write response: ${bytesToHex(response.copyOf(bytesRead))}", false, response.copyOf(bytesRead))

                bytesRead >= 8 && verifyCRC(response)
            } catch (e: Exception) {
                _connectionError.value = e.message
                addLog(sensorName, "Write error: ${e.message}", false)
                false
            }
        }
    }

    fun sendRawData(data: ByteArray, sensorName: String = ""): Boolean {
        return try {
            val port = serialPort ?: return false
            addLog(sensorName, "Raw data sent", true, data)
            port.write(data, TIMEOUT_MS)
            true
        } catch (e: Exception) {
            _connectionError.value = e.message
            addLog(sensorName, "Raw send error: ${e.message}", false)
            false
        }
    }

    fun readRawData(size: Int = 256, sensorName: String = ""): ByteArray? {
        return try {
            val port = serialPort ?: return null
            val buffer = ByteArray(size)
            val bytesRead = port.read(buffer, TIMEOUT_MS)
            if (bytesRead > 0) {
                val data = buffer.copyOf(bytesRead)
                addLog(sensorName, "Raw data received: ${bytesToHex(data)}", false, data)
                data
            } else {
                null
            }
        } catch (e: Exception) {
            _connectionError.value = e.message
            addLog(sensorName, "Raw read error: ${e.message}", false)
            null
        }
    }

    companion object {
        private const val TIMEOUT_MS = 1000
        private const val INTER_FRAME_DELAY_MS = 50L
    }
}
