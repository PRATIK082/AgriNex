package com.agrinex.soil.ui.screens

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.Button
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.agrinex.soil.core.analysis.MatrixFingerprint
import com.agrinex.soil.core.protocol.Illumination
import com.agrinex.soil.report.MatrixReportGenerator
import com.agrinex.soil.util.shareFile
import kotlinx.coroutines.launch
import com.agrinex.soil.ui.BatchSampleResult
import com.agrinex.soil.ui.SoilViewModel
import com.agrinex.soil.ui.components.DropdownField
import com.agrinex.soil.ui.components.EmptyState
import com.agrinex.soil.ui.components.KeyValue
import com.agrinex.soil.ui.components.MessageCard
import com.agrinex.soil.ui.components.ScreenList
import com.agrinex.soil.ui.components.SectionCard
import com.agrinex.soil.ui.components.StatusPill
import com.agrinex.soil.ui.components.PillTone

@Composable
fun BatchScreen(
    viewModel: SoilViewModel,
    onBack: () -> Unit,
    onOpenSample: (String) -> Unit,
) {
    val state by viewModel.batch.collectAsStateWithLifecycle()
    var prefix by remember { mutableStateOf("BATCH") }
    var count by remember { mutableStateOf(10) }

    ScreenList(
        title = "Batch capture",
        subtitle = "10-15 samples x 8 LED states",
        onBack = onBack,
    ) {
        item {
            SectionCard(title = "New batch") {
                OutlinedTextField(
                    value = prefix,
                    onValueChange = { prefix = it.take(24) },
                    label = { Text("Sample prefix") },
                    singleLine = true,
                    enabled = !state.running,
                    modifier = Modifier.fillMaxWidth(),
                )
                DropdownField(
                    label = "Samples",
                    options = (10..15).toList(),
                    selected = count,
                    optionLabel = { it.toString() },
                    onSelected = { count = it },
                )
                Text(
                    "Each sample captures ambient, UV, white, IR and three " +
                        "combinations. A state is stored only when the device " +
                        "reports a complete scan.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Button(
                    onClick = { viewModel.startBatch(prefix, count) },
                    enabled = !state.running,
                    modifier = Modifier.fillMaxWidth(),
                ) { Text("Start batch") }
                if (state.running) {
                    OutlinedButton(
                        onClick = { viewModel.cancelBatch() },
                        modifier = Modifier.fillMaxWidth(),
                    ) { Text("Cancel batch") }
                }
            }
        }

        if (state.running || state.finished) {
            item {
                SectionCard(title = "Progress") {
                    val done = state.completedSamples.coerceAtLeast(0)
                    val total = state.totalSamples.coerceAtLeast(1)
                    LinearProgressIndicator(
                        progress = { (done.toFloat() / total).coerceIn(0f, 1f) },
                        modifier = Modifier.fillMaxWidth(),
                    )
                    KeyValue("Samples", "$done / ${state.totalSamples}")
                    state.currentSample?.let { KeyValue("Current sample", it) }
                    state.currentIllumination?.let {
                        KeyValue("Current state", illuminationLabel(it))
                    }
                    if (state.finished) {
                        StatusPill("Batch finished", PillTone.GOOD)
                    }
                }
            }
        }

        state.error?.let { message ->
            item { MessageCard(message, isError = true) }
        }

        if (state.results.isEmpty() && !state.running) {
            item {
                EmptyState(
                    "No batch results yet. Collect 10-15 samples to build " +
                        "the 18 x 8 optical fingerprint.",
                )
            }
        }

        items(state.results, key = { it.sampleId }) { result ->
            BatchResultCard(result, onOpenSample)
        }
    }
}

@Composable
private fun BatchResultCard(
    result: BatchSampleResult,
    onOpenSample: (String) -> Unit,
) {
    SectionCard(title = result.sampleId) {
        val fingerprint = result.fingerprint
        val context = LocalContext.current
        val scope = rememberCoroutineScope()
        var exportError by remember { mutableStateOf<String?>(null) }
        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.fillMaxWidth(),
        ) {
            StatusPill(
                if (fingerprint.isComplete()) "8 states" else "Incomplete",
                if (fingerprint.isComplete()) PillTone.GOOD else PillTone.WARN,
            )
            StatusPill("${fingerprint.features.count { it.value != null }} derived", PillTone.INFO)
        }
        fingerprint.warnings.take(3).forEach { MessageCard(it, tone = PillTone.WARN) }
        MatrixTable(fingerprint)
        exportError?.let { MessageCard(it, tone = PillTone.BAD) }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            TextButton(onClick = {
                scope.launch {
                    val file = MatrixReportGenerator.generate(context, fingerprint).getOrElse {
                        exportError = it.message ?: "Matrix report export failed"
                        return@launch
                    }
                    shareFile(context, file, "application/pdf", "Share matrix report").onFailure {
                        exportError = it.message ?: "Sharing failed"
                    }
                }
            }) {
                Text("Export PDF")
            }
            TextButton(onClick = { onOpenSample(result.sampleId) }) {
                Text("Open sample")
            }
        }
    }
}

@Composable
private fun MatrixTable(fingerprint: MatrixFingerprint) {
    val scroll = rememberScrollState()
    Column(modifier = Modifier.horizontalScroll(scroll)) {
        Row {
            Text(
                "nm",
                fontSize = 10.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.width(44.dp),
            )
            MatrixFingerprint.ILLUMINATION_ORDER.forEach { illumination ->
                Text(
                    illuminationLabel(illumination),
                    fontSize = 9.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.width(52.dp).padding(start = 2.dp),
                )
            }
        }
        MatrixFingerprint.WAVELENGTHS_NM.forEach { wavelength ->
            Row {
                Text(
                    wavelength.toString(),
                    fontSize = 10.sp,
                    fontFamily = FontFamily.Monospace,
                    modifier = Modifier.width(44.dp),
                )
                MatrixFingerprint.ILLUMINATION_ORDER.forEach { illumination ->
                    val cell = fingerprint.cells[illumination]?.get(wavelength)
                    Text(
                        cell?.meanRawCounts?.let { "%.0f".format(it) } ?: "-",
                        fontSize = 9.sp,
                        fontFamily = FontFamily.Monospace,
                        modifier = Modifier.width(52.dp).padding(start = 2.dp),
                    )
                }
            }
        }
    }
}

private fun illuminationLabel(illumination: Illumination): String = when (illumination) {
    Illumination.AMBIENT -> "Amb"
    Illumination.UV -> "UV"
    Illumination.WHITE -> "White"
    Illumination.IR -> "IR"
    Illumination.UV_WHITE -> "UV+W"
    Illumination.UV_IR -> "UV+IR"
    Illumination.WHITE_IR -> "W+IR"
    Illumination.ALL -> "All"
}
