package com.agrinex.soil.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.agrinex.soil.R
import com.agrinex.soil.core.data.db.SampleWithScans
import com.agrinex.soil.ui.SoilViewModel
import com.agrinex.soil.ui.components.EmptyState
import com.agrinex.soil.ui.components.ScreenList
import com.agrinex.soil.util.displayDate

@Composable
fun HistoryScreen(
    viewModel: SoilViewModel,
    onOpenSample: (String) -> Unit,
    onNewSample: () -> Unit,
) {
    val samples by viewModel.samples.collectAsStateWithLifecycle()

    ScreenList(
        title = stringResource(R.string.history_title),
        actions = {
            OutlinedButton(onClick = onNewSample) {
                Text(stringResource(R.string.home_new_sample))
            }
        },
    ) {
        if (samples.isEmpty()) {
            item { EmptyState(stringResource(R.string.history_empty)) }
        } else {
            items(samples, key = { it.sample.sampleId }) { sample ->
                HistorySampleCard(
                    sample = sample,
                    onClick = { onOpenSample(sample.sample.sampleId) },
                )
            }
        }
    }
}

@Composable
private fun HistorySampleCard(sample: SampleWithScans, onClick: () -> Unit) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(3.dp),
        ) {
            Text(
                text = sample.sample.fieldId ?: sample.sample.sampleId,
                style = MaterialTheme.typography.titleSmall,
            )
            Text(
                text = sample.sample.sampleId,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
                text = displayDate(sample.sample.collectedAtUtc) + " · " +
                    stringResource(R.string.history_scan_count, sample.scans.size),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (!sample.sample.farmId.isNullOrBlank()) {
                Text(
                    text = sample.sample.farmId,
                    style = MaterialTheme.typography.bodySmall,
                )
            }
        }
    }
}
