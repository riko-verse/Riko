package com.rikodev.music.android.core.designsystem.riko.shell

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import android.os.Build
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.ui.draw.blur
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.rikodev.music.android.core.designsystem.riko.components.RikoAmbientBackground
import com.rikodev.music.android.ui.background.FluidThemeMode
import com.rikodev.music.android.ui.background.RikoFluidBackground
import com.rikodev.music.android.ui.background.RikoFluidState
import com.rikodev.music.android.core.designsystem.riko.theme.RikoBlue
import com.rikodev.music.android.core.designsystem.riko.theme.RikoComponentSize
import com.rikodev.music.android.core.designsystem.riko.theme.RikoMotion
import com.rikodev.music.android.core.designsystem.riko.theme.RikoPurple
import com.rikodev.music.android.core.designsystem.riko.theme.RikoSpacing
import com.rikodev.music.android.core.designsystem.theme.LocalIsLightTheme

// ─────────────────────────────────────────────────────────────────────────────
// RIKO — GLOBAL APP SHELL (PLAN 2 + v13 Lavender Readability Scrim)
// ─────────────────────────────────────────────────────────────────────────────

/** Ambient tint sources — future Now Playing/artwork extraction feeds this. */
data class RikoAmbientColors(
    val primary: Color = RikoPurple,
    val secondary: Color = RikoBlue
)

/**
 * Global layout metrics (Plan 2 spec 2U/2V).
 * Screens read this (via [LocalRikoShellMetrics]) instead of hardcoding
 * bottom paddings like 80.dp — the occupied bottom space is measured here.
 */
data class RikoShellMetrics(
    val miniPlayerVisible: Boolean = false,
    val miniPlayerHeight: Dp = RikoComponentSize.MiniPlayerHeight,
    val bottomNavVisible: Boolean = false,
    val bottomNavHeight: Dp = 104.dp
) {
    /** Gap between mini player and bottom navigation (8–12dp contract). */
    val interLayerGap: Dp = RikoSpacing.SM

    /** Margin below the bottom navigation (spec 2.6: 24dp above bottom inset). */
    val bottomMargin: Dp = 24.dp

    /** Total bottom space occupied by the shell (excludes system insets). */
    val contentBottomPadding: Dp
        get() {
            var pad = 0.dp
            if (miniPlayerVisible) pad += miniPlayerHeight + interLayerGap
            if (bottomNavVisible) pad += bottomNavHeight + bottomMargin
            return pad
        }
}

val LocalRikoShellMetrics = staticCompositionLocalOf { RikoShellMetrics() }

@Composable
fun RikoAppShell(
    modifier: Modifier = Modifier,
    ambient: RikoAmbientColors = RikoAmbientColors(),
    /** 0.10–0.16 for normal screens — the component clamps the range anyway. */
    ambientIntensity: Float = 0.14f,
    fluidState: RikoFluidState? = null,
    miniPlayerVisible: Boolean = false,
    bottomNavVisible: Boolean = false,
    bottomNav: @Composable () -> Unit = {},
    bottomNavEdgeToEdge: Boolean = false,
    contentBlurRadiusDp: Float = 0f,
    contentDimOverlayAlpha: Float = 0f,
    floatingOverlay: @Composable BoxScope.() -> Unit = {},
    /** Topmost transient-feedback slot (snackbar/toast). Root owns the host. */
    snackbar: @Composable BoxScope.() -> Unit = {},
    content: @Composable BoxScope.() -> Unit
) {
    val metrics = RikoShellMetrics(
        miniPlayerVisible = miniPlayerVisible,
        bottomNavVisible = bottomNavVisible
    )
    val isLight = fluidState?.themeMode == FluidThemeMode.LIGHT || LocalIsLightTheme.current

    CompositionLocalProvider(LocalRikoShellMetrics provides metrics) {
        val rootHost: @Composable (@Composable () -> Unit) -> Unit = { inner ->
            if (fluidState != null) {
                Box(modifier = modifier.fillMaxSize()) {
                    RikoFluidBackground(state = fluidState, modifier = Modifier.fillMaxSize())
                    // Subtle theme-adaptive readability veil behind content:
                    // Dark Mode -> obsidian translucent scrim; Light Mode -> airy pearl-lavender veil.
                    val readabilityBrush = if (isLight) {
                        Brush.verticalGradient(
                            0.0f to Color(0xFFF6F3FE).copy(alpha = 0.24f),
                            0.55f to Color(0xFFF6F3FE).copy(alpha = 0.16f),
                            1.0f to Color(0xFFECE5FC).copy(alpha = 0.10f)
                        )
                    } else {
                        Brush.verticalGradient(
                            0.0f to Color(0xFF06040C).copy(alpha = 0.30f),
                            0.55f to Color(0xFF06040C).copy(alpha = 0.22f),
                            1.0f to Color(0xFF06040C).copy(alpha = 0.14f)
                        )
                    }
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(readabilityBrush)
                    )
                    inner()
                }
            } else {
                RikoAmbientBackground(
                    modifier = modifier,
                    accentColor = ambient.primary,
                    secondaryColor = ambient.secondary,
                    ambientAlpha = ambientIntensity
                ) {
                    inner()
                }
            }
        }
        rootHost {
            val animatedBlur by animateFloatAsState(
                targetValue = contentBlurRadiusDp.coerceAtLeast(0f),
                label = "shellScrubBlur"
            )
            val animatedDim by animateFloatAsState(
                targetValue = contentDimOverlayAlpha.coerceIn(0f, 0.72f),
                label = "shellScrubDim"
            )
            Box(modifier = Modifier.fillMaxSize()) {
                // Separate content layer so scrubbing blur/dim never blurs CONTINUUM navbar or Liquid Nexus
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .then(
                            if (animatedBlur > 0.5f && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                                Modifier.blur(animatedBlur.dp)
                            } else Modifier
                        )
                ) {
                    content()
                }
                if (animatedDim > 0.01f) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(Color.Black.copy(alpha = animatedDim))
                    )
                }

                if (bottomNavEdgeToEdge) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .fillMaxWidth()
                    ) {
                        AnimatedVisibility(
                            visible = bottomNavVisible,
                            enter = fadeIn(RikoMotion.normal()) +
                                expandVertically(RikoMotion.normal(), clip = false),
                            exit = fadeOut(RikoMotion.normal()) +
                                shrinkVertically(RikoMotion.normal(), clip = false)
                        ) {
                            bottomNav()
                        }
                    }
                } else {
                    Column(
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .fillMaxWidth()
                            .navigationBarsPadding()
                            .padding(horizontal = RikoSpacing.LG)
                    ) {
                        AnimatedVisibility(
                            visible = bottomNavVisible,
                            enter = fadeIn(RikoMotion.normal()) +
                                expandVertically(RikoMotion.normal(), clip = false),
                            exit = fadeOut(RikoMotion.normal()) +
                                shrinkVertically(RikoMotion.normal(), clip = false)
                        ) {
                            Column(modifier = Modifier.padding(horizontal = 24.dp)) {
                                bottomNav()
                                Spacer(Modifier.height(metrics.bottomMargin))
                            }
                        }
                    }
                }

                // Sharp Liquid Nexus floating dock/chamber rendered ABOVE blurred content & alongside CONTINUUM navbar
                floatingOverlay()

                // Z4: transient feedback floats above the whole bottom stack.
                snackbar()
            }
        }
    }
}