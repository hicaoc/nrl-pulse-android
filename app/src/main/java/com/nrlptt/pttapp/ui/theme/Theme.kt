package com.nrlptt.pttapp.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

val NrlBackground = Color(0xFFF2F2F7)
val NrlCard = Color.White
val NrlBlue = Color(0xFF0A84FF)
val NrlSky = Color(0xFF55B9F3)
val NrlText = Color(0xFF1C1C1E)
val NrlSecondary = Color(0xFF8E8E93)
val NrlGreen = Color(0xFF34C759)
val NrlOrange = Color(0xFFFF9500)
val NrlRed = Color(0xFFFF3B30)
val NrlPurple = Color(0xFFAF52DE)
val NrlTeal = Color(0xFF30B0C7)

private val Colors = lightColorScheme(
    primary = NrlBlue,
    onPrimary = Color.White,
    background = NrlBackground,
    onBackground = NrlText,
    surface = NrlCard,
    onSurface = NrlText,
    surfaceVariant = Color(0xFFE5E5EA),
    onSurfaceVariant = NrlSecondary,
    secondary = NrlTeal,
    error = NrlRed,
)

@Composable
fun NrlTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = Colors, content = content)
}
