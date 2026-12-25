package com.albay.alarm.ui

import androidx.activity.compose.BackHandler
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.lifecycle.viewmodel.compose.viewModel

/** İki ekran: alarm listesi ve ayarlar (konum). Basit bir bayrakla geçiş yapılır. */
@Composable
fun AlarmApp() {
    val prayerViewModel: PrayerViewModel = viewModel()
    val prayerState by prayerViewModel.state.collectAsState()
    var showSettings by rememberSaveable { mutableStateOf(false) }

    if (showSettings) {
        BackHandler { showSettings = false }
        SettingsScreen(prayerViewModel, onBack = { showSettings = false })
    } else {
        AlarmListScreen(prayerState = prayerState, onOpenSettings = { showSettings = true })
    }
}
