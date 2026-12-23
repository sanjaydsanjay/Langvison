package com.linguavision.ai.core.designsystem.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

private val LinguaDarkColorScheme = darkColorScheme(
    primary = AccentPurple,
    onPrimary = TextPrimary,
    primaryContainer = NavySurfaceHigh,
    onPrimaryContainer = AccentPurpleSoft,
    secondary = AccentCyan,
    onSecondary = NavyVoid,
    secondaryContainer = Color(0xFF0E3A4A),
    onSecondaryContainer = AccentCyanBright,
    tertiary = AccentCyanBright,
    background = NavyBackground,
    onBackground = TextPrimary,
    surface = NavySurface,
    onSurface = TextPrimary,
    surfaceVariant = NavySurfaceHigh,
    onSurfaceVariant = TextSecondary,
    outline = NavySurfaceBorder,
    error = StatusError,
    onError = TextPrimary
)

private val LinguaShapes = Shapes(
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(22.dp),
    extraLarge = RoundedCornerShape(28.dp)
)

@Composable
fun LinguaVisionTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = LinguaDarkColorScheme,
        typography = LinguaTypography,
        shapes = LinguaShapes,
        content = content
    )
}
