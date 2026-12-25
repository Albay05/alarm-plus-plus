package com.albay.alarm.ui

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.Card
import androidx.compose.material3.CenterAlignedTopAppBar
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.albay.alarm.R
import com.albay.alarm.alarm.alarmTitleText
import androidx.compose.ui.res.stringArrayResource
import com.albay.alarm.data.AlarmEntity
import com.albay.alarm.data.AlarmType
import com.albay.alarm.data.Prayer
import com.albay.alarm.data.PrayerTimes
import androidx.compose.material.icons.filled.Settings

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AlarmListScreen(
    prayerState: PrayerUiState,
    onOpenSettings: () -> Unit,
    viewModel: AlarmListViewModel = viewModel(),
) {
    val alarms by viewModel.alarms.collectAsState()
    // null = yeni alarm sheet'i kapalı; editing != null iken sheet açık
    var editing by remember { mutableStateOf<AlarmEntity?>(null) }
    var sheetOpen by remember { mutableStateOf(false) }

    // Alarm bildirimi/tam ekran için Android 13+ bildirim izni; uygulama açılırken değil, alarm kurulunca istenir
    val context = LocalContext.current
    val notificationPermission = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { /* reddedilirse alarm yine çalar, sadece bildirim görünmeyebilir */ }
    val ensureNotificationPermission = {
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }

    Scaffold(
        topBar = {
            CenterAlignedTopAppBar(
                title = { Text(stringResource(R.string.app_name)) },
                actions = {
                    IconButton(onClick = onOpenSettings) {
                        Icon(Icons.Default.Settings, contentDescription = stringResource(R.string.settings))
                    }
                },
            )
        },
        floatingActionButton = {
            FloatingActionButton(onClick = { editing = null; sheetOpen = true }) {
                Icon(Icons.Default.Add, contentDescription = stringResource(R.string.add_alarm))
            }
        },
    ) { padding ->
        val list = alarms
        Column(Modifier.fillMaxSize().padding(padding)) {
            // Konum seçilmemişse namaz alarmları gerçek saat gösteremez; kullanıcıyı ayarlara yönlendir
            if (prayerState.ready && prayerState.location == null) {
                Card(
                    Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 8.dp)
                        .clickable(onClick = onOpenSettings),
                ) {
                    Text(
                        stringResource(R.string.pick_location_banner),
                        Modifier.padding(16.dp),
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }
            }
            when {
                list == null -> Box(Modifier.fillMaxSize())
                list.isEmpty() -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text(
                        stringResource(R.string.empty_alarms),
                        textAlign = TextAlign.Center,
                        style = MaterialTheme.typography.bodyLarge,
                    )
                }
                else -> LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    items(list, key = { it.id }) { alarm ->
                        AlarmRow(
                            alarm = alarm,
                            prayerTimes = prayerState.times,
                            onClick = { editing = alarm; sheetOpen = true },
                            onToggle = {
                                viewModel.setEnabled(alarm, it)
                                if (it) ensureNotificationPermission()
                            },
                            onDelete = { viewModel.delete(alarm) },
                        )
                    }
                }
            }
        }
    }

    if (sheetOpen) {
        AlarmEditSheet(
            initial = editing ?: AlarmEntity(),
            isNew = editing == null,
            onSave = {
                viewModel.save(it)
                sheetOpen = false
                if (it.enabled) ensureNotificationPermission()
            },
            onDismiss = { sheetOpen = false },
        )
    }
}

@Composable
private fun AlarmRow(
    alarm: AlarmEntity,
    prayerTimes: PrayerTimes?,
    onClick: () -> Unit,
    onToggle: (Boolean) -> Unit,
    onDelete: () -> Unit,
) {
    Card(Modifier.fillMaxWidth().clickable(onClick = onClick)) {
        Row(
            Modifier.padding(start = 16.dp, top = 12.dp, bottom = 12.dp, end = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text(alarmTitle(alarm), style = MaterialTheme.typography.headlineSmall)
                // Namaz alarmında bugünün gerçek çalma saati (konum seçildiyse)
                val actualTime = if (alarm.type == AlarmType.PRAYER) {
                    prayerTimes?.alarmTime(alarm.prayer, alarm.offsetMinutes)
                } else null
                val subtitle = listOfNotNull(actualTime, alarm.label, repeatSummary(alarm.repeatDays))
                    .filter { it.isNotBlank() }.joinToString(" · ")
                Text(subtitle, style = MaterialTheme.typography.bodyMedium)
            }
            Switch(checked = alarm.enabled, onCheckedChange = onToggle)
            IconButton(onClick = onDelete) {
                Icon(Icons.Default.Delete, contentDescription = stringResource(R.string.delete))
            }
        }
    }
}

@Composable
internal fun prayerName(prayer: Prayer): String = stringResource(
    when (prayer) {
        Prayer.FAJR -> R.string.prayer_fajr
        Prayer.DHUHR -> R.string.prayer_dhuhr
        Prayer.ASR -> R.string.prayer_asr
        Prayer.MAGHRIB -> R.string.prayer_maghrib
        Prayer.ISHA -> R.string.prayer_isha
    }
)

/** "07:30" veya "Akşam − 15 dk" (bildirimde kullanılanla aynı metin, tek yerde üretilir). */
@Composable
private fun alarmTitle(alarm: AlarmEntity): String = alarmTitleText(LocalContext.current, alarm)

@Composable
private fun repeatSummary(mask: Int): String = when (mask) {
    0 -> stringResource(R.string.no_repeat)
    0b1111111 -> stringResource(R.string.every_day)
    else -> stringArrayResource(R.array.day_names)
        .filterIndexed { i, _ -> mask and (1 shl i) != 0 }.joinToString(" ")
}
