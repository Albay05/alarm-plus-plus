package com.albay.alarm.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.albay.alarm.R
import kotlinx.coroutines.delay
import kotlin.math.hypot
import kotlin.math.min
import kotlin.time.Duration.Companion.milliseconds

object PatternLockHelper {
    const val MIN_DOTS = 4

    fun parse(raw: String): List<Int> = raw
        .split(",")
        .mapNotNull { it.trim().toIntOrNull() }
        .filter { it in 0..8 }

    fun encode(dots: List<Int>): String = dots.joinToString(",")

    fun isValid(raw: String): Boolean {
        val dots = parse(raw)
        return dots.size >= MIN_DOTS && dots.distinct().size == dots.size
    }

    internal fun skippedDot(from: Int, to: Int): Int? {
        val r1 = from / 3
        val c1 = from % 3
        val r2 = to / 3
        val c2 = to % 3
        if ((r1 + r2) % 2 != 0 || (c1 + c2) % 2 != 0) return null
        val mid = ((r1 + r2) / 2) * 3 + ((c1 + c2) / 2)
        return mid.takeIf { it != from && it != to }
    }
}

@Composable
fun PatternLockPad(
    onPatternComplete: (List<Int>) -> Unit,
    modifier: Modifier = Modifier,
    size: Dp = 256.dp,
    isError: Boolean = false,
    clearSignal: Int = 0,
) {
    val haptic = LocalHapticFeedback.current
    val currentCallback by rememberUpdatedState(onPatternComplete)
    val selected = remember { mutableStateListOf<Int>() }
    var dragPos by remember { mutableStateOf<Offset?>(null) }

    LaunchedEffect(clearSignal) {
        selected.clear()
        dragPos = null
    }

    val lineColor = if (isError) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary
    val haloColor = lineColor.copy(alpha = 0.22f)
    val dotIdleColor = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.45f)

    Canvas(
        modifier = modifier
            .size(size)
            .pointerInput(Unit) {
                fun nodeCenter(index: Int): Offset {
                    val cellW = this.size.width / 3f
                    val cellH = this.size.height / 3f
                    return Offset(
                        x = (index % 3) * cellW + cellW / 2f,
                        y = (index / 3) * cellH + cellH / 2f,
                    )
                }

                fun hitNode(pos: Offset): Int? {
                    val radius = min(this.size.width, this.size.height) / 6f * 0.72f
                    return (0..8).firstOrNull { idx ->
                        val c = nodeCenter(idx)
                        hypot(pos.x - c.x, pos.y - c.y) <= radius
                    }
                }

                fun appendNode(idx: Int) {
                    if (idx in selected) return
                    val last = selected.lastOrNull()
                    if (last != null) {
                        val skipped = PatternLockHelper.skippedDot(last, idx)
                        if (skipped != null && skipped !in selected) {
                            selected.add(skipped)
                        }
                    }
                    selected.add(idx)
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                }

                detectDragGestures(
                    onDragStart = { start ->
                        selected.clear()
                        dragPos = start
                        hitNode(start)?.let(::appendNode)
                    },
                    onDrag = { change, _ ->
                        change.consume()
                        dragPos = change.position
                        hitNode(change.position)?.let(::appendNode)
                    },
                    onDragEnd = {
                        dragPos = null
                        if (selected.isNotEmpty()) {
                            currentCallback(selected.toList())
                        }
                    },
                    onDragCancel = {
                        dragPos = null
                        selected.clear()
                    },
                )
            },
    ) {
        val cellW = this.size.width / 3f
        val cellH = this.size.height / 3f
        val dotRadius = min(cellW, cellH) * 0.11f
        val haloRadius = min(cellW, cellH) * 0.28f
        val strokePx = min(cellW, cellH) * 0.085f

        fun centerOf(index: Int): Offset = Offset(
            x = (index % 3) * cellW + cellW / 2f,
            y = (index / 3) * cellH + cellH / 2f,
        )

        for (i in 0 until selected.lastIndex) {
            drawLine(
                color = lineColor,
                start = centerOf(selected[i]),
                end = centerOf(selected[i + 1]),
                strokeWidth = strokePx,
                cap = StrokeCap.Round,
            )
        }
        val active = dragPos
        if (active != null && selected.isNotEmpty()) {
            drawLine(
                color = lineColor.copy(alpha = 0.65f),
                start = centerOf(selected.last()),
                end = active,
                strokeWidth = strokePx,
                cap = StrokeCap.Round,
            )
        }

        for (index in 0..8) {
            val center = centerOf(index)
            val isSelected = index in selected
            if (isSelected) {
                drawCircle(color = haloColor, radius = haloRadius, center = center)
            }
            drawCircle(
                color = if (isSelected) lineColor else dotIdleColor,
                radius = if (isSelected) dotRadius * 1.18f else dotRadius,
                center = center,
            )
        }
    }
}

@Composable
fun PatternSetupDialog(
    onSaved: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    var firstPattern by remember { mutableStateOf<List<Int>?>(null) }
    var messageRes by remember { mutableIntStateOf(R.string.pattern_draw_hint) }
    var isError by remember { mutableStateOf(false) }
    var clearSignal by remember { mutableIntStateOf(0) }

    LaunchedEffect(isError, clearSignal) {
        if (isError) {
            delay(650.milliseconds)
            isError = false
            clearSignal++
            messageRes = if (firstPattern == null) R.string.pattern_draw_hint else R.string.pattern_confirm_hint
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                stringResource(
                    if (firstPattern == null) R.string.pattern_setup_title else R.string.pattern_confirm_title
                )
            )
        },
        text = {
            Column(
                Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text(
                    text = stringResource(messageRes),
                    color = if (isError) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                    style = MaterialTheme.typography.bodyMedium,
                    textAlign = TextAlign.Center,
                )
                PatternLockPad(
                    size = 232.dp,
                    isError = isError,
                    clearSignal = clearSignal,
                    onPatternComplete = { drawn ->
                        if (isError) return@PatternLockPad
                        val first = firstPattern
                        if (first == null) {
                            if (drawn.size < PatternLockHelper.MIN_DOTS) {
                                messageRes = R.string.pattern_too_short
                                isError = true
                            } else {
                                firstPattern = drawn
                                messageRes = R.string.pattern_confirm_hint
                                clearSignal++
                            }
                        } else {
                            if (drawn == first) {
                                onSaved(PatternLockHelper.encode(first))
                            } else {
                                messageRes = R.string.pattern_mismatch
                                isError = true
                            }
                        }
                    },
                )
            }
        },
        dismissButton = {
            if (firstPattern != null) {
                TextButton(onClick = {
                    firstPattern = null
                    isError = false
                    messageRes = R.string.pattern_draw_hint
                    clearSignal++
                }) { Text(stringResource(R.string.pattern_start_over)) }
            } else {
                TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) }
            }
        },
        confirmButton = {
            if (firstPattern != null) {
                TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) }
            }
        },
    )
}
