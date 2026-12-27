package com.albay.alarm.ui

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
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
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CenterAlignedTopAppBar
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringArrayResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.filled.Headphones
import androidx.compose.material.icons.filled.MusicNote
import com.albay.alarm.data.AudioRoute
import com.albay.alarm.R
import com.albay.alarm.alarm.AlarmScheduler
import com.albay.alarm.alarm.alarmTitleText
import com.albay.alarm.data.AlarmEntity
import com.albay.alarm.data.AlarmType
import com.albay.alarm.data.Prayer
import com.albay.alarm.alarm.nameRes
import kotlinx.coroutines.launch
import java.util.Calendar
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AlarmListScreen(
    prayerState: PrayerUiState,
    onOpenSettings: () -> Unit,
    viewModel: AlarmListViewModel = viewModel(),
) {
    val uiState by viewModel.uiState.collectAsState()
    var editing by remember { mutableStateOf<AlarmEntity?>(null) }
    var sheetOpen by remember { mutableStateOf(false) }

    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()

    var canScheduleExact by remember {
        mutableStateOf(AlarmScheduler.canScheduleExactAlarms(context))
    }
    DisposableEffect(lifecycleOwner, context) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                canScheduleExact = AlarmScheduler.canScheduleExactAlarms(context)
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    // Alarm bildirimi/tam ekran için Android 13+ bildirim izni; uygulama açılırken değil, alarm kurulunca istenir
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

    val deletedMsg = stringResource(R.string.alarm_deleted)
    val undoLabel = stringResource(R.string.undo)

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
        snackbarHost = { SnackbarHost(snackbarHostState) },
        floatingActionButton = {
            FloatingActionButton(onClick = { editing = null; sheetOpen = true }) {
                Icon(Icons.Default.Add, contentDescription = stringResource(R.string.add_alarm))
            }
        },
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {
            if (!canScheduleExact) {
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 16.dp, end = 16.dp, top = 8.dp)
                        .clickable { openExactAlarmSettings(context) },
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.errorContainer,
                        contentColor = MaterialTheme.colorScheme.onErrorContainer,
                    ),
                ) {
                    Text(
                        stringResource(R.string.exact_alarm_banner),
                        Modifier.padding(16.dp),
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }
            }

            if (prayerState.ready && prayerState.location == null) {
                Card(
                    Modifier
                        .fillMaxWidth()
                        .padding(start = 16.dp, end = 16.dp, top = 8.dp)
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
                !uiState.ready -> Box(Modifier.fillMaxSize())
                uiState.items.isEmpty() -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text(
                        stringResource(R.string.empty_alarms),
                        textAlign = TextAlign.Center,
                        style = MaterialTheme.typography.bodyLarge,
                    )
                }
                else -> {
                    Text(
                        text = formatNextAlarmText(context, uiState.nextEnabledTriggerMillis, uiState.nowMillis),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 4.dp),
                    )
                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(start = 16.dp, top = 8.dp, end = 16.dp, bottom = 88.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        items(uiState.items, key = { it.alarm.id }) { item ->
                            AlarmRow(
                                item = item,
                                nowMillis = uiState.nowMillis,
                                onClick = { editing = item.alarm; sheetOpen = true },
                                onToggle = {
                                    viewModel.setEnabled(item.alarm, it)
                                    if (it) ensureNotificationPermission()
                                },
                                onDelete = {
                                    val removed = item.alarm
                                    viewModel.delete(removed)
                                    scope.launch {
                                        snackbarHostState.currentSnackbarData?.dismiss()
                                        val result = snackbarHostState.showSnackbar(
                                            message = deletedMsg,
                                            actionLabel = undoLabel,
                                            duration = SnackbarDuration.Short,
                                        )
                                        if (result == SnackbarResult.ActionPerformed) {
                                            viewModel.restore(removed)
                                        }
                                    }
                                },
                            )
                        }
                    }
                }
            }
        }
    }

    if (sheetOpen) {
        AlarmEditSheet(
            initial = editing ?: AlarmEntity(),
            isNew = editing == null,
            prayerTimes = prayerState.times,
            hasLocation = prayerState.location != null,
            onOpenSettings = {
                sheetOpen = false
                onOpenSettings()
            },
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
    item: AlarmListItem,
    nowMillis: Long,
    onClick: () -> Unit,
    onToggle: (Boolean) -> Unit,
    onDelete: () -> Unit,
) {
    val alarm = item.alarm
    val context = LocalContext.current
    val dayNames = stringArrayResource(R.array.day_names)
    val contentAlpha = if (alarm.enabled) 1f else 0.6f

    Card(Modifier.fillMaxWidth().clickable(onClick = onClick)) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                alarmTitle(alarm),
                style = MaterialTheme.typography.headlineSmall,
                color = MaterialTheme.colorScheme.onSurface.copy(alpha = contentAlpha),
            )
            if (alarm.audioRoute == AudioRoute.HEADPHONES_ONLY) {
                Icon(
                    Icons.Default.Headphones,
                    contentDescription = stringResource(R.string.badge_headphones),
                    tint = MaterialTheme.colorScheme.primary.copy(alpha = contentAlpha),
                    modifier = Modifier.size(18.dp),
                )
            }
            if (!alarm.soundUri.isNullOrBlank()) {
                Icon(
                    Icons.Default.MusicNote,
                    contentDescription = stringResource(R.string.badge_custom_sound),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = contentAlpha),
                    modifier = Modifier.size(18.dp),
                )
            }
        }
    }
}

private fun openExactAlarmSettings(context: Context) {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return
    val specific = Intent(
        Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM,
        Uri.fromParts("package", context.packageName, null),
    )
    runCatching { context.startActivity(specific) }
        .onFailure {
            runCatching { context.startActivity(Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM)) }
        }
}

private fun formatNextAlarmText(context: Context, nextTriggerMillis: Long?, nowMillis: Long): String {
    if (nextTriggerMillis == null) return context.getString(R.string.next_alarm_none)
    val diffMs = (nextTriggerMillis - nowMillis).coerceAtLeast(0L)
    if (diffMs < 60_000L) return context.getString(R.string.next_alarm_soon)

    val totalMinutes = (diffMs + 59_999L) / 60_000L
    val days = (totalMinutes / (24 * 60)).toInt()
    val hours = ((totalMinutes % (24 * 60)) / 60).toInt()
    val minutes = (totalMinutes % 60).toInt()

    return when {
        days > 0 && hours > 0 -> context.getString(R.string.next_alarm_day_hour, days, hours)
        days > 0 -> context.getString(R.string.next_alarm_day, days)
        hours > 0 -> context.getString(R.string.next_alarm_hour_min, hours, minutes)
        else -> context.getString(R.string.next_alarm_min, minutes)
    }
}

private fun formatNextTrigger(
    context: Context,
    targetMillis: Long,
    nowMillis: Long,
    dayNames: Array<String>,
): String {
    val target = Calendar.getInstance().apply { timeInMillis = targetMillis }
    val timeText = "%02d:%02d".format(target.get(Calendar.HOUR_OF_DAY), target.get(Calendar.MINUTE))
    return when (val offsetDays = dayOffsetFromToday(targetMillis, nowMillis)) {
        0 -> timeText
        1 -> context.getString(R.string.tomorrow_time, timeText)
        else -> {
            val bit = (target.get(Calendar.DAY_OF_WEEK) + 5) % 7 // Pazartesi=0 ... Pazar=6
            val dayLabel = dayNames.getOrNull(bit).orEmpty()
            if (offsetDays > 1 && dayLabel.isNotEmpty()) "$dayLabel $timeText" else timeText
        }
    }
}

private fun dayOffsetFromToday(targetMillis: Long, nowMillis: Long): Int {
    fun startOfDay(ms: Long): Long = Calendar.getInstance().apply {
        timeInMillis = ms
        set(Calendar.HOUR_OF_DAY, 0)
        set(Calendar.MINUTE, 0)
        set(Calendar.SECOND, 0)
        set(Calendar.MILLISECOND, 0)
    }.timeInMillis

    return ((startOfDay(targetMillis) - startOfDay(nowMillis)) / 86_400_000.0).roundToInt()
}

@Composable
internal fun prayerName(prayer: Prayer): String = stringResource(prayer.nameRes())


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
