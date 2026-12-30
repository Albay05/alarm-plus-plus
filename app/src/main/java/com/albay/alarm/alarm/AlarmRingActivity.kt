package com.albay.alarm.alarm

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Build
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.albay.alarm.R
import com.albay.alarm.data.AppThemeMode
import com.albay.alarm.data.SettingsRepository
import com.albay.alarm.ui.PatternLockHelper
import com.albay.alarm.ui.PatternLockPad
import com.albay.alarm.ui.theme.AlarmTheme
import kotlinx.coroutines.delay

/** Kilit ekranının üstünde açılan "Kapat / Desenle Kapat / Ertele" ekranı. */
class AlarmRingActivity : ComponentActivity() {
    private var payload by mutableStateOf(AlarmRingPayload())
    private var silentNote by mutableStateOf<String?>(null)
    private var patternError by mutableStateOf(false)
    private var patternClearSignal by mutableIntStateOf(0)

    private val stopped = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) = finish()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        configureLockScreen()
        readAlarmExtras(intent)

        ContextCompat.registerReceiver(
            this,
            stopped,
            IntentFilter(AlarmService.ACTION_STOPPED),
            ContextCompat.RECEIVER_NOT_EXPORTED,
        )

        setContent {
            val settings = remember { SettingsRepository(applicationContext) }
            val themeMode by settings.themeMode.collectAsState(initial = AppThemeMode.SYSTEM)
            val darkTheme = when (themeMode) {
                AppThemeMode.SYSTEM -> isSystemInDarkTheme()
                AppThemeMode.LIGHT -> false
                AppThemeMode.DARK -> true
            }

            LaunchedEffect(patternError) {
                if (patternError) {
                    delay(650)
                    patternError = false
                    patternClearSignal++
                }
            }

            AlarmTheme(darkTheme = darkTheme) {
                Surface(Modifier.fillMaxSize()) {
                    Column(
                        Modifier
                            .fillMaxSize()
                            .systemBarsPadding()
                            .padding(32.dp),
                        verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Text(
                            payload.title,
                            style = MaterialTheme.typography.displayMedium,
                            textAlign = TextAlign.Center,
                        )
                        if (payload.label.isNotBlank()) {
                            Text(
                                payload.label,
                                style = MaterialTheme.typography.headlineSmall,
                                textAlign = TextAlign.Center,
                            )
                        }
                        silentNote?.takeIf { it.isNotBlank() }?.let { note ->
                            Text(
                                note,
                                style = MaterialTheme.typography.bodyLarge,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                textAlign = TextAlign.Center,
                            )
                        }

                        if (payload.requiresPattern) {
                            Text(
                                stringResource(
                                    if (patternError) R.string.pattern_ring_wrong else R.string.pattern_ring_title
                                ),
                                color = if (patternError) MaterialTheme.colorScheme.error
                                else MaterialTheme.colorScheme.onSurfaceVariant,
                                style = MaterialTheme.typography.titleMedium,
                                textAlign = TextAlign.Center,
                            )
                            PatternLockPad(
                                size = 256.dp,
                                isError = patternError,
                                clearSignal = patternClearSignal,
                                onPatternComplete = { drawn ->
                                    if (patternError) return@PatternLockPad
                                    val expected = PatternLockHelper.parse(payload.dismissPattern)
                                    if (drawn == expected) {
                                        startService(AlarmService.dismissIntent(this@AlarmRingActivity, payload.id))
                                        finish()
                                    } else {
                                        patternError = true
                                    }
                                },
                            )
                        } else {
                            Button(
                                onClick = {
                                    startService(AlarmService.dismissIntent(this@AlarmRingActivity, payload.id))
                                    finish()
                                },
                                modifier = Modifier.fillMaxWidth(),
                            ) { Text(stringResource(R.string.dismiss)) }
                        }

                        if (payload.snoozeEnabled) {
                            OutlinedButton(
                                onClick = {
                                    startService(AlarmService.snoozeIntent(this@AlarmRingActivity, payload))
                                    finish()
                                },
                                modifier = Modifier.fillMaxWidth(),
                            ) { Text(stringResource(R.string.snooze_minutes, payload.snoozeMinutes)) }
                        }
                    }
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        readAlarmExtras(intent)
    }

    override fun onDestroy() {
        unregisterReceiver(stopped)
        super.onDestroy()
    }

    private fun readAlarmExtras(source: Intent?) {
        payload = AlarmRingPayload.fromIntent(source)
        silentNote = source?.getStringExtra(AlarmService.EXTRA_SILENT_NOTE)
        patternError = false
        patternClearSignal++
    }

    private fun configureLockScreen() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
            setShowWhenLocked(true)
            setTurnScreenOn(true)
        } else {
            @Suppress("DEPRECATION")
            window.addFlags(
                WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED or
                        WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON,
            )
        }
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
    }
}
