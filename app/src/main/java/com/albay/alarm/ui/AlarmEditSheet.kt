package com.albay.alarm.ui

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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimePicker
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringArrayResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.albay.alarm.R
import com.albay.alarm.alarm.AlarmScheduler
import com.albay.alarm.data.AlarmEntity
import com.albay.alarm.data.AlarmType
import com.albay.alarm.data.Prayer

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun AlarmEditSheet(
    initial: AlarmEntity,
    isNew: Boolean,
    onSave: (AlarmEntity) -> Unit,
    onDismiss: () -> Unit,
) {
    var draft by remember(initial) { mutableStateOf(initial) }
    var showTimePicker by remember { mutableStateOf(false) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
    ) {
        Column(
            Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 24.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Text(
                stringResource(if (isNew) R.string.new_alarm else R.string.edit_alarm),
                style = MaterialTheme.typography.titleLarge,
            )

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
                AlarmType.FIXED -> FilledTonalButton(onClick = { showTimePicker = true }, Modifier.fillMaxWidth()) {
                    Text(stringResource(R.string.pick_time, "%02d:%02d".format(draft.hour, draft.minute)))
                }
                AlarmType.PRAYER -> {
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
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        OutlinedButton(
                            onClick = {
                                val next = (draft.offsetMinutes - 5).coerceIn(
                                    AlarmScheduler.MIN_OFFSET_MINUTES,
                                    AlarmScheduler.MAX_OFFSET_MINUTES,
                                )
                                draft = draft.copy(offsetMinutes = next)
                            },
                            enabled = draft.offsetMinutes > AlarmScheduler.MIN_OFFSET_MINUTES,
                        ) { Text("−5") }
                        Text(
                            stringResource(R.string.offset_minutes, draft.offsetMinutes.toString()),
                            Modifier.weight(1f).padding(horizontal = 8.dp),
                            style = MaterialTheme.typography.bodyLarge,
                            textAlign = TextAlign.Center,
                        )
                        OutlinedButton(
                            onClick = {
                                val next = (draft.offsetMinutes + 5).coerceIn(
                                    AlarmScheduler.MIN_OFFSET_MINUTES,
                                    AlarmScheduler.MAX_OFFSET_MINUTES,
                                )
                                draft = draft.copy(offsetMinutes = next)
                            },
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

            Button(
                onClick = {
                    onSave(
                        draft.copy(
                            offsetMinutes = draft.offsetMinutes.coerceIn(
                                AlarmScheduler.MIN_OFFSET_MINUTES,
                                AlarmScheduler.MAX_OFFSET_MINUTES,
                            )
                        )
                    )
                },
                Modifier.fillMaxWidth(),
            ) {
                Text(stringResource(R.string.save))
            }
            Spacer(Modifier.height(16.dp).navigationBarsPadding())
        }
    }

    if (showTimePicker) {
        val state = rememberTimePickerState(initialHour = draft.hour, initialMinute = draft.minute, is24Hour = true)
        AlertDialog(
            onDismissRequest = { showTimePicker = false },
            confirmButton = {
                TextButton(onClick = {
                    draft = draft.copy(hour = state.hour, minute = state.minute)
                    showTimePicker = false
                }) { Text(stringResource(R.string.ok)) }
            },
            dismissButton = {
                TextButton(onClick = { showTimePicker = false }) { Text(stringResource(R.string.cancel)) }
            },
            text = { TimePicker(state = state) },
        )
    }
}
