package com.agrinex.soil.core.data.db

import com.agrinex.soil.core.data.ListCodec
import com.agrinex.soil.core.protocol.Capabilities
import com.agrinex.soil.core.protocol.Device
import com.agrinex.soil.core.protocol.DeviceStatus
import com.agrinex.soil.core.protocol.GeoLocation
import com.agrinex.soil.core.protocol.Illumination
import com.agrinex.soil.core.protocol.LabResult
import com.agrinex.soil.core.protocol.LedCurrents
import com.agrinex.soil.core.protocol.ParameterQc
import com.agrinex.soil.core.protocol.ParameterRecord
import com.agrinex.soil.core.protocol.ProtocolJson
import com.agrinex.soil.core.protocol.Qc
import com.agrinex.soil.core.protocol.Sample
import com.agrinex.soil.core.protocol.Scan
import com.agrinex.soil.core.protocol.ScanChannel
import com.agrinex.soil.core.protocol.ScanReferences
import com.agrinex.soil.core.protocol.SensorInfo
import com.agrinex.soil.core.protocol.Uncertainty
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.builtins.serializer

fun DeviceEntity.toProtocolDevice(): Device = Device(
    deviceId = deviceId,
    hardwareRevision = hardwareRevision,
    firmwareVersion = firmwareVersion,
    sensor = SensorInfo(
        model = sensorModel,
        channels = sensorChannels,
        wavelengthsNm = ListCodec.parseInts(wavelengthsCsv),
    ),
    capabilities = Capabilities(
        illumination = illuminationCsv.split(',')
            .filter { it.isNotBlank() }
            .mapNotNull {
                when (it.trim()) {
                    "white" -> Illumination.WHITE
                    "uv" -> Illumination.UV
                    "ir" -> Illumination.IR
                    else -> null
                }
            },
        softap = softap,
        mdns = mdns,
        maxReplicates = maxReplicates,
    ),
    calibrationRevision = calibrationRevision,
    uptimeMs = uptimeMs,
)

fun Device.toEntity(): DeviceEntity = DeviceEntity(
    deviceId = deviceId,
    hardwareRevision = hardwareRevision,
    firmwareVersion = firmwareVersion,
    sensorModel = sensor.model,
    sensorChannels = sensor.channels,
    wavelengthsCsv = ListCodec.ints(sensor.wavelengthsNm),
    illuminationCsv = capabilities.illumination.joinToString(",") {
        when (it) {
            Illumination.WHITE -> "white"
            Illumination.UV -> "uv"
            Illumination.IR -> "ir"
        }
    },
    softap = capabilities.softap,
    mdns = capabilities.mdns,
    maxReplicates = capabilities.maxReplicates,
    calibrationRevision = calibrationRevision,
    uptimeMs = uptimeMs,
)

fun SampleEntity.toProtocolSample(
    scanIds: List<String> = emptyList(),
    labResultIds: List<String> = emptyList(),
): Sample = Sample(
    sampleId = sampleId,
    farmId = farmId,
    fieldId = fieldId,
    collectedAtUtc = collectedAtUtc,
    depthCm = depthCm,
    preparation = preparation,
    moistureState = moistureState,
    location = if (lat != null && lon != null) {
        GeoLocation(lat = lat, lon = lon, accuracyM = accuracyM)
    } else {
        null
    },
    operator = operator,
    notes = notes,
    photoUris = ListCodec.parseStrings(photoUrisJson),
    scanIds = scanIds,
    labResultIds = labResultIds,
    status = status,
)

fun SampleEntity.photoUris(): List<String> = ListCodec.parseStrings(photoUrisJson)

fun LabResultEntity.toProtocolLabResult(): LabResult = LabResult(
    labResultId = labResultId,
    sampleId = sampleId,
    parameterId = parameterId,
    value = value,
    valueText = valueText,
    unit = unit,
    basis = basis,
    method = method,
    labName = labName,
    reportedAtUtc = reportedAtUtc,
    certificate = certificate,
    notes = notes,
)

fun ScanEntity.toProtocolScan(channels: List<ChannelEntity>): Scan = Scan(
    scanId = scanId,
    deviceId = deviceId,
    sequence = sequence,
    mode = mode,
    state = state,
    createdAtMonotonicMs = createdAtMonotonicMs,
    receivedAtUtc = receivedAtUtc,
    integrationMs = integrationMs,
    gain = gain,
    ledCurrentsMa = if (ledWhiteMa != null || ledUvMa != null || ledIrMa != null) {
        LedCurrents(white = ledWhiteMa ?: 0, uv = ledUvMa ?: 0, ir = ledIrMa ?: 0)
    } else {
        null
    },
    temperaturesC = ListCodec.parseDoubles(temperaturesCsv),
    replicates = replicates,
    references = referencesJson?.let { raw ->
        runCatching { ProtocolJson.decodeFromString(ScanReferences.serializer(), raw) }.getOrNull()
    },
    channels = channels.sortedBy { it.wavelengthNm }.map { it.toProtocolChannel() },
    qc = Qc(
        validChannels = qcValidChannels,
        saturatedChannels = ListCodec.parseInts(qcSaturatedCsv),
        lowSignalChannels = ListCodec.parseInts(qcLowSignalCsv),
        meanSnr = qcMeanSnr,
        whiteDeltaMin = qcWhiteDeltaMin,
        passed = qcPassed,
    ),
    firmwareVersion = firmwareVersion,
    calibrationRevision = calibrationRevision,
    rawChecksum = rawChecksum,
)

fun ChannelEntity.toProtocolChannel(): ScanChannel = ScanChannel(
    wavelengthNm = wavelengthNm,
    rawCounts = ListCodec.parseLongs(rawCountsCsv),
    calibrated = calibratedCsv?.let { ListCodec.parseDoubles(it) },
    reflectance = reflectanceCsv?.let { ListCodec.parseNullableDoubles(it) },
    validity = validity,
    snr = snr,
)

fun Scan.toEntity(
    sampleId: String?,
    rawJsonPath: String?,
    rawJsonSha256: String?,
    integrityWarnings: List<String>,
): ScanEntity = ScanEntity(
    scanId = scanId,
    sampleId = sampleId,
    deviceId = deviceId,
    sequence = sequence,
    mode = mode,
    state = state,
    createdAtMonotonicMs = createdAtMonotonicMs,
    receivedAtUtc = receivedAtUtc,
    integrationMs = integrationMs,
    gain = gain,
    ledWhiteMa = ledCurrentsMa?.white,
    ledUvMa = ledCurrentsMa?.uv,
    ledIrMa = ledCurrentsMa?.ir,
    temperaturesCsv = ListCodec.doubles(temperaturesC ?: emptyList()),
    replicates = replicates,
    referencesJson = references?.let {
        ProtocolJson.encodeToString(ScanReferences.serializer(), it)
    },
    qcValidChannels = qc.validChannels,
    qcSaturatedCsv = ListCodec.ints(qc.saturatedChannels),
    qcLowSignalCsv = ListCodec.ints(qc.lowSignalChannels),
    qcMeanSnr = qc.meanSnr,
    qcWhiteDeltaMin = qc.whiteDeltaMin,
    qcPassed = qc.passed,
    firmwareVersion = firmwareVersion,
    calibrationRevision = calibrationRevision,
    rawChecksum = rawChecksum,
    rawJsonPath = rawJsonPath,
    rawJsonSha256 = rawJsonSha256,
    integrityWarningsJson = ListCodec.strings(integrityWarnings),
)

fun Scan.toChannelEntities(): List<ChannelEntity> = channels.map { channel ->
    ChannelEntity(
        scanId = scanId,
        wavelengthNm = channel.wavelengthNm,
        rawCountsCsv = ListCodec.longs(channel.rawCounts),
        calibratedCsv = channel.calibrated?.let { ListCodec.doubles(it) },
        reflectanceCsv = channel.reflectance?.let { ListCodec.nullableDoubles(it) },
        validity = channel.validity,
        snr = channel.snr,
    )
}

fun ScanWithChannels.toProtocolScan(): Scan = scan.toProtocolScan(channels)

fun ScanEntity.integrityWarnings(): List<String> = ListCodec.parseStrings(integrityWarningsJson)

fun ParameterRecordEntity.toProtocolRecord(): ParameterRecord = ParameterRecord(
    recordId = recordId,
    sampleId = sampleId,
    parameterId = parameterId,
    displayName = displayName,
    category = category,
    state = state,
    value = value,
    valueText = valueText,
    unit = unit,
    basis = basis,
    method = method,
    evidenceClass = evidenceClass,
    uncertainty = uncertaintyJson?.let {
        runCatching { ProtocolJson.decodeFromString(Uncertainty.serializer(), it) }.getOrNull()
    },
    modelId = modelId,
    domainStatus = domainStatus,
    deviceId = deviceId,
    scanId = scanId,
    labResultId = labResultId,
    inputs = inputsJson?.let {
        runCatching {
            ProtocolJson.decodeFromString(ListSerializer(String.serializer()), it)
        }.getOrNull()
    },
    qc = qcJson?.let {
        runCatching { ProtocolJson.decodeFromString(ParameterQc.serializer(), it) }.getOrNull()
    },
    limitations = limitations,
    reason = reason,
    createdAtUtc = createdAtUtc,
)

fun ParameterRecord.toEntity(): ParameterRecordEntity = ParameterRecordEntity(
    recordId = recordId,
    sampleId = sampleId,
    scanId = scanId,
    parameterId = parameterId,
    displayName = displayName,
    category = category,
    state = state,
    value = value,
    valueText = valueText,
    unit = unit,
    basis = basis,
    method = method,
    evidenceClass = evidenceClass,
    uncertaintyJson = uncertainty?.let {
        ProtocolJson.encodeToString(Uncertainty.serializer(), it)
    },
    modelId = modelId,
    domainStatus = domainStatus,
    deviceId = deviceId,
    labResultId = labResultId,
    inputsJson = inputs?.let {
        ProtocolJson.encodeToString(ListSerializer(String.serializer()), it)
    },
    qcJson = qc?.let { ProtocolJson.encodeToString(ParameterQc.serializer(), it) },
    limitations = limitations,
    reason = reason,
    createdAtUtc = createdAtUtc,
)

fun DeviceStatus.isEmptyStatus(calibrationRevision: Int): DeviceStatus = DeviceStatus(
    state = "idle",
    fault = null,
    temperaturesC = emptyList(),
    calibrationRevision = calibrationRevision,
    wifiClients = null,
    uptimeMs = null,
)
