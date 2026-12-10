package com.agrinex.soil.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.agrinex.soil.R
import com.agrinex.soil.core.protocol.ParameterRecord
import com.agrinex.soil.ui.SoilViewModel
import com.agrinex.soil.ui.components.DomainPill
import com.agrinex.soil.ui.components.EmptyState
import com.agrinex.soil.ui.components.EvidencePill
import com.agrinex.soil.ui.components.KeyValue
import com.agrinex.soil.ui.components.MessageCard
import com.agrinex.soil.ui.components.PillTone
import com.agrinex.soil.ui.components.ScreenList
import com.agrinex.soil.ui.components.SectionCard
import com.agrinex.soil.util.CategorySection
import com.agrinex.soil.util.categorySectionRes
import com.agrinex.soil.util.formatNumber
import com.agrinex.soil.util.sectionFor

@Composable
fun AnalysisScreen(
    viewModel: SoilViewModel,
    sampleId: String,
    onBack: () -> Unit,
    onOpenReport: () -> Unit,
) {
    val sampleFlow = remember(sampleId) { viewModel.sampleFlow(sampleId) }
    val recordsFlow = remember(sampleId) { viewModel.recordsFlow(sampleId) }
    val sample by sampleFlow.collectAsStateWithLifecycle(initialValue = null)
    val records by recordsFlow.collectAsStateWithLifecycle(initialValue = emptyList())
    val analysis by viewModel.analysis.collectAsStateWithLifecycle()
    val modelStatus by viewModel.modelStatus.collectAsStateWithLifecycle()

    LaunchedEffect(sampleId) { viewModel.prepareAnalysis(sampleId) }

    val grouped = remember(records) {
        records.groupBy { sectionFor(it.category) }
    }
    val sections = listOf(
        CategorySection.CHEMICAL,
        CategorySection.PHYSICAL,
        CategorySection.BIOLOGICAL,
        CategorySection.OTHER,
    )

    ScreenList(
        title = stringResource(R.string.analysis_title),
        subtitle = sample?.sample?.fieldId ?: sampleId,
        onBack = onBack,
        actions = {
            OutlinedButton(
                onClick = onOpenReport,
                enabled = records.isNotEmpty() && !analysis.running,
            ) {
                Text(stringResource(R.string.action_view_report))
            }
        },
    ) {
        item {
            SectionCard {
                Text(
                    text = stringResource(R.string.analysis_run_hint),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Button(
                    onClick = { viewModel.runAnalysis(sampleId) },
                    enabled = !analysis.running,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(stringResource(R.string.analysis_run))
                }
                if (analysis.running) {
                    LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                    Text(
                        text = stringResource(R.string.analysis_running),
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
                analysis.error?.let { MessageCard(text = it, isError = true) }
                if (analysis.completed) {
                    MessageCard(
                        text = stringResource(R.string.analysis_completed),
                        tone = PillTone.GOOD,
                    )
                }
                analysis.blockingReason?.let {
                    MessageCard(
                        text = stringResource(R.string.analysis_blocking_reason) + ": " + it,
                        tone = PillTone.WARN,
                    )
                }
            }
        }
        item {
            SectionCard(title = stringResource(R.string.analysis_model_catalogue)) {
                if (!modelStatus.loaded) {
                    Text(stringResource(R.string.common_loading))
                } else if (modelStatus.models.isEmpty()) {
                    Text(stringResource(R.string.analysis_no_models_installed))
                } else {
                    modelStatus.models.forEach { model ->
                        KeyValue(
                            label = model.modelId,
                            value = "v${model.version} · ${model.parameterId}",
                        )
                    }
                }
                if (modelStatus.demoInstalled) {
                    MessageCard(
                        text = stringResource(R.string.analysis_demo_warning),
                        tone = PillTone.WARN,
                    )
                }
                modelStatus.issues.forEach { issue ->
                    MessageCard(text = issue, isError = true)
                }
                analysis.issues.forEach { issue ->
                    MessageCard(text = issue, isError = true)
                }
            }
        }
        if (records.isEmpty()) {
            item { EmptyState(stringResource(R.string.analysis_records_empty)) }
        } else {
            sections.forEach { section ->
                val sectionRecords = grouped[section].orEmpty()
                if (sectionRecords.isNotEmpty()) {
                    item {
                        Text(
                            text = stringResource(categorySectionRes(section)),
                            style = MaterialTheme.typography.titleMedium,
                        )
                    }
                    items(sectionRecords, key = { it.recordId }) { record ->
                        ParameterRecordCard(record)
                    }
                }
            }
        }
        item {
            MessageCard(
                text = stringResource(R.string.analysis_disclaimer),
                tone = PillTone.INFO,
            )
        }
    }
}

@Composable
private fun ParameterRecordCard(record: ParameterRecord) {
    var expanded by remember(record.recordId) { mutableStateOf(false) }
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(5.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    text = record.displayName ?: record.parameterId,
                    style = MaterialTheme.typography.titleSmall,
                    modifier = Modifier.weight(1f),
                )
                EvidencePill(record.evidenceClass)
            }
            if (record.value != null) {
                Text(
                    text = formatNumber(record.value, 3) +
                        (record.unit?.let { " $it" } ?: ""),
                    style = MaterialTheme.typography.headlineSmall,
                )
                if (!record.basis.isNullOrBlank()) {
                    Text(
                        text = stringResource(R.string.analysis_basis) + ": " + record.basis,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                val uncertainty = record.uncertainty
                if (uncertainty != null && uncertainty.low != null && uncertainty.high != null) {
                    Text(
                        text = stringResource(
                            R.string.analysis_uncertainty_interval,
                            formatNumber(uncertainty.low, 3),
                            formatNumber(uncertainty.high, 3),
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                } else if (uncertainty?.sd != null) {
                    Text(
                        text = stringResource(
                            R.string.analysis_sd_value,
                            formatNumber(uncertainty.sd, 3),
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            } else {
                Text(
                    text = stringResource(R.string.analysis_not_measured),
                    style = MaterialTheme.typography.titleMedium,
                )
                record.valueText?.let { text ->
                    Text(text = text, style = MaterialTheme.typography.bodyMedium)
                }
                record.reason?.let { reason ->
                    Text(
                        text = stringResource(R.string.analysis_not_measured_reason, reason),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                DomainPill(record.domainStatus)
                if (record.domainStatus != null) {
                    Text(
                        text = stringResource(R.string.analysis_domain),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            record.modelId?.let { modelId ->
                KeyValue(stringResource(R.string.analysis_model), modelId)
            }
            Text(
                text = stringResource(R.string.analysis_method) + ": " + record.method,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (!record.limitations.isNullOrBlank()) {
                TextButton(onClick = { expanded = !expanded }) {
                    Text(stringResource(R.string.analysis_limitations))
                }
                if (expanded) {
                    Text(
                        text = record.limitations ?: "",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}
