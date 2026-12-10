package com.agrinex.soil.core.analysis

import com.agrinex.soil.core.protocol.DomainStatus
import com.agrinex.soil.core.protocol.EvidenceClass
import com.agrinex.soil.core.protocol.LoadedModel
import com.agrinex.soil.core.protocol.ParameterQc
import com.agrinex.soil.core.protocol.ParameterRecord
import com.agrinex.soil.core.protocol.ParameterState
import com.agrinex.soil.core.protocol.ProtocolValidation
import com.agrinex.soil.core.protocol.ReferenceValidity
import com.agrinex.soil.core.protocol.Scan
import com.agrinex.soil.core.protocol.ScanState
import java.util.Locale

data class AnalysisResult(
    val records: List<ParameterRecord>,
    val modelIds: List<String>,
    val blockingReason: String?,
    val issues: List<String>,
)

class SoilAnalyzer(private val catalogue: List<ParameterDefinition> = ParameterCatalogue.parameters) {

    fun analyze(sampleId: String, scan: Scan, bundle: ModelBundle): AnalysisResult {
        val createdAt = scan.receivedAtUtc ?: "2000-01-01T00:00:00Z"
        val modelsByParameter = bundle.models.groupBy { it.manifest.target.parameterId }
        val modelIds = modelsByParameter.values.flatten().map { it.manifest.modelId }.distinct().sorted()
        val blocker = blockingReason(scan)
        val blockReason = if (blocker != null) "Analysis withheld: $blocker" else null
        val records = catalogue.map { definition ->
            val models = modelsByParameter[definition.parameterId].orEmpty()
            val model = models.firstOrNull()
            when {
                blockReason != null -> notMeasured(
                    sampleId, scan, definition, createdAt,
                    reason = blockReason,
                    modelId = model?.manifest?.modelId,
                    domainStatus = null,
                )
                model == null -> notMeasured(
                    sampleId, scan, definition, createdAt,
                    reason = noModelReason(bundle),
                    modelId = null,
                    domainStatus = null,
                )
                else -> estimateOrAbstain(sampleId, scan, definition, model, createdAt)
            }
        }
        return AnalysisResult(
            records = records,
            modelIds = modelIds,
            blockingReason = blocker,
            issues = bundle.issues,
        )
    }

    private fun estimateOrAbstain(
        sampleId: String,
        scan: Scan,
        definition: ParameterDefinition,
        model: LoadedModel,
        createdAt: String,
    ): ParameterRecord {
        val manifest = model.manifest
        val preprocessing = SpectrumPreprocessing.apply(scan, manifest.preprocessing)
        if (preprocessing is PreprocessResult.Failure) {
            return notMeasured(
                sampleId, scan, definition, createdAt,
                reason = preprocessing.reason,
                modelId = manifest.modelId,
                domainStatus = DomainStatus.UNKNOWN,
            )
        }
        val processed = preprocessing as PreprocessResult.Success
        val domain = ApplicabilityDomain.check(manifest.domain, model.coefficients.domain, processed.values)
        when (domain) {
            is DomainResult.OutOfDomain -> return notMeasured(
                sampleId, scan, definition, createdAt,
                reason = "Outside model domain: score ${fmt(domain.distance)} exceeds threshold ${fmt(domain.threshold)}.",
                modelId = manifest.modelId,
                domainStatus = DomainStatus.OUT_OF_DOMAIN,
            )
            is DomainResult.Unknown -> return notMeasured(
                sampleId, scan, definition, createdAt,
                reason = "Domain check unavailable: ${domain.reason}",
                modelId = manifest.modelId,
                domainStatus = DomainStatus.UNKNOWN,
            )
            is DomainResult.InDomain -> Unit
        }
        val prediction = PlsrInference.predict(
            processed.values,
            model.coefficients.coefficients,
            model.coefficients.intercept,
        ) ?: return notMeasured(
            sampleId, scan, definition, createdAt,
            reason = "PLSR inference failed: feature and coefficient dimensions do not match.",
            modelId = manifest.modelId,
            domainStatus = DomainStatus.UNKNOWN,
        )
        val validRange = model.coefficients.validRange
        if (validRange != null && (prediction < validRange.low || prediction > validRange.high)) {
            return notMeasured(
                sampleId, scan, definition, createdAt,
                reason = "Estimate ${fmt(prediction)} lies outside the model's published valid range " +
                    "${fmt(validRange.low)} to ${fmt(validRange.high)}; it was not reported.",
                modelId = manifest.modelId,
                domainStatus = DomainStatus.IN_DOMAIN,
            )
        }
        val uncertainty = UncertaintyMath.fromMetrics(prediction, manifest.metrics)
            ?: return notMeasured(
                sampleId, scan, definition, createdAt,
                reason = "Manifest uncertainty metrics are unusable; no estimate is reported.",
                modelId = manifest.modelId,
                domainStatus = DomainStatus.IN_DOMAIN,
            )
        val limitations = buildList {
            addAll(manifest.limitations)
            add(definition.defaultLimitation)
            add("Estimated – not a lab result.")
        }.distinct().joinToString(" ")

        return ParameterRecord(
            recordId = recordId(scan, definition.parameterId),
            sampleId = sampleId,
            parameterId = definition.parameterId,
            displayName = definition.displayName,
            category = definition.category,
            state = ParameterState.ESTIMATED,
            value = prediction,
            valueText = null,
            unit = manifest.target.unit,
            basis = manifest.target.basis,
            method = "Vis–NIR 18-band PLSR (${manifest.modelId}, v${manifest.modelVersion})",
            evidenceClass = EvidenceClass.ESTIMATED,
            uncertainty = uncertainty,
            modelId = manifest.modelId,
            domainStatus = DomainStatus.IN_DOMAIN,
            deviceId = scan.deviceId,
            scanId = scan.scanId,
            labResultId = null,
            inputs = null,
            qc = ParameterQc(scan.scanId, scan.qc.validChannels, scan.qc.passed),
            limitations = limitations,
            reason = null,
            createdAtUtc = createdAt,
        )
    }

    private fun notMeasured(
        sampleId: String,
        scan: Scan,
        definition: ParameterDefinition,
        createdAt: String,
        reason: String,
        modelId: String?,
        domainStatus: DomainStatus?,
    ): ParameterRecord = ParameterRecord(
        recordId = recordId(scan, definition.parameterId),
        sampleId = sampleId,
        parameterId = definition.parameterId,
        displayName = definition.displayName,
        category = definition.category,
        state = ParameterState.NOT_MEASURED,
        value = null,
        valueText = null,
        unit = definition.unit,
        basis = definition.basis,
        method = if (modelId == null) {
            definition.requiredMethod
        } else {
            "${definition.requiredMethod}; spectral model $modelId abstained"
        },
        evidenceClass = EvidenceClass.NOT_MEASURED,
        uncertainty = null,
        modelId = modelId,
        domainStatus = domainStatus,
        deviceId = scan.deviceId,
        scanId = scan.scanId,
        labResultId = null,
        inputs = null,
        qc = ParameterQc(scan.scanId, scan.qc.validChannels, scan.qc.passed),
        limitations = definition.defaultLimitation,
        reason = reason,
        createdAtUtc = createdAt,
    )

    private fun blockingReason(scan: Scan): String? {
        if (scan.state != ScanState.COMPLETE) return "scan state is ${scan.state}, not complete."
        val structural = ProtocolValidation.scanProblems(scan)
        if (structural.isNotEmpty()) return structural.joinToString("; ")
        if (!scan.qc.passed) {
            return "QC failed (valid channels ${scan.qc.validChannels} of 18)."
        }
        val dark = scan.references?.dark
        val white = scan.references?.white
        if (dark == null || dark.validity != ReferenceValidity.VALID) {
            return "the dark reference is missing or invalid."
        }
        if (white == null || white.validity != ReferenceValidity.VALID) {
            return "the white reference is missing or invalid."
        }
        val invalid = scan.channels.filter { it.validity != com.agrinex.soil.core.protocol.ChannelValidity.VALID }
        if (invalid.isNotEmpty()) {
            return "channels ${invalid.joinToString(", ") { "${it.wavelengthNm} nm" }} are not valid."
        }
        return null
    }

    private fun noModelReason(bundle: ModelBundle): String {
        val base = "No validated 18-band model is installed for this parameter."
        if (bundle.models.isEmpty() && bundle.issues.isNotEmpty()) {
            return "$base Model loading issues: ${bundle.issues.joinToString(" | ")}"
        }
        return base
    }

    private fun recordId(scan: Scan, parameterId: String): String = "pr-${scan.scanId}-$parameterId"

    private fun fmt(value: Double): String = String.format(Locale.ROOT, "%.3f", value)
}
