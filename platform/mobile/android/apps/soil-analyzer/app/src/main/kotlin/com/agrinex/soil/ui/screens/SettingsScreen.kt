package com.agrinex.soil.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.agrinex.soil.BuildConfig
import com.agrinex.soil.R
import com.agrinex.soil.ui.SoilViewModel
import com.agrinex.soil.ui.components.KeyValue
import com.agrinex.soil.ui.components.MessageCard
import com.agrinex.soil.ui.components.PillTone
import com.agrinex.soil.ui.components.ScreenList
import com.agrinex.soil.ui.components.SectionCard

@Composable
fun SettingsScreen(viewModel: SoilViewModel) {
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    var address by rememberSaveable(settings.baseUrl) { mutableStateOf(settings.baseUrl) }

    ScreenList(
        title = stringResource(R.string.settings_title),
        subtitle = stringResource(R.string.settings_no_telemetry),
    ) {
        item {
            SectionCard(title = stringResource(R.string.settings_language)) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(
                        selected = settings.language == "en",
                        onClick = { viewModel.setLanguage("en") },
                        label = { Text(stringResource(R.string.settings_language_en)) },
                    )
                    FilterChip(
                        selected = settings.language == "hi",
                        onClick = { viewModel.setLanguage("hi") },
                        label = { Text(stringResource(R.string.settings_language_hi)) },
                    )
                }
                Text(
                    text = stringResource(R.string.settings_language_note),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        item {
            SectionCard(title = stringResource(R.string.settings_device_address)) {
                OutlinedTextField(
                    value = address,
                    onValueChange = { address = it },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    label = { Text(stringResource(R.string.settings_device_address_hint)) },
                    keyboardOptions = KeyboardOptions(
                        keyboardType = KeyboardType.Uri,
                        imeAction = ImeAction.Done,
                    ),
                )
                Button(
                    onClick = { viewModel.connect(address) },
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(stringResource(R.string.action_save_and_connect))
                }
                Text(
                    text = stringResource(R.string.device_connect_hint),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        item {
            SectionCard(title = stringResource(R.string.settings_privacy)) {
                Text(
                    text = stringResource(R.string.settings_privacy_text),
                    style = MaterialTheme.typography.bodySmall,
                )
                Text(
                    text = stringResource(R.string.settings_evidence_policy),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                MessageCard(
                    text = stringResource(R.string.conn_unauthenticated_note),
                    tone = PillTone.WARN,
                )
            }
        }
        item {
            SectionCard(title = stringResource(R.string.settings_about)) {
                KeyValue(stringResource(R.string.settings_protocol), "AGX1 v1")
                KeyValue(stringResource(R.string.device_sensor), "AS7265x · 18 bands · 410–940 nm")
                KeyValue(stringResource(R.string.settings_about), BuildConfig.VERSION_NAME)
                Text(
                    text = stringResource(R.string.settings_about_text),
                    style = MaterialTheme.typography.bodySmall,
                )
            }
        }
    }
}
