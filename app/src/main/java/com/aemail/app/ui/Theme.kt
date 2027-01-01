package com.aemail.app.ui

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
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

/** M3 type scale tuned for Arabic: generous line heights, one family. */
private val AETypography = Typography(
    headlineMedium = TextStyle(fontWeight = FontWeight.Bold, fontSize = 28.sp, lineHeight = 36.sp),
    titleLarge = TextStyle(fontWeight = FontWeight.SemiBold, fontSize = 22.sp, lineHeight = 30.sp),
    titleMedium = TextStyle(fontWeight = FontWeight.SemiBold, fontSize = 16.sp, lineHeight = 24.sp),
    titleSmall = TextStyle(fontWeight = FontWeight.Medium, fontSize = 14.sp, lineHeight = 22.sp),
    bodyLarge = TextStyle(fontSize = 16.sp, lineHeight = 26.sp),
    bodyMedium = TextStyle(fontSize = 14.sp, lineHeight = 22.sp),
    bodySmall = TextStyle(fontSize = 12.sp, lineHeight = 18.sp),
    labelLarge = TextStyle(fontWeight = FontWeight.Medium, fontSize = 14.sp, lineHeight = 20.sp),
    labelSmall = TextStyle(fontWeight = FontWeight.Medium, fontSize = 11.sp, lineHeight = 16.sp)
)

/** The only fixed colours left: the Google sign-in button keeps its brand look. */
object BrandColors {
    val googleBlue = Color(0xFF4285F4)
    val googleButtonSurface = Color(0xFFF1F3F4)
    val googleButtonContent = Color(0xFF1F1F1F)
}

@Composable
fun AEMailTheme(mode: Int, content: @Composable () -> Unit) {
    val dark = when (mode) {
        Settings.THEME_LIGHT -> false
        Settings.THEME_DARK -> true
        else -> isSystemInDarkTheme()
    }
    val context = LocalContext.current
    val base = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        if (dark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
    } else {
        if (dark) DarkColors else LightColors
    }
    val scheme = if (mode == Settings.THEME_AMOLED) {
        base.copy(
            background = Color.Black,
            surface = Color.Black,
            surfaceContainerLowest = Color.Black,
            surfaceContainerLow = Color(0xFF070707),
            surfaceContainer = Color(0xFF0C0C0C),
            surfaceContainerHigh = Color(0xFF141414),
            surfaceContainerHighest = Color(0xFF1C1C1C)
        )
    } else {
        base
    }
    MaterialTheme(colorScheme = scheme, typography = AETypography, content = content)
}
