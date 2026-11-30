package com.rikodev.music.android.ui.background

import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color

enum class FluidThemeMode {
    DARK,
    LIGHT
}

@Immutable
data class AlbumPigmentState(
    val trackKey: String? = null,
    val primary: Color = Color.Transparent,
    val secondary: Color = Color.Transparent,
    val hasPigment: Boolean = false
)

@Immutable
data class RikoFluidState(
    val themeMode: FluidThemeMode = FluidThemeMode.DARK,
    val pigment: AlbumPigmentState = AlbumPigmentState(),
    val isPlaying: Boolean = false,
    val audioEnergy: Float = 0f,
    val touchImpulseToken: Int = 0,
    val touchNormX: Float = 0.5f,
    val touchNormY: Float = 0.85f
)

/**
 * Configuration constants for RIKO PROCEDURAL LAVENDER SILK ENGINE v13
 * (100% Pure-Code Analytical 3D Sculpted Silk Drapery — Zero Bitmap Textures, 0% Idle GPU).
 */
internal object RikoFluidPalettes {
    // Dark Mode — Deep Obsidian-Violet Void -> Twilight Violet -> Royal Amethyst -> Soft Lavender Rim
    val darkVoidDeep = Color(0xFF06040C)
    val darkVoidMid = Color(0xFF0C0716)
    val darkSilkBack = Color(0xFF1B0D39)
    val darkSilkMid = Color(0xFF522A93)
    val darkSilkFront = Color(0xFF9E73E9)
    val darkSilkRim = Color(0xFFE3D5FE)

    // Light Mode — Airy Pearl-White -> Soft Lavender Mist -> Sculpted Lilac -> Wisteria Depth
    val lightCornerDeep = Color(0xFFA288E3)
    val lightCornerMid = Color(0xFFC1ADF0)
    val lightAquaMid = Color(0xFFD1C2F7)
    val lightAquaBright = Color(0xFFE0D6FA)
    val lightPearlSoft = Color(0xFFEDE8FC)
    val lightPearlBright = Color(0xFFF5F2FD)
    val lightSilkRim = Color(0xFFFEFDFE)

    // Kept for source compatibility with pigment pipeline (browse screens stay calm & static)
    const val MAX_PIGMENT_STRENGTH_DARK = 0.0f
    const val MAX_PIGMENT_STRENGTH_LIGHT = 0.0f

    const val INTERNAL_RESOLUTION_SCALE = 0.52f
}
