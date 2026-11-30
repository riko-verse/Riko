package com.rikodev.music.android.core.designsystem.riko.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat

private val RikoDarkColorScheme = darkColorScheme(
    primary = RikoPurple,
    onPrimary = Color.White,
    primaryContainer = RikoPurpleDeep,
    onPrimaryContainer = RikoDarkTextPrimary,

    secondary = RikoBlue,
    onSecondary = Color.White,
    secondaryContainer = RikoBlue.copy(alpha = 0.16f),
    onSecondaryContainer = RikoDarkTextPrimary,

    tertiary = RikoPurpleBright,
    onTertiary = Color.White,
    tertiaryContainer = RikoPurple.copy(alpha = 0.16f),
    onTertiaryContainer = RikoDarkTextPrimary,

    background = RikoBackground,
    onBackground = RikoDarkTextPrimary,

    surface = RikoDarkSurface,
    onSurface = RikoDarkTextPrimary,
    surfaceVariant = RikoDarkSurfaceElevated,
    onSurfaceVariant = RikoDarkTextSecondary,
    surfaceContainerLowest = RikoBackground,
    surfaceContainerLow = RikoBackgroundElevated,
    surfaceContainer = RikoDarkSurface,
    surfaceContainerHigh = RikoDarkSurfaceElevated,
    surfaceContainerHighest = RikoDarkSurfaceStrong,
    surfaceTint = Color.Transparent,

    inverseSurface = RikoDarkTextPrimary,
    inverseOnSurface = RikoBackground,

    outline = RikoDarkGlassBorder,
    outlineVariant = RikoDarkGlass,

    error = RikoError,
    onError = Color.White,
    errorContainer = RikoError.copy(alpha = 0.16f),
    onErrorContainer = RikoDarkTextPrimary,

    scrim = Color(0xCC06040C)
)

@Composable
fun RikoTheme(
    forceDark: Boolean = true,
    content: @Composable () -> Unit
) {
    @Suppress("UNUSED_EXPRESSION")
    isSystemInDarkTheme()

    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val window = (view.context as? android.app.Activity)?.window
            if (window != null) {
                WindowCompat.getInsetsController(window, view).isAppearanceLightStatusBars = false
                window.statusBarColor = android.graphics.Color.TRANSPARENT
            }
        }
    }

    MaterialTheme(
        colorScheme = RikoDarkColorScheme,
        typography = RikoMaterialTypography,
        shapes = RikoMaterialShapes,
        content = content
    )
}