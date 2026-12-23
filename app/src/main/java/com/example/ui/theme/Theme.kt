package com.example.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

private fun buildStudioColorScheme(accent: Color) = darkColorScheme(
    primary = accent,
    onPrimary = StudioObsidian,
    primaryContainer = StudioCardElevated,
    onPrimaryContainer = StudioAmberGlow,
    secondary = StudioCyan,
    onSecondary = StudioObsidian,
    secondaryContainer = StudioCard,
    onSecondaryContainer = StudioCyan,
    tertiary = StudioViolet,
    onTertiary = StudioObsidian,
    background = StudioObsidian,
    onBackground = TextPrimary,
    surface = StudioRackBg,
    onSurface = TextPrimary,
    surfaceVariant = StudioPanel,
    onSurfaceVariant = TextSecondary,
    outline = StudioBorder,
    outlineVariant = StudioBorderSubtle,
    error = StudioCrimson,
    onError = TextPrimary
)

private val StudioShapes = Shapes(
    extraSmall = RoundedCornerShape(4.dp),
    small = RoundedCornerShape(6.dp),
    medium = RoundedCornerShape(10.dp),
    large = RoundedCornerShape(14.dp),
    extraLarge = RoundedCornerShape(18.dp)
)

@Composable
fun MyApplicationTheme(
    accentOverride: Color = StudioAmber,
    content: @Composable () -> Unit
) {
    MaterialTheme(
        colorScheme = buildStudioColorScheme(accentOverride),
        typography = StudioTypography,
        shapes = StudioShapes,
        content = content
    )
}
