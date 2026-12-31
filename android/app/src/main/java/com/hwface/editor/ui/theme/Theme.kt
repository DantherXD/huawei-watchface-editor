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

// Shared shapes: cards 16 dp, tiles 24 dp, bottom sheets 28 dp.
val CardShape = RoundedCornerShape(16.dp)
val TileShape = RoundedCornerShape(24.dp)
val SheetShape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)
val PillShape = RoundedCornerShape(percent = 50)

// Design colours (dark, the default).
val AppBackground = Color(0xFF111318)
val AppSheet = Color(0xFF1D2024)
val AppCard = Color(0xFF282A2F)
val AppPrimary = Color(0xFFA8C8FF)
val AppOnPrimary = Color(0xFF06305F)
val AppSelected = Color(0xFF264777)
val AppOnSelected = Color(0xFFD6E3FF)
val AppChip = Color(0xFF282A2F)
val AppText = Color(0xFFE2E2E9)
val AppMuted = Color(0xFFC4C6CF)
val AppHandle = Color(0xFF8E9099)
val AppNavPill = Color(0xFF3D4758)
val AppPlay = Color(0xFFD9BDE3)
val AppOnPlay = Color(0xFF3D2946)
val AppDanger = Color(0xFF5C1A1B)
val AppOnDanger = Color(0xFFFFDAD6)

private val DarkColors = darkColorScheme(
    primary = AppPrimary,
    onPrimary = AppOnPrimary,
    primaryContainer = AppSelected,
    onPrimaryContainer = AppOnSelected,
    secondary = AppPrimary,
    onSecondary = AppOnPrimary,
    secondaryContainer = AppNavPill,
    onSecondaryContainer = AppText,
    tertiary = AppPlay,
    onTertiary = AppOnPlay,
    tertiaryContainer = Color(0xFF573E5C),
    onTertiaryContainer = Color(0xFFF2DAF7),
    background = AppBackground,
    onBackground = AppText,
    surface = AppSheet,
    onSurface = AppText,
    surfaceVariant = AppChip,
    onSurfaceVariant = AppMuted,
    surfaceContainerLow = Color(0xFF17191D),
    surfaceContainer = AppSheet,
    surfaceContainerHigh = AppCard,
    surfaceContainerHighest = AppCard,
    outline = Color(0xFF44474E),
    outlineVariant = Color(0xFF30343A),
    error = Color(0xFFFF8A8A),
    onError = Color(0xFF3A0000),
    errorContainer = AppDanger,
    onErrorContainer = AppOnDanger,
    inverseSurface = AppText,
    inverseOnSurface = AppSheet,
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
    tertiary = Color(0xFF6B4E7A),
    onTertiary = Color(0xFFFFFFFF),
    tertiaryContainer = Color(0xFFEED7F5),
    onTertiaryContainer = Color(0xFF2B1530),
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
