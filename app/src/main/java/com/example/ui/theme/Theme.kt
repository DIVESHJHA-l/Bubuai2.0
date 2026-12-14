package com.example.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp

private val BubuDarkColorScheme = darkColorScheme(
    primary = ArcCyan,
    onPrimary = ObsidianVoid,
    primaryContainer = ArcCyanSoft,
    onPrimaryContainer = IceTextPrimary,
    secondary = AmberPulse,
    onSecondary = ObsidianVoid,
    secondaryContainer = AmberSoft,
    onSecondaryContainer = AmberPulse,
    tertiary = EmeraldVerified,
    onTertiary = ObsidianVoid,
    tertiaryContainer = EmeraldSoft,
    onTertiaryContainer = EmeraldVerified,
    error = CoralAlert,
    onError = ObsidianVoid,
    errorContainer = CoralSoft,
    onErrorContainer = CoralAlert,
    background = ObsidianVoid,
    onBackground = IceTextPrimary,
    surface = ObsidianSurface,
    onSurface = IceTextPrimary,
    surfaceVariant = ObsidianContainer,
    onSurfaceVariant = IceTextSecondary,
    surfaceContainerLow = ObsidianSurface,
    surfaceContainer = ObsidianContainer,
    surfaceContainerHigh = ObsidianContainerHigh,
    outline = ObsidianOutline,
    outlineVariant = ObsidianOutline.copy(alpha = 0.5f)
)

private val BubuShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(18.dp),
    large = RoundedCornerShape(24.dp),
    extraLarge = RoundedCornerShape(32.dp)
)

@Composable
fun BubuTheme(
    content: @Composable () -> Unit
) {
    MaterialTheme(
        colorScheme = BubuDarkColorScheme,
        typography = BubuTypography,
        shapes = BubuShapes,
        content = content
    )
}
