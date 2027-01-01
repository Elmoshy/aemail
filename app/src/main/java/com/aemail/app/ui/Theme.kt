package com.aemail.app.ui

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import com.aemail.app.settings.Settings

private val LightColors = lightColorScheme(
    primary = Color(0xFF1F5F8B),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFD3E4F5),
    onPrimaryContainer = Color(0xFF0A2540),
    secondary = Color(0xFF4F6B7D),
    onSecondary = Color(0xFFFFFFFF),
    background = Color(0xFFF7F9FB),
    onBackground = Color(0xFF11181C),
    surface = Color(0xFFFFFFFF),
    onSurface = Color(0xFF11181C),
    surfaceVariant = Color(0xFFEDF1F5),
    onSurfaceVariant = Color(0xFF44525E),
    outline = Color(0xFFBFC9D2),
    error = Color(0xFFB3261E)
)

private val DarkColors = darkColorScheme(
    primary = Color(0xFF8FC6EE),
    onPrimary = Color(0xFF06263D),
    primaryContainer = Color(0xFF16405C),
    onPrimaryContainer = Color(0xFFD3E4F5),
    secondary = Color(0xFFA8C0CF),
    onSecondary = Color(0xFF10222E),
    background = Color(0xFF0D1418),
    onBackground = Color(0xFFE1E6EA),
    surface = Color(0xFF131B21),
    onSurface = Color(0xFFE1E6EA),
    surfaceVariant = Color(0xFF1E282F),
    onSurfaceVariant = Color(0xFFB7C3CC),
    outline = Color(0xFF3B4750),
    error = Color(0xFFF2B8B5)
)

@Composable
fun AEMailTheme(mode: Int, content: @Composable () -> Unit) {
    val dark = when (mode) {
        Settings.THEME_LIGHT -> false
        Settings.THEME_DARK -> true
        else -> isSystemInDarkTheme()
    }
    val context = LocalContext.current
    val scheme = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        if (dark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
    } else {
        if (dark) DarkColors else LightColors
    }
    MaterialTheme(colorScheme = scheme, typography = Typography(), content = content)
}
