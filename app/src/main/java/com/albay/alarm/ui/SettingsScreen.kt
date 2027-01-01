package com.albay.alarm.ui

import android.Manifest
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.LocationCity
import androidx.compose.material.icons.filled.MyLocation
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CenterAlignedTopAppBar
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.albay.alarm.R
import com.albay.alarm.data.AppThemeMode
import com.albay.alarm.data.AsrSchool
import com.albay.alarm.data.CityPreset
import com.albay.alarm.data.CityPresets
import com.albay.alarm.data.Prayer
import com.albay.alarm.data.PrayerMethod

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(viewModel: PrayerViewModel, onBack: () -> Unit) {
    val state by viewModel.state.collectAsState()
    val context = LocalContext.current
    val themeMode by viewModel.themeMode.collectAsState()

    var city by rememberSaveable { mutableStateOf("") }
    var country by rememberSaveable { mutableStateOf("") }
    var userEdited by rememberSaveable { mutableStateOf(false) }
    var showManualInput by rememberSaveable { mutableStateOf(false) }
    var advancedExpanded by rememberSaveable { mutableStateOf(false) }
    var showCityPicker by remember { mutableStateOf(false) }
    var showMethodPicker by remember { mutableStateOf(false) }

    val arrowRotation by animateFloatAsState(
        targetValue = if (advancedExpanded) 180f else 0f,
        label = "advancedArrowRotation",
    )

    LaunchedEffect(state.ready, state.location) {
        if (!state.ready || userEdited) return@LaunchedEffect
        val loc = state.location
        if (loc != null && !loc.isGps) {
            city = loc.city.orEmpty()
            country = loc.country.orEmpty()
        }
    }

    val noLocationMsg = stringResource(R.string.error_gps)
    val findByGps = {
        fetchCurrentLocation(context) { coords ->
            if (coords != null) viewModel.setGps(coords.first, coords.second)
            else viewModel.reportError(noLocationMsg)
        }
    }
    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) findByGps() else viewModel.reportError(noLocationMsg)
    }

    Scaffold(
        topBar = {
            CenterAlignedTopAppBar(
                title = { Text(stringResource(R.string.settings)) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.back))
                    }
                },
            )
        },
    ) { padding ->
        Column(
            Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            // KONUM KARTI
            Card(Modifier.fillMaxWidth()) {
                Column(
                    Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Text(stringResource(R.string.location), style = MaterialTheme.typography.titleMedium)
                    Text(
                        state.location?.let {
                            if (it.isGps) {
                                stringResource(R.string.location_gps, "%.3f".format(it.lat), "%.3f".format(it.lon))
                            } else {
                                it.formattedLabel()
                            }
                        } ?: stringResource(R.string.location_none),
                        style = MaterialTheme.typography.bodyLarge,
                    )

                    Button(
                        onClick = { showCityPicker = true },
                        enabled = !state.loading,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Icon(Icons.Default.LocationCity, contentDescription = null, Modifier.padding(end = 8.dp))
                        Text(stringResource(R.string.pick_city_from_list))
                    }

                    OutlinedButton(
                        onClick = {
                            if (hasLocationPermission(context)) findByGps()
                            else permissionLauncher.launch(Manifest.permission.ACCESS_COARSE_LOCATION)
                        },
                        enabled = !state.loading,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Icon(Icons.Default.MyLocation, contentDescription = null, Modifier.padding(end = 8.dp))
                        Text(stringResource(R.string.find_by_gps))
                    }

                    TextButton(
                        onClick = { showManualInput = !showManualInput },
                        modifier = Modifier.align(Alignment.Start),
                    ) {
                        Icon(Icons.Default.Edit, contentDescription = null, Modifier.padding(end = 6.dp).size(18.dp))
                        Text(stringResource(R.string.manual_location_toggle))
                    }

                    AnimatedVisibility(visible = showManualInput) {
                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            OutlinedTextField(
                                value = city,
                                onValueChange = { city = it; userEdited = true; viewModel.clearError() },
                                label = { Text(stringResource(R.string.city)) },
                                placeholder = { Text(stringResource(R.string.city_hint)) },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth(),
                            )
                            OutlinedTextField(
                                value = country,
                                onValueChange = { country = it; userEdited = true; viewModel.clearError() },
                                label = { Text(stringResource(R.string.country)) },
                                placeholder = { Text(stringResource(R.string.country_hint)) },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth(),
                            )
                            Button(
                                onClick = { viewModel.setCity(city, country) },
                                enabled = !state.loading,
                                modifier = Modifier.fillMaxWidth(),
                            ) { Text(stringResource(R.string.use_city)) }
                        }
                    }
                }
            }

            // VAKİT HESAPLAMA (MUVAKKİT & GELİŞMİŞ)
            Card(Modifier.fillMaxWidth()) {
                Column(
                    Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Text(stringResource(R.string.calculation_settings), style = MaterialTheme.typography.titleMedium)

                    Text(
                        stringResource(R.string.calculation_method),
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    OutlinedCard(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable(enabled = !state.loading) { showMethodPicker = true },
                    ) {
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Text(
                                stringResource(
                                    if (state.methodConfigured) state.config.method.nameRes()
                                    else R.string.authority_not_selected
                                ),
                                style = MaterialTheme.typography.bodyLarge,
                                color = if (state.methodConfigured) {
                                    MaterialTheme.colorScheme.onSurface
                                } else {
                                    MaterialTheme.colorScheme.primary
                                },
                                modifier = Modifier.weight(1f),
                            )
                            Icon(Icons.Default.KeyboardArrowDown, contentDescription = null)
                        }
                    }

                    HorizontalDivider()

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { advancedExpanded = !advancedExpanded }
                            .padding(vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text(
                            stringResource(R.string.advanced_prayer_settings),
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Icon(
                            Icons.Default.KeyboardArrowDown,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.rotate(arrowRotation),
                        )
                    }

                    AnimatedVisibility(visible = advancedExpanded) {
                        Column(
                            modifier = Modifier.padding(top = 4.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Text(
                                stringResource(R.string.asr_school),
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            val schools = AsrSchool.entries
                            SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                                schools.forEachIndexed { index, school ->
                                    SegmentedButton(
                                        selected = state.config.school == school,
                                        onClick = { viewModel.setSchool(school) },
                                        enabled = !state.loading,
                                        shape = SegmentedButtonDefaults.itemShape(index, schools.size),
                                    ) {
                                        Text(stringResource(school.nameRes()))
                                    }
                                }
                            }
                        }
                    }
                }
            }

            if (state.loading) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    CircularProgressIndicator(Modifier.size(24.dp), strokeWidth = 3.dp)
                    Text(stringResource(R.string.loading_times))
                }
            }
            state.error?.let {
                Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium)
            }

            // BUGÜNÜN VAKİTLERİ
            state.times?.let { times ->
                Text(stringResource(R.string.todays_times), style = MaterialTheme.typography.titleMedium)
                Card(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Prayer.entries.forEach { p ->
                            val value = times.of(p)
                            if (value.isNotBlank()) {
                                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                    Text(prayerName(p), style = MaterialTheme.typography.bodyLarge)
                                    Text(value, style = MaterialTheme.typography.bodyLarge)
                                }
                            }
                        }
                    }
                }
            }

            // GÖRÜNÜM
            Card(Modifier.fillMaxWidth()) {
                Column(
                    Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Text(stringResource(R.string.appearance_section), style = MaterialTheme.typography.titleMedium)
                    Text(
                        stringResource(R.string.theme_label),
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    val modes = AppThemeMode.entries
                    SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                        modes.forEachIndexed { index, mode ->
                            SegmentedButton(
                                selected = themeMode == mode,
                                onClick = { viewModel.setThemeMode(mode) },
                                shape = SegmentedButtonDefaults.itemShape(index, modes.size),
                            ) {
                                Text(
                                    stringResource(
                                        when (mode) {
                                            AppThemeMode.SYSTEM -> R.string.theme_system
                                            AppThemeMode.LIGHT -> R.string.theme_light
                                            AppThemeMode.DARK -> R.string.theme_dark
                                        }
                                    ),
                                    maxLines = 1,
                                    softWrap = false,
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    if (showCityPicker) {
        CityPickerDialog(
            onSelect = { preset ->
                city = preset.apiCity
                country = preset.apiCountry
                userEdited = false
                showCityPicker = false
                viewModel.setCityPreset(preset)
            },
            onDismiss = { showCityPicker = false },
        )
    }

    if (showMethodPicker) {
        MethodPickerDialog(
            selected = if (state.methodConfigured) state.config.method else null,
            onSelect = { method ->
                showMethodPicker = false
                viewModel.setMethod(method)
            },
            onDismiss = { showMethodPicker = false },
        )
    }
}

@Composable
private fun CityPickerDialog(
    onSelect: (CityPreset) -> Unit,
    onDismiss: () -> Unit,
) {
    var query by remember { mutableStateOf("") }
    val filtered = remember(query) { CityPresets.search(query) }
    val turkeyCities = remember(filtered) { filtered.filter { it.isTurkey } }
    val worldCities = remember(filtered) { filtered.filter { !it.isTurkey } }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.city_picker_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    placeholder = { Text(stringResource(R.string.search_city_hint)) },
                    leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                    trailingIcon = {
                        if (query.isNotEmpty()) {
                            IconButton(onClick = { query = "" }) {
                                Icon(Icons.Default.Clear, contentDescription = stringResource(R.string.clear))
                            }
                        }
                    },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                if (filtered.isEmpty()) {
                    Text(
                        stringResource(R.string.city_picker_empty),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(vertical = 16.dp),
                    )
                } else {
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 360.dp),
                    ) {
                        if (turkeyCities.isNotEmpty()) {
                            item(key = "header_tr") {
                                Text(
                                    stringResource(R.string.cities_turkey),
                                    style = MaterialTheme.typography.labelLarge,
                                    color = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.padding(vertical = 8.dp),
                                )
                            }
                            items(turkeyCities, key = { "tr_${it.apiCity}" }) { preset ->
                                CityRow(preset = preset, onClick = { onSelect(preset) })
                            }
                        }
                        if (worldCities.isNotEmpty()) {
                            item(key = "header_world") {
                                Text(
                                    stringResource(R.string.cities_world),
                                    style = MaterialTheme.typography.labelLarge,
                                    color = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.padding(top = 12.dp, bottom = 8.dp),
                                )
                            }
                            items(worldCities, key = { "w_${it.apiCity}_${it.apiCountry}" }) { preset ->
                                CityRow(preset = preset, onClick = { onSelect(preset) })
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) }
        },
    )
}

@Composable
private fun CityRow(preset: CityPreset, onClick: () -> Unit) {
    Column(
        Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick),
    ) {
        Row(
            Modifier
                .fillMaxWidth()
                .padding(vertical = 12.dp, horizontal = 4.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(preset.displayCity, style = MaterialTheme.typography.bodyLarge)
            Text(
                preset.displayCountry,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        HorizontalDivider()
    }
}

@Composable
internal fun MethodPickerDialog(
    selected: PrayerMethod?,
    onSelect: (PrayerMethod) -> Unit,
    onDismiss: () -> Unit,
    titleRes: Int = R.string.calculation_method,
    bodyRes: Int? = null,
    dismissTextRes: Int = R.string.cancel,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(titleRes)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (bodyRes != null) {
                    Text(
                        stringResource(bodyRes),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 380.dp),
                ) {
                    items(PrayerMethod.entries, key = { it.apiId }) { method ->
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .clickable { onSelect(method) }
                                .padding(vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            RadioButton(
                                selected = method == selected,
                                onClick = { onSelect(method) },
                            )
                            Text(
                                stringResource(method.nameRes()),
                                style = MaterialTheme.typography.bodyLarge,
                                modifier = Modifier.padding(start = 8.dp),
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(dismissTextRes)) }
        },
    )
}

private fun PrayerMethod.nameRes(): Int = when (this) {
    PrayerMethod.DIYANET -> R.string.method_diyanet
    PrayerMethod.UMM_AL_QURA -> R.string.method_umm_al_qura
    PrayerMethod.MWL -> R.string.method_mwl
    PrayerMethod.ISNA -> R.string.method_isna
    PrayerMethod.EGYPT -> R.string.method_egypt
    PrayerMethod.KARACHI -> R.string.method_karachi
    PrayerMethod.UOIF -> R.string.method_uoif
    PrayerMethod.GULF -> R.string.method_gulf
    PrayerMethod.RUSSIA -> R.string.method_russia
    PrayerMethod.MOONSIGHTING -> R.string.method_moonsighting
    PrayerMethod.JAKIM -> R.string.method_jakim
    PrayerMethod.KEMENAG -> R.string.method_kemenag
}

private fun AsrSchool.nameRes(): Int = when (this) {
    AsrSchool.STANDARD -> R.string.asr_standard
    AsrSchool.HANAFI -> R.string.asr_hanafi
}
