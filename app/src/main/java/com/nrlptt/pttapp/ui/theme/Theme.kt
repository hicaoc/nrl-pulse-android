package com.nrlptt.pttapp.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color

// Accent palette constants (usable from both Composable and non-Composable helpers)
val NrlBlue = Color(0xFF0A84FF)
val NrlSky = Color(0xFF55B9F3)
val NrlGreen = Color(0xFF34C759)
val NrlOrange = Color(0xFFFF9500)
val NrlRed = Color(0xFFFF3B30)
val NrlPurple = Color(0xFFAF52DE)
val NrlTeal = Color(0xFF30B0C7)

@Immutable
data class NrlColors(
    val isDark: Boolean,
    val background: Color,
    val card: Color,
    val elevated: Color,
    val text: Color,
    val secondary: Color,
    val border: Color,
    val divider: Color,
    val codeBackground: Color,
    val pttIdleColors: List<Color>,
    val pttTxColors: List<Color>,
)

val LightNrlColors = NrlColors(
    isDark = false,
    background = Color(0xFFF2F2F7),
    card = Color(0xFFFFFFFF),
    elevated = Color(0xFFE6E6EC),
    text = Color(0xFF1C1C1E),
    secondary = Color(0xFF8E8E93),
    border = Color(0x14000000),
    divider = Color(0x12000000),
    codeBackground = Color(0xFFF5F6F8),
    pttIdleColors = listOf(Color(0xFFEAF5FF), Color(0xFFD9ECFF), Color(0xFFF0EFFF)),
    pttTxColors = listOf(Color(0xFFFFD6D2), Color(0xFFFFEFED)),
)

val DarkNrlColors = NrlColors(
    isDark = true,
    background = Color(0xFF0B0D12),
    card = Color(0xFF171A21),
    elevated = Color(0xFF232733),
    text = Color(0xFFF2F4F8),
    secondary = Color(0xFF98A0B0),
    border = Color(0x22FFFFFF),
    divider = Color(0x18FFFFFF),
    codeBackground = Color(0xFF101319),
    pttIdleColors = listOf(Color(0xFF162438), Color(0xFF1A2D46), Color(0xFF1E243B)),
    pttTxColors = listOf(Color(0xFF4A181A), Color(0xFF321316)),
)

val LocalNrlColors = staticCompositionLocalOf { LightNrlColors }

val NrlIsDark: Boolean
    @Composable get() = LocalNrlColors.current.isDark

val NrlBackground: Color
    @Composable get() = LocalNrlColors.current.background

val NrlCard: Color
    @Composable get() = LocalNrlColors.current.card

val NrlElevated: Color
    @Composable get() = LocalNrlColors.current.elevated

val NrlText: Color
    @Composable get() = LocalNrlColors.current.text

val NrlSecondary: Color
    @Composable get() = LocalNrlColors.current.secondary

val NrlBorder: Color
    @Composable get() = LocalNrlColors.current.border

val NrlDivider: Color
    @Composable get() = LocalNrlColors.current.divider

val NrlCodeBackground: Color
    @Composable get() = LocalNrlColors.current.codeBackground

private val LightColorScheme = lightColorScheme(
    primary = NrlBlue,
    onPrimary = Color.White,
    background = LightNrlColors.background,
    onBackground = LightNrlColors.text,
    surface = LightNrlColors.card,
    onSurface = LightNrlColors.text,
    surfaceVariant = Color(0xFFE5E5EA),
    onSurfaceVariant = LightNrlColors.secondary,
    secondary = NrlTeal,
    error = NrlRed,
)

private val DarkColorScheme = darkColorScheme(
    primary = Color(0xFF3B9EFF),
    onPrimary = Color.White,
    background = DarkNrlColors.background,
    onBackground = DarkNrlColors.text,
    surface = DarkNrlColors.card,
    onSurface = DarkNrlColors.text,
    surfaceVariant = DarkNrlColors.elevated,
    onSurfaceVariant = DarkNrlColors.secondary,
    secondary = Color(0xFF40CBE0),
    error = Color(0xFFFF453A),
    outline = DarkNrlColors.border,
    outlineVariant = DarkNrlColors.divider,
)

@Composable
fun NrlTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit,
) {
    val palette = if (darkTheme) DarkNrlColors else LightNrlColors
    val colorScheme = if (darkTheme) DarkColorScheme else LightColorScheme
    CompositionLocalProvider(LocalNrlColors provides palette) {
        MaterialTheme(colorScheme = colorScheme, content = content)
    }
}
