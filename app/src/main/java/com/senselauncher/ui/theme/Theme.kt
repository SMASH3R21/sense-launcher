package com.senselauncher.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

val SkyAccent = Color(0xFF38BDF8)
val IndigoAccent = Color(0xFF818CF8)
val EmeraldAccent = Color(0xFF34D399)
val GlassSurface = Color(0xCC0F172A)
val GlassCard = Color(0xAA1E293B)
val GlassBorder = Color(0x33FFFFFF)
val TextPrimary = Color(0xFFF8FAFC)
val TextSecondary = Color(0xFFCBD5E1)
val TextMuted = Color(0xFF94A3B8)

private val SenseDarkColorScheme = darkColorScheme(
    primary = SkyAccent,
    secondary = IndigoAccent,
    tertiary = EmeraldAccent,
    background = Color.Transparent,
    surface = Color(0xFF0F172A),
    surfaceVariant = Color(0xFF1E293B),
    onPrimary = Color(0xFF020617),
    onSecondary = Color(0xFFFFFFFF),
    onBackground = TextPrimary,
    onSurface = TextPrimary,
    onSurfaceVariant = TextSecondary
)

@Composable
fun SenseLauncherTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = SenseDarkColorScheme,
        content = content
    )
}
