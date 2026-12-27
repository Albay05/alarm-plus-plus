package com.albay.alarm.ui

import android.Manifest
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.MyLocation
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CenterAlignedTopAppBar
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.albay.alarm.R
import com.albay.alarm.data.Prayer

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(viewModel: PrayerViewModel, onBack: () -> Unit) {
    val state by viewModel.state.collectAsState()
    val context = LocalContext.current

    var city by rememberSaveable { mutableStateOf("") }
    var country by rememberSaveable { mutableStateOf("") }
    var userEdited by rememberSaveable { mutableStateOf(false) }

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
    // İzin sadece GPS düğmesine basılınca istenir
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
            Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Text(stringResource(R.string.location), style = MaterialTheme.typography.titleMedium)
            Text(
                state.location?.let {
                    if (it.isGps) stringResource(R.string.location_gps, "%.3f".format(it.lat), "%.3f".format(it.lon))
                    else "${it.city}, ${it.country}"
                } ?: stringResource(R.string.location_none),
                style = MaterialTheme.typography.bodyLarge,
            )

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

            if (state.loading) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    CircularProgressIndicator(Modifier.size(24.dp), strokeWidth = 3.dp)
                    Text(stringResource(R.string.loading_times))
                }
            }
            state.error?.let {
                Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium)
            }

            state.times?.let { times ->
                Text(stringResource(R.string.todays_times), style = MaterialTheme.typography.titleMedium)
                Card(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Prayer.entries.forEach { p ->
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                Text(prayerName(p), style = MaterialTheme.typography.bodyLarge)
                                Text(times.of(p), style = MaterialTheme.typography.bodyLarge)
                            }
                        }
                    }
                }
            }
        }
    }
}
