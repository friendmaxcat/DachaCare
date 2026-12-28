package com.dachacare.app.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

private val DarkColors = darkColorScheme(
    primary = SagePrimary,
    onPrimary = NightBackground,
    primaryContainer = NightSurfaceVariant,
    onPrimaryContainer = SageLight,
    secondary = SageLight,
    onSecondary = NightBackground,
    secondaryContainer = Color(0xFF264036),
    onSecondaryContainer = TextPrimary,
    tertiary = WarmGold,
    onTertiary = NightBackground,
    background = NightBackground,
    onBackground = TextPrimary,
    surface = NightSurface,
    onSurface = TextPrimary,
    surfaceVariant = NightSurfaceVariant,
    onSurfaceVariant = TextSecondary,
    outline = NightOutline,
    error = SoftError,
    onError = NightBackground
)

@Composable
fun DachaTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = DarkColors,
        typography = Typography(),
        content = content
    )
}
