package com.albay.alarm.ui

import androidx.activity.compose.BackHandler
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.lifecycle.viewmodel.compose.viewModel
import com.albay.alarm.R

/** İki ekran: alarm listesi ve ayarlar (konum ve hesaplama ayarları). */
@Composable
fun AlarmApp() {
    val prayerViewModel: PrayerViewModel = viewModel()
    val prayerState by prayerViewModel.state.collectAsState()
    var showSettings by rememberSaveable { mutableStateOf(false) }
    var authorityPromptDismissed by rememberSaveable { mutableStateOf(false) }

    if (showSettings) {
        BackHandler { showSettings = false }
        SettingsScreen(prayerViewModel, onBack = { showSettings = false })
    } else {
        AlarmListScreen(
            prayerState = prayerState,
            methodConfigured = prayerState.methodConfigured,
            onOpenSettings = { showSettings = true },
        )
    }

    if (prayerState.ready && !prayerState.methodConfigured && !authorityPromptDismissed) {
        MethodPickerDialog(
            selected = null,
            titleRes = R.string.authority_dialog_title,
            bodyRes = R.string.authority_dialog_body,
            dismissTextRes = R.string.later,
            onSelect = { method ->
                authorityPromptDismissed = false
                prayerViewModel.setMethod(method)
            },
            onDismiss = { authorityPromptDismissed = true },
        )
    }
}
