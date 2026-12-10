package com.rikodev.business.book.android.core.design

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.unit.dp

object HisabShapes {
    val Card = RoundedCornerShape(16.dp)
    val Control = RoundedCornerShape(12.dp)
    val Pill = RoundedCornerShape(999.dp)
}

private val LightScheme = lightColorScheme(
    primary = HisabColors.PrimaryAction,
    onPrimary = HisabColors.SurfaceCard,
    primaryContainer = HisabColors.SkySoftTint,
    onPrimaryContainer = HisabColors.PrimaryPressed,
    secondary = HisabColors.TextSecondary,
    onSecondary = HisabColors.SurfaceCard,
    secondaryContainer = HisabColors.SkySoftTint,
    onSecondaryContainer = HisabColors.TextPrimary,
    background = HisabColors.BgCanvas,
    onBackground = HisabColors.TextPrimary,
    surface = HisabColors.SurfaceCard,
    onSurface = HisabColors.TextPrimary,
    surfaceVariant = HisabColors.BgCanvas,
    onSurfaceVariant = HisabColors.TextSecondary,
    surfaceContainer = HisabColors.SurfaceCard,
    surfaceContainerLow = HisabColors.SurfaceCard,
    surfaceContainerHigh = HisabColors.SurfaceCard,
    surfaceContainerHighest = HisabColors.BgCanvas,
    surfaceContainerLowest = HisabColors.SurfaceCard,
    outline = HisabColors.BorderHairline,
    outlineVariant = HisabColors.BorderHairline,
    error = HisabColors.DangerContent,
    errorContainer = HisabColors.DangerBg,
    onError = HisabColors.SurfaceCard,
    onErrorContainer = HisabColors.DangerContent,
)

/** Light-only theme (spec decision #5). */
@Composable
fun HisabTheme(content: @Composable () -> Unit) {
    val reduceMotion = rememberSystemReduceMotion()
    CompositionLocalProvider(LocalReduceMotion provides reduceMotion) {
        MaterialTheme(
            colorScheme = LightScheme,
            typography = HisabTypography,
            shapes = Shapes(
                small = HisabShapes.Control,
                medium = HisabShapes.Control,
                large = HisabShapes.Card,
            ),
            content = content,
        )
    }
}
