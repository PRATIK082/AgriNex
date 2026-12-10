package com.agrinex.soil.ui.screens

import android.Manifest
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.agrinex.soil.R
import com.agrinex.soil.ui.SoilViewModel
import com.agrinex.soil.ui.components.DropdownField
import com.agrinex.soil.ui.components.MessageCard
import com.agrinex.soil.ui.components.ScreenList
import com.agrinex.soil.ui.components.SectionCard
import com.agrinex.soil.util.LocationHelper
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun NewSampleScreen(
    viewModel: SoilViewModel,
    onBack: () -> Unit,
    onSaved: (String) -> Unit,
) {
    val state by viewModel.draft.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var locationMessage by rememberSaveable { mutableStateOf<String?>(null) }

    LaunchedEffect(Unit) { viewModel.ensureDraft() }
    LaunchedEffect(state.createdSampleId) {
        val created = state.createdSampleId ?: return@LaunchedEffect
        viewModel.consumeCreatedSample()
        onSaved(created)
    }

    fun fetchFix() {
        scope.launch {
            val fix = withContext(Dispatchers.IO) { LocationHelper.lastKnown(context) }
            if (fix == null) {
                locationMessage = context.getString(R.string.sample_location_unavailable)
            } else {
                viewModel.setLocation(fix.lat, fix.lon, fix.accuracyM)
                locationMessage = fix.accuracyM?.let {
                    context.getString(R.string.sample_location_accuracy, it)
                } ?: context.getString(R.string.sample_location_captured)
            }
        }
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions(),
    ) { result ->
        if (result[Manifest.permission.ACCESS_FINE_LOCATION] == true ||
            result[Manifest.permission.ACCESS_COARSE_LOCATION] == true ||
            LocationHelper.hasPermission(context)
        ) {
            fetchFix()
        } else {
            locationMessage = context.getString(R.string.sample_location_denied)
        }
    }

    val draft = state.draft
    ScreenList(
        title = stringResource(R.string.sample_title),
        subtitle = stringResource(R.string.sample_gps_optional),
        onBack = onBack,
    ) {
        if (draft == null) {
            item { Text(stringResource(R.string.common_loading)) }
            return@ScreenList
        }
        item {
            SectionCard(title = stringResource(R.string.sample_title)) {
                OutlinedTextField(
                    value = draft.sampleId,
                    onValueChange = { value ->
                        viewModel.updateDraft { it.copy(sampleId = value) }
                    },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    label = { Text(stringResource(R.string.sample_id)) },
                    isError = state.error != null,
                )
                OutlinedTextField(
                    value = draft.collectedDate,
                    onValueChange = { value ->
                        viewModel.updateDraft { it.copy(collectedDate = value) }
                    },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    label = { Text(stringResource(R.string.sample_date)) },
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
                )
                OutlinedTextField(
                    value = draft.fieldId,
                    onValueChange = { value ->
                        viewModel.updateDraft { it.copy(fieldId = value) }
                    },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    label = { Text(stringResource(R.string.sample_field)) },
                    placeholder = { Text(stringResource(R.string.sample_field_placeholder)) },
                )
                OutlinedTextField(
                    value = draft.farmId,
                    onValueChange = { value ->
                        viewModel.updateDraft { it.copy(farmId = value) }
                    },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    label = { Text(stringResource(R.string.sample_farm)) },
                    placeholder = { Text(stringResource(R.string.sample_farm_placeholder)) },
                )
            }
        }
        item {
            SectionCard(title = stringResource(R.string.sample_method)) {
                OutlinedTextField(
                    value = draft.depthCm,
                    onValueChange = { value ->
                        viewModel.updateDraft { it.copy(depthCm = value) }
                    },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    label = { Text(stringResource(R.string.sample_depth_unit)) },
                    keyboardOptions = KeyboardOptions(
                        keyboardType = KeyboardType.Decimal,
                        imeAction = ImeAction.Next,
                    ),
                )
                val preparationOptions = listOf("air_dried", "oven_dried", "fresh", "ground", "sieved")
                val preparationLabels = mapOf(
                    "air_dried" to stringResource(R.string.prep_air_dried),
                    "oven_dried" to stringResource(R.string.prep_oven_dried),
                    "fresh" to stringResource(R.string.prep_fresh),
                    "ground" to stringResource(R.string.prep_ground),
                    "sieved" to stringResource(R.string.prep_sieved),
                )
                DropdownField(
                    label = stringResource(R.string.sample_preparation),
                    options = preparationOptions,
                    selected = draft.preparation,
                    optionLabel = { preparationLabels[it] ?: it },
                    onSelected = { value ->
                        viewModel.updateDraft { it.copy(preparation = value) }
                    },
                )
                val moistureOptions = listOf("air_dry", "fresh", "oven_dry")
                val moistureLabels = mapOf(
                    "air_dry" to stringResource(R.string.moisture_air_dry),
                    "fresh" to stringResource(R.string.moisture_fresh),
                    "oven_dry" to stringResource(R.string.moisture_oven_dry),
                )
                DropdownField(
                    label = stringResource(R.string.sample_moisture),
                    options = moistureOptions,
                    selected = draft.moistureState,
                    optionLabel = { moistureLabels[it] ?: it },
                    onSelected = { value ->
                        viewModel.updateDraft { it.copy(moistureState = value) }
                    },
                )
                OutlinedTextField(
                    value = draft.samplingMethod,
                    onValueChange = { value ->
                        viewModel.updateDraft { it.copy(samplingMethod = value) }
                    },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    label = { Text(stringResource(R.string.sample_method)) },
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
                )
            }
        }
        item {
            SectionCard(title = stringResource(R.string.sample_location)) {
                Text(
                    text = stringResource(R.string.sample_gps_optional),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    OutlinedButton(
                        onClick = {
                            locationMessage = null
                            if (LocationHelper.hasPermission(context)) {
                                fetchFix()
                            } else {
                                permissionLauncher.launch(
                                    arrayOf(
                                        Manifest.permission.ACCESS_FINE_LOCATION,
                                        Manifest.permission.ACCESS_COARSE_LOCATION,
                                    ),
                                )
                            }
                        },
                        modifier = Modifier.weight(1f),
                    ) {
                        Text(stringResource(R.string.sample_location_use))
                    }
                    OutlinedButton(
                        onClick = {
                            viewModel.clearLocation()
                            locationMessage = null
                        },
                        modifier = Modifier.weight(1f),
                    ) {
                        Text(stringResource(R.string.sample_location_clear))
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    OutlinedTextField(
                        value = draft.lat,
                        onValueChange = { value ->
                            viewModel.updateDraft { it.copy(lat = value, accuracyM = null) }
                        },
                        modifier = Modifier.weight(1f),
                        singleLine = true,
                        label = { Text(stringResource(R.string.sample_lat)) },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    )
                    OutlinedTextField(
                        value = draft.lon,
                        onValueChange = { value ->
                            viewModel.updateDraft { it.copy(lon = value, accuracyM = null) }
                        },
                        modifier = Modifier.weight(1f),
                        singleLine = true,
                        label = { Text(stringResource(R.string.sample_lon)) },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    )
                }
                locationMessage?.let {
                    Text(
                        text = it,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
        item {
            SectionCard(title = stringResource(R.string.sample_notes)) {
                OutlinedTextField(
                    value = draft.operator,
                    onValueChange = { value ->
                        viewModel.updateDraft { it.copy(operator = value) }
                    },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    label = { Text(stringResource(R.string.sample_operator)) },
                )
                OutlinedTextField(
                    value = draft.notes,
                    onValueChange = { value ->
                        viewModel.updateDraft { it.copy(notes = value) }
                    },
                    modifier = Modifier.fillMaxWidth(),
                    minLines = 3,
                    label = { Text(stringResource(R.string.sample_notes)) },
                    placeholder = { Text(stringResource(R.string.sample_notes_placeholder)) },
                )
            }
        }
        if (state.error != null) {
            item { MessageCard(text = state.error ?: "", isError = true) }
        }
        item {
            Button(
                onClick = viewModel::saveDraft,
                enabled = !state.saving,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(
                    text = if (state.saving) {
                        stringResource(R.string.common_loading)
                    } else {
                        stringResource(R.string.sample_start_scan)
                    },
                )
            }
        }
        item {
            MessageCard(
                text = stringResource(R.string.sample_required),
                tone = com.agrinex.soil.ui.components.PillTone.INFO,
            )
        }
    }
}
