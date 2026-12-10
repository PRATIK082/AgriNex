package com.agrinex.soil.core.net

import com.agrinex.soil.core.protocol.Device
import com.agrinex.soil.core.protocol.DeviceStatus
import com.agrinex.soil.core.protocol.ErrorResponse
import com.agrinex.soil.core.protocol.ProtocolJson
import com.agrinex.soil.core.protocol.ProtocolValidation
import com.agrinex.soil.core.protocol.Scan
import com.agrinex.soil.core.protocol.ScanEnvelope
import com.agrinex.soil.core.protocol.ScanProgressFrame
import com.agrinex.soil.core.protocol.ScanRequest
import com.agrinex.soil.core.protocol.ScanStartResponse
import com.agrinex.soil.core.protocol.ScanState
import com.agrinex.soil.core.protocol.agx1.Agx1Frame
import com.agrinex.soil.core.protocol.agx1.Agx1MessageTypes
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.serialization.json.jsonObject
import okhttp3.OkHttpClient

enum class LiveLink { CONNECTING, OPEN, UNAVAILABLE }

sealed interface ConnectionState {
    data class Disconnected(val reason: String = "Not connected.") : ConnectionState
    data class Connecting(val target: String) : ConnectionState
    data class Ready(
        val device: Device,
        val status: DeviceStatus,
        val liveLink: LiveLink,
        val notice: String? = null,
    ) : ConnectionState
    data class Scanning(
        val device: Device,
        val scanId: String?,
        val phase: String,
        val progress: Int?,
        val liveLink: LiveLink,
        val notice: String? = null,
    ) : ConnectionState
    data class Error(val message: String) : ConnectionState
}

sealed interface DeviceEvent {
    data class StatusChanged(val status: DeviceStatus) : DeviceEvent
    data class ScanProgress(val scanId: String?, val phase: String, val progress: Int?) : DeviceEvent
    data class ScanComplete(val envelope: ScanEnvelope) : DeviceEvent
    data class ScanFailed(val scanId: String?, val message: String) : DeviceEvent
    data class Notice(val message: String) : DeviceEvent
}

/**
 * Owns the REST session, optional AGX1 live link and the connection state
 * machine. A missing WebSocket degrades to REST polling and says so; it never
 * pretends a live link exists.
 */
class DeviceConnection(
    private val httpClient: OkHttpClient,
    private val scope: CoroutineScope,
    private val debugBuild: Boolean,
) {
    private val _state = MutableStateFlow<ConnectionState>(ConnectionState.Disconnected())
    val state: StateFlow<ConnectionState> = _state.asStateFlow()

    private val _events = MutableSharedFlow<DeviceEvent>(extraBufferCapacity = 64)
    val events: SharedFlow<DeviceEvent> = _events.asSharedFlow()

    private var api: DeviceApi? = null
    private var socket: Agx1WebSocketClient? = null
    private var statusJob: Job? = null
    private var pollJob: Job? = null
    private var device: Device? = null
    private var lastStatus: DeviceStatus? = null
    private val completedScanIds = LinkedHashSet<String>()

    suspend fun connect(input: String): Result<Device> {
        val normalized = LocalHostPolicy.normalizeBaseUrl(input, debugBuild)
            .getOrElse { failure ->
                val message = failure.message ?: "Invalid device address."
                _state.value = ConnectionState.Error(message)
                return Result.failure(IllegalArgumentException(message))
            }

        closeSession()
        _state.value = ConnectionState.Connecting(normalized)
        val candidate = DeviceApi(httpClient, normalized)
        val deviceResult = candidate.getDevice()
        if (deviceResult.isFailure) {
            val message = HonestErrors.message(deviceResult.exceptionOrNull())
            _state.value = ConnectionState.Error(message)
            return Result.failure(deviceResult.exceptionOrNull() ?: IllegalStateException(message))
        }
        val connectedDevice = deviceResult.getOrThrow()
        ProtocolValidation.deviceProblem(connectedDevice)?.let { problem ->
            _state.value = ConnectionState.Error(problem)
            return Result.failure(IllegalStateException(problem))
        }
        val statusResult = candidate.getStatus()
        if (statusResult.isFailure) {
            val message = HonestErrors.message(statusResult.exceptionOrNull())
            _state.value = ConnectionState.Error("Connected, but status is unavailable. $message")
            return Result.failure(statusResult.exceptionOrNull() ?: IllegalStateException(message))
        }
        val status = statusResult.getOrThrow()
        api = candidate
        device = connectedDevice
        lastStatus = status
        _state.value = ConnectionState.Ready(
            device = connectedDevice,
            status = status,
            liveLink = LiveLink.CONNECTING,
        )
        startStatusMonitor(candidate)
        openLiveLink(candidate)
        return Result.success(connectedDevice)
    }

    fun disconnect() {
        val id = device?.deviceId
        closeSession()
        _state.value = ConnectionState.Disconnected(
            if (id != null) "Disconnected from $id." else "Disconnected.",
        )
    }

    suspend fun startScan(request: ScanRequest): Result<ScanStartResponse> {
        val current = _state.value
        val ready = current as? ConnectionState.Ready
            ?: return Result.failure(IllegalStateException("Connect to the device before starting a scan."))
        val activeApi = api ?: return Result.failure(IllegalStateException("No device session is active."))
        if (!ready.status.fault.isNullOrBlank()) {
            val message = "Scanning is blocked: device fault ${ready.status.fault}."
            _state.value = ready.copy(notice = message)
            return Result.failure(IllegalStateException(message))
        }
        pollJob?.cancel()
        pollJob = null
        _state.value = ConnectionState.Scanning(
            device = ready.device,
            scanId = null,
            phase = "requesting",
            progress = null,
            liveLink = ready.liveLink,
        )
        val result = activeApi.startScan(request)
        return result.onSuccess { started ->
            _state.value = ConnectionState.Scanning(
                device = ready.device,
                scanId = started.scanId,
                phase = "capturing",
                progress = 0,
                liveLink = ready.liveLink,
            )
            startPolling(activeApi, started.scanId)
        }.onFailure { error ->
            _state.value = ready.copy(
                notice = "Scan was not started: ${HonestErrors.message(error)}",
            )
        }
    }

    suspend fun resumeScan(scanId: String): Result<Unit> {
        val current = _state.value
        val ready = current as? ConnectionState.Ready
            ?: return Result.failure(IllegalStateException("Connect to the device before fetching a scan."))
        val activeApi = api ?: return Result.failure(IllegalStateException("No device session is active."))
        _state.value = ConnectionState.Scanning(
            device = ready.device,
            scanId = scanId,
            phase = "capturing",
            progress = null,
            liveLink = ready.liveLink,
            notice = "Fetching the stored scan from the device.",
        )
        startPolling(activeApi, scanId)
        return Result.success(Unit)
    }

    suspend fun abortScan(): Result<Unit> {
        val scanning = _state.value as? ConnectionState.Scanning
            ?: return Result.failure(IllegalStateException("No scan is running."))
        val id = scanning.scanId
            ?: return Result.failure(IllegalStateException("The scan has not been accepted by the device yet."))
        val activeApi = api ?: return Result.failure(IllegalStateException("No device session is active."))
        val result = activeApi.abortScan(id)
        if (result.isSuccess) {
            pollJob?.cancel()
            pollJob = null
            val status = lastStatus ?: DeviceStatus("idle", null, emptyList(), scanning.device.calibrationRevision)
            _state.value = ConnectionState.Ready(
                device = scanning.device,
                status = status,
                liveLink = scanning.liveLink,
                notice = "Scan $id was aborted. No partial scan is stored as complete.",
            )
        }
        return result
    }

    suspend fun fetchCalibration(): Result<com.agrinex.soil.core.protocol.CalibrationInfo> =
        api?.getCalibration() ?: Result.failure(IllegalStateException("Connect to the device first."))

    suspend fun fetchDiagnostics(): Result<com.agrinex.soil.core.protocol.Diagnostics> =
        api?.getDiagnostics() ?: Result.failure(IllegalStateException("Connect to the device first."))

    suspend fun refreshStatus(): Result<DeviceStatus> {
        val activeApi = api ?: return Result.failure(IllegalStateException("Connect to the device first."))
        val result = activeApi.getStatus()
        result.onSuccess { status ->
            lastStatus = status
            _state.update { current ->
                if (current is ConnectionState.Ready) current.copy(status = status) else current
            }
            _events.tryEmit(DeviceEvent.StatusChanged(status))
        }
        return result
    }

    private fun startStatusMonitor(activeApi: DeviceApi) {
        statusJob?.cancel()
        statusJob = scope.launch {
            while (isActive) {
                delay(STATUS_INTERVAL_MS)
                if (_state.value is ConnectionState.Scanning) continue
                val result = activeApi.getStatus()
                if (result.isFailure) {
                    val reason = "Device stopped responding. ${HonestErrors.message(result.exceptionOrNull())}"
                    closeLiveLink()
                    statusJob?.cancel()
                    _state.value = ConnectionState.Disconnected(reason)
                    _events.tryEmit(DeviceEvent.Notice(reason))
                    return@launch
                }
                val status = result.getOrThrow()
                lastStatus = status
                _state.update { current ->
                    if (current is ConnectionState.Ready) current.copy(status = status) else current
                }
                _events.tryEmit(DeviceEvent.StatusChanged(status))
            }
        }
    }

    private fun startPolling(activeApi: DeviceApi, scanId: String) {
        pollJob?.cancel()
        pollJob = scope.launch {
            var consecutiveTransportFailures = 0
            for (attempt in 0 until MAX_POLL_ATTEMPTS) {
                delay(POLL_INTERVAL_MS)
                val result = activeApi.getScan(scanId)
                if (result.isFailure) {
                    val error = result.exceptionOrNull()
                    val isTransport = error is ApiTransportException
                    if (isTransport && ++consecutiveTransportFailures >= 2) {
                        val reason = "Connection lost during scan. ${HonestErrors.message(error)}"
                        markDisconnected(reason)
                        _events.tryEmit(DeviceEvent.ScanFailed(scanId, reason))
                        return@launch
                    }
                    val isNotFound = error is ApiHttpException && error.statusCode == 404
                    if (isNotFound && attempt < 4) continue
                    val message = HonestErrors.message(error)
                    val current = _state.value
                    if (current is ConnectionState.Scanning) {
                        _state.value = ConnectionState.Ready(
                            device = current.device,
                            status = lastStatus ?: DeviceStatus(
                                "idle", null, emptyList(), current.device.calibrationRevision,
                            ),
                            liveLink = current.liveLink,
                            notice = "Scan fetch failed: $message",
                        )
                    }
                    _events.tryEmit(DeviceEvent.ScanFailed(scanId, message))
                    return@launch
                }
                consecutiveTransportFailures = 0
                val envelope = result.getOrThrow()
                val scan = envelope.scan
                when (scan.state) {
                    ScanState.COMPLETE -> {
                        val problem = runCatching {
                            ProtocolValidation.requireStorableScan(scan)
                        }.exceptionOrNull()
                        if (problem != null) {
                            val message = "Device returned a malformed complete scan: ${HonestErrors.message(problem)}"
                            toReadyAfterScan(scanningNotice = message)
                            _events.tryEmit(DeviceEvent.ScanFailed(scanId, message))
                        } else {
                            publishComplete(envelope)
                        }
                        return@launch
                    }
                    ScanState.ABORTED, ScanState.ERROR -> {
                        val message = "Device reported scan state ${scan.state}."
                        toReadyAfterScan(scanningNotice = message)
                        _events.tryEmit(DeviceEvent.ScanFailed(scanId, message))
                        return@launch
                    }
                    else -> updateScanning(scan.state, null)
                }
            }
            val message = "Scan did not complete within the timeout. No partial scan was stored."
            toReadyAfterScan(scanningNotice = message)
            _events.tryEmit(DeviceEvent.ScanFailed(scanId, message))
        }
    }

    private fun publishComplete(envelope: ScanEnvelope) {
        val id = envelope.scan.scanId
        if (!completedScanIds.add(id)) return
        if (completedScanIds.size > 32) completedScanIds.remove(completedScanIds.first())
        pollJob?.cancel()
        pollJob = null
        toReadyAfterScan("Scan $id complete. Ready to save locally.")
        _events.tryEmit(DeviceEvent.ScanComplete(envelope))
    }

    private fun toReadyAfterScan(scanningNotice: String?) {
        val current = _state.value
        if (current is ConnectionState.Scanning) {
            val status = lastStatus ?: DeviceStatus(
                "idle", null, emptyList(), current.device.calibrationRevision,
            )
            _state.value = ConnectionState.Ready(
                device = current.device,
                status = status,
                liveLink = current.liveLink,
                notice = scanningNotice,
            )
        }
    }

    private fun markDisconnected(reason: String) {
        val current = _state.value
        val activeDevice = when (current) {
            is ConnectionState.Scanning -> current.device
            is ConnectionState.Ready -> current.device
            else -> device
        }
        closeLiveLink()
        statusJob?.cancel()
        statusJob = null
        pollJob = null
        api = null
        device = activeDevice
        _state.value = ConnectionState.Disconnected(reason)
    }

    private fun updateScanning(state: ScanState, progress: Int?) {
        _state.update { current ->
            if (current is ConnectionState.Scanning) {
                current.copy(phase = state.name.lowercase(), progress = progress ?: current.progress)
            } else {
                current
            }
        }
    }

    private fun openLiveLink(activeApi: DeviceApi) {
        closeLiveLink()
        val live = Agx1WebSocketClient(httpClient, scope, socketListener)
        socket = live
        val wsUrl = runCatching { LocalHostPolicy.websocketUrl(activeApi.baseUrlString) }.getOrNull()
        if (wsUrl == null) {
            setLiveUnavailable("Live updates are unavailable: bad WebSocket URL.")
            return
        }
        live.connect(wsUrl)
    }

    private val socketListener = object : Agx1WebSocketClient.Listener {
        override fun onOpen() {
            _state.update { current ->
                when (current) {
                    is ConnectionState.Ready -> current.copy(liveLink = LiveLink.OPEN, notice = null)
                    is ConnectionState.Scanning -> current.copy(liveLink = LiveLink.OPEN)
                    else -> current
                }
            }
        }

        override fun onFrame(frame: Agx1Frame) {
            runCatching { handleFrame(frame) }.onFailure { error ->
                _events.tryEmit(
                    DeviceEvent.Notice("Ignored an invalid AGX1 ${frame.typeName} frame: ${HonestErrors.message(error)}"),
                )
            }
        }

        override fun onClosed(code: Int, reason: String) {
            setLiveUnavailable("Live update link closed ($code). Using REST polling.")
        }

        override fun onFailure(message: String) {
            setLiveUnavailable("Live update link unavailable: $message. Using REST polling.")
        }
    }

    private fun handleFrame(frame: Agx1Frame) {
        when (frame.msgType) {
            Agx1MessageTypes.STATUS -> {
                val status = ProtocolJson.decodeFromJsonElement(
                    DeviceStatus.serializer(), frame.payload,
                )
                lastStatus = status
                _state.update { current ->
                    if (current is ConnectionState.Ready) current.copy(status = status) else current
                }
                _events.tryEmit(DeviceEvent.StatusChanged(status))
            }
            Agx1MessageTypes.SCAN_PROGRESS -> {
                val update = runCatching {
                    ProtocolJson.decodeFromJsonElement(ScanProgressFrame.serializer(), frame.payload)
                }.getOrNull() ?: ScanProgressFrame()
                val phase = update.phase ?: update.state ?: "capturing"
                val progress = update.progress?.takeIf { it in 0..100 }
                _state.update { current ->
                    if (current is ConnectionState.Scanning &&
                        (update.scanId == null || current.scanId == null || update.scanId == current.scanId)
                    ) {
                        current.copy(phase = phase, progress = progress ?: current.progress)
                    } else {
                        current
                    }
                }
                _events.tryEmit(DeviceEvent.ScanProgress(update.scanId, phase, progress))
            }
            Agx1MessageTypes.SCAN_COMPLETE -> {
                val scan = ProtocolJson.decodeFromJsonElement(Scan.serializer(), frame.payload)
                ProtocolValidation.requireStorableScan(scan)
                publishComplete(ScanEnvelope(scan, frame.rawPayload))
            }
            Agx1MessageTypes.ERROR -> {
                val error = ProtocolJson.decodeFromJsonElement(ErrorResponse.serializer(), frame.payload)
                val message = HonestErrors.message(
                    ApiHttpException(0, error.code, error.message, error.detail, frame.rawPayload),
                )
                _events.tryEmit(DeviceEvent.ScanFailed(null, message))
                toReadyAfterScan("Device error: $message")
            }
            Agx1MessageTypes.DEVICE_INFO -> Unit
            Agx1MessageTypes.REFERENCE_CAPTURE -> Unit
            else -> Unit
        }
    }

    private fun setLiveUnavailable(notice: String) {
        _state.update { current ->
            when (current) {
                is ConnectionState.Ready -> current.copy(liveLink = LiveLink.UNAVAILABLE, notice = notice)
                is ConnectionState.Scanning -> current.copy(liveLink = LiveLink.UNAVAILABLE, notice = notice)
                else -> current
            }
        }
    }

    private fun closeLiveLink() {
        socket?.close()
        socket = null
    }

    private fun closeSession() {
        statusJob?.cancel()
        statusJob = null
        pollJob?.cancel()
        pollJob = null
        closeLiveLink()
        api = null
        device = null
        lastStatus = null
        completedScanIds.clear()
    }

    private companion object {
        const val STATUS_INTERVAL_MS = 3_000L
        const val POLL_INTERVAL_MS = 750L
        const val MAX_POLL_ATTEMPTS = 160
    }
}
