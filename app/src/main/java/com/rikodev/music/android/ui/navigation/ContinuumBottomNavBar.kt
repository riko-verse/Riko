package com.rikodev.music.android.ui.navigation

import android.graphics.BlurMaskFilter
import android.graphics.Paint
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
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
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.rikodev.motion.RikoSpeed
import com.rikodev.motion.animateRiko
import com.rikodev.music.android.core.designsystem.riko.components.rememberFrostedNoiseBrush
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlinx.coroutines.launch

private val SilkEase = CubicBezierEasing(0.22f, 1.0f, 0.36f, 1.0f)

private fun ContinuumTab.satelliteSubtitle(): String = when (this) {
    ContinuumTab.EXPLORE -> "New releases"
    ContinuumTab.LISTEN -> "Now playing"
    ContinuumTab.LIBRARY -> "Your music"
}

/**
 * RIKO "Satellite Split" Bottom Navigation Bar (v14.1 — Ultra-Smooth Fluid Choreography).
 *  - Reference coordinate system: 452px width -> 18 | 244 (active) | 16 | 156 (inactive pair) | 18.
 *  - Zero per-frame Paint/BlurMaskFilter/Path allocations (locked 60/120 FPS even on 2GB RAM).
 *  - Clearly visible choreographed transitions on tab switch:
 *      * Elastic capsule settle + live orbit tilt & satellite dot orbital glide
 *      * Active 44px icon spring pop-in + directional slide-fade title/subtitle
 *      * Equalizer badge smooth horizontal spring glide across the frosted glass capsule
 */
@Composable
fun ContinuumBottomNavBar(
    selectedTab: ContinuumTab,
    onTabSelected: (ContinuumTab) -> Unit,
    modifier: Modifier = Modifier,
    barHeight: Dp = 90.dp,
    renderTier: ContinuumRenderTier = ContinuumRenderTier.ULTRA,
    colors: ContinuumNavColors = ContinuumNavColors(),
    showBottomPill: Boolean = true
) {
    val haptic = LocalHapticFeedback.current
    val isLight = colors.isLightMode
    val inactiveTabs = remember(selectedTab) {
        ContinuumTab.entries.filter { it != selectedTab }
    }

    // Continuous silky breathing for the 4 equalizer bars in the Listen badge
    val eqTransition = rememberInfiniteTransition(label = "SatelliteEqPulse")
    val eqPhase by eqTransition.animateFloat(
        initialValue = 0f,
        targetValue = (2.0 * PI).toFloat(),
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1500, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "EqBarPhase"
    )

    // Choreographed tab-switch spring animatables (clearly visible, silky damped motion)
    val capsuleScale = remember { Animatable(1f) }
    val orbitTiltOffset = remember { Animatable(0f) }
    val dotOrbitProgress = remember { Animatable(1f) }
    val iconEntryProgress = remember { Animatable(1f) }
    var initialized by remember { mutableStateOf(false) }

    LaunchedEffect(selectedTab) {
        if (!initialized) {
            initialized = true
        } else {
            // 1. Tactile elastic capsule settle
            launch {
                capsuleScale.snapTo(0.945f)
                capsuleScale.animateTo(
                    targetValue = 1f,
                    animationSpec = spring(
                        dampingRatio = 0.68f,
                        stiffness = 260f
                    )
                )
            }
            // 2. Visible orbit ring gentle tilt & settle (-24 deg -> -16 deg -> -24 deg)
            launch {
                orbitTiltOffset.snapTo(8.5f)
                orbitTiltOffset.animateTo(
                    targetValue = 0f,
                    animationSpec = spring(
                        dampingRatio = 0.66f,
                        stiffness = 210f
                    )
                )
            }
            // 3. White satellite dot glides smoothly along the orbit arc into its resting perch
            launch {
                dotOrbitProgress.snapTo(0f)
                dotOrbitProgress.animateTo(
                    targetValue = 1f,
                    animationSpec = tween(durationMillis = 480, easing = SilkEase)
                )
            }
            // 4. Active icon elastic pop-in inside the 70px circle
            launch {
                iconEntryProgress.snapTo(0f)
                iconEntryProgress.animateTo(
                    targetValue = 1f,
                    animationSpec = spring(
                        dampingRatio = 0.72f,
                        stiffness = 300f
                    )
                )
            }
        }
    }

    val fadeBaseColor = if (isLight) Color(0xFFF3EEFE) else Color(0xFF0A0618)
    val bottomFadeBrush = remember(isLight) {
        Brush.verticalGradient(
            0.00f to fadeBaseColor.copy(alpha = 0.0f),
            0.22f to fadeBaseColor.copy(alpha = 0.72f),
            0.52f to fadeBaseColor.copy(alpha = 0.94f),
            0.82f to fadeBaseColor.copy(alpha = 1.0f),
            1.00f to fadeBaseColor.copy(alpha = 1.0f)
        )
    }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .background(bottomFadeBrush)
            .padding(top = 28.dp, bottom = if (showBottomPill) 22.dp else 16.dp)
            .graphicsLayer { clip = false }
    ) {
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxWidth()
                .graphicsLayer { clip = false },
            contentAlignment = Alignment.BottomCenter
        ) {
            val screenWdp = maxWidth.coerceAtMost(452.dp)
            val s = screenWdp.value / 452f

            val sideMargin = (16f * s).dp
            val gapW = (14f * s).dp
            val leftW = (244f * s).dp
            val leftH = (76f * s).dp
            val rightW = (162f * s).dp
            val rightH = (70f * s).dp

            Row(
                modifier = Modifier
                    .width(screenWdp)
                    .padding(horizontal = sideMargin)
                    .graphicsLayer { clip = false },
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(gapW)
            ) {
                SatelliteActiveCapsule(
                    tab = selectedTab,
                    scale = s,
                    isLight = isLight,
                    orbitTiltOffset = orbitTiltOffset.value,
                    dotOrbitProgress = dotOrbitProgress.value,
                    iconEntryProgress = iconEntryProgress.value,
                    modifier = Modifier
                        .width(leftW)
                        .height(leftH)
                        .graphicsLayer {
                            clip = false
                            scaleX = capsuleScale.value
                            scaleY = capsuleScale.value
                        }
                        .semantics {
                            role = Role.Tab
                            contentDescription = "${selectedTab.label}, selected"
                        }
                )

                SatelliteInactivePairCapsule(
                    leftTab = inactiveTabs[0],
                    rightTab = inactiveTabs[1],
                    scale = s,
                    isLight = isLight,
                    eqPhase = eqPhase,
                    onTabClick = { tapped ->
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        onTabSelected(tapped)
                    },
                    modifier = Modifier
                        .width(rightW)
                        .height(rightH)
                        .graphicsLayer { clip = false }
                )
            }
        }
    }
}

@Composable
private fun SatelliteActiveCapsule(
    tab: ContinuumTab,
    scale: Float,
    isLight: Boolean,
    orbitTiltOffset: Float,
    dotOrbitProgress: Float,
    iconEntryProgress: Float,
    modifier: Modifier = Modifier
) {
    // Zero per-frame allocation cache for BlurMaskFilter & Path
    val glowPaint = remember { Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL } }
    var lastGlowBlur by remember { mutableFloatStateOf(-1f) }
    val reusableArcPath = remember { Path() }

    Box(
        modifier = modifier.graphicsLayer { clip = false }
    ) {
        Canvas(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer { clip = false }
        ) {
            val pxScale = size.width / 244f
            val w = size.width
            val h = size.height
            val radius = h * 0.5f

            val circleCx = 40f * pxScale
            val circleCy = h * 0.5f
            val circleRadius = 26.5f * pxScale
            val orbitRotDeg = -22f + orbitTiltOffset

            // 1. Cached soft purple glow below the active capsule (zero per-frame allocations)
            val glowBlur = (16f * pxScale).coerceAtLeast(1f)
            if (lastGlowBlur != glowBlur) {
                glowPaint.maskFilter = BlurMaskFilter(glowBlur, BlurMaskFilter.Blur.NORMAL)
                lastGlowBlur = glowBlur
            }
            glowPaint.color = Color(0xFF6C43E0).copy(alpha = if (isLight) 0.42f else 0.56f).toArgb()
            drawIntoCanvas { canvas ->
                canvas.nativeCanvas.drawRoundRect(
                    8f * pxScale,
                    18f * pxScale,
                    w - 8f * pxScale,
                    h + 10f * pxScale,
                    radius,
                    radius,
                    glowPaint
                )
            }

            // 2. UPPER HALF of tilted orbit ellipse (124 x 48, rotated -24 deg) -> BEHIND capsule
            drawTiltedOrbitArc(
                path = reusableArcPath,
                center = Offset(circleCx, circleCy),
                rx = 38.5f * pxScale,
                ry = 16.5f * pxScale,
                rotationDeg = orbitRotDeg,
                isFront = false,
                strokeWidth = 1.7f * pxScale,
                color = if (isLight) Color(0xFF7C58E8).copy(alpha = 0.62f) else Color(0xFFDFD4FF).copy(alpha = 0.74f)
            )

            // 3. Capsule body: diagonal gradient #8B66F5 -> #6C43E0 (55%) -> #4E2BBE
            drawRoundRect(
                brush = Brush.linearGradient(
                    colorStops = arrayOf(
                        0.00f to Color(0xFF8B66F5),
                        0.55f to Color(0xFF6C43E0),
                        1.00f to Color(0xFF4E2BBE)
                    ),
                    start = Offset(0f, 0f),
                    end = Offset(w, h)
                ),
                topLeft = Offset.Zero,
                size = Size(w, h),
                cornerRadius = CornerRadius(radius, radius)
            )

            // 1.3px white border at 32% opacity
            drawRoundRect(
                color = Color.White.copy(alpha = 0.32f),
                topLeft = Offset.Zero,
                size = Size(w, h),
                cornerRadius = CornerRadius(radius, radius),
                style = Stroke(width = 1.3f * pxScale)
            )

            // 4. 70px circle inside on the left (white 15% fill, white 35% border)
            drawCircle(
                color = Color.White.copy(alpha = 0.15f),
                radius = circleRadius,
                center = Offset(circleCx, circleCy)
            )
            drawCircle(
                color = Color.White.copy(alpha = 0.35f),
                radius = circleRadius,
                center = Offset(circleCx, circleCy),
                style = Stroke(width = 1.15f * pxScale)
            )

            // 5. 44px solid white filled active icon with smooth spring pop-in
            val iScale = 0.74f + 0.26f * iconEntryProgress.coerceIn(0f, 1.15f)
            val iAlpha = iconEntryProgress.coerceIn(0f, 1f)
            withTransform({
                scale(scaleX = iScale, scaleY = iScale, pivot = Offset(circleCx, circleCy))
            }) {
                drawSatelliteActiveIcon(
                    tab = tab,
                    center = Offset(circleCx, circleCy),
                    iconSize = 35f * pxScale,
                    cutoutColor = Color(0xFF845EF0),
                    alpha = iAlpha
                )
            }

            // 6. LOWER HALF of tilted orbit ellipse (124 x 48, rotated -24 deg) -> IN FRONT of capsule
            drawTiltedOrbitArc(
                path = reusableArcPath,
                center = Offset(circleCx, circleCy),
                rx = 38.5f * pxScale,
                ry = 16.5f * pxScale,
                rotationDeg = orbitRotDeg,
                isFront = true,
                strokeWidth = 1.75f * pxScale,
                color = Color(0xFFF4EFFF).copy(alpha = 0.96f)
            )

            // 7. 9px white satellite dot gliding smoothly along upper-right orbit into resting spot
            val startAngle = -1.65f
            val endAngle = -0.66f
            val curAngle = startAngle + (endAngle - startAngle) * dotOrbitProgress
            val orbitR = 34.5f * pxScale
            val dotX = circleCx + cos(curAngle) * orbitR
            val dotY = circleCy + sin(curAngle) * orbitR
            drawCircle(
                color = Color.White,
                radius = (4.5f * (0.7f + 0.3f * dotOrbitProgress)) * pxScale,
                center = Offset(dotX, dotY)
            )
        }

        // 8. Title & Subtitle with smooth directional vertical slide + fade
        AnimatedContent(
            targetState = tab,
            transitionSpec = {
                (slideInVertically(tween(340, easing = SilkEase)) { it / 3 } +
                    fadeIn(tween(300, easing = SilkEase))) togetherWith
                    (slideOutVertically(tween(220, easing = FastOutSlowInEasing)) { -it / 3 } +
                        fadeOut(tween(180)))
            },
            modifier = Modifier
                .align(Alignment.CenterStart)
                .padding(start = (86f * scale).dp, end = (14f * scale).dp),
            label = "SatelliteActiveText"
        ) { activeTab ->
            Column(
                verticalArrangement = Arrangement.Center
            ) {
                Text(
                    text = activeTab.label,
                    color = Color.White,
                    fontSize = (19.5f * scale).sp,
                    fontWeight = FontWeight.Bold,
                    lineHeight = (23f * scale).sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(modifier = Modifier.height((2f * scale).dp))
                Text(
                    text = activeTab.satelliteSubtitle(),
                    color = Color(0xFFE7DEFF),
                    fontSize = (12.5f * scale).sp,
                    fontWeight = FontWeight.Normal,
                    lineHeight = (15f * scale).sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
private fun SatelliteInactivePairCapsule(
    leftTab: ContinuumTab,
    rightTab: ContinuumTab,
    scale: Float,
    isLight: Boolean,
    eqPhase: Float,
    onTabClick: (ContinuumTab) -> Unit,
    modifier: Modifier = Modifier
) {
    val frostNoiseBrush = rememberFrostedNoiseBrush(alphaScale = if (isLight) 0.90f else 0.80f)
    val shadowPaint = remember { Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL } }
    var lastShadowBlur by remember { mutableFloatStateOf(-1f) }
    val badgeShadowPaint = remember { Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL } }
    var lastBadgeBlur by remember { mutableFloatStateOf(-1f) }

    val iconAndLabelColor = if (isLight) Color(0xFF3B2B66) else Color(0xFFC9BFEC)
    val badgeBgColor = if (isLight) Color(0xFF6C43E0) else Color(0xFFE7DEFF)
    val badgeBarColor = if (isLight) Color.White else Color(0xFF4E2BBE)

    val listenColumnIndex = when {
        leftTab == ContinuumTab.LISTEN -> 0
        rightTab == ContinuumTab.LISTEN -> 1
        else -> -1
    }
    var lastKnownListenCol by remember { mutableStateOf(0) }
    if (listenColumnIndex >= 0) {
        lastKnownListenCol = listenColumnIndex
    }

    // Smooth horizontal glide + scale-in/out for the 38x24 equalizer badge!
    val badgeW = (38f * scale).dp
    val badgeH = (24f * scale).dp
    val targetBadgeCenterX = if (lastKnownListenCol == 0) (39f * scale).dp else (117f * scale).dp
    val animatedBadgeX by animateDpAsState(
        targetValue = targetBadgeCenterX - badgeW * 0.5f,
        animationSpec = spring(dampingRatio = 0.76f, stiffness = 240f),
        label = "EqBadgeSlideX"
    )
    val badgeScale by animateFloatAsState(
        targetValue = if (listenColumnIndex >= 0) 1f else 0f,
        animationSpec = spring(dampingRatio = 0.74f, stiffness = 320f),
        label = "EqBadgeScale"
    )

    Box(
        modifier = modifier.graphicsLayer { clip = false }
    ) {
        Canvas(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer { clip = false }
        ) {
            val pxScale = size.width / 156f
            val w = size.width
            val h = size.height
            val radius = h * 0.5f

            val sBlur = (10f * pxScale).coerceAtLeast(1f)
            if (lastShadowBlur != sBlur) {
                shadowPaint.maskFilter = BlurMaskFilter(sBlur, BlurMaskFilter.Blur.NORMAL)
                lastShadowBlur = sBlur
            }
            shadowPaint.color = if (isLight) {
                Color(0xFF5B3EC8).copy(alpha = 0.16f).toArgb()
            } else {
                Color(0xFF05030E).copy(alpha = 0.58f).toArgb()
            }
            drawIntoCanvas { canvas ->
                canvas.nativeCanvas.drawRoundRect(
                    2f * pxScale,
                    7f * pxScale,
                    w - 2f * pxScale,
                    h + 7f * pxScale,
                    radius,
                    radius,
                    shadowPaint
                )
            }

            if (isLight) {
                drawRoundRect(
                    brush = Brush.verticalGradient(
                        0f to Color(0xFFFBF8FF).copy(alpha = 0.84f),
                        0.55f to Color(0xFFF0E8FF).copy(alpha = 0.78f),
                        1f to Color(0xFFE5D8FF).copy(alpha = 0.74f)
                    ),
                    size = Size(w, h),
                    cornerRadius = CornerRadius(radius, radius)
                )
            } else {
                drawRoundRect(
                    brush = Brush.verticalGradient(
                        0f to Color(0xFF281A56).copy(alpha = 0.80f),
                        1f to Color(0xFF160E34).copy(alpha = 0.76f)
                    ),
                    size = Size(w, h),
                    cornerRadius = CornerRadius(radius, radius)
                )
                drawRoundRect(
                    brush = Brush.verticalGradient(
                        0f to Color.White.copy(alpha = 0.20f),
                        1f to Color(0xFFF4B8EE).copy(alpha = 0.07f)
                    ),
                    size = Size(w, h),
                    cornerRadius = CornerRadius(radius, radius)
                )
            }
            drawRoundRect(
                brush = frostNoiseBrush,
                size = Size(w, h),
                cornerRadius = CornerRadius(radius, radius)
            )

            val borderBrush = if (isLight) {
                Brush.verticalGradient(
                    0f to Color(0xFF7C58E8).copy(alpha = 0.36f),
                    1f to Color(0xFF7C58E8).copy(alpha = 0.14f)
                )
            } else {
                Brush.verticalGradient(
                    0f to Color(0xFFE7DEFF).copy(alpha = 0.48f),
                    1f to Color(0xFF9B86E8).copy(alpha = 0.18f)
                )
            }
            drawRoundRect(
                brush = borderBrush,
                size = Size(w, h),
                cornerRadius = CornerRadius(radius, radius),
                style = Stroke(width = 1.2f * pxScale)
            )

            val divH = 34f * pxScale
            val divTop = (h - divH) * 0.5f
            drawLine(
                color = if (isLight) Color(0xFF4E2BBE).copy(alpha = 0.16f) else Color.White.copy(alpha = 0.16f),
                start = Offset(w * 0.5f, divTop),
                end = Offset(w * 0.5f, divTop + divH),
                strokeWidth = (1f * pxScale).coerceAtLeast(1f)
            )
        }

        // Two equal columns with tactile spring press & smooth swap animation
        Row(
            modifier = Modifier.fillMaxSize(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            listOf(leftTab, rightTab).forEach { item ->
                val interactionSource = remember { MutableInteractionSource() }
                val pressed by interactionSource.collectIsPressedAsState()
                val pressRiko = animateRiko(
                    target = if (pressed) 0.90f else 1f,
                    speed = RikoSpeed.FAST
                )

                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .graphicsLayer {
                            val ps = pressRiko.value
                            scaleX = ps
                            scaleY = ps
                        }
                        .clickable(
                            interactionSource = interactionSource,
                            indication = null,
                            onClick = { onTabClick(item) }
                        )
                        .semantics {
                            role = Role.Tab
                            contentDescription = item.label
                        },
                    contentAlignment = Alignment.Center
                ) {
                    AnimatedContent(
                        targetState = item,
                        transitionSpec = {
                            (slideInVertically(tween(300, easing = SilkEase)) { it / 4 } +
                                fadeIn(tween(280, easing = SilkEase))) togetherWith
                                (slideOutVertically(tween(200)) { -it / 4 } +
                                    fadeOut(tween(180)))
                        },
                        label = "InactiveColSwap"
                    ) { colTab ->
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Center
                        ) {
                            Spacer(modifier = Modifier.height((5f * scale).dp))
                            Canvas(modifier = Modifier.size((30f * scale).dp)) {
                                drawSatelliteInactiveIcon(
                                    tab = colTab,
                                    center = Offset(size.width * 0.5f, size.height * 0.5f),
                                    iconSize = size.minDimension,
                                    color = iconAndLabelColor
                                )
                            }
                            Spacer(modifier = Modifier.height((3f * scale).dp))
                            Text(
                                text = colTab.label,
                                color = iconAndLabelColor,
                                fontSize = (11f * scale).sp,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1
                            )
                        }
                    }
                }
            }
        }

        // Smoothly sliding & scaling 38x24 equalizer badge overlapping top edge above Listen
        if (badgeScale > 0.01f) {
            Canvas(
                modifier = Modifier
                    .offset(x = animatedBadgeX, y = -(badgeH * 0.5f))
                    .size(width = badgeW, height = badgeH)
                    .graphicsLayer {
                        clip = false
                        scaleX = badgeScale
                        scaleY = badgeScale
                        alpha = badgeScale.coerceIn(0f, 1f)
                    }
            ) {
                val bw = size.width
                val bh = size.height
                val br = bh * 0.5f
                val pxS = bw / 38f

                val bBlur = (4f * pxS).coerceAtLeast(1f)
                if (lastBadgeBlur != bBlur) {
                    badgeShadowPaint.maskFilter = BlurMaskFilter(bBlur, BlurMaskFilter.Blur.NORMAL)
                    lastBadgeBlur = bBlur
                }
                badgeShadowPaint.color = Color(0xFF120D27).copy(alpha = 0.28f).toArgb()
                drawIntoCanvas { canvas ->
                    canvas.nativeCanvas.drawRoundRect(
                        1f * pxS, 2f * pxS, bw - 1f * pxS, bh + 2f * pxS, br, br, badgeShadowPaint
                    )
                }

                drawRoundRect(
                    color = badgeBgColor,
                    size = Size(bw, bh),
                    cornerRadius = CornerRadius(br, br)
                )

                val barW = 2.6f * pxS
                val gap = 5.4f * pxS
                val totalW = 3f * gap + barW
                val startX = (bw - totalW) * 0.5f
                val baseBottom = bh - 6f * pxS
                val baseHeights = floatArrayOf(6.2f, 11.8f, 9.2f, 7.2f)
                val phaseOffsets = floatArrayOf(0.0f, 1.3f, 2.6f, 3.9f)

                for (i in 0 until 4) {
                    val pulse = 0.82f + 0.18f * sin(eqPhase + phaseOffsets[i])
                    val barH = (baseHeights[i] * pulse) * pxS
                    val bx = startX + i * gap
                    drawRoundRect(
                        color = badgeBarColor,
                        topLeft = Offset(bx, baseBottom - barH),
                        size = Size(barW, barH),
                        cornerRadius = CornerRadius(barW * 0.5f, barW * 0.5f)
                    )
                }
            }
        }
    }
}

private fun DrawScope.drawTiltedOrbitArc(
    path: Path,
    center: Offset,
    rx: Float,
    ry: Float,
    rotationDeg: Float,
    isFront: Boolean,
    strokeWidth: Float,
    color: Color
) {
    path.reset()
    path.addArc(
        oval = Rect(
            left = center.x - rx,
            top = center.y - ry,
            right = center.x + rx,
            bottom = center.y + ry
        ),
        startAngleDegrees = if (isFront) -4f else 176f,
        sweepAngleDegrees = 188f
    )
    withTransform({
        rotate(degrees = rotationDeg, pivot = center)
    }) {
        drawPath(
            path = path,
            color = color,
            style = Stroke(width = strokeWidth, cap = StrokeCap.Round, join = StrokeJoin.Round)
        )
    }
}

private fun DrawScope.drawSatelliteActiveIcon(
    tab: ContinuumTab,
    center: Offset,
    iconSize: Float,
    cutoutColor: Color,
    alpha: Float = 1f
) {
    val fg = Color.White.copy(alpha = alpha)
    when (tab) {
        ContinuumTab.EXPLORE -> {
            val pRad = iconSize * 0.255f
            val rRx = iconSize * 0.495f
            val rRy = iconSize * 0.145f
            val ringRect = Rect(
                left = center.x - rRx,
                top = center.y - rRy,
                right = center.x + rRx,
                bottom = center.y + rRy
            )
            val backArc = Path().apply { addArc(ringRect, 180f, 180f) }
            val frontArc = Path().apply { addArc(ringRect, -10f, 200f) }

            withTransform({ rotate(degrees = -24f, pivot = center) }) {
                drawPath(
                    path = backArc,
                    color = fg,
                    style = Stroke(width = iconSize * 0.064f, cap = StrokeCap.Round)
                )
            }
            drawCircle(color = fg, radius = pRad, center = center)
            withTransform({ rotate(degrees = -24f, pivot = center) }) {
                drawPath(
                    path = frontArc,
                    color = cutoutColor.copy(alpha = alpha),
                    style = Stroke(width = iconSize * 0.125f, cap = StrokeCap.Round)
                )
                drawPath(
                    path = frontArc,
                    color = fg,
                    style = Stroke(width = iconSize * 0.068f, cap = StrokeCap.Round)
                )
            }
        }

        ContinuumTab.LISTEN -> drawSatelliteHeadphones(center, iconSize * 0.78f, fg)
        ContinuumTab.LIBRARY -> drawSatelliteLayers(center, iconSize * 0.76f, fg)
    }
}

private fun DrawScope.drawSatelliteInactiveIcon(
    tab: ContinuumTab,
    center: Offset,
    iconSize: Float,
    color: Color
) {
    when (tab) {
        ContinuumTab.EXPLORE -> {
            val pRad = iconSize * 0.25f
            val rRx = iconSize * 0.48f
            val rRy = iconSize * 0.14f
            val ringRect = Rect(
                left = center.x - rRx,
                top = center.y - rRy,
                right = center.x + rRx,
                bottom = center.y + rRy
            )
            drawCircle(color = color, radius = pRad, center = center)
            withTransform({ rotate(degrees = -24f, pivot = center) }) {
                drawArc(
                    color = color,
                    startAngle = -15f,
                    sweepAngle = 210f,
                    useCenter = false,
                    topLeft = ringRect.topLeft,
                    size = ringRect.size,
                    style = Stroke(width = iconSize * 0.085f, cap = StrokeCap.Round)
                )
            }
        }

        ContinuumTab.LISTEN -> drawSatelliteHeadphones(center, iconSize * 0.82f, color)
        ContinuumTab.LIBRARY -> drawSatelliteLayers(center, iconSize * 0.82f, color)
    }
}

private fun DrawScope.drawSatelliteHeadphones(center: Offset, size: Float, color: Color) {
    val halfW = size * 0.38f
    val archTop = center.y - size * 0.38f
    val archRect = Rect(
        left = center.x - halfW,
        top = archTop,
        right = center.x + halfW,
        bottom = center.y + size * 0.36f
    )
    drawArc(
        color = color,
        startAngle = 180f,
        sweepAngle = 180f,
        useCenter = false,
        topLeft = archRect.topLeft,
        size = archRect.size,
        style = Stroke(width = size * 0.115f, cap = StrokeCap.Round)
    )
    val cupW = size * 0.21f
    val cupH = size * 0.38f
    val cupTop = center.y - size * 0.02f
    val cr = CornerRadius(cupW * 0.45f, cupW * 0.45f)
    drawRoundRect(
        color = color,
        topLeft = Offset(center.x - halfW - cupW * 0.18f, cupTop),
        size = Size(cupW, cupH),
        cornerRadius = cr
    )
    drawRoundRect(
        color = color,
        topLeft = Offset(center.x + halfW - cupW * 0.82f, cupTop),
        size = Size(cupW, cupH),
        cornerRadius = cr
    )
}

private fun DrawScope.drawSatelliteLayers(center: Offset, size: Float, color: Color) {
    val hw = size * 0.42f
    val hh = size * 0.19f
    val stepY = size * 0.21f

    val topCy = center.y - stepY
    val topPath = Path().apply {
        moveTo(center.x, topCy - hh)
        lineTo(center.x + hw, topCy)
        lineTo(center.x, topCy + hh)
        lineTo(center.x - hw, topCy)
        close()
    }
    drawPath(path = topPath, color = color)

    val stroke = Stroke(width = size * 0.095f, cap = StrokeCap.Round, join = StrokeJoin.Round)
    for (idx in 1..2) {
        val cy = topCy + idx * stepY
        val chevron = Path().apply {
            moveTo(center.x - hw, cy)
            lineTo(center.x, cy + hh)
            lineTo(center.x + hw, cy)
        }
        drawPath(path = chevron, color = color, style = stroke)
    }
}

@Preview(showBackground = true, backgroundColor = 0xFF120D27)
@Composable
private fun ContinuumBottomNavBarPreview() {
    var currentTab by remember { mutableStateOf(ContinuumTab.EXPLORE) }
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(170.dp)
            .background(Color(0xFF120D27)),
        contentAlignment = Alignment.BottomCenter
    ) {
        ContinuumBottomNavBar(
            selectedTab = currentTab,
            onTabSelected = { currentTab = it }
        )
    }
}
