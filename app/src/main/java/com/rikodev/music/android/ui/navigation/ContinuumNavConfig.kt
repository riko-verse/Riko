package com.rikodev.music.android.ui.navigation

import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color

enum class ContinuumTab(val label: String) {
    EXPLORE("Explore"),   // Left: Ringed Planet
    LISTEN("Listen"),     // Center: Headphones (default)
    LIBRARY("Library")    // Right: 3-Layer Isometric Stack
}

enum class ContinuumRenderTier {
    ULTRA,      // Full multi-pass silk caustics + Idle pulse & sonar rings
    BALANCED,   // Medium passes, smooth 60fps for mid-range devices
    LITE        // Pure radial/linear gradient falloff for low-RAM devices
}

@Immutable
data class ContinuumNavColors(
    // Frosted obsidian-violet glass visor (default = Lavender/Purple Dark)
    val glassTop: Color = Color(0xD9160E2B),
    val glassMid: Color = Color(0xE60E091E),
    val glassBottom: Color = Color(0xF0090614),
    val glassRimCenter: Color = Color(0x99DDD6FE),
    val glassRimSide: Color = Color(0x4D8B5CF6),

    // Volumetric royal-violet & lavender diagonal silk veil & caustic folds
    val silkDeepIndigo: Color = Color(0xFF2E1065),
    val silkRoyalViolet: Color = Color(0xFF6D28D9),
    val silkElectricViolet: Color = Color(0xFF8B5CF6),
    val silkBrightLavender: Color = Color(0xFFC4B5FD),
    val silkPureWhite: Color = Color(0xFFF5F2FF),

    // Deep translucent royal-purple Fresnel orb + luminous lavender outer glow
    val orbOuterBloom: Color = Color(0xFFA78BFA),
    val orbOuterDeep: Color = Color(0xFF6D28D9),
    val orbInnerCenter: Color = Color(0xFF1E0B42),
    val orbInnerMid: Color = Color(0xFF4C1D95),
    val orbInnerEdge: Color = Color(0xFF8B5CF6),
    val orbInnerRimGlow: Color = Color(0xFFDDD6FE),
    val orbFlareCore: Color = Color(0xFFF5F2FF),
    val orbFlareMid: Color = Color(0xFFC4B5FD),
    val orbRimTopBot: Color = Color(0xFFF5F2FF),
    val orbRimSide: Color = Color(0xFFA78BFA),

    // Clean translucent frosted obsidian-violet dome pockets
    val pocketInner: Color = Color(0x8C150D29),
    val pocketEdge: Color = Color(0x52A78BFA),
    val pocketRim: Color = Color(0xFFDDD6FE),

    val activeIcon: Color = Color(0xFFFFFFFF),
    val inactiveIcon: Color = Color(0xE6EDE9FE),
    val gesturePill: Color = Color(0x66C4B5FD),
    val isLightMode: Boolean = false
) {
    companion object {
        /** Lavender Dark preset (name preserved for API compatibility). */
        fun emeraldDark(): ContinuumNavColors = ContinuumNavColors()

        /** Lavender Light preset — frosted pearl-lavender dock, soft lilac silk, vibrant violet orb, deep indigo inactive icons. */
        fun emeraldLight(): ContinuumNavColors = ContinuumNavColors(
            glassTop = Color(0xE0F5F0FF),
            glassMid = Color(0xE8ECE4FE),
            glassBottom = Color(0xF0E2D6FC),
            glassRimCenter = Color(0xCCFFFFFF),
            glassRimSide = Color(0x597C3AED),

            silkDeepIndigo = Color(0xFF7C3AED),
            silkRoyalViolet = Color(0xFF8B5CF6),
            silkElectricViolet = Color(0xFFA78BFA),
            silkBrightLavender = Color(0xFFDDD6FE),
            silkPureWhite = Color(0xFFFFFFFF),

            orbOuterBloom = Color(0xFF8B5CF6),
            orbOuterDeep = Color(0xFF6D28D9),
            orbInnerCenter = Color(0xFF4C1D95),
            orbInnerMid = Color(0xFF6D28D9),
            orbInnerEdge = Color(0xFF8B5CF6),
            orbInnerRimGlow = Color(0xFFDDD6FE),
            orbFlareCore = Color(0xFFFFFFFF),
            orbFlareMid = Color(0xFFC4B5FD),
            orbRimTopBot = Color(0xFFFFFFFF),
            orbRimSide = Color(0xFFC4B5FD),

            pocketInner = Color(0xB3E5DCFD),
            pocketEdge = Color(0x667C3AED),
            pocketRim = Color(0xFFFFFFFF),

            activeIcon = Color(0xFFFFFFFF),
            inactiveIcon = Color(0xE61E1338),
            gesturePill = Color(0x662E1F4F),
            isLightMode = true
        )
    }
}

internal class ContinuumMetrics(
    val width: Float,
    val height: Float,
    val centerY: Float,
    val slotX: FloatArray,
    val inactiveRadius: Float,
    val activeRadius: Float
) {
    companion object {
        fun calculate(width: Float, height: Float): ContinuumMetrics {
            val centerY = height * 0.50f
            val leftX = width * 0.152f
            val centerX = width * 0.500f
            val rightX = width * 0.848f
            return ContinuumMetrics(
                width = width,
                height = height,
                centerY = centerY,
                slotX = floatArrayOf(leftX, centerX, rightX),
                inactiveRadius = height * 0.300f,
                activeRadius = height * 0.375f
            )
        }
    }
}
