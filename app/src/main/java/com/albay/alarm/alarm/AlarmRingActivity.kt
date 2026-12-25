package com.albay.alarm.alarm

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.albay.alarm.R
import com.albay.alarm.ui.theme.AlarmTheme

/** Kilit ekranının üstünde açılan "Kapat / Ertele" ekranı. */
class AlarmRingActivity : ComponentActivity() {
    private val stopped = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) = finish()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        // Kilit ekranında göster ve ekranı aç (API 27+ için manifest nitelikleri de var)
        setShowWhenLocked(true)
        setTurnScreenOn(true)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)

        ContextCompat.registerReceiver(
            this, stopped, IntentFilter(AlarmService.ACTION_STOPPED), ContextCompat.RECEIVER_NOT_EXPORTED,
        )

        val title = intent.getStringExtra(AlarmScheduler.EXTRA_TITLE).orEmpty()
        val label = intent.getStringExtra(AlarmScheduler.EXTRA_LABEL).orEmpty()
        setContent {
            AlarmTheme {
                Surface(Modifier.fillMaxSize()) {
                    Column(
                        Modifier.fillMaxSize().padding(32.dp),
                        verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Text(title, style = MaterialTheme.typography.displayMedium, textAlign = TextAlign.Center)
                        if (label.isNotBlank()) {
                            Text(label, style = MaterialTheme.typography.headlineSmall, textAlign = TextAlign.Center)
                        }
                        Button(
                            onClick = { startService(AlarmService.dismissIntent(this@AlarmRingActivity)); finish() },
                            modifier = Modifier.fillMaxWidth(),
                        ) { Text(stringResource(R.string.dismiss)) }
                        OutlinedButton(
                            onClick = { startService(AlarmService.snoozeIntent(this@AlarmRingActivity)); finish() },
                            modifier = Modifier.fillMaxWidth(),
                        ) { Text(stringResource(R.string.snooze_minutes, AlarmService.SNOOZE_MINUTES)) }
                    }
                }
            }
        }
    }

    override fun onDestroy() {
        unregisterReceiver(stopped)
        super.onDestroy()
    }
}
