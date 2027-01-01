package com.pinok.tvmusic.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

val VkBlue = Color(0xFF0077FF)
val VkBlueDark = Color(0xFF0057C2)
val BgDark = Color(0xFF0B0F1A)
val SurfaceDark = Color(0xFF141A2A)
val SurfaceDark2 = Color(0xFF1D2436)
val TextPrimary = Color(0xFFF2F5FF)
val TextSecondary = Color(0xFF9AA6C3)
val Accent = Color(0xFF4DA3FF)
val Danger = Color(0xFFFF6B6B)

private val PinokColors = darkColorScheme(
    primary = VkBlue,
    onPrimary = Color.White,
    secondary = Accent,
    onSecondary = Color.Black,
    background = BgDark,
    onBackground = TextPrimary,
    surface = SurfaceDark,
    onSurface = TextPrimary,
    surfaceVariant = SurfaceDark2,
    onSurfaceVariant = TextSecondary,
    error = Danger,
    onError = Color.White,
)

@Composable
fun PinokTvTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = PinokColors, content = content)
}
