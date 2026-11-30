package com.rikodev.music.android.core.designsystem.riko.theme

import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import com.rikodev.music.android.core.designsystem.theme.LocalIsLightTheme

// ─────────────────────────────────────────────────────────────────────────────
// RIKO — LAVENDER & ROYAL PURPLE LIQUID GLASS DESIGN SYSTEM (v13)
// All legacy token names preserved; foreground & glass tokens now automatically
// adapt between Dark Mode (pearl-white ink on obsidian-violet) and Light Mode
// (deep charcoal-indigo ink on frosted pearl-lavender).
// ─────────────────────────────────────────────────────────────────────────────

// Canvas — Obsidian-Violet dark fallback stops
val CanvasTop = Color(0xFF05030B)
val CanvasMid = Color(0xFF080512)
val CanvasLowMid = Color(0xFF0E091D)
val CanvasBottom = Color(0xFF040209)

val RikoCanvasGradient = Brush.verticalGradient(
    0f to CanvasTop,
    0.30f to CanvasMid,
    0.60f to CanvasLowMid,
    1f to CanvasBottom
)

/** Ambient glow blob color — royal lavender-violet. */
val RikoGlowBlob = Color(0xFF8B5CF6)
val RikoShadowBlob = Color.Black.copy(alpha = 0.35f)

val RikoBackground = CanvasMid
val RikoBackgroundElevated = Color(0xFF130D24)

// Primary Brand Gradient — Royal Violet -> Soft Luminous Lavender
val AccentViolet = Color(0xFF7C3AED)   // stop 0% (Royal Purple Primary)
val AccentMagenta = Color(0xFFA78BFA)  // stop 100% (Soft Lavender Bright)

val RikoAuroraColors = listOf(AccentViolet, AccentMagenta)

fun rikoAuroraBrush(horizontal: Boolean = true): Brush =
    if (horizontal) Brush.horizontalGradient(RikoAuroraColors)
    else Brush.horizontalGradient(listOf(AccentMagenta, AccentViolet))

// Brand accent tokens — Lavender & Royal Purple
val RikoPurple = Color(0xFF8B5CF6)
val RikoPurpleBright = Color(0xFFA78BFA)
val RikoPurpleDeep = Color(0xFF6D28D9)
val RikoBlue = Color(0xFFC084FC)
val RikoBlueSoft = Color(0xFFDDD6FE)

// Static Dark & Light backing tokens (used by non-composable ColorSchemes & StateTokens)
internal val RikoDarkTextPrimary = Color(0xFFF5F2FF)
internal val RikoDarkTextSecondary = Color(0xFFF5F2FF).copy(alpha = 0.74f)
internal val RikoDarkTextTertiary = Color(0xFFDDD6FE).copy(alpha = 0.62f)
internal val RikoDarkTextDisabled = Color(0xFFDDD6FE).copy(alpha = 0.32f)

internal val RikoLightTextPrimary = Color(0xFF140D26)
internal val RikoLightTextSecondary = Color(0xFF3E325C)
internal val RikoLightTextTertiary = Color(0xFF5D4F7D)
internal val RikoLightTextDisabled = Color(0xFF5D4F7D).copy(alpha = 0.42f)

internal val RikoDarkGlass = Color(0x9E120B22)
internal val RikoDarkGlassStrong = Color(0xC21A1130)
internal val RikoDarkGlassBorder = Color(0x40A78BFA)
internal val RikoDarkGlassBorderActive = Color(0x78C4B5FD)

internal val RikoLightGlass = Color(0xC8F1ECFE)
internal val RikoLightGlassStrong = Color(0xE6FFFFFF)
internal val RikoLightGlassBorder = Color(0x457C3AED)
internal val RikoLightGlassBorderActive = Color(0x887C3AED)

internal val RikoDarkSurface = Color(0x9E120B22)
internal val RikoDarkSurfaceElevated = Color(0xC21A1130)
internal val RikoDarkSurfaceStrong = Color(0xD422173D)

internal val RikoLightSurface = Color(0xCCF3EEFF)
internal val RikoLightSurfaceElevated = Color(0xE0F9F7FF)
internal val RikoLightSurfaceStrong = Color(0xF0FFFFFF)

internal val RikoDarkDivider = Color(0x28C4B5FD)
internal val RikoLightDivider = Color(0x2B6D28D9)

internal val RikoDarkFavoriteInactive = Color(0xFFF5F2FF).copy(alpha = 0.64f)
internal val RikoLightFavoriteInactive = Color(0xFF3E325C).copy(alpha = 0.70f)

// Theme-Adaptive Text Hierarchy (automatically crisp in BOTH Dark & Light Mode!)
val RikoTextPrimary: Color
    @Composable get() = if (LocalIsLightTheme.current) RikoLightTextPrimary else RikoDarkTextPrimary

val RikoTextSecondary: Color
    @Composable get() = if (LocalIsLightTheme.current) RikoLightTextSecondary else RikoDarkTextSecondary

val RikoTextTertiary: Color
    @Composable get() = if (LocalIsLightTheme.current) RikoLightTextTertiary else RikoDarkTextTertiary

val RikoTextDisabled: Color
    @Composable get() = if (LocalIsLightTheme.current) RikoLightTextDisabled else RikoDarkTextDisabled

val RikoTextOnAccent = Color.White

// Theme-Adaptive Glass Surfaces
val RikoGlass: Color
    @Composable get() = if (LocalIsLightTheme.current) RikoLightGlass else RikoDarkGlass

val RikoGlassStrong: Color
    @Composable get() = if (LocalIsLightTheme.current) RikoLightGlassStrong else RikoDarkGlassStrong

val RikoGlassBorder: Color
    @Composable get() = if (LocalIsLightTheme.current) RikoLightGlassBorder else RikoDarkGlassBorder

val RikoGlassBorderActive: Color
    @Composable get() = if (LocalIsLightTheme.current) RikoLightGlassBorderActive else RikoDarkGlassBorderActive

// Theme-Adaptive Surfaces
val RikoSurface: Color
    @Composable get() = if (LocalIsLightTheme.current) RikoLightSurface else RikoDarkSurface

val RikoSurfaceElevated: Color
    @Composable get() = if (LocalIsLightTheme.current) RikoLightSurfaceElevated else RikoDarkSurfaceElevated

val RikoSurfaceStrong: Color
    @Composable get() = if (LocalIsLightTheme.current) RikoLightSurfaceStrong else RikoDarkSurfaceStrong

// Theme-Adaptive Divider
val RikoDivider: Color
    @Composable get() = if (LocalIsLightTheme.current) RikoLightDivider else RikoDarkDivider

// Bottom Navigation fallback tokens
val RikoNavCapsule = Color(0xA6100A1F)
val RikoNavCapsuleBorder = Color(0x40A78BFA)
val RikoNavCapsuleActive = RikoPurple

// Semantic / Status
val RikoSuccess = Color(0xFFA78BFA)
val RikoError = Color(0xFFFF6B6B)
val RikoWarning = Color(0xFFFBBF24)

val RikoFavoriteActive = Color(0xFF8B5CF6)
val RikoFavoriteInactive: Color
    @Composable get() = if (LocalIsLightTheme.current) RikoLightFavoriteInactive else RikoDarkFavoriteInactive

// Toggle
val RikoToggleTrackOff = Color(0x38A78BFA)
val RikoToggleTrackOn = RikoPurple
val RikoToggleThumb = Color.White

// Settings banner scrim
val RikoBannerScrim = Color(0xFF7C3AED)

// Accent Gradients
val RikoPrimaryGradient = RikoAuroraColors
val RikoAmbientGradient = listOf(RikoGlowBlob, CanvasMid)
val RikoPurpleBlueGradient = listOf(Color(0xFF6D28D9), Color(0xFFA78BFA))
val RikoActiveToggle = RikoPurple

const val AMBIENT_GLOW_MIN_ALPHA = 0.10f
const val AMBIENT_GLOW_MAX_ALPHA = 0.14f
const val AMBIENT_GLOW_BLUR_DP = 120