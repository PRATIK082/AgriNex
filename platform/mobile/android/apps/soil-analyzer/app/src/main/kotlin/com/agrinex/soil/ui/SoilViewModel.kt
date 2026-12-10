package com.agrinex.soil.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.agrinex.soil.AgriNexApp
import com.agrinex.soil.BuildConfig
import com.agrinex.soil.R
import com.agrinex.soil.core.analysis.MatrixFingerprint
import com.agrinex.soil.core.analysis.MatrixFingerprintBuilder
import com.agrinex.soil.core.data.ListCodec
import com.agrinex.soil.core.data.SoilRepository
import com.agrinex.soil.core.data.StoredScan
import com.agrinex.soil.core.data.db.SampleEntity
import com.agrinex.soil.core.data.db.SampleWithScans
import com.agrinex.soil.core.data.db.ScanWithChannels
import com.agrinex.soil.core.data.db.integrityWarnings
import com.agrinex.soil.core.data.db.toProtocolRecord
import com.agrinex.soil.core.data.db.toProtocolScan
import com.agrinex.soil.core.data.settings.AppSettings
import com.agrinex.soil.core.net.ConnectionState
import com.agrinex.soil.core.net.DeviceEvent
import com.agrinex.soil.core.net.HonestErrors
import com.agrinex.soil.core.net.LocalHostPolicy
import com.agrinex.soil.core.protocol.CalibrationInfo
import com.agrinex.soil.core.protocol.Diagnostics
import com.agrinex.soil.core.protocol.Illumination
import com.agrinex.soil.core.protocol.ParameterRecord
import com.agrinex.soil.core.protocol.Scan
import com.agrinex.soil.core.protocol.ScanEnvelope
import com.agrinex.soil.core.protocol.ScanRequest
import com.agrinex.soil.core.protocol.ScanRequestMode
import com.agrinex.soil.core.protocol.ScanState
import com.agrinex.soil.export.CsvExporter
import com.agrinex.soil.report.SoilReportGenerator
import java.io.File
import java.time.Instant
import java.time.LocalDate
import java.time.format.DateTimeParseException
import java.util.Locale
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.filterIsInstance
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

data class ModelInfo(
    val modelId: String,
    val version: String,
    val parameterId: String,
    val demo: Boolean,
)

data class ModelStatus(
    val loaded: Boolean = false,
    val models: List<ModelInfo> = emptyList(),
    val issues: List<String> = emptyList(),
) {
    val demoInstalled: Boolean get() = models.any { it.demo }
}

data class SampleDraft(
    val sampleId: String = "",
    val farmId: String = "",
    val fieldId: String = "",
    val collectedDate: String = LocalDate.now().toString(),
    val depthCm: String = "15",
    val samplingMethod: String = "",
    val preparation: String = "air_dried",
    val moistureState: String = "air_dry",
    val operator: String = "",
    val notes: String = "",
    val lat: String = "",
    val lon: String = "",
    val accuracyM: Double? = null,
)

data class DraftUiState(
    val draft: SampleDraft? = null,
    val loading: Boolean = false,
    val saving: Boolean = false,
    val error: String? = null,
    val createdSampleId: String? = null,
)

data class ScanRunState(
    val sampleId: String? = null,
    val starting: Boolean = false,
    val saving: Boolean = false,
    val savedScanId: String? = null,
    val savedSha256: String? = null,
    val error: String? = null,
    val notice: String? = null,
)

data class AnalysisUiState(
    val sampleId: String? = null,
    val running: Boolean = false,
    val completed: Boolean = false,
    val error: String? = null,
    val blockingReason: String? = null,
    val issues: List<String> = emptyList(),
    val storedScanId: String? = null,
)

data class ReportUiState(
    val sampleId: String? = null,
    val generating: Boolean = false,
    val file: File? = null,
    val error: String? = null,
)

data class CsvUiState(
    val scanId: String? = null,
    val working: Boolean = false,
    val file: File? = null,
    val error: String? = null,
)

data class DeviceExtrasState(
    val calibration: CalibrationInfo? = null,
    val diagnostics: Diagnostics? = null,
    val loadingCalibration: Boolean = false,
    val loadingDiagnostics: Boolean = false,
    val calibrationError: String? = null,
    val diagnosticsError: String? = null,
)

data class BatchSampleResult(
    val sampleId: String,
    val fingerprint: MatrixFingerprint,
)

data class BatchUiState(
    val running: Boolean = false,
    val totalSamples: Int = 0,
    val completedSamples: Int = 0,
    val currentSample: String? = null,
    val currentIllumination: Illumination? = null,
    val results: List<BatchSampleResult> = emptyList(),
    val error: String? = null,
    val finished: Boolean = false,
)

/**
 * One view model for a small single-session app. Screen state is explicit and
 * every failure path keeps the last honest value instead of inventing one.
 */
class SoilViewModel(application: Application) : AndroidViewModel(application) {
    private val container = (application as AgriNexApp).container
    private val repository: SoilRepository = container.repository
    private val settingsRepository = container.settingsRepository
    private val connection = container.deviceConnection
    private val app: Application get() = getApplication()

    val connectionState: StateFlow<ConnectionState> = connection.state
    val connectionEvents = connection.events

    val settings: StateFlow<AppSettings> = settingsRepository.settings
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), AppSettings())

    val samples: StateFlow<List<SampleWithScans>> = repository.observeSamples()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    private val _modelStatus = MutableStateFlow(ModelStatus())
    val modelStatus: StateFlow<ModelStatus> = _modelStatus.asStateFlow()

    private val _draft = MutableStateFlow(DraftUiState())
    val draft: StateFlow<DraftUiState> = _draft.asStateFlow()

    private val _scanRun = MutableStateFlow(ScanRunState())
    val scanRun: StateFlow<ScanRunState> = _scanRun.asStateFlow()

    private val _analysis = MutableStateFlow(AnalysisUiState())
    val analysis: StateFlow<AnalysisUiState> = _analysis.asStateFlow()

    private val _report = MutableStateFlow(ReportUiState())
    val report: StateFlow<ReportUiState> = _report.asStateFlow()

    private val _csv = MutableStateFlow(CsvUiState())
    val csv: StateFlow<CsvUiState> = _csv.asStateFlow()

    private val _deviceExtras = MutableStateFlow(DeviceExtrasState())
    val deviceExtras: StateFlow<DeviceExtrasState> = _deviceExtras.asStateFlow()

    private val _batch = MutableStateFlow(BatchUiState())
    val batch: StateFlow<BatchUiState> = _batch.asStateFlow()
    private var batchJob: Job? = null

    private var pendingSampleId: String? = null
    private var lastCompletedEnvelope: ScanEnvelope? = null

    init {
        loadModels()
        observeConnectionEvents()
    }

    // ---------------------------------------------------------------- models

    private fun loadModels() {
        viewModelScope.launch {
            val bundle = runCatching { container.modelRepository.load() }
                .getOrElse { error ->
                    _modelStatus.value = ModelStatus(
                        loaded = true,
                        issues = listOf(
                            error.message ?: app.getString(R.string.model_assets_unreadable),
                        ),
                    )
                    return@launch
                }
            _modelStatus.value = ModelStatus(
                loaded = true,
                models = bundle.models.map { loaded ->
                    ModelInfo(
                        modelId = loaded.manifest.modelId,
                        version = loaded.manifest.modelVersion,
                        parameterId = loaded.manifest.target.parameterId,
                        demo = loaded.manifest.training.simulation.contains("synthetic", true) ||
                            loaded.manifest.modelVersion.contains("demo", true),
                    )
                },
                issues = bundle.issues,
            )
        }
    }

    // ------------------------------------------------------------ connection

    fun connect(address: String) {
        viewModelScope.launch {
            _deviceExtras.value = DeviceExtrasState()
            val normalized = LocalHostPolicy.normalizeBaseUrl(address, BuildConfig.DEBUG).getOrNull()
            if (normalized != null) {
                settingsRepository.setBaseUrl(normalized)
            }
            connection.connect(normalized ?: address)
        }
    }

    fun disconnect() {
        connection.disconnect()
        _deviceExtras.value = DeviceExtrasState()
    }

    fun refreshStatus() {
        viewModelScope.launch { connection.refreshStatus() }
    }

    fun fetchCalibration() {
        if (_deviceExtras.value.loadingCalibration) return
        viewModelScope.launch {
            _deviceExtras.update { it.copy(loadingCalibration = true, calibrationError = null) }
            val result = connection.fetchCalibration()
            _deviceExtras.update { current ->
                result.fold(
                    onSuccess = { current.copy(loadingCalibration = false, calibration = it) },
                    onFailure = {
                        current.copy(
                            loadingCalibration = false,
                            calibrationError = HonestErrors.message(it),
                        )
                    },
                )
            }
        }
    }

    fun fetchDiagnostics() {
        if (_deviceExtras.value.loadingDiagnostics) return
        viewModelScope.launch {
            _deviceExtras.update { it.copy(loadingDiagnostics = true, diagnosticsError = null) }
            val result = connection.fetchDiagnostics()
            _deviceExtras.update { current ->
                result.fold(
                    onSuccess = { current.copy(loadingDiagnostics = false, diagnostics = it) },
                    onFailure = {
                        current.copy(
                            loadingDiagnostics = false,
                            diagnosticsError = HonestErrors.message(it),
                        )
                    },
                )
            }
        }
    }

    fun setLanguage(language: String) {
        viewModelScope.launch { settingsRepository.setLanguage(language) }
    }

    // ---------------------------------------------------------------- drafts

    fun ensureDraft() {
        val current = _draft.value
        if (current.draft != null || current.loading || current.saving) return
        _draft.update { it.copy(loading = true, error = null) }
        viewModelScope.launch {
            val today = LocalDate.now()
            val suggested = runCatching { repository.nextSampleId(today) }
                .getOrElse { "S-$today-001" }
            _draft.update { latest ->
                if (latest.draft != null) {
                    latest.copy(loading = false)
                } else {
                    DraftUiState(
                        draft = SampleDraft(
                            sampleId = suggested,
                            collectedDate = today.toString(),
                            samplingMethod = app.getString(R.string.sample_method_default),
                        ),
                        loading = false,
                    )
                }
            }
        }
    }

    fun updateDraft(transform: (SampleDraft) -> SampleDraft) {
        _draft.update { current ->
            val draft = current.draft ?: return@update current
            current.copy(draft = transform(draft), error = null)
        }
    }

    fun setLocation(lat: Double, lon: Double, accuracyM: Double?) {
        updateDraft {
            it.copy(
                lat = String.format(Locale.ROOT, "%.6f", lat),
                lon = String.format(Locale.ROOT, "%.6f", lon),
                accuracyM = accuracyM,
            )
        }
    }

    fun clearLocation() {
        updateDraft { it.copy(lat = "", lon = "", accuracyM = null) }
    }

    fun saveDraft() {
        val draft = _draft.value.draft ?: return
        if (_draft.value.saving) return
        val problem = validateDraft(draft)
        if (problem != null) {
            _draft.update { it.copy(error = problem) }
            return
        }
        val depth = draft.depthCm.trim().toDoubleOrNull() ?: return
        val lat = draft.lat.trim().takeIf { it.isNotEmpty() }?.toDoubleOrNull()
        val lon = draft.lon.trim().takeIf { it.isNotEmpty() }?.toDoubleOrNull()
        val entity = com.agrinex.soil.core.data.db.SampleEntity(
            sampleId = draft.sampleId.trim(),
            farmId = draft.farmId.trim().takeIf { it.isNotEmpty() },
            fieldId = draft.fieldId.trim().takeIf { it.isNotEmpty() },
            collectedAtUtc = "${draft.collectedDate.trim()}T00:00:00Z",
            depthCm = depth,
            samplingMethod = draft.samplingMethod.trim(),
            preparation = draft.preparation,
            moistureState = draft.moistureState,
            lat = lat,
            lon = lon,
            accuracyM = draft.accuracyM,
            operator = draft.operator.trim().takeIf { it.isNotEmpty() },
            notes = draft.notes.trim().takeIf { it.isNotEmpty() },
            photoUrisJson = ListCodec.strings(emptyList()),
            status = "captured",
            createdAtUtc = Instant.now().toString(),
        )
        viewModelScope.launch {
            _draft.update { it.copy(saving = true, error = null) }
            val result = repository.saveSample(entity)
            _draft.update { current ->
                result.fold(
                    onSuccess = {
                        current.copy(
                            saving = false,
                            createdSampleId = entity.sampleId,
                            error = null,
                        )
                    },
                    onFailure = {
                        current.copy(
                            saving = false,
                            error = it.message ?: app.getString(R.string.sample_save_failed),
                        )
                    },
                )
            }
        }
    }

    fun consumeCreatedSample() {
        _draft.value = DraftUiState()
    }

    private fun validateDraft(draft: SampleDraft): String? {
        if (!SAMPLE_ID.matches(draft.sampleId.trim())) {
            return app.getString(R.string.sample_id_error)
        }
        if (draft.fieldId.isBlank()) return app.getString(R.string.sample_field_required)
        if (draft.samplingMethod.isBlank()) return app.getString(R.string.sample_method_required)
        val depth = draft.depthCm.trim().toDoubleOrNull()
        if (depth == null || depth <= 0.0 || depth > 300.0) {
            return app.getString(R.string.sample_depth_error)
        }
        try {
            LocalDate.parse(draft.collectedDate.trim())
        } catch (e: DateTimeParseException) {
            return app.getString(R.string.sample_date_error)
        }
        val latText = draft.lat.trim()
        val lonText = draft.lon.trim()
        if (latText.isEmpty() != lonText.isEmpty()) {
            return app.getString(R.string.sample_location_error)
        }
        if (latText.isNotEmpty()) {
            val lat = latText.toDoubleOrNull()
            val lon = lonText.toDoubleOrNull()
            if (lat == null || lon == null || lat !in -90.0..90.0 || lon !in -180.0..180.0) {
                return app.getString(R.string.sample_location_error)
            }
        }
        return null
    }

    // ------------------------------------------------------------------ scan

    fun prepareScan(sampleId: String) {
        val current = _scanRun.value
        if (current.sampleId != sampleId && !current.saving && !current.starting) {
            _scanRun.value = ScanRunState(sampleId = sampleId)
            pendingSampleId = null
            lastCompletedEnvelope = null
        }
    }

    fun startScan(
        sampleId: String,
        replicates: Int,
        captureDark: Boolean,
        captureWhite: Boolean,
    ) {
        if (_scanRun.value.starting || _scanRun.value.saving) return
        pendingSampleId = sampleId
        lastCompletedEnvelope = null
        _scanRun.value = ScanRunState(sampleId = sampleId, starting = true)
        viewModelScope.launch {
            val request = ScanRequest(
                mode = ScanRequestMode.SAMPLE,
                replicates = replicates.coerceIn(1, 5),
                illumination = Illumination.WHITE,
                ledCurrentMa = 50,
                integrationMs = 27.8,
                gain = 16,
                captureDark = captureDark,
                captureWhite = captureWhite,
                sampleId = sampleId,
            )
            val result = connection.startScan(request)
            _scanRun.update { current ->
                result.fold(
                    onSuccess = { current.copy(starting = false, error = null) },
                    onFailure = {
                        pendingSampleId = null
                        current.copy(
                            starting = false,
                            error = app.getString(
                                R.string.scan_start_failed,
                                HonestErrors.message(it),
                            ),
                        )
                    },
                )
            }
        }
    }

    fun abortScan() {
        viewModelScope.launch {
            val result = connection.abortScan()
            result.onFailure { error ->
                _scanRun.update {
                    it.copy(error = app.getString(R.string.scan_abort_failed, HonestErrors.message(error)))
                }
            }
        }
    }

    fun retryScanSave() {
        val envelope = lastCompletedEnvelope ?: return
        if (_scanRun.value.saving) return
        saveCompletedEnvelope(envelope)
    }

    private fun observeConnectionEvents() {
        viewModelScope.launch {
            connection.events.collect { event ->
                when (event) {
                    is DeviceEvent.ScanComplete -> saveCompletedEnvelope(event.envelope)
                    is DeviceEvent.ScanFailed -> {
                        if (_scanRun.value.sampleId != null) {
                            _scanRun.update {
                                it.copy(starting = false, saving = false, error = event.message)
                            }
                        }
                    }
                    is DeviceEvent.Notice -> {
                        if (_scanRun.value.sampleId != null) {
                            _scanRun.update { it.copy(notice = event.message) }
                        }
                    }
                    is DeviceEvent.ScanProgress, is DeviceEvent.StatusChanged -> Unit
                }
            }
        }
    }

    private fun saveCompletedEnvelope(envelope: ScanEnvelope) {
        val sampleId = pendingSampleId ?: return
        lastCompletedEnvelope = envelope
        viewModelScope.launch {
            _scanRun.update { it.copy(saving = true, error = null) }
            val result = repository.saveCompletedScan(sampleId, envelope)
            result.fold(
                onSuccess = { outcome ->
                    pendingSampleId = null
                    lastCompletedEnvelope = null
                    _scanRun.update {
                        it.copy(
                            saving = false,
                            savedScanId = envelope.scan.scanId,
                            savedSha256 = outcome.rawJsonSha256,
                            notice = if (outcome.newlyStored) {
                                null
                            } else {
                                app.getString(R.string.scan_already_saved)
                            },
                            error = null,
                        )
                    }
                },
                onFailure = { error ->
                    _scanRun.update {
                        it.copy(
                            saving = false,
                            error = app.getString(R.string.scan_save_failed_detail) +
                                " " + (error.message ?: ""),
                        )
                    }
                },
            )
        }
    }

    // -------------------------------------------------------------- analysis

    fun prepareAnalysis(sampleId: String) {
        val current = _analysis.value
        if (current.sampleId != sampleId && !current.running) {
            _analysis.value = AnalysisUiState(sampleId = sampleId)
        }
    }

    fun runAnalysis(sampleId: String) {
        if (_analysis.value.running) return
        viewModelScope.launch {
            _analysis.value = AnalysisUiState(sampleId = sampleId, running = true)
            val stored = runCatching { repository.latestCompleteScan(sampleId) }.getOrNull()
            if (stored == null) {
                _analysis.value = AnalysisUiState(
                    sampleId = sampleId,
                    error = app.getString(R.string.analysis_no_scan),
                )
                return@launch
            }
            runCatching {
                val bundle = container.modelRepository.load()
                val result = withContext(Dispatchers.Default) {
                    container.analyzer.analyze(sampleId, stored.scan, bundle)
                }
                repository.replaceAnalysis(sampleId, stored.scan.scanId, result.records)
                result
            }.fold(
                onSuccess = { result ->
                    _analysis.value = AnalysisUiState(
                        sampleId = sampleId,
                        running = false,
                        completed = true,
                        blockingReason = result.blockingReason,
                        issues = result.issues,
                        storedScanId = stored.scan.scanId,
                    )
                },
                onFailure = { error ->
                    _analysis.value = AnalysisUiState(
                        sampleId = sampleId,
                        running = false,
                        error = app.getString(
                            R.string.analysis_failed,
                            error.message ?: error.javaClass.simpleName,
                        ),
                    )
                },
            )
        }
    }

    // ---------------------------------------------------------------- report

    fun prepareReport(sampleId: String) {
        val current = _report.value
        if (current.sampleId != sampleId && !current.generating) {
            _report.value = ReportUiState(sampleId = sampleId)
        }
    }

    fun generateReport(sampleId: String) {
        if (_report.value.generating) return
        viewModelScope.launch {
            _report.value = ReportUiState(sampleId = sampleId, generating = true)
            runCatching {
                val sample = repository.getSampleProtocol(sampleId)
                    ?: error("Sample $sampleId is not stored.")
                val stored = repository.latestCompleteScan(sampleId)
                val allRecords = repository.getParameterRecords(sampleId)
                val scanId = stored?.scan?.scanId
                val records = if (scanId != null) {
                    allRecords.filter { it.scanId == scanId }
                } else {
                    allRecords
                }
                if (records.isEmpty()) {
                    error(app.getString(R.string.report_no_analysis))
                }
                withContext(Dispatchers.IO) {
                    SoilReportGenerator(app).generate(
                        sample = sample,
                        scan = stored?.scan,
                        records = records,
                        integrityWarnings = stored?.integrityWarnings.orEmpty(),
                        rawJsonPath = stored?.rawJsonPath,
                    )
                }
            }.fold(
                onSuccess = { file ->
                    _report.value = ReportUiState(sampleId = sampleId, file = file)
                },
                onFailure = { error ->
                    _report.value = ReportUiState(
                        sampleId = sampleId,
                        error = app.getString(R.string.report_failure) +
                            " " + (error.message ?: error.javaClass.simpleName),
                    )
                },
            )
        }
    }

    // ---------------------------------------------------------------- batch

    /**
     * Captures [count] consecutive samples, each across all eight illumination
     * states, then builds an 18x8 matrix fingerprint per sample.
     *
     * Batch capture deliberately does not use [pendingSampleId]: it collects
     * its own completion events so that a manual scan in flight cannot be
     * saved twice.
     */
    fun startBatch(prefix: String, count: Int) {
        if (_batch.value.running) return
        if (pendingSampleId != null) {
            _batch.update { it.copy(error = "batch_scan_in_progress") }
            return
        }
        val cleanPrefix = prefix.trim().uppercase(Locale.ROOT)
            .replace(Regex("[^A-Z0-9._-]"), "-")
            .take(24)
            .ifBlank { "BATCH" }
        val total = count.coerceIn(10, 15)
        batchJob = viewModelScope.launch {
            _batch.value = BatchUiState(running = true, totalSamples = total)
            val results = mutableListOf<BatchSampleResult>()
            try {
                repeat(total) { index ->
                    val sampleId = String.format(Locale.ROOT, "%s-%02d", cleanPrefix, index + 1)
                    val sample = SampleEntity(
                        sampleId = sampleId,
                        farmId = null,
                        fieldId = null,
                        collectedAtUtc = "${LocalDate.now()}T00:00:00Z",
                        depthCm = 15.0,
                        samplingMethod = "composite",
                        preparation = "air_dried_2mm",
                        moistureState = "air_dried",
                        lat = null,
                        lon = null,
                        accuracyM = null,
                        operator = null,
                        notes = "Batch capture across eight illumination states",
                        photoUrisJson = ListCodec.strings(emptyList()),
                        status = "captured",
                        createdAtUtc = Instant.now().toString(),
                    )
                    repository.saveSample(sample).getOrThrow()

                    for (illumination in MatrixFingerprint.ILLUMINATION_ORDER) {
                        _batch.update {
                            it.copy(
                                currentSample = sampleId,
                                currentIllumination = illumination,
                            )
                        }
                        val completion = async(start = CoroutineStart.UNDISPATCHED) {
                            withTimeoutOrNull(120_000) {
                                connection.events
                                    .filterIsInstance<DeviceEvent.ScanComplete>()
                                    .first()
                                    .envelope
                            }
                        }
                        connection.startScan(
                            ScanRequest(
                                mode = ScanRequestMode.SAMPLE,
                                replicates = 3,
                                illumination = illumination,
                                ledCurrentMa = 50,
                                integrationMs = 27.8,
                                gain = 16,
                                captureDark = true,
                                captureWhite = true,
                                sampleId = sampleId,
                            )
                        ).getOrThrow()
                        val envelope = completion.await()
                            ?: error("batch_scan_timeout_${illumination.wire}")
                        repository.saveCompletedScan(sampleId, envelope).getOrThrow()
                    }

                    val fingerprint = MatrixFingerprintBuilder.build(
                        sampleId,
                        repository.getScans(sampleId).map { it.scan },
                    )
                    results += BatchSampleResult(sampleId, fingerprint)
                    _batch.update {
                        it.copy(
                            completedSamples = results.size,
                            results = results.toList(),
                            currentSample = null,
                            currentIllumination = null,
                        )
                    }
                }
                _batch.update { it.copy(running = false, finished = true) }
            } catch (cancelled: CancellationException) {
                _batch.update { it.copy(running = false, error = "batch_cancelled") }
                throw cancelled
            } catch (failure: Throwable) {
                _batch.update {
                    it.copy(
                        running = false,
                        error = failure.message ?: "batch_failed",
                    )
                }
            } finally {
                batchJob = null
            }
        }
    }

    fun cancelBatch() {
        batchJob?.cancel()
        batchJob = null
        viewModelScope.launch { connection.abortScan() }
        _batch.update { it.copy(running = false, error = "batch_cancelled") }
    }

    // ------------------------------------------------------------------- csv

    fun exportCsv(sampleId: String?, scan: Scan) {
        if (_csv.value.working) return
        viewModelScope.launch {
            _csv.value = CsvUiState(scanId = scan.scanId, working = true)
            runCatching {
                withContext(Dispatchers.IO) {
                    CsvExporter.write(app, sampleId, scan)
                }
            }.fold(
                onSuccess = { file -> _csv.value = CsvUiState(scanId = scan.scanId, file = file) },
                onFailure = { error ->
                    _csv.value = CsvUiState(
                        scanId = scan.scanId,
                        error = app.getString(R.string.spectrum_save_failed) +
                            " " + (error.message ?: ""),
                    )
                },
            )
        }
    }

    fun clearCsv() {
        _csv.value = CsvUiState()
    }

    // ----------------------------------------------------------------- flows

    fun sampleFlow(sampleId: String): Flow<SampleWithScans?> =
        repository.observeSampleWithScans(sampleId)

    fun scanFlow(scanId: String): Flow<StoredScan?> =
        repository.observeScan(scanId).map { relation ->
            relation?.let { storedScan(it) }
        }

    fun recordsFlow(sampleId: String): Flow<List<ParameterRecord>> =
        combine(
            repository.observeSampleWithScans(sampleId),
            repository.observeParameterRecords(sampleId),
        ) { sample, rows ->
            val latestComplete = sample?.scans
                ?.filter { it.state == ScanState.COMPLETE }
                ?.maxByOrNull { it.sequence }
                ?.scanId
            val filtered = if (latestComplete != null) {
                rows.filter { it.scanId == latestComplete }
            } else {
                rows
            }
            filtered.map { it.toProtocolRecord() }
        }

    private fun storedScan(relation: ScanWithChannels): StoredScan = StoredScan(
        scan = relation.toProtocolScan(),
        sampleId = relation.scan.sampleId,
        integrityWarnings = relation.scan.integrityWarnings(),
        rawJsonPath = relation.scan.rawJsonPath,
    )

    private companion object {
        val SAMPLE_ID = Regex("^[A-Za-z0-9._-]{1,64}$")
    }
}
