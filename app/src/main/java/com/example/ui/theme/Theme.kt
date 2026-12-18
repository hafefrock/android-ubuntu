package com.example.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.unit.dp

val LocalTerminalScheme = staticCompositionLocalOf { TerminalSchemes.UbuntuYaru }

private val TermKitShapes = Shapes(
    small = RoundedCornerShape(8.dp),
    medium = RoundedCornerShape(12.dp),
    large = RoundedCornerShape(16.dp),
    extraLarge = RoundedCornerShape(24.dp)
)

@Composable
fun TermKitTheme(
    schemeId: String = "ubuntu",
    content: @Composable () -> Unit
) {
    val scheme = TerminalSchemes.byId(schemeId)
    val colorScheme = darkColorScheme(
        primary = scheme.accent,
        onPrimary = scheme.background,
        primaryContainer = scheme.accent.copy(alpha = 0.16f),
        onPrimaryContainer = scheme.accent,
        secondary = scheme.accentSecondary,
        onSecondary = scheme.background,
        secondaryContainer = scheme.accentSecondary.copy(alpha = 0.16f),
        onSecondaryContainer = scheme.accentSecondary,
        tertiary = scheme.warning,
        onTertiary = scheme.background,
        background = scheme.background,
        onBackground = scheme.textPrimary,
        surface = scheme.surface,
        onSurface = scheme.textPrimary,
        surfaceVariant = scheme.surfaceElevated,
        onSurfaceVariant = scheme.textSecondary,
        outline = scheme.border,
        outlineVariant = scheme.border.copy(alpha = 0.6f),
        error = scheme.error,
        onError = scheme.background
    )

    CompositionLocalProvider(LocalTerminalScheme provides scheme) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = TermKitTypography,
            shapes = TermKitShapes,
            content = content
        )
    }
}
