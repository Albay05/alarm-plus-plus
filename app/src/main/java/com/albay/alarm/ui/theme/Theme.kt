package com.albay.alarm.ui.theme

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext

// Android 12 altı için yedek renkler (yeşil tonlu, sade).
private val LightColors = lightColorScheme(primary = Color(0xFF1B6B50))
private val DarkColors = darkColorScheme(primary = Color(0xFF7FD8B5))

/**
 * Uygulamanın tüm ekranlarını saran tema.
 * Android 12+ cihazlarda kullanıcının duvar kağıdından "dinamik renk" alınır,
 * eski cihazlarda yukarıdaki sabit renkler kullanılır.
 */
@Composable
fun AlarmTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit,
) {
    val colorScheme = when {
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> {
            val context = LocalContext.current
            if (darkTheme) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        }
        darkTheme -> DarkColors
        else -> LightColors
    }
    MaterialTheme(colorScheme = colorScheme, content = content)
}
