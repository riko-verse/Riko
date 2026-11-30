package com.rikodev.music.android.presentation.continuum

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CloseFullscreen
import androidx.compose.material.icons.rounded.OpenInFull
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.rikodev.music.android.core.designsystem.riko.components.ARTWORK_PX_HERO
import com.rikodev.music.android.core.designsystem.riko.components.RikoArtwork
import com.rikodev.music.android.core.designsystem.riko.components.RikoHapticEvent
import com.rikodev.music.android.core.designsystem.riko.components.rememberAlbumArtworkModel
import com.rikodev.music.android.core.designsystem.riko.components.rememberFrostedNoiseBrush
import com.rikodev.music.android.core.designsystem.riko.components.rememberRikoHaptic
import com.rikodev.music.android.core.designsystem.riko.theme.AccentMagenta
import com.rikodev.music.android.core.designsystem.riko.theme.AccentViolet
import com.rikodev.music.android.core.designsystem.riko.theme.RikoTypography
import com.rikodev.music.android.core.designsystem.theme.LocalIsLightTheme
import com.rikodev.music.android.presentation.nowplaying.PlayerViewModel
import kotlin.math.abs
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch

// ─────────────────────────────────────────────────────────────────────────────
// RIKO MUSIC MINI PLAYER — 02 NEGATIVE SPACE BRIDGE ARCHITECTURE (v17)
//
// 1. Default / Collapsed State:
//    - Floating Album Art only, preserving existing smooth shape-morphing
//      animation [MorphingLiquidArtworkShape] during playback.
//    - Small subtle Expand Button beside the Album Art.
//    - Floating position, appearance & playback functionality preserved.
//
// 2. Expanded State (02 — Negative Space Bridge):
//    - Sculpted Lavender / Purple / Soft Pink translucent glass ribbon with
//      a concave central negative-space cradle framing the horizontal-center
//      circular Album Art, connected smoothly underneath.
//    - Left Glass Panel: Song Title, Artist Name, subtle bottom progress bar.
//    - Center Overlapping Circle: Same shared [RikoArtwork] instance with
//      double luminous glass halo ring (zero reload / zero blink).
//    - Right Glass Panel: Previous, Play/Pause, Next controls + interactive
//      Playback Timeline with glowing white thumb + discreet Collapse button.
//
// 3. Interruptible 3-Phase Choreography (60 FPS GPU graphicsLayer driven):
//    - Phase 1 (Album Art): 680ms CubicBezierEasing(0.32f, 0f, 0.67f, 0f)
//      [CUBIC IN] moving Right -> Horizontal Center while morphing to Circle.
//    - Phase 2 (Glass Ribbon): 800ms coordinated opacity 0%->100% & scale
//      0.92->1.0 anchored to exact horizontal center (0.5f, 0.5f).
//    - Phase 3 (Content Reveal): 280ms subtle staggered opacity 0%->100%
//      after ribbon emerges, zero extra decorative bounce.
//    - Collapse: Exact reverse (Content -> Ribbon -> Album Art -> Expand Btn).
// ─────────────────────────────────────────────────────────────────────────────

private val NegativeSpaceCubicIn = CubicBezierEasing(0.32f, 0f, 0.67f, 0f)

private const val ART_EXPAND_MS = 680
private const val ART_COLLAPSE_MS = 660
private const val RIBBON_EXPAND_MS = 800
private const val RIBBON_COLLAPSE_MS = 620
private const val CONTENT_EXPAND_MS = 280
private const val CONTENT_COLLAPSE_MS = 240

@Suppress("UNUSED_PARAMETER")
@Composable
fun LiquidNexusOverlay(
    nexusState: LiquidNexusState,
    activeSection: ContinuumSection,
    renderProfile: EffectiveRenderProfile,
    playerViewModel: PlayerViewModel,
    onEvent: (LiquidNexusEvent) -> Unit,
    onOpenQueue: () -> Unit,
    onOpenLyrics: () -> Unit,
    onOpenSongInfo: () -> Unit,
    onOpenAddToPlaylist: () -> Unit,
    onOpenEqualizer: () -> Unit,
    onOpenSearch: () -> Unit,
    onOpenAlbum: (Long) -> Unit,
    onOpenPlaylistsSection: () -> Unit,
    onOpenFullPlayer: () -> Unit,
    modifier: Modifier = Modifier
) {
    val currentSong by playerViewModel.currentSong.collectAsStateWithLifecycle()
    val isPlaying by playerViewModel.isPlaying.collectAsStateWithLifecycle()
    val playbackPosMs by playerViewModel.playbackPosition.collectAsStateWithLifecycle()
    val durationMs by playerViewModel.duration.collectAsStateWithLifecycle()
    val audioState by playerViewModel.audioState.collectAsStateWithLifecycle()

    val song = currentSong ?: return
    if (nexusState.mode == LiquidNexusMode.FullPlayer) return

    val isLight = LocalIsLightTheme.current
    val frostNoiseBrush = rememberFrostedNoiseBrush(alphaScale = if (isLight) 0.95f else 0.85f)
    val haptic = rememberRikoHaptic()
    val density = LocalDensity.current

    val targetExpand = when (nexusState.mode) {
        LiquidNexusMode.Compact,
        LiquidNexusMode.Collapsing -> 0f
        LiquidNexusMode.Expanding,
        LiquidNexusMode.Expanded,
        LiquidNexusMode.Scrubbing,
        LiquidNexusMode.ModeSelection,
        LiquidNexusMode.FullPlayer -> 1f
    }

    // Independent GPU-driven phase animatables (read strictly inside graphicsLayer / Canvas)
    val artProgress = remember { Animatable(targetExpand) }
    val ribbonProgress = remember { Animatable(targetExpand) }
    val contentProgress = remember { Animatable(targetExpand) }

    // Interruptible 3-phase choreography: rapid taps cleanly cancel & reverse from exact live value
    LaunchedEffect(targetExpand, renderProfile.reduceMotion) {
        if (renderProfile.reduceMotion) {
            artProgress.snapTo(targetExpand)
            ribbonProgress.snapTo(targetExpand)
            contentProgress.snapTo(targetExpand)
        } else if (targetExpand >= 0.5f) {
            // ── EXPAND CHOREOGRAPHY ──
            val artDist = abs(1f - artProgress.value).coerceIn(0.15f, 1f)
            val ribbonDist = abs(1f - ribbonProgress.value).coerceIn(0.15f, 1f)
            val contentDist = abs(1f - contentProgress.value).coerceIn(0.15f, 1f)

            val artDur = (ART_EXPAND_MS * artDist).toInt().coerceAtLeast(120)
            val ribbonDur = (RIBBON_EXPAND_MS * ribbonDist).toInt().coerceAtLeast(140)
            val ribbonDelay = if (artProgress.value < 0.25f) 55 else 0
            val contentDur = (CONTENT_EXPAND_MS * contentDist).toInt().coerceAtLeast(100)
            val contentDelay = if (ribbonProgress.value < 0.7f) {
                (ribbonDelay + (ribbonDur * 0.68f).toInt()).coerceAtMost(580)
            } else 0

            coroutineScope {
                // Phase 1: Album Art movement — CUBIC IN (0.32, 0, 0.67, 0)
                launch {
                    artProgress.animateTo(
                        targetValue = 1f,
                        animationSpec = tween(
                            durationMillis = artDur,
                            easing = NegativeSpaceCubicIn
                        )
                    )
                }
                // Phase 2: Glass Ribbon entrance — Opacity 0%->100%, Scale 0.92->1.0
                launch {
                    ribbonProgress.animateTo(
                        targetValue = 1f,
                        animationSpec = tween(
                            durationMillis = ribbonDur,
                            delayMillis = ribbonDelay,
                            easing = FastOutSlowInEasing
                        )
                    )
                }
                // Phase 3: Content fade-in — subtle staggered 0%->100% opacity
                launch {
                    contentProgress.animateTo(
                        targetValue = 1f,
                        animationSpec = tween(
                            durationMillis = contentDur,
                            delayMillis = contentDelay,
                            easing = FastOutSlowInEasing
                        )
                    )
                }
            }
        } else {
            // ── EXACT REVERSE COLLAPSE CHOREOGRAPHY ──
            val contentDist = abs(contentProgress.value).coerceIn(0.15f, 1f)
            val ribbonDist = abs(ribbonProgress.value).coerceIn(0.15f, 1f)
            val artDist = abs(artProgress.value).coerceIn(0.15f, 1f)

            val contentDur = (CONTENT_COLLAPSE_MS * contentDist).toInt().coerceAtLeast(80)
            val ribbonDur = (RIBBON_COLLAPSE_MS * ribbonDist).toInt().coerceAtLeast(120)
            val ribbonDelay = if (contentProgress.value > 0.2f) 110 else 0
            val artDur = (ART_COLLAPSE_MS * artDist).toInt().coerceAtLeast(120)
            val artDelay = if (ribbonProgress.value > 0.25f) 160 else 0

            coroutineScope {
                // Step 1: Content fades out first (100% -> 0%)
                launch {
                    contentProgress.animateTo(
                        targetValue = 0f,
                        animationSpec = tween(
                            durationMillis = contentDur,
                            easing = FastOutSlowInEasing
                        )
                    )
                }
                // Step 2: Glass Ribbon fades 100%->0% & scales 1.0->0.92
                launch {
                    ribbonProgress.animateTo(
                        targetValue = 0f,
                        animationSpec = tween(
                            durationMillis = ribbonDur,
                            delayMillis = ribbonDelay,
                            easing = FastOutSlowInEasing
                        )
                    )
                }
                // Step 3: Album Art glides back to floating position & morphs back
                launch {
                    artProgress.animateTo(
                        targetValue = 0f,
                        animationSpec = tween(
                            durationMillis = artDur,
                            delayMillis = artDelay,
                            easing = NegativeSpaceCubicIn
                        )
                    )
                }
            }
        }
        val settledMode = if (targetExpand >= 0.5f) {
            LiquidNexusMode.Expanded
        } else {
            LiquidNexusMode.Compact
        }
        onEvent(LiquidNexusEvent.AnimationSettled(settledMode))
    }

    // ── Continuous Floating Shape Morphing Loop (Active when Collapsed / Returning) ──
    var morphCycle by remember { mutableFloatStateOf(0f) }
    var morphRotation by remember { mutableFloatStateOf(0f) }
    var motionFrame by remember { mutableStateOf(DockMotionFrame()) }

    LaunchedEffect(isPlaying, renderProfile.reduceMotion, renderProfile.useMdnaReactivity) {
        if (renderProfile.reduceMotion) {
            motionFrame = DockMotionFrame()
            return@LaunchedEffect
        }
        var lastNanos = 0L
        while (true) {
            withFrameNanos { frameNanos ->
                val dt = if (lastNanos == 0L) 0.016f else ((frameNanos - lastNanos) / 1e9f).coerceIn(0f, 0.05f)
                lastNanos = frameNanos
                val target = MdnaDockMotionBridge.computeTarget(
                    audioState = audioState,
                    isPlaying = isPlaying,
                    reactivityEnabled = renderProfile.useMdnaReactivity
                )
                motionFrame = MdnaDockMotionBridge.smoothStep(motionFrame, target, dt)

                if (artProgress.value < 0.92f) {
                    val playFactor = if (isPlaying) 1f else 0.16f
                    val speedBoost = 1.25f + motionFrame.energy * 0.80f + motionFrame.bassPulse * 0.35f
                    morphCycle = (morphCycle + dt * speedBoost * playFactor) % 500f
                    morphRotation = (morphRotation + dt * 0.72f * playFactor) % (Math.PI.toFloat() * 200f)
                }
            }
        }
    }

    val artworkModel = rememberAlbumArtworkModel(
        albumId = song.albumId,
        px = ARTWORK_PX_HERO,
        songId = song.id,
        songUri = song.uri
    )

    val safeDuration = durationMs.coerceAtLeast(0L)
    val liveFraction = if (safeDuration > 0L) {
        (playbackPosMs.toFloat() / safeDuration.toFloat()).coerceIn(0f, 1f)
    } else 0f
    val displayFraction = nexusState.scrubFraction ?: liveFraction
    val displayPosMs = if (nexusState.mode == LiquidNexusMode.Scrubbing) {
        nexusState.scrubPreviewMs
    } else {
        playbackPosMs.coerceAtLeast(0L)
    }

    val scrubBubbleAlpha by animateFloatAsState(
        targetValue = if (nexusState.mode == LiquidNexusMode.Scrubbing) 1f else 0f,
        animationSpec = tween(durationMillis = 180, easing = FastOutSlowInEasing),
        label = "scrub_bubble_alpha"
    )

    // Pre-allocated reusable Path for zero-GC 60 FPS ribbon rendering
    val bridgePath = remember { Path() }

    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .navigationBarsPadding()
            .padding(bottom = 112.dp)
    ) {
        val containerWidthPx = with(density) { maxWidth.toPx() }
        val stageHeightDp = 96.dp
        val stageHeightPx = with(density) { stageHeightDp.toPx() }
        val ribbonHeightDp = 82.dp
        val artBaseSizeDp = 74.dp
        val artBaseSizePx = with(density) { artBaseSizeDp.toPx() }
        val horizontalMarginDp = 14.dp
        val horizontalMarginPx = with(density) { horizontalMarginDp.toPx() }

        // Exact collapsed floating center (preserved from existing Mini Player)
        val compactRightCenterPx = containerWidthPx - with(density) { 50.dp.toPx() }
        // Exact expanded horizontal center
        val expandedCenterPx = containerWidthPx * 0.5f

        val isExpandedInteractive = targetExpand >= 0.5f

        // ── Floating Scrub Time Pill (only while actively scrubbing timeline) ──
        if (scrubBubbleAlpha > 0.01f) {
            val timeLabel = "${formatNexusTime(displayPosMs)} / ${formatNexusTime(safeDuration)}"
            Box(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = stageHeightDp + 12.dp)
                    .graphicsLayer {
                        alpha = scrubBubbleAlpha
                        scaleX = 0.92f + 0.08f * scrubBubbleAlpha
                        scaleY = 0.92f + 0.08f * scrubBubbleAlpha
                    }
                    .clip(RoundedCornerShape(18.dp))
                    .background(
                        Brush.horizontalGradient(
                            if (isLight) {
                                listOf(
                                    Color(0xEEEDE4FF),
                                    Color(0xEEF5E6FF)
                                )
                            } else {
                                listOf(
                                    Color(0xDD2E1B5E),
                                    Color(0xDD44247E)
                                )
                            }
                        )
                    )
                    .border(
                        width = 1.dp,
                        color = if (isLight) Color(0x667C3AED) else Color(0x66E4D5FF),
                        shape = RoundedCornerShape(18.dp)
                    )
                    .padding(horizontal = 14.dp, vertical = 6.dp)
            ) {
                Text(
                    text = timeLabel,
                    style = RikoTypography.Label.copy(
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 12.sp
                    ),
                    color = if (isLight) Color(0xFF1F1240) else Color(0xFFF6F1FF)
                )
            }
        }

        // ── Main Negative Space Bridge Stage (fixed height -> zero layout thrashing) ──
        Box(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .height(stageHeightDp)
        ) {
            // ── LAYER 1: NEGATIVE SPACE BRIDGE GLASS RIBBON (Phase 2: Opacity 0->1, Scale 0.92->1.0) ──
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        val rp = ribbonProgress.value.coerceIn(0f, 1f)
                        alpha = rp
                        val s = 0.92f + 0.08f * rp
                        scaleX = s
                        scaleY = s
                        transformOrigin = TransformOrigin(0.5f, 0.5f)
                    }
                    .then(
                        if (isExpandedInteractive) {
                            Modifier.pointerInput(Unit) {
                                var dragAccum = 0f
                                detectVerticalDragGestures(
                                    onDragStart = { dragAccum = 0f },
                                    onVerticalDrag = { _, dragAmount ->
                                        dragAccum += dragAmount
                                        if (dragAccum > 42f) {
                                            dragAccum = 0f
                                            haptic.fire(RikoHapticEvent.CONFIRMATION)
                                            onEvent(LiquidNexusEvent.CollapseRequested)
                                        }
                                    }
                                )
                            }
                        } else Modifier
                    )
            ) {
                // Sculpted Lavender / Purple / Soft Pink Translucent Negative Space Bridge Canvas
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .drawWithCache {
                            val ribbonTop = (size.height - ribbonHeightDp.toPx()) * 0.5f
                            val ribbonBottom = ribbonTop + ribbonHeightDp.toPx()
                            val cx = size.width * 0.5f
                            val cy = size.height * 0.5f
                            val artR = artBaseSizePx * 0.5f + 2.dp.toPx()
                            val cutoutR = artR + 5.dp.toPx()
                            val outerR = 30.dp.toPx().coerceAtMost((ribbonBottom - ribbonTop) * 0.44f)
                            val shoulderSpan = 22.dp.toPx()
                            val bottomDip = 5.5.dp.toPx()

                            val fillBrush = if (isLight) {
                                Brush.horizontalGradient(
                                    colorStops = arrayOf(
                                        0.00f to Color(0xEFEAE1FF),
                                        0.34f to Color(0xECD8C7FF),
                                        0.50f to Color(0xE8E7C8FA),
                                        0.68f to Color(0xECC2A8FC),
                                        1.00f to Color(0xEFB190F7)
                                    ),
                                    startX = horizontalMarginPx,
                                    endX = size.width - horizontalMarginPx
                                )
                            } else {
                                Brush.horizontalGradient(
                                    colorStops = arrayOf(
                                        0.00f to Color(0xE0BAA6FF),
                                        0.34f to Color(0xDC9F84F8),
                                        0.50f to Color(0xD68F6AE8),
                                        0.68f to Color(0xDC633BB8),
                                        1.00f to Color(0xE0522CA4)
                                    ),
                                    startX = horizontalMarginPx,
                                    endX = size.width - horizontalMarginPx
                                )
                            }

                            val softPinkGlowBrush = Brush.radialGradient(
                                colors = if (isLight) {
                                    listOf(
                                        Color(0x55F6B8EA),
                                        Color(0x22C4A2FF),
                                        Color.Transparent
                                    )
                                } else {
                                    listOf(
                                        Color(0x52F0A8E8),
                                        Color(0x289B72F8),
                                        Color.Transparent
                                    )
                                },
                                center = Offset(cx, cy + cutoutR * 0.25f),
                                radius = size.width * 0.46f
                            )

                            val topSpecularBrush = Brush.verticalGradient(
                                colors = if (isLight) {
                                    listOf(
                                        Color(0x80FFFFFF),
                                        Color(0x22FFFFFF),
                                        Color.Transparent
                                    )
                                } else {
                                    listOf(
                                        Color(0x52FFFFFF),
                                        Color(0x16F2D6FF),
                                        Color.Transparent
                                    )
                                },
                                startY = ribbonTop,
                                endY = ribbonTop + (ribbonBottom - ribbonTop) * 0.46f
                            )

                            val borderBrush = Brush.linearGradient(
                                colors = if (isLight) {
                                    listOf(
                                        Color(0xCCFFFFFF),
                                        Color(0x99E9D5FF),
                                        Color(0xB8F5C4EE),
                                        Color(0xAAFFFFFF)
                                    )
                                } else {
                                    listOf(
                                        Color(0xAAFFFFFF),
                                        Color(0x78E5D0FF),
                                        Color(0x90F4BAE8),
                                        Color(0x90DFCCFF)
                                    )
                                },
                                start = Offset(horizontalMarginPx, ribbonTop),
                                end = Offset(size.width - horizontalMarginPx, ribbonBottom)
                            )

                            val rimStroke = Stroke(
                                width = 1.35.dp.toPx(),
                                cap = StrokeCap.Round,
                                join = StrokeJoin.Round
                            )

                            buildNegativeSpaceBridgePath(
                                path = bridgePath,
                                left = horizontalMarginPx,
                                right = size.width - horizontalMarginPx,
                                top = ribbonTop,
                                bottom = ribbonBottom,
                                cx = cx,
                                cy = cy,
                                outerR = outerR,
                                cutoutR = cutoutR,
                                shoulderSpan = shoulderSpan,
                                bottomDip = bottomDip
                            )

                            onDrawBehind {
                                if (ribbonProgress.value <= 0.005f) return@onDrawBehind

                                // Soft ambient violet-pink drop halo behind the bridge
                                drawPath(
                                    path = bridgePath,
                                    color = if (isLight) {
                                        Color(0x246C3FE0)
                                    } else {
                                        Color(0x3D1E0B4A)
                                    },
                                    style = Stroke(width = 7.dp.toPx(), join = StrokeJoin.Round)
                                )

                                // Primary translucent lavender -> royal purple frosted glass body
                                drawPath(path = bridgePath, brush = fillBrush)
                                // Soft pink & lavender inner silk luminescence
                                drawPath(path = bridgePath, brush = softPinkGlowBrush)
                                // Tactile frosted ice-grain micro-texture clipped to bridge silhouette
                                clipPath(bridgePath) {
                                    drawRect(brush = frostNoiseBrush)
                                }
                                // Upper optical glass specular sheen
                                drawPath(path = bridgePath, brush = topSpecularBrush)
                                // Crisp continuous frosted glass rim tracing the entire bridge
                                drawPath(path = bridgePath, brush = borderBrush, style = rimStroke)
                            }
                        }
                )

                // ── LAYER 2: EXPANDED CONTENT (Phase 3: Clean Staggered Opacity 0% -> 100%) ──
                val primaryTextColor = if (isLight) Color(0xFF1A0F38) else Color(0xFF180D36)
                val secondaryTextColor = if (isLight) Color(0xFF3E2970) else Color(0xFF342264)
                val controlIconColor = if (isLight) Color(0xFF211247) else Color(0xFFFBF8FF)

                Row(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = horizontalMarginDp + 16.dp, vertical = 7.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    // ── LEFT GLASS PANEL: Song Title + Artist Name + Ambient Progress Bar ──
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .padding(end = 10.dp, top = 8.dp, bottom = 8.dp)
                            .then(
                                if (isExpandedInteractive) {
                                    Modifier.clickable(
                                        interactionSource = remember { MutableInteractionSource() },
                                        indication = null,
                                        role = Role.Button
                                    ) {
                                        haptic.fire(RikoHapticEvent.CONFIRMATION)
                                        onEvent(LiquidNexusEvent.FullPlayerRequested)
                                        onOpenFullPlayer()
                                    }
                                } else Modifier
                            ),
                        verticalArrangement = Arrangement.Center
                    ) {
                        Text(
                            text = song.title,
                            style = RikoTypography.Body.copy(
                                fontSize = 15.sp,
                                fontWeight = FontWeight.Bold,
                                letterSpacing = (-0.2).sp
                            ),
                            color = primaryTextColor,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier
                                .fillMaxWidth()
                                .graphicsLayer {
                                    alpha = staggerOpacity(contentProgress.value, 0.00f, 0.72f)
                                }
                                .basicMarquee(iterations = Int.MAX_VALUE)
                        )
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(
                            text = song.artist,
                            style = RikoTypography.Secondary.copy(
                                fontSize = 12.5.sp,
                                fontWeight = FontWeight.Medium
                            ),
                            color = secondaryTextColor,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier
                                .fillMaxWidth()
                                .graphicsLayer {
                                    alpha = staggerOpacity(contentProgress.value, 0.12f, 0.82f)
                                }
                        )
                        Spacer(modifier = Modifier.height(10.dp))
                        // Subtle decorative progress accent bar matching Negative Space Bridge design
                        Canvas(
                            modifier = Modifier
                                .fillMaxWidth(0.92f)
                                .height(4.dp)
                                .graphicsLayer {
                                    alpha = staggerOpacity(contentProgress.value, 0.22f, 0.90f)
                                }
                        ) {
                            val clamped = displayFraction.coerceIn(0f, 1f)
                            val radius = CornerRadius(size.height * 0.5f, size.height * 0.5f)
                            drawRoundRect(
                                color = if (isLight) Color(0x36422684) else Color(0x3828145C),
                                cornerRadius = radius
                            )
                            val fillW = (size.width * clamped).coerceAtLeast(size.height)
                            if (clamped > 0.002f) {
                                drawRoundRect(
                                    brush = Brush.horizontalGradient(
                                        listOf(
                                            Color(0xFF7C3AED),
                                            Color(0xFFA855F7),
                                            Color(0xFFF0ABFC)
                                        )
                                    ),
                                    size = Size(fillW, size.height),
                                    cornerRadius = radius
                                )
                            }
                        }
                    }

                    // Reserved central negative-space bridge gap for the overlapping circular Album Art
                    Spacer(modifier = Modifier.width(artBaseSizeDp + 18.dp))

                    // ── RIGHT GLASS PANEL: Previous, Play/Pause, Next + Interactive Playback Timeline ──
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .padding(start = 8.dp)
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(top = 8.dp, bottom = 6.dp),
                            verticalArrangement = Arrangement.SpaceBetween,
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            // Transport Controls Row: Previous, Play/Pause, Next
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(top = 2.dp),
                                horizontalArrangement = Arrangement.SpaceEvenly,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                BridgeTransportIcon(
                                    icon = Icons.Rounded.SkipPrevious,
                                    contentDescription = "Previous track",
                                    tint = controlIconColor,
                                    iconSize = 23.dp,
                                    enabled = isExpandedInteractive,
                                    alphaProvider = { staggerOpacity(contentProgress.value, 0.10f, 0.78f) },
                                    onClick = {
                                        haptic.fire(RikoHapticEvent.CONFIRMATION)
                                        playerViewModel.skipToPrevious()
                                    }
                                )
                                BridgeTransportIcon(
                                    icon = if (isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                                    contentDescription = if (isPlaying) "Pause" else "Play",
                                    tint = controlIconColor,
                                    iconSize = 27.dp,
                                    enabled = isExpandedInteractive,
                                    alphaProvider = { staggerOpacity(contentProgress.value, 0.18f, 0.86f) },
                                    onClick = {
                                        haptic.fire(RikoHapticEvent.CONFIRMATION)
                                        onEvent(LiquidNexusEvent.PlayPauseRequested)
                                    }
                                )
                                BridgeTransportIcon(
                                    icon = Icons.Rounded.SkipNext,
                                    contentDescription = "Next track",
                                    tint = controlIconColor,
                                    iconSize = 23.dp,
                                    enabled = isExpandedInteractive,
                                    alphaProvider = { staggerOpacity(contentProgress.value, 0.26f, 0.94f) },
                                    onClick = {
                                        haptic.fire(RikoHapticEvent.CONFIRMATION)
                                        playerViewModel.skipToNext()
                                    }
                                )
                            }

                            // Interactive Playback Timeline in the lower portion of the right panel
                            BridgeScrubTimeline(
                                progress = displayFraction,
                                isScrubbing = nexusState.mode == LiquidNexusMode.Scrubbing,
                                isLight = isLight,
                                enabled = isExpandedInteractive,
                                alphaProvider = { staggerOpacity(contentProgress.value, 0.32f, 1.00f) },
                                onScrubStart = { fraction ->
                                    haptic.fire(RikoHapticEvent.CONFIRMATION)
                                    onEvent(LiquidNexusEvent.ScrubStarted(fraction, safeDuration))
                                },
                                onScrubChange = { fraction ->
                                    onEvent(LiquidNexusEvent.ScrubPositionChanged(fraction))
                                },
                                onScrubEnd = {
                                    haptic.fire(RikoHapticEvent.SEEK_SETTLE)
                                    onEvent(LiquidNexusEvent.ScrubCommitted)
                                },
                                onScrubCancel = {
                                    onEvent(LiquidNexusEvent.ScrubCanceled)
                                }
                            )
                        }

                        // Subtle Collapse Button tucked cleanly at top-right of the right wing
                        Box(
                            modifier = Modifier
                                .align(Alignment.TopEnd)
                                .graphicsLayer {
                                    alpha = staggerOpacity(contentProgress.value, 0.35f, 1.00f)
                                    translationX = 8.dp.toPx()
                                    translationY = (-2).dp.toPx()
                                }
                                .size(26.dp)
                                .clip(CircleShape)
                                .background(
                                    if (isLight) Color(0x40FFFFFF) else Color(0x33FFFFFF)
                                )
                                .border(
                                    width = 0.75.dp,
                                    color = if (isLight) Color(0x66FFFFFF) else Color(0x4DFFFFFF),
                                    shape = CircleShape
                                )
                                .then(
                                    if (isExpandedInteractive) {
                                        Modifier.clickable(role = Role.Button) {
                                            haptic.fire(RikoHapticEvent.CONFIRMATION)
                                            onEvent(LiquidNexusEvent.CollapseRequested)
                                        }
                                    } else Modifier
                                )
                                .semantics { contentDescription = "Collapse mini player" },
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.CloseFullscreen,
                                contentDescription = null,
                                tint = controlIconColor.copy(alpha = 0.85f),
                                modifier = Modifier.size(13.dp)
                            )
                        }
                    }
                }
            }

            // ── LAYER 3: SINGLE SHARED ALBUM ART (Phase 1: CUBIC IN Right -> Horizontal Center) ──
            val artworkMorphIntensity = if (renderProfile.reduceMotion) {
                0f
            } else {
                (1f - artProgress.value).coerceIn(0f, 1f)
            }
            val artworkShape = MorphingLiquidArtworkShape(
                morphCycle = morphCycle,
                morphIntensity = artworkMorphIntensity,
                rotationRad = morphRotation,
                energy = motionFrame.energy
            )

            Box(
                modifier = Modifier
                    .size(artBaseSizeDp + 10.dp)
                    .graphicsLayer {
                        val ap = artProgress.value.coerceIn(0f, 1f)
                        val currentCenterX = compactRightCenterPx + (expandedCenterPx - compactRightCenterPx) * ap
                        translationX = currentCenterX - (size.width * 0.5f)
                        translationY = (stageHeightPx - size.height) * 0.5f
                        val scale = 1f + 0.03f * ap
                        scaleX = scale
                        scaleY = scale
                    },
                contentAlignment = Alignment.Center
            ) {
                // Luminous Negative-Space Bridge Double Halo Ring (fades in smoothly as art centers)
                Canvas(
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer {
                            alpha = artProgress.value.coerceIn(0f, 1f)
                        }
                ) {
                    val center = Offset(size.width * 0.5f, size.height * 0.5f)
                    val artRadius = artBaseSizePx * 0.5f

                    // Soft outer lavender-pink glow
                    drawCircle(
                        brush = Brush.radialGradient(
                            colors = listOf(
                                Color(0x66E5C9FF),
                                Color(0x2AF4AEEB),
                                Color.Transparent
                            ),
                            center = center,
                            radius = artRadius + 6.dp.toPx()
                        ),
                        radius = artRadius + 6.dp.toPx(),
                        center = center
                    )

                    // Crisp dark optical bevel separating artwork from frosted ring
                    drawCircle(
                        color = if (isLight) Color(0x452A155E) else Color(0xCC120826),
                        radius = artRadius + 1.4.dp.toPx(),
                        center = center,
                        style = Stroke(width = 2.4.dp.toPx())
                    )

                    // Luminous frosted outer glass rim
                    drawCircle(
                        brush = Brush.linearGradient(
                            colors = listOf(
                                Color(0xF0FFFFFF),
                                Color(0xCCD8B8FF),
                                Color(0xE0F6C4EE),
                                Color(0xEBFFFFFF)
                            ),
                            start = Offset(0f, 0f),
                            end = Offset(size.width, size.height)
                        ),
                        radius = artRadius + 3.2.dp.toPx(),
                        center = center,
                        style = Stroke(width = 2.dp.toPx())
                    )
                }

                // Single persistent RikoArtwork — NEVER recreated or reloaded across states
                Box(
                    modifier = Modifier
                        .size(artBaseSizeDp)
                        .clip(artworkShape)
                        .clickable(role = Role.Button) {
                            if (isExpandedInteractive) {
                                haptic.fire(RikoHapticEvent.CONFIRMATION)
                                onEvent(LiquidNexusEvent.FullPlayerRequested)
                                onOpenFullPlayer()
                            } else {
                                haptic.fire(RikoHapticEvent.CONFIRMATION)
                                onEvent(LiquidNexusEvent.PlayPauseRequested)
                            }
                        }
                        .semantics {
                            contentDescription = if (isExpandedInteractive) {
                                "Open full player for ${song.title}"
                            } else if (isPlaying) {
                                "Pause ${song.title}"
                            } else {
                                "Play ${song.title}"
                            }
                        },
                    contentAlignment = Alignment.Center
                ) {
                    RikoArtwork(
                        model = artworkModel,
                        contentDescription = song.title,
                        modifier = Modifier.fillMaxSize()
                    )
                }
            }

            // ── LAYER 4: SUBTLE EXPAND BUTTON (Collapsed State Only — fades out cleanly on expand) ──
            if (!isExpandedInteractive || artProgress.value < 0.35f) {
                Box(
                    modifier = Modifier
                        .size(44.dp)
                        .graphicsLayer {
                            val badgeAlpha = (1f - artProgress.value * 3.4f).coerceIn(0f, 1f)
                            alpha = badgeAlpha
                            scaleX = 0.85f + 0.15f * badgeAlpha
                            scaleY = 0.85f + 0.15f * badgeAlpha
                            translationX = compactRightCenterPx - artBaseSizePx * 0.5f - 28.dp.toPx()
                            translationY = (stageHeightPx - size.height) * 0.5f - 20.dp.toPx()
                        }
                        .then(
                            if (!isExpandedInteractive) {
                                Modifier.clickable(
                                    interactionSource = remember { MutableInteractionSource() },
                                    indication = null,
                                    role = Role.Button
                                ) {
                                    haptic.fire(RikoHapticEvent.CONFIRMATION)
                                    onEvent(LiquidNexusEvent.ExpandRequested)
                                }
                            } else Modifier
                        )
                        .semantics { contentDescription = "Expand mini player" },
                    contentAlignment = Alignment.Center
                ) {
                    Box(
                        modifier = Modifier
                            .size(28.dp)
                            .clip(CircleShape)
                            .background(
                                Brush.linearGradient(
                                    if (isLight) {
                                        listOf(Color(0xD8EFE7FF), Color(0xCCDCCBFF))
                                    } else {
                                        listOf(Color(0xC83A2172), Color(0xC055319E))
                                    }
                                )
                            )
                            .border(
                                width = 1.dp,
                                color = if (isLight) Color(0x99FFFFFF) else Color(0x70E9D8FF),
                                shape = CircleShape
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.OpenInFull,
                            contentDescription = null,
                            tint = if (isLight) Color(0xFF281554) else Color(0xFFF6F0FF),
                            modifier = Modifier.size(13.dp)
                        )
                    }
                }
            }
        }
    }
}

/**
 * Builds the signature 02 — Negative Space Bridge continuous glass silhouette:
 * two pill-rounded glass wings dipping symmetrically around the horizontal-center
 * circular Album Art with an open concave negative-space top cradle and a sleek
 * continuous luminous bridge curving smoothly underneath the circle.
 */
private fun buildNegativeSpaceBridgePath(
    path: Path,
    left: Float,
    right: Float,
    top: Float,
    bottom: Float,
    cx: Float,
    cy: Float,
    outerR: Float,
    cutoutR: Float,
    shoulderSpan: Float,
    bottomDip: Float
) {
    path.reset()

    val leftShoulderStart = (cx - cutoutR - shoulderSpan).coerceAtLeast(left + outerR + 6f)
    val rightShoulderEnd = (cx + cutoutR + shoulderSpan).coerceAtMost(right - outerR - 6f)
    val cradleJoinY = cy - cutoutR * 0.08f
    val bottomCradleSpan = cutoutR + shoulderSpan * 0.55f

    // 1. Start at top-left after left outer pill curve
    path.moveTo(left + outerR, top)

    // 2. Left wing top edge -> smooth concave S-curve shoulder down into central negative-space cradle
    path.lineTo(leftShoulderStart, top)
    path.cubicTo(
        cx - cutoutR - shoulderSpan * 0.32f, top,
        cx - cutoutR - shoulderSpan * 0.22f, cradleJoinY - cutoutR * 0.28f,
        cx - cutoutR * 0.96f, cradleJoinY
    )

    // 3. Concave inner cradle behind the circular album art (keeps upper half in open negative space)
    path.cubicTo(
        cx - cutoutR * 0.72f, cy + cutoutR * 0.42f,
        cx + cutoutR * 0.72f, cy + cutoutR * 0.42f,
        cx + cutoutR * 0.96f, cradleJoinY
    )

    // 4. Symmetric right S-curve shoulder rising back up to right wing top edge
    path.cubicTo(
        cx + cutoutR + shoulderSpan * 0.22f, cradleJoinY - cutoutR * 0.28f,
        cx + cutoutR + shoulderSpan * 0.32f, top,
        rightShoulderEnd, top
    )

    // 5. Right wing top edge -> right outer pill cap
    path.lineTo(right - outerR, top)
    path.arcTo(
        rect = Rect(right - 2f * outerR, top, right, top + 2f * outerR),
        startAngleDegrees = -90f,
        sweepAngleDegrees = 90f,
        forceMoveTo = false
    )
    path.lineTo(right, bottom - outerR)
    path.arcTo(
        rect = Rect(right - 2f * outerR, bottom - 2f * outerR, right, bottom),
        startAngleDegrees = 0f,
        sweepAngleDegrees = 90f,
        forceMoveTo = false
    )

    // 6. Right wing bottom edge -> continuous subtle bottom cradle bridge curving under the artwork
    val rightBridgeStart = (cx + bottomCradleSpan).coerceAtMost(right - outerR - 4f)
    val leftBridgeEnd = (cx - bottomCradleSpan).coerceAtLeast(left + outerR + 4f)

    path.lineTo(rightBridgeStart, bottom)
    path.cubicTo(
        cx + cutoutR * 0.65f, bottom,
        cx + cutoutR * 0.42f, bottom + bottomDip,
        cx, bottom + bottomDip
    )
    path.cubicTo(
        cx - cutoutR * 0.42f, bottom + bottomDip,
        cx - cutoutR * 0.65f, bottom,
        leftBridgeEnd, bottom
    )

    // 7. Left wing bottom edge -> left outer pill cap back to start
    path.lineTo(left + outerR, bottom)
    path.arcTo(
        rect = Rect(left, bottom - 2f * outerR, left + 2f * outerR, bottom),
        startAngleDegrees = 90f,
        sweepAngleDegrees = 90f,
        forceMoveTo = false
    )
    path.lineTo(left, top + outerR)
    path.arcTo(
        rect = Rect(left, top, left + 2f * outerR, top + 2f * outerR),
        startAngleDegrees = 180f,
        sweepAngleDegrees = 90f,
        forceMoveTo = false
    )
    path.close()
}

private fun staggerOpacity(progress: Float, start: Float, end: Float): Float {
    if (end <= start) return progress.coerceIn(0f, 1f)
    return ((progress - start) / (end - start)).coerceIn(0f, 1f)
}

@Composable
private fun BridgeTransportIcon(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    contentDescription: String,
    tint: Color,
    iconSize: androidx.compose.ui.unit.Dp,
    enabled: Boolean,
    alphaProvider: () -> Float,
    onClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .size(38.dp)
            .graphicsLayer { alpha = alphaProvider() }
            .clip(CircleShape)
            .then(
                if (enabled) {
                    Modifier.clickable(role = Role.Button, onClick = onClick)
                } else Modifier
            )
            .semantics { this.contentDescription = contentDescription },
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = tint,
            modifier = Modifier.size(iconSize)
        )
    }
}

/**
 * Interactive right-panel playback timeline with glowing white thumb and
 * lavender-purple gradient active fill matching 02 — Negative Space Bridge.
 */
@Composable
private fun BridgeScrubTimeline(
    progress: Float,
    isScrubbing: Boolean,
    isLight: Boolean,
    enabled: Boolean,
    alphaProvider: () -> Float,
    onScrubStart: (Float) -> Unit,
    onScrubChange: (Float) -> Unit,
    onScrubEnd: () -> Unit,
    onScrubCancel: () -> Unit
) {
    val currentOnStart by rememberUpdatedState(onScrubStart)
    val currentOnChange by rememberUpdatedState(onScrubChange)
    val currentOnEnd by rememberUpdatedState(onScrubEnd)
    val currentOnCancel by rememberUpdatedState(onScrubCancel)

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(26.dp)
            .padding(horizontal = 6.dp)
            .graphicsLayer { alpha = alphaProvider() }
            .then(
                if (enabled) {
                    Modifier.pointerInput(Unit) {
                        awaitEachGesture {
                            val down = awaitFirstDown(requireUnconsumed = false)
                            down.consume()
                            val widthF = size.width.toFloat().coerceAtLeast(1f)
                            currentOnStart((down.position.x / widthF).coerceIn(0f, 1f))

                            var pointerId = down.id
                            var completedNormally = false
                            while (true) {
                                val event = awaitPointerEvent()
                                val change = event.changes.firstOrNull { it.id == pointerId }
                                    ?: event.changes.firstOrNull()
                                    ?: break
                                pointerId = change.id
                                if (!change.pressed) {
                                    change.consume()
                                    completedNormally = true
                                    break
                                }
                                change.consume()
                                val frac = (change.position.x / widthF).coerceIn(0f, 1f)
                                currentOnChange(frac)
                            }
                            if (completedNormally) currentOnEnd() else currentOnCancel()
                        }
                    }
                } else Modifier
            ),
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val y = size.height * 0.5f
            val trackH = if (isScrubbing) 4.4.dp.toPx() else 3.2.dp.toPx()
            val clamped = progress.coerceIn(0f, 1f)
            val fillX = size.width * clamped

            // Inactive frosted track
            drawLine(
                color = if (isLight) Color(0x453B1E7A) else Color(0x40FFFFFF),
                start = Offset(0f, y),
                end = Offset(size.width, y),
                strokeWidth = trackH,
                cap = StrokeCap.Round
            )

            // Active luminous violet -> soft pink track
            if (clamped > 0.002f) {
                drawLine(
                    brush = Brush.horizontalGradient(
                        listOf(AccentViolet, Color(0xFFB36BFF), AccentMagenta)
                    ),
                    start = Offset(0f, y),
                    end = Offset(fillX, y),
                    strokeWidth = trackH,
                    cap = StrokeCap.Round
                )
            }

            // Glowing white circular scrubber thumb
            val thumbR = if (isScrubbing) 6.5.dp.toPx() else 4.8.dp.toPx()
            drawCircle(
                color = Color(0x70FFFFFF),
                radius = thumbR * 1.75f,
                center = Offset(fillX, y)
            )
            drawCircle(
                color = Color.White,
                radius = thumbR,
                center = Offset(fillX, y)
            )
        }
    }
}

fun formatNexusTime(ms: Long): String {
    if (ms <= 0L) return "--:--"
    val totalSec = ms / 1000L
    val minutes = totalSec / 60L
    val seconds = totalSec % 60L
    return "$minutes:${seconds.toString().padStart(2, '0')}"
}
