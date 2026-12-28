package com.hwface.editor.ui.theme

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

enum class ThemeMode { Dark, Light, System }

private val DarkColors = darkColorScheme(
    primary = Color(0xFF4DB0FF),
    onPrimary = Color(0xFF00223A),
    primaryContainer = Color(0xFF0B4A73),
    onPrimaryContainer = Color(0xFFD6ECFF),
    secondary = Color(0xFF7BD88F),
    onSecondary = Color(0xFF00391A),
    secondaryContainer = Color(0xFF17532F),
    onSecondaryContainer = Color(0xFFCCFFDA),
    tertiary = Color(0xFFB48CFF),
    onTertiary = Color(0xFF2E1460),
    background = Color(0xFF0E1116),
    onBackground = Color(0xFFE6EAF0),
    surface = Color(0xFF14181F),
    onSurface = Color(0xFFE6EAF0),
    surfaceVariant = Color(0xFF1D232D),
    onSurfaceVariant = Color(0xFFB9C2CF),
    outline = Color(0xFF3A4350),
    outlineVariant = Color(0xFF28303B),
    surfaceContainer = Color(0xFF171C24),
    surfaceContainerHigh = Color(0xFF1C222C),
    error = Color(0xFFFF6B6B),
    onError = Color(0xFF3A0000),
)

private val LightColors = lightColorScheme(
    primary = Color(0xFF0061A4),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFD1E4FF),
    onPrimaryContainer = Color(0xFF001D36),
    secondary = Color(0xFF1F7A3E),
    background = Color(0xFFF7F9FC),
    onBackground = Color(0xFF171C22),
    surface = Color(0xFFFFFFFF),
    onSurface = Color(0xFF171C22),
    surfaceVariant = Color(0xFFDDE3EA),
    onSurfaceVariant = Color(0xFF41474D),
    outline = Color(0xFF71787E),
)

@Composable
fun WatchfaceTheme(themeMode: ThemeMode = ThemeMode.Dark, content: @Composable () -> Unit) {
    val ctx = LocalContext.current
    val dark = when (themeMode) {
        ThemeMode.Dark -> true
        ThemeMode.Light -> false
        ThemeMode.System -> isSystemInDarkTheme()
    }
    val colors = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        if (dark) dynamicDarkColorScheme(ctx) else dynamicLightColorScheme(ctx)
    } else {
        if (dark) DarkColors else LightColors
    }
    MaterialTheme(colorScheme = colors, content = content)
}
