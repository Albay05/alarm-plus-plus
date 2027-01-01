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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Alarm
import androidx.compose.material.icons.filled.Headphones
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CenterAlignedTopAppBar
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.viewmodel.compose.viewModel
import com.albay.alarm.R
import com.albay.alarm.alarm.AlarmScheduler
import com.albay.alarm.alarm.alarmTitleText
import com.albay.alarm.alarm.nameRes
import com.albay.alarm.data.AlarmEntity
import com.albay.alarm.data.AlarmType
import com.albay.alarm.data.AudioRoute
import com.albay.alarm.data.Prayer
import kotlinx.coroutines.launch
import java.util.Calendar
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AlarmListScreen(
    prayerState: PrayerUiState,
    methodConfigured: Boolean,
    onOpenSettings: () -> Unit,
    viewModel: AlarmListViewModel = viewModel(),
) {
    val uiState by viewModel.uiState.collectAsState()
    var editing by remember { mutableStateOf<AlarmEntity?>(null) }
    var sheetOpen by remember { mutableStateOf(false) }
    var pendingSkipItem by remember { mutableStateOf<AlarmListItem?>(null) }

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
                    shape = RoundedCornerShape(16.dp),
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

            if (prayerState.ready && !methodConfigured) {
                Card(
                    Modifier
                        .fillMaxWidth()
                        .padding(start = 16.dp, end = 16.dp, top = 8.dp)
                        .clickable(onClick = onOpenSettings),
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.secondaryContainer,
                        contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                    ),
                ) {
                    Text(
                        stringResource(R.string.authority_missing_banner),
                        Modifier.padding(16.dp),
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }
            } else if (prayerState.ready && prayerState.location == null) {
                Card(
                    Modifier
                        .fillMaxWidth()
                        .padding(start = 16.dp, end = 16.dp, top = 8.dp)
                        .clickable(onClick = onOpenSettings),
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.secondaryContainer,
                        contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                    ),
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
                uiState.items.isEmpty() -> Box(
                    Modifier.fillMaxSize().padding(32.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Icon(
                            Icons.Default.Alarm,
                            contentDescription = null,
                            modifier = Modifier.size(52.dp),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.55f),
                        )
                        Text(
                            stringResource(R.string.empty_alarms),
                            textAlign = TextAlign.Center,
                            style = MaterialTheme.typography.bodyLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                else -> {
                    Card(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 4.dp),
                        shape = RoundedCornerShape(18.dp),
                        colors = CardDefaults.cardColors(
                            containerColor = if (uiState.nextEnabledTriggerMillis != null) {
                                MaterialTheme.colorScheme.primaryContainer
                            } else {
                                MaterialTheme.colorScheme.surfaceContainerLow
                            },
                            contentColor = if (uiState.nextEnabledTriggerMillis != null) {
                                MaterialTheme.colorScheme.onPrimaryContainer
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            },
                        ),
                    ) {
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            Icon(
                                Icons.Default.Alarm,
                                contentDescription = null,
                                modifier = Modifier.size(22.dp),
                            )
                            Text(
                                text = formatNextAlarmText(
                                    context,
                                    uiState.nextEnabledTriggerMillis,
                                    uiState.nowMillis,
                                ),
                                style = MaterialTheme.typography.titleMedium,
                            )
                        }
                    }

                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(start = 16.dp, top = 8.dp, end = 16.dp, bottom = 92.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        items(uiState.items, key = { it.alarm.id }) { item ->
                            AlarmRow(
                                item = item,
                                nowMillis = uiState.nowMillis,
                                onClick = { editing = item.alarm; sheetOpen = true },
                                onToggle = { enabled ->
                                    if (!enabled &&
                                        item.alarm.repeatDays != 0 &&
                                        !item.isNextSkipped &&
                                        item.nextTriggerMillis != null
                                    ) {
                                        pendingSkipItem = item
                                    } else {
                                        viewModel.setEnabled(item.alarm, enabled)
                                        if (enabled) ensureNotificationPermission()
                                    }
                                },
                            )
                        }
                    }
                }
            }
        }
    }

    pendingSkipItem?.let { target ->
        val triggerMillis = target.nextTriggerMillis
        if (triggerMillis == null) {
            pendingSkipItem = null
        } else {
            val dayNames = stringArrayResource(R.array.day_names)
            val occurrence = formatOccurrence(context, triggerMillis, uiState.nowMillis, dayNames)
            AlertDialog(
                onDismissRequest = { pendingSkipItem = null },
                title = { Text(stringResource(R.string.skip_dialog_title)) },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Text(
                            stringResource(R.string.skip_dialog_body, occurrence),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Button(
                            onClick = {
                                viewModel.skipNext(target.alarm, triggerMillis)
                                pendingSkipItem = null
                            },
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text(stringResource(R.string.skip_only_next))
                        }
                        OutlinedButton(
                            onClick = {
                                viewModel.setEnabled(target.alarm, false)
                                pendingSkipItem = null
                            },
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text(stringResource(R.string.turn_off_completely))
                        }
                    }
                },
                confirmButton = {
                    TextButton(onClick = { pendingSkipItem = null }) {
                        Text(stringResource(R.string.cancel))
                    }
                },
            )
        }
    }

    if (sheetOpen) {
        val currentEditing = editing
        AlarmEditSheet(
            initial = currentEditing ?: AlarmEntity(),
            isNew = currentEditing == null,
            prayerTimes = prayerState.times,
            hasLocation = prayerState.location != null,
            methodConfigured = methodConfigured,
            onOpenSettings = {
                sheetOpen = false
                onOpenSettings()
            },
            onSave = {
                viewModel.save(it)
                sheetOpen = false
                if (it.enabled) ensureNotificationPermission()
            },
            onDelete = currentEditing?.let { removed ->
                {
                    viewModel.delete(removed)
                    sheetOpen = false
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
                }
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
) {
    val alarm = item.alarm
    val context = LocalContext.current
    val dayNames = stringArrayResource(R.array.day_names)
    val visuallyEnabled = alarm.enabled && !item.isNextSkipped
    val contentAlpha = if (visuallyEnabled) 1f else 0.55f

    val isPrayerWithClock = alarm.type == AlarmType.PRAYER && item.nextTriggerMillis != null
    val primaryText = when {
        alarm.type == AlarmType.FIXED -> "%02d:%02d".format(alarm.hour, alarm.minute)
        isPrayerWithClock -> formatClockTime(item.nextTriggerMillis!!)
        else -> alarmTitle(alarm)
    }
    val dayPrefix = if (isPrayerWithClock) {
        formatDayPrefix(context, item.nextTriggerMillis!!, nowMillis, dayNames)
    } else {
        null
    }
    val skippedNote = when {
        !item.isNextSkipped -> null
        isPrayerWithClock || item.nextTriggerMillis == null -> stringResource(R.string.alarm_skipped_short)
        else -> stringResource(
            R.string.alarm_skipped_next,
            formatOccurrence(context, item.nextTriggerMillis, nowMillis, dayNames),
        )
    }
    val subtitle = listOfNotNull(
        skippedNote,
        dayPrefix,
        if (isPrayerWithClock) alarmTitle(alarm) else null,
        alarm.label,
        repeatSummary(alarm.repeatDays),
    ).filter { it.isNotBlank() }.joinToString(" · ")

    Card(
        modifier = Modifier.fillMaxWidth().clickable(onClick = onClick),
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(
            containerColor = if (visuallyEnabled) {
                MaterialTheme.colorScheme.surfaceContainerHigh
            } else {
                MaterialTheme.colorScheme.surfaceContainerLow
            },
        ),
    ) {
        Row(
            Modifier.padding(start = 20.dp, top = 16.dp, bottom = 16.dp, end = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Column(
                Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        text = primaryText,
                        style = if (alarm.type == AlarmType.FIXED || isPrayerWithClock) {
                            MaterialTheme.typography.displaySmall.copy(
                                fontWeight = FontWeight.Medium,
                                fontFeatureSettings = "tnum",
                            )
                        } else {
                            MaterialTheme.typography.headlineSmall
                        },
                        color = MaterialTheme.colorScheme.onSurface.copy(alpha = contentAlpha),
                        maxLines = 1,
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
                    if (alarm.dismissPatternEnabled && PatternLockHelper.isValid(alarm.dismissPattern)) {
                        Icon(
                            Icons.Default.Lock,
                            contentDescription = stringResource(R.string.badge_pattern),
                            tint = MaterialTheme.colorScheme.primary.copy(alpha = contentAlpha),
                            modifier = Modifier.size(16.dp),
                        )
                    }
                }
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = contentAlpha),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Switch(checked = visuallyEnabled, onCheckedChange = onToggle)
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

private fun formatClockTime(targetMillis: Long): String {
    val target = Calendar.getInstance().apply { timeInMillis = targetMillis }
    return "%02d:%02d".format(target.get(Calendar.HOUR_OF_DAY), target.get(Calendar.MINUTE))
}

private fun formatOccurrence(
    context: Context,
    targetMillis: Long,
    nowMillis: Long,
    dayNames: Array<String>,
): String {
    val clock = formatClockTime(targetMillis)
    return when (dayOffsetFromToday(targetMillis, nowMillis)) {
        0 -> context.getString(R.string.today_time, clock)
        1 -> context.getString(R.string.tomorrow_time, clock)
        else -> {
            val target = Calendar.getInstance().apply { timeInMillis = targetMillis }
            val bit = (target.get(Calendar.DAY_OF_WEEK) + 5) % 7
            val day = dayNames.getOrNull(bit).orEmpty()
            if (day.isNotBlank()) "$day $clock" else clock
        }
    }
}

private fun formatDayPrefix(
    context: Context,
    targetMillis: Long,
    nowMillis: Long,
    dayNames: Array<String>,
): String? = when (dayOffsetFromToday(targetMillis, nowMillis)) {
    0 -> null
    1 -> context.getString(R.string.tomorrow_short)
    else -> {
        val target = Calendar.getInstance().apply { timeInMillis = targetMillis }
        val bit = (target.get(Calendar.DAY_OF_WEEK) + 5) % 7
        dayNames.getOrNull(bit)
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

@Composable
private fun alarmTitle(alarm: AlarmEntity): String = alarmTitleText(LocalContext.current, alarm)

@Composable
private fun repeatSummary(mask: Int): String = when (mask) {
    0 -> stringResource(R.string.no_repeat)
    0b1111111 -> stringResource(R.string.every_day)
    else -> stringArrayResource(R.array.day_names)
        .filterIndexed { i, _ -> mask and (1 shl i) != 0 }.joinToString(" ")
}
