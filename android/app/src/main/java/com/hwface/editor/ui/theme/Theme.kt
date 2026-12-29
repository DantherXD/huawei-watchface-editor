package com.hwface.editor.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

enum class ThemeMode { Dark, Light, System }

// Shared shapes: cards 16 dp, bottom sheets 26 dp.
val CardShape = RoundedCornerShape(16.dp)
val SheetShape = RoundedCornerShape(topStart = 26.dp, topEnd = 26.dp)
val PillShape = RoundedCornerShape(percent = 50)

// Design colours (dark, the default).
val AppBackground = Color(0xFF0F1115)
val AppSheet = Color(0xFF1A1D24)
val AppCard = Color(0xFF222630)
val AppPrimary = Color(0xFFB1C8EE)
val AppOnPrimary = Color(0xFF14233D)
val AppSelected = Color(0xFF3E5375)
val AppChip = Color(0xFF262B36)
val AppText = Color(0xFFE8ECF2)
val AppMuted = Color(0xFF9AA4B2)

private val DarkColors = darkColorScheme(
    primary = AppPrimary,
    onPrimary = AppOnPrimary,
    primaryContainer = AppSelected,
    onPrimaryContainer = Color(0xFFE8EEFA),
    secondary = AppPrimary,
    onSecondary = AppOnPrimary,
    secondaryContainer = AppSelected,
    onSecondaryContainer = Color(0xFFE8EEFA),
    tertiary = Color(0xFFC7B8E8),
    onTertiary = Color(0xFF241A3A),
    background = AppBackground,
    onBackground = AppText,
    surface = AppSheet,
    onSurface = AppText,
    surfaceVariant = AppChip,
    onSurfaceVariant = AppMuted,
    surfaceContainerLow = Color(0xFF15181E),
    surfaceContainer = AppSheet,
    surfaceContainerHigh = AppCard,
    surfaceContainerHighest = AppCard,
    outline = Color(0xFF39404E),
    outlineVariant = Color(0xFF2A303B),
    error = Color(0xFFFF8A8A),
    onError = Color(0xFF3A0000),
    errorContainer = Color(0xFF5A1F24),
    onErrorContainer = Color(0xFFFFDAD6),
    inverseSurface = Color(0xFFE8ECF2),
    inverseOnSurface = Color(0xFF1A1D24),
)

private val LightColors = lightColorScheme(
    primary = Color(0xFF3E5375),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFD6E0F2),
    onPrimaryContainer = Color(0xFF14233D),
    secondary = Color(0xFF3E5375),
    onSecondary = Color(0xFFFFFFFF),
    secondaryContainer = Color(0xFFD6E0F2),
    onSecondaryContainer = Color(0xFF14233D),
    tertiary = Color(0xFF5A4A7A),
    onTertiary = Color(0xFFFFFFFF),
    background = Color(0xFFF2F4F8),
    onBackground = Color(0xFF14233D),
    surface = Color(0xFFFFFFFF),
    onSurface = Color(0xFF14233D),
    surfaceVariant = Color(0xFFE6EBF3),
    onSurfaceVariant = Color(0xFF566173),
    surfaceContainerLow = Color(0xFFF7F9FC),
    surfaceContainer = Color(0xFFFFFFFF),
    surfaceContainerHigh = Color(0xFFFFFFFF),
    surfaceContainerHighest = Color(0xFFFFFFFF),
    outline = Color(0xFFC5CDDA),
    outlineVariant = Color(0xFFD9DFE9),
    error = Color(0xFFB3261E),
    onError = Color(0xFFFFFFFF),
    errorContainer = Color(0xFFFFDAD6),
    onErrorContainer = Color(0xFF410002),
    inverseSurface = Color(0xFF14233D),
    inverseOnSurface = Color(0xFFF2F4F8),
)

private val AppShapes = Shapes(
    small = RoundedCornerShape(10.dp),
    medium = CardShape,
    large = RoundedCornerShape(20.dp),
)

@Composable
fun WatchfaceTheme(themeMode: ThemeMode = ThemeMode.Dark, content: @Composable () -> Unit) {
    val dark = when (themeMode) {
        ThemeMode.Dark -> true
        ThemeMode.Light -> false
        ThemeMode.System -> isSystemInDarkTheme()
    }
    MaterialTheme(colorScheme = if (dark) DarkColors else LightColors, shapes = AppShapes, content = content)
}
