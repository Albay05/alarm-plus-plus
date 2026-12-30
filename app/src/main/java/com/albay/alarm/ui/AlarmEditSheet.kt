package com.albay.alarm.ui

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.media.MediaPlayer
import android.media.RingtoneManager
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AudioFile
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Headphones
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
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
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.IntentCompat
import com.albay.alarm.R
import com.albay.alarm.alarm.AlarmScheduler
import com.albay.alarm.alarm.HeadphoneRouter
import com.albay.alarm.data.AlarmEntity
import com.albay.alarm.data.AlarmType
import com.albay.alarm.data.AudioRoute
import com.albay.alarm.data.HeadphoneFallback
import com.albay.alarm.data.Prayer
import com.albay.alarm.data.PrayerTimes
import com.albay.alarm.data.SoundImportResult
import com.albay.alarm.data.SoundStorage
import kotlinx.coroutines.launch
import java.io.File
import kotlin.math.roundToInt

private val OFFSET_PRESETS = listOf(-60, -45, -30, -15, 0, 15)
private val SNOOZE_PRESETS = listOf(5, 10, 15, 20)

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun AlarmEditSheet(
    initial: AlarmEntity,
    isNew: Boolean,
    prayerTimes: PrayerTimes?,
    hasLocation: Boolean,
    methodConfigured: Boolean = true,
    onOpenSettings: () -> Unit,
    onSave: (AlarmEntity) -> Unit,
    onDelete: (() -> Unit)? = null,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var draft by remember(initial) { mutableStateOf(initial) }
    var offsetText by remember(initial) { mutableStateOf(initial.offsetMinutes.toString()) }
    var snoozeText by remember(initial) { mutableStateOf(initial.snoozeMinutes.toString()) }
    var showTimePicker by remember { mutableStateOf(false) }
    var showPatternSetup by remember { mutableStateOf(false) }

    var importingSound by remember { mutableStateOf(false) }
    var soundError by remember { mutableStateOf<String?>(null) }

    var previewPlayer by remember { mutableStateOf<MediaPlayer?>(null) }
    var isPreviewing by remember { mutableStateOf(false) }

    val stopPreview: () -> Unit = {
        previewPlayer?.run {
            setOnPreparedListener(null)
            setOnErrorListener(null)
            runCatching { stop() }
            runCatching { release() }
        }
        previewPlayer = null
        isPreviewing = false
    }

    var headphonesConnected by remember { mutableStateOf(HeadphoneRouter.isHeadphoneConnected(context)) }
    DisposableEffect(context) {
        val am = context.getSystemService(AudioManager::class.java)
        val callback = object : AudioDeviceCallback() {
            override fun onAudioDevicesAdded(addedDevices: Array<out AudioDeviceInfo>) {
                headphonesConnected = HeadphoneRouter.isHeadphoneConnected(context)
            }

            override fun onAudioDevicesRemoved(removedDevices: Array<out AudioDeviceInfo>) {
                headphonesConnected = HeadphoneRouter.isHeadphoneConnected(context)
            }
        }
        am?.registerAudioDeviceCallback(callback, Handler(Looper.getMainLooper()))
        onDispose {
            am?.unregisterAudioDeviceCallback(callback)
            stopPreview()
        }
    }

    val unnamedSoundLabel = stringResource(R.string.unnamed_sound)
    val errTooLarge = stringResource(R.string.sound_error_too_large)
    val errInvalid = stringResource(R.string.sound_error_invalid)
    val errFailed = stringResource(R.string.sound_error_failed)
    val errNoPicker = stringResource(R.string.sound_error_no_picker)
    val errPreview = stringResource(R.string.sound_error_preview)

    val audioFileLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        stopPreview()
        importingSound = true
        soundError = null
        scope.launch {
            when (val result = SoundStorage.importAudio(context, uri, unnamedSoundLabel)) {
                is SoundImportResult.Success -> {
                    draft = draft.copy(soundUri = result.uri, soundName = result.displayName)
                }
                SoundImportResult.TooLarge -> soundError = errTooLarge
                SoundImportResult.InvalidFormat -> soundError = errInvalid
                SoundImportResult.Failed -> soundError = errFailed
            }
            importingSound = false
        }
    }

    val systemToneLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { res ->
        if (res.resultCode != Activity.RESULT_OK) return@rememberLauncherForActivityResult
        stopPreview()
        soundError = null
        val picked = res.data?.let {
            IntentCompat.getParcelableExtra(it, RingtoneManager.EXTRA_RINGTONE_PICKED_URI, Uri::class.java)
        }
        if (picked == null) {
            draft = draft.copy(soundUri = null, soundName = "")
        } else {
            val title = runCatching {
                RingtoneManager.getRingtone(context, picked)?.getTitle(context)
            }.getOrNull().takeUnless { it.isNullOrBlank() } ?: unnamedSoundLabel
            draft = draft.copy(soundUri = picked.toString(), soundName = title)
        }
    }

    val startPreview: () -> Unit = {
        stopPreview()
        soundError = null
        val headset = if (draft.audioRoute == AudioRoute.HEADPHONES_ONLY) {
            HeadphoneRouter.findConnectedHeadphone(context)
        } else {
            null
        }
        val mp = MediaPlayer()
        try {
            val attrs = if (headset != null) {
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                    .build()
            } else {
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_ALARM)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                    .build()
            }
            mp.setAudioAttributes(attrs)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P && headset != null) {
                mp.setPreferredDevice(headset)
            }
            if (!bindPreviewSource(context, mp, draft.soundUri)) {
                mp.release()
                soundError = errPreview
            } else {
                mp.isLooping = true
                mp.setOnPreparedListener { prepared ->
                    if (previewPlayer === prepared) {
                        prepared.start()
                        isPreviewing = true
                    } else {
                        prepared.release()
                    }
                }
                mp.setOnErrorListener { failed, _, _ ->
                    if (previewPlayer === failed) {
                        previewPlayer = null
                        isPreviewing = false
                        soundError = errPreview
                    }
                    runCatching { failed.release() }
                    true
                }
                previewPlayer = mp
                mp.prepareAsync()
            }
        } catch (e: Exception) {
            runCatching { mp.release() }
            soundError = errPreview
        }
    }

    val updateOffset: (Int) -> Unit = { value ->
        val clamped = value.coerceIn(
            AlarmScheduler.MIN_OFFSET_MINUTES,
            AlarmScheduler.MAX_OFFSET_MINUTES,
        )
        draft = draft.copy(offsetMinutes = clamped)
        offsetText = clamped.toString()
    }

    ModalBottomSheet(
        onDismissRequest = {
            stopPreview()
            onDismiss()
        },
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
    ) {
        Column(
            Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 24.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Row(
                Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    stringResource(if (isNew) R.string.new_alarm else R.string.edit_alarm),
                    style = MaterialTheme.typography.titleLarge,
                )
                if (!isNew && onDelete != null) {
                    IconButton(onClick = {
                        stopPreview()
                        onDelete()
                    }) {
                        Icon(
                            Icons.Default.Delete,
                            contentDescription = stringResource(R.string.delete),
                            tint = MaterialTheme.colorScheme.error,
                        )
                    }
                }
            }

            // Tür seçimi
            val types = AlarmType.entries
            SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                types.forEachIndexed { index, type ->
                    SegmentedButton(
                        selected = draft.type == type,
                        onClick = { draft = draft.copy(type = type) },
                        shape = SegmentedButtonDefaults.itemShape(index, types.size),
                    ) {
                        Text(
                            stringResource(
                                if (type == AlarmType.FIXED) R.string.type_fixed else R.string.type_prayer
                            )
                        )
                    }
                }
            }

            when (draft.type) {
                AlarmType.FIXED -> FilledTonalButton(
                    onClick = { showTimePicker = true },
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(stringResource(R.string.pick_time, "%02d:%02d".format(draft.hour, draft.minute)))
                }
                AlarmType.PRAYER -> {
                    if (!hasLocation || !methodConfigured) {
                        Card(
                            modifier = Modifier.fillMaxWidth(),
                            colors = CardDefaults.cardColors(
                                containerColor = MaterialTheme.colorScheme.secondaryContainer,
                                contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                            ),
                        ) {
                            Column(
                                Modifier.padding(12.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                Text(
                                    stringResource(
                                        if (!methodConfigured) R.string.authority_missing_banner
                                        else R.string.prayer_preview_no_location
                                    ),
                                    style = MaterialTheme.typography.bodyMedium,
                                )
                                TextButton(onClick = {
                                    stopPreview()
                                    onOpenSettings()
                                }) {
                                    Text(
                                        stringResource(
                                            if (!methodConfigured) R.string.authority_pick_action
                                            else R.string.open_settings
                                        )
                                    )
                                }
                            }
                        }
                    } else {
                        val baseTime = prayerTimes?.of(draft.prayer).orEmpty()
                        val targetTime = prayerTimes?.alarmTime(draft.prayer, draft.offsetMinutes)
                        if (baseTime.isNotBlank() && targetTime != null) {
                            Card(
                                modifier = Modifier.fillMaxWidth(),
                                colors = CardDefaults.cardColors(
                                    containerColor = MaterialTheme.colorScheme.primaryContainer,
                                    contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                                ),
                            ) {
                                Text(
                                    stringResource(
                                        R.string.prayer_preview,
                                        targetTime,
                                        prayerName(draft.prayer),
                                        baseTime,
                                    ),
                                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                                    style = MaterialTheme.typography.titleMedium,
                                )
                            }
                        }
                    }

                    FlowRow(
                        Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Prayer.entries.forEach { p ->
                            FilterChip(
                                selected = draft.prayer == p,
                                onClick = { draft = draft.copy(prayer = p) },
                                label = { Text(prayerName(p)) },
                            )
                        }
                    }

                    FlowRow(
                        Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        OFFSET_PRESETS.forEach { preset ->
                            FilterChip(
                                selected = draft.offsetMinutes == preset,
                                onClick = { updateOffset(preset) },
                                label = {
                                    Text(
                                        when {
                                            preset < 0 -> "−${-preset}"
                                            preset > 0 -> "+$preset"
                                            else -> "0"
                                        }
                                    )
                                },
                            )
                        }
                    }

                    Row(
                        Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        OutlinedButton(
                            onClick = { updateOffset(draft.offsetMinutes - 5) },
                            enabled = draft.offsetMinutes > AlarmScheduler.MIN_OFFSET_MINUTES,
                        ) { Text("−5") }
                        OutlinedTextField(
                            value = offsetText,
                            onValueChange = { raw ->
                                val normalized = raw.replace('−', '-')
                                if (normalized.matches(Regex("^-?\\d{0,3}$"))) {
                                    val parsed = normalized.toIntOrNull()
                                    if (parsed == null) {
                                        offsetText = normalized
                                    } else if (
                                        parsed in AlarmScheduler.MIN_OFFSET_MINUTES..AlarmScheduler.MAX_OFFSET_MINUTES
                                    ) {
                                        offsetText = normalized
                                        draft = draft.copy(offsetMinutes = parsed)
                                    }
                                }
                            },
                            label = { Text(stringResource(R.string.offset_label)) },
                            singleLine = true,
                            textStyle = MaterialTheme.typography.bodyLarge.copy(textAlign = TextAlign.Center),
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            modifier = Modifier.weight(1f),
                        )
                        OutlinedButton(
                            onClick = { updateOffset(draft.offsetMinutes + 5) },
                            enabled = draft.offsetMinutes < AlarmScheduler.MAX_OFFSET_MINUTES,
                        ) { Text("+5") }
                    }
                    Text(stringResource(R.string.offset_hint), style = MaterialTheme.typography.bodySmall)
                }
            }

            // Tekrar günleri
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                stringArrayResource(R.array.day_names).forEachIndexed { i, name ->
                    val bit = 1 shl i
                    FilterChip(
                        selected = draft.repeatDays and bit != 0,
                        onClick = { draft = draft.copy(repeatDays = draft.repeatDays xor bit) },
                        label = {
                            Text(
                                name,
                                maxLines = 1,
                                softWrap = false,
                                style = MaterialTheme.typography.labelSmall,
                            )
                        },
                        modifier = Modifier.weight(1f),
                    )
                }
            }

            OutlinedTextField(
                value = draft.label,
                onValueChange = { draft = draft.copy(label = it) },
                label = { Text(stringResource(R.string.label)) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )

            HorizontalDivider()

            // SES ÇIKIŞI (KULAKLIK MODU)
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(stringResource(R.string.audio_route_section), style = MaterialTheme.typography.titleMedium)
                val routes = AudioRoute.entries
                SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                    routes.forEachIndexed { index, route ->
                        SegmentedButton(
                            selected = draft.audioRoute == route,
                            onClick = {
                                stopPreview()
                                draft = draft.copy(audioRoute = route)
                            },
                            shape = SegmentedButtonDefaults.itemShape(index, routes.size),
                        ) {
                            Text(
                                stringResource(
                                    if (route == AudioRoute.DEFAULT) R.string.route_default
                                    else R.string.route_headphones
                                ),
                                maxLines = 1,
                                softWrap = false,
                            )
                        }
                    }
                }

                AnimatedVisibility(visible = draft.audioRoute == AudioRoute.HEADPHONES_ONLY) {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Icon(
                                Icons.Default.Headphones,
                                contentDescription = null,
                                tint = if (headphonesConnected) MaterialTheme.colorScheme.primary
                                else MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(18.dp),
                            )
                            Text(
                                stringResource(
                                    if (headphonesConnected) R.string.headphones_connected
                                    else R.string.headphones_not_connected
                                ),
                                style = MaterialTheme.typography.bodySmall,
                                color = if (headphonesConnected) MaterialTheme.colorScheme.primary
                                else MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }

                        Text(
                            stringResource(R.string.fallback_label),
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        FlowRow(
                            Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            HeadphoneFallback.entries.forEach { fb ->
                                FilterChip(
                                    selected = draft.headphoneFallback == fb,
                                    onClick = { draft = draft.copy(headphoneFallback = fb) },
                                    label = { Text(stringResource(fb.labelRes())) },
                                )
                            }
                        }

                        Text(
                            stringResource(R.string.headphone_volume, draft.volumePercent),
                            style = MaterialTheme.typography.bodyMedium,
                        )
                        Slider(
                            value = draft.volumePercent.toFloat(),
                            onValueChange = { draft = draft.copy(volumePercent = it.roundToInt()) },
                            valueRange = 20f..100f,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }
            }

            HorizontalDivider()

            // ALARM SESİ
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(stringResource(R.string.sound_section), style = MaterialTheme.typography.titleMedium)

                Card(Modifier.fillMaxWidth()) {
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .padding(start = 16.dp, top = 8.dp, bottom = 8.dp, end = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            Icons.Default.MusicNote,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.padding(end = 10.dp).size(20.dp),
                        )
                        Text(
                            text = if (draft.soundUri.isNullOrBlank()) {
                                stringResource(R.string.sound_default)
                            } else {
                                draft.soundName.ifBlank { stringResource(R.string.unnamed_sound) }
                            },
                            style = MaterialTheme.typography.bodyMedium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                        )
                        IconButton(onClick = { if (isPreviewing) stopPreview() else startPreview() }) {
                            Icon(
                                if (isPreviewing) Icons.Default.Stop else Icons.Default.PlayArrow,
                                contentDescription = stringResource(
                                    if (isPreviewing) R.string.sound_stop_preview else R.string.sound_preview
                                ),
                            )
                        }
                        if (!draft.soundUri.isNullOrBlank()) {
                            IconButton(onClick = {
                                stopPreview()
                                soundError = null
                                draft = draft.copy(soundUri = null, soundName = "")
                            }) {
                                Icon(
                                    Icons.Default.Refresh,
                                    contentDescription = stringResource(R.string.sound_reset),
                                )
                            }
                        }
                    }
                }

                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    OutlinedButton(
                        onClick = { audioFileLauncher.launch(arrayOf("audio/*")) },
                        enabled = !importingSound,
                        modifier = Modifier.weight(1f),
                    ) {
                        Icon(
                            Icons.Default.AudioFile,
                            contentDescription = null,
                            Modifier.padding(end = 6.dp).size(18.dp),
                        )
                        Text(stringResource(R.string.sound_pick_file), maxLines = 1, softWrap = false)
                    }
                    OutlinedButton(
                        onClick = {
                            val picker = Intent(RingtoneManager.ACTION_RINGTONE_PICKER)
                                .putExtra(RingtoneManager.EXTRA_RINGTONE_TYPE, RingtoneManager.TYPE_ALARM)
                                .putExtra(RingtoneManager.EXTRA_RINGTONE_SHOW_DEFAULT, true)
                                .putExtra(RingtoneManager.EXTRA_RINGTONE_SHOW_SILENT, false)
                            draft.soundUri
                                ?.takeIf { it.startsWith("content://") }
                                ?.let {
                                    picker.putExtra(
                                        RingtoneManager.EXTRA_RINGTONE_EXISTING_URI,
                                        Uri.parse(it),
                                    )
                                }
                            runCatching { systemToneLauncher.launch(picker) }
                                .onFailure { soundError = errNoPicker }
                        },
                        enabled = !importingSound,
                        modifier = Modifier.weight(1f),
                    ) {
                        Text(stringResource(R.string.sound_pick_system), maxLines = 1, softWrap = false)
                    }
                }

                if (importingSound) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                        Text(stringResource(R.string.sound_importing), style = MaterialTheme.typography.bodySmall)
                    }
                }
                soundError?.let {
                    Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                }
            }

            HorizontalDivider()

            // TİTREŞİM
            Row(
                Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(stringResource(R.string.vibrate_label), style = MaterialTheme.typography.bodyLarge)
                Switch(
                    checked = draft.vibrate,
                    onCheckedChange = { draft = draft.copy(vibrate = it) },
                )
            }

            // ERTELEME
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(
                    Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(stringResource(R.string.snooze_enabled), style = MaterialTheme.typography.bodyLarge)
                    Switch(
                        checked = draft.snoozeEnabled,
                        onCheckedChange = { draft = draft.copy(snoozeEnabled = it) },
                    )
                }
                AnimatedVisibility(visible = draft.snoozeEnabled) {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        FlowRow(
                            Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            SNOOZE_PRESETS.forEach { min ->
                                FilterChip(
                                    selected = draft.snoozeMinutes == min,
                                    onClick = {
                                        draft = draft.copy(snoozeMinutes = min)
                                        snoozeText = min.toString()
                                    },
                                    label = { Text(stringResource(R.string.minutes_short, min)) },
                                )
                            }
                        }
                        Row(
                            Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            OutlinedButton(
                                onClick = {
                                    val next = (draft.snoozeMinutes - 1).coerceIn(1, 60)
                                    draft = draft.copy(snoozeMinutes = next)
                                    snoozeText = next.toString()
                                },
                                enabled = draft.snoozeMinutes > 1,
                            ) { Text("−1") }
                            OutlinedTextField(
                                value = snoozeText,
                                onValueChange = { raw ->
                                    if (raw.matches(Regex("^\\d{0,2}$"))) {
                                        val parsed = raw.toIntOrNull()
                                        if (parsed == null) {
                                            snoozeText = raw
                                        } else if (parsed in 1..60) {
                                            snoozeText = raw
                                            draft = draft.copy(snoozeMinutes = parsed)
                                        }
                                    }
                                },
                                label = { Text(stringResource(R.string.snooze_custom_label)) },
                                singleLine = true,
                                textStyle = MaterialTheme.typography.bodyLarge.copy(textAlign = TextAlign.Center),
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                modifier = Modifier.weight(1f),
                            )
                            OutlinedButton(
                                onClick = {
                                    val next = (draft.snoozeMinutes + 1).coerceIn(1, 60)
                                    draft = draft.copy(snoozeMinutes = next)
                                    snoozeText = next.toString()
                                },
                                enabled = draft.snoozeMinutes < 60,
                            ) { Text("+1") }
                        }
                    }
                }
            }

            HorizontalDivider()

            // KAPATMA DESENİ (varsayılan kapalı)
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(stringResource(R.string.pattern_section), style = MaterialTheme.typography.titleMedium)
                Row(
                    Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        stringResource(R.string.pattern_enable),
                        style = MaterialTheme.typography.bodyLarge,
                        modifier = Modifier.weight(1f),
                    )
                    Switch(
                        checked = draft.dismissPatternEnabled,
                        onCheckedChange = { checked ->
                            if (checked && !PatternLockHelper.isValid(draft.dismissPattern)) {
                                showPatternSetup = true
                            } else {
                                draft = draft.copy(dismissPatternEnabled = checked)
                            }
                        },
                    )
                }
                Text(
                    stringResource(R.string.pattern_hint),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                AnimatedVisibility(
                    visible = draft.dismissPatternEnabled && PatternLockHelper.isValid(draft.dismissPattern)
                ) {
                    Row(
                        Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text(
                            stringResource(
                                R.string.pattern_configured,
                                PatternLockHelper.parse(draft.dismissPattern).size,
                            ),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.primary,
                        )
                        TextButton(onClick = { showPatternSetup = true }) {
                            Text(stringResource(R.string.pattern_change))
                        }
                    }
                }
            }

            Button(
                onClick = {
                    stopPreview()
                    val finalOffset = when {
                        offsetText.isBlank() || offsetText == "-" -> 0
                        else -> offsetText.toIntOrNull() ?: draft.offsetMinutes
                    }.coerceIn(
                        AlarmScheduler.MIN_OFFSET_MINUTES,
                        AlarmScheduler.MAX_OFFSET_MINUTES,
                    )
                    val finalSnooze = (snoozeText.toIntOrNull() ?: draft.snoozeMinutes).coerceIn(1, 60)
                    val finalPatternEnabled = draft.dismissPatternEnabled &&
                            PatternLockHelper.isValid(draft.dismissPattern)
                    onSave(
                        draft.copy(
                            offsetMinutes = finalOffset,
                            snoozeMinutes = finalSnooze,
                            dismissPatternEnabled = finalPatternEnabled,
                            dismissPattern = if (finalPatternEnabled) draft.dismissPattern else "",
                        )
                    )
                },
                enabled = !importingSound,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(stringResource(R.string.save))
            }
            Spacer(Modifier.height(16.dp).navigationBarsPadding())
        }
    }

    if (showTimePicker) {
        WheelTimePickerDialog(
            initialHour = draft.hour,
            initialMinute = draft.minute,
            onConfirm = { h, m ->
                draft = draft.copy(hour = h, minute = m)
                showTimePicker = false
            },
            onDismiss = { showTimePicker = false },
        )
    }

    if (showPatternSetup) {
        PatternSetupDialog(
            onSaved = { encoded ->
                draft = draft.copy(dismissPatternEnabled = true, dismissPattern = encoded)
                showPatternSetup = false
            },
            onDismiss = {
                if (!PatternLockHelper.isValid(draft.dismissPattern)) {
                    draft = draft.copy(dismissPatternEnabled = false)
                }
                showPatternSetup = false
            },
        )
    }
}

private fun HeadphoneFallback.labelRes(): Int = when (this) {
    HeadphoneFallback.SPEAKER -> R.string.fallback_speaker
    HeadphoneFallback.VIBRATE_ONLY -> R.string.fallback_vibrate
    HeadphoneFallback.SILENT_NOTIFICATION -> R.string.fallback_silent
}

private fun bindPreviewSource(context: Context, mp: MediaPlayer, soundUri: String?): Boolean {
    if (!soundUri.isNullOrBlank()) {
        val parsed = Uri.parse(soundUri)
        if (parsed.scheme == "file" && !parsed.path.isNullOrBlank()) {
            val file = File(parsed.path!!)
            if (!file.exists()) return false
            mp.setDataSource(file.absolutePath)
            return true
        }
        mp.setDataSource(context, parsed)
        return true
    }
    val fallbackUri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM)
        ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE)
        ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)
        ?: return false
    mp.setDataSource(context, fallbackUri)
    return true
}
