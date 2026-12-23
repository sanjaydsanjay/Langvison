package com.linguavision.ai.core.designsystem.theme

import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color

// LinguaVision AI — Dark Navy + Purple/Cyan Brand Palette
val NavyVoid = Color(0xFF060913)
val NavyBackground = Color(0xFF0A0F1E)
val NavySurface = Color(0xFF11182C)
val NavySurfaceHigh = Color(0xFF18223D)
val NavySurfaceBorder = Color(0xFF253257)

val AccentPurple = Color(0xFF7C3AED)
val AccentPurpleSoft = Color(0xFFA78BFA)
val AccentCyan = Color(0xFF06B6D4)
val AccentCyanBright = Color(0xFF22D3EE)

val TextPrimary = Color(0xFFF8FAFC)
val TextSecondary = Color(0xFF94A3B8)
val TextMuted = Color(0xFF64748B)

val StatusSuccess = Color(0xFF10B981)
val StatusWarning = Color(0xFFF59E0B)
val StatusError = Color(0xFFEF4444)

val BrandGradientBrush = Brush.horizontalGradient(
    colors = listOf(AccentPurple, AccentCyan)
)

val BrandDiagonalGradient = Brush.linearGradient(
    colors = listOf(AccentPurple, Color(0xFF4F46E5), AccentCyan)
)

val NavyGlowBackground = Brush.verticalGradient(
    colors = listOf(
        Color(0xFF121536),
        NavyBackground,
        NavyVoid
    )
)
