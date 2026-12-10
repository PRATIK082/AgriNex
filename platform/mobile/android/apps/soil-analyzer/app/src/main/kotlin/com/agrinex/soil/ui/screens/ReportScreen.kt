package com.agrinex.soil.ui.screens

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Button
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.agrinex.soil.R
import com.agrinex.soil.ui.SoilViewModel
import com.agrinex.soil.ui.components.MessageCard
import com.agrinex.soil.ui.components.PillTone
import com.agrinex.soil.ui.components.ScreenList
import com.agrinex.soil.ui.components.SectionCard
import com.agrinex.soil.util.shareFile

@Composable
fun ReportScreen(
    viewModel: SoilViewModel,
    sampleId: String,
    onBack: () -> Unit,
) {
    val sampleFlow = remember(sampleId) { viewModel.sampleFlow(sampleId) }
    val recordsFlow = remember(sampleId) { viewModel.recordsFlow(sampleId) }
    val sample by sampleFlow.collectAsStateWithLifecycle(initialValue = null)
    val records by recordsFlow.collectAsStateWithLifecycle(initialValue = emptyList())
    val report by viewModel.report.collectAsStateWithLifecycle()
    val context = LocalContext.current
    var shareError by rememberSaveable(sampleId) { mutableStateOf<String?>(null) }

    LaunchedEffect(sampleId) { viewModel.prepareReport(sampleId) }

    ScreenList(
        title = stringResource(R.string.report_title),
        subtitle = sample?.sample?.fieldId ?: sampleId,
        onBack = onBack,
    ) {
        item {
            SectionCard(title = stringResource(R.string.report_generate)) {
                Text(
                    text = stringResource(R.string.report_generate_hint),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    text = stringResource(R.string.report_evidence_statement),
                    style = MaterialTheme.typography.bodySmall,
                )
                Text(
                    text = stringResource(R.string.report_deterministic_note),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (records.isEmpty()) {
                    MessageCard(
                        text = stringResource(R.string.report_no_analysis),
                        tone = PillTone.WARN,
                    )
                }
                Button(
                    onClick = { viewModel.generateReport(sampleId) },
                    enabled = records.isNotEmpty() && !report.generating,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(stringResource(R.string.report_generate))
                }
                if (report.generating) {
                    LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                }
                report.error?.takeIf { report.sampleId == sampleId }?.let {
                    MessageCard(text = it, isError = true)
                }
            }
        }
        val file = report.file?.takeIf { report.sampleId == sampleId }
        if (file != null) {
            item {
                SectionCard(title = stringResource(R.string.report_generated)) {
                    Text(
                        text = context.getString(R.string.report_file_saved, file.absolutePath),
                        style = MaterialTheme.typography.bodySmall,
                    )
                    Text(
                        text = file.name,
                        fontFamily = FontFamily.Monospace,
                        style = MaterialTheme.typography.bodySmall,
                    )
                    Button(
                        onClick = {
                            shareError = shareFile(
                                context = context,
                                file = file,
                                mimeType = "application/pdf",
                                chooserTitle = context.getString(R.string.report_share_title),
                            ).exceptionOrNull()?.message
                        },
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(stringResource(R.string.report_share))
                    }
                }
            }
        }
        shareError?.let { error ->
            item { MessageCard(text = error, isError = true) }
        }
        item {
            MessageCard(
                text = stringResource(R.string.analysis_disclaimer),
                tone = PillTone.WARN,
            )
        }
    }
}
