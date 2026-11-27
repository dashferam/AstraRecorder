package com.astra.recorder.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection

val AstraBlack = Color(0xFF050507)
val AstraSurface = Color(0xFF0F0B17)
val AstraSurfaceHigh = Color(0xFF1A1426)
val AstraOutline = Color(0xFF2E2442)
val AstraPurple = Color(0xFF7C3AED)
val AstraPurpleLight = Color(0xFFA78BFA)
val AstraWhite = Color(0xFFFFFFFF)
val AstraMuted = Color(0xFFB4A9C9)
val AstraGreen = Color(0xFF4ADE80)
val AstraRed = Color(0xFFF87171)
val AstraAmber = Color(0xFFFBBF24)

private val Scheme = darkColorScheme(
    primary = AstraPurple,
    onPrimary = AstraWhite,
    secondary = AstraPurpleLight,
    background = AstraBlack,
    onBackground = AstraWhite,
    surface = AstraSurface,
    onSurface = AstraWhite,
    surfaceVariant = AstraSurfaceHigh,
    onSurfaceVariant = AstraMuted,
    outline = AstraOutline,
    error = AstraRed
)

@Composable
fun AstraTheme(content: @Composable () -> Unit) {
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
        MaterialTheme(colorScheme = Scheme, content = content)
    }
}
