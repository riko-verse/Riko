package com.rikodev.music.android.core.designsystem.theme

import android.app.Activity
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import com.rikodev.music.android.core.designsystem.riko.theme.RikoMaterialTypography

// ─────────────────────────────────────────────────────────────────────────────
// RIKO MUSIC — LAVENDER & ROYAL PURPLE THEME ENGINE (v13)
// Supports live reactive switching between Dark, Light, System, and AMOLED.
// ─────────────────────────────────────────────────────────────────────────────

private val RikoEmeraldDarkColorScheme = darkColorScheme(
    primary = Color(0xFF8B5CF6),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFF2E1065),
    onPrimaryContainer = Color(0xFFF5F2FF),

    secondary = Color(0xFFA78BFA),
    onSecondary = Color(0xFF14092A),
    secondaryContainer = Color(0xFF1E1338),
    onSecondaryContainer = Color(0xFFF5F2FF),

    tertiary = Color(0xFFC4B5FD),
    onTertiary = Color(0xFF14092A),

    background = Color(0xFF06040C),
    onBackground = Color(0xFFF5F2FF),

    surface = Color(0xFF110B20),
    onSurface = Color(0xFFF5F2FF),

    surfaceVariant = Color(0xFF19112E),
    onSurfaceVariant = Color(0xB8E6DEFF),

    surfaceTint = Color(0x1A8B5CF6),

    error = ColorError,
    onError = Color.White,

    outline = Color(0x40A78BFA),
    outlineVariant = Color(0x26C4B5FD),
    scrim = Color(0xCC06040C)
)

private val RikoEmeraldAmoledColorScheme = RikoEmeraldDarkColorScheme.copy(
    background = Color(0xFF000000),
    surface = Color(0xFF080510),
    surfaceVariant = Color(0xFF100A1F)
)

private val RikoEmeraldLightColorScheme = lightColorScheme(
    primary = Color(0xFF7C3AED),
    onPrimary = Color.White,
    primaryContainer = Color(0xFFEDE9FE),
    onPrimaryContainer = Color(0xFF140D26),

    secondary = Color(0xFF8B5CF6),
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFE6DDFD),
    onSecondaryContainer = Color(0xFF140D26),

    tertiary = Color(0xFF6D28D9),
    onTertiary = Color.White,

    background = Color(0xFFF5F2FD),
    onBackground = Color(0xFF140D26),

    surface = Color(0xFFF8F6FF),
    onSurface = Color(0xFF140D26),

    surfaceVariant = Color(0xFFECE6FC),
    onSurfaceVariant = Color(0xFF473B66),

    surfaceTint = Color(0x147C3AED),

    error = ColorError,
    onError = Color.White,

    outline = Color(0x457C3AED),
    outlineVariant = Color(0x297C3AED),
    scrim = Color(0x66140D26)
)

// ── Dynamic Color & Theme State ───────────────────────────────────────────────
data class DynamicColors(
    val dominantColor: Color = DynamicColorDefault,
    val vibrantColor: Color = AccentCyan,
    val darkVibrantColor: Color = AccentCyanDim,
    val lightVibrantColor: Color = Color(0xFFC4B5FD),
    val mutedColor: Color = Color(0xFFA78BFA),
    val darkMutedColor: Color = Color(0xFF140D26)
)

val LocalDynamicColors = compositionLocalOf { DynamicColors() }
val LocalIsLightTheme = compositionLocalOf { false }

@Composable
fun RikoMusicTheme(
    darkTheme: Boolean = true,
    amoled: Boolean = false,
    dynamicColors: DynamicColors = DynamicColors(),
    content: @Composable () -> Unit
) {
    val view = LocalView.current
    val isLight = !darkTheme
    val colorScheme = when {
        isLight -> RikoEmeraldLightColorScheme
        amoled -> RikoEmeraldAmoledColorScheme
        else -> RikoEmeraldDarkColorScheme
    }

    if (!view.isInEditMode) {
        SideEffect {
            val window = (view.context as? Activity)?.window
            if (window != null) {
                window.statusBarColor = Color.Transparent.toArgb()
                window.navigationBarColor = Color.Transparent.toArgb()
                WindowCompat.setDecorFitsSystemWindows(window, false)

                WindowCompat.getInsetsController(window, view).apply {
                    systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
                    hide(WindowInsetsCompat.Type.navigationBars())
                    isAppearanceLightStatusBars = isLight
                    isAppearanceLightNavigationBars = isLight
                }
            }
        }
    }

    CompositionLocalProvider(
        LocalDynamicColors provides dynamicColors,
        LocalIsLightTheme provides isLight
    ) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = RikoMaterialTypography,
            content = content
        )
    }
}