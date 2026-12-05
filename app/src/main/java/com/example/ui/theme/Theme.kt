package com.example.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp

private val CockpitDarkColorScheme = darkColorScheme(
    primary = CockpitCyan,
    onPrimary = CockpitBackground,
    primaryContainer = CockpitCyanDim,
    onPrimaryContainer = CockpitTextPrimary,
    secondary = CockpitAmber,
    onSecondary = CockpitBackground,
    secondaryContainer = ColorTokens.AmberContainer,
    onSecondaryContainer = CockpitAmber,
    tertiary = CockpitGreen,
    onTertiary = CockpitBackground,
    error = CockpitRed,
    onError = CockpitTextPrimary,
    errorContainer = ColorTokens.RedContainer,
    onErrorContainer = CockpitRed,
    background = CockpitBackground,
    onBackground = CockpitTextPrimary,
    surface = CockpitSurface,
    onSurface = CockpitTextPrimary,
    surfaceVariant = CockpitSurfaceElevated,
    onSurfaceVariant = CockpitTextSecondary,
    outline = CockpitBorder,
    outlineVariant = CockpitBorder
)

private object ColorTokens {
    val AmberContainer = androidx.compose.ui.graphics.Color(0xFF332600)
    val RedContainer = androidx.compose.ui.graphics.Color(0xFF380D16)
}

private val CockpitShapes = Shapes(
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(18.dp),
    large = RoundedCornerShape(24.dp),
    extraLarge = RoundedCornerShape(28.dp)
)

@Composable
fun EpikipikiTheme(
    content: @Composable () -> Unit
) {
    MaterialTheme(
        colorScheme = CockpitDarkColorScheme,
        typography = CockpitTypography,
        shapes = CockpitShapes,
        content = content
    )
}
