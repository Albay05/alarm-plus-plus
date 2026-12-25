package com.albay.alarm

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.ui.Modifier
import com.albay.alarm.ui.AlarmApp
import com.albay.alarm.ui.theme.AlarmTheme

/**
 * Uygulamanın tek Activity'si. Compose'da ekranlar Activity değil "Composable fonksiyon"dur;
 * Activity sadece bir kap görevi görür ve setContent ile arayüzü içine koyar.
 */
class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge() // içerik status/navigation bar arkasına kadar uzanır (modern görünüm)
        setContent {
            AlarmTheme {
                Surface(modifier = Modifier.fillMaxSize()) {
                    AlarmApp()
                }
            }
        }
    }
}
