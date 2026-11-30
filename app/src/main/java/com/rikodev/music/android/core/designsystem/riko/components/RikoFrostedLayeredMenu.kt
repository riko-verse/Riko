package com.rikodev.music.android.core.designsystem.riko.components

import android.graphics.Bitmap
import android.os.Build
import android.view.WindowManager
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.ImageShader
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupProperties
import com.rikodev.motion.RikoSpeed
import com.rikodev.motion.RikoValue
import com.rikodev.motion.animateRiko
import com.rikodev.motion.rememberRikoValue
import com.rikodev.music.android.core.designsystem.riko.theme.RikoPurple
import com.rikodev.music.android.core.designsystem.riko.theme.RikoTextPrimary
import com.rikodev.music.android.core.designsystem.riko.theme.RikoTextSecondary
import com.rikodev.music.android.core.designsystem.riko.theme.RikoTypography
import com.rikodev.music.android.core.designsystem.theme.LocalIsLightTheme
import kotlin.math.roundToInt

data class RikoGlassMenuEntry(
    val label: String,
    val icon: ImageVector? = null,
    val selected: Boolean = false,
    val accentTint: Color? = null,
    val isSectionHeader: Boolean = false,
    val onClick: () -> Unit = {}
)

/**
 * Deterministic zero-GC 64x64 frosted ice-grain ShaderBrush shared across
 * Riko's Frosted Glassmorphism layers (Menus, Negative Space Bridge, Nav Bar).
 */
@Composable
fun rememberFrostedNoiseBrush(alphaScale: Float = 1f): Brush {
    return remember(alphaScale) {
        val size = 64
        val pixels = IntArray(size * size)
        var seed = 0x5DEECE66DL
        for (i in pixels.indices) {
            seed = (seed * 0x5DEECE66DL + 0xBL) and 0xFFFFFFFFFFFFL
            val v = ((seed ushr 24) and 0xFFL).toInt()
            val a = (((v % 22) + 4) * alphaScale).roundToInt().coerceIn(0, 48)
            val lum = if ((i + (v and 1)) % 2 == 0) 255 else 218
            pixels[i] = (a shl 24) or (lum shl 16) or (lum shl 8) or 255
        }
        val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        bmp.setPixels(pixels, 0, size, 0, 0, size, size)
        ShaderBrush(ImageShader(bmp.asImageBitmap(), TileMode.Repeated, TileMode.Repeated))
    }
}

/**
 * True Frosted Glassmorphism Layered Menu (v17.2):
 *  - Real Android 12+ (API 31+) hardware cross-window backdrop blur when supported.
 *  - Multi-layer frosted acrylic stack: milky frosted diffusion + lavender/pink
 *    aurora scatter + tiled frosted micro-grain texture + double-bevel specular rim.
 *  - Powered by Riko Motion Engine (`com.rikodev.motion`) for 120 FPS zero-recomposition open & close.
 */
@Composable
fun RikoFrostedLayeredMenu(
    expanded: Boolean,
    onDismissRequest: () -> Unit,
    items: List<RikoGlassMenuEntry>,
    title: String? = null,
    origin: TransformOrigin = TransformOrigin(1f, 0f),
    alignment: Alignment = Alignment.TopEnd,
    offset: IntOffset = IntOffset(0, 12),
    minWidth: Dp = 196.dp,
    maxWidth: Dp = 236.dp,
    maxHeight: Dp = 420.dp,
    cornerRadius: Dp = 24.dp,
    itemVerticalPadding: Dp = 11.dp,
    showTitle: Boolean = false
) {
    val progress = rememberRikoValue(if (expanded) 1f else 0f)
    LaunchedEffect(expanded) {
        progress.animateTo(
            to = if (expanded) 1f else 0f,
            speed = { if (expanded) RikoSpeed.NORMAL else RikoSpeed.FAST }
        )
    }

    val keepPopupAlive by remember(expanded, progress) {
        derivedStateOf { expanded || progress.value > 0.008f }
    }
    if (!keepPopupAlive) return

    val isLight = LocalIsLightTheme.current
    val haptic = LocalHapticFeedback.current
    val outerShape = RoundedCornerShape(cornerRadius)
    val frostNoiseBrush = rememberFrostedNoiseBrush(alphaScale = if (isLight) 0.95f else 0.85f)

    // Layer 1: Frosted milky diffusion base (diffuses sharp underlying text/art instead of clear plastic)
    val glassFillBrush = remember(isLight) {
        if (isLight) {
            Brush.verticalGradient(
                0.0f to Color(0xFFFBF8FF).copy(alpha = 0.84f),
                0.55f to Color(0xFFF3ECFF).copy(alpha = 0.78f),
                1.0f to Color(0xFFE7DCFF).copy(alpha = 0.75f)
            )
        } else {
            Brush.verticalGradient(
                0.0f to Color(0xFF24184E).copy(alpha = 0.82f),
                0.55f to Color(0xFF191038).copy(alpha = 0.78f),
                1.0f to Color(0xFF120B2B).copy(alpha = 0.76f)
            )
        }
    }

    // Layer 2: Soft internal frosted aurora scatter (lavender + soft pink glow)
    val sheenBrush = remember(isLight) {
        Brush.linearGradient(
            0.0f to Color.White.copy(alpha = if (isLight) 0.45f else 0.16f),
            0.48f to Color(0xFFF4B8EE).copy(alpha = if (isLight) 0.14f else 0.07f),
            1.0f to Color(0xFFC4A5FF).copy(alpha = if (isLight) 0.20f else 0.10f)
        )
    }

    // Layer 4: Luminous top-bright specular glass border
    val borderBrush = remember(isLight) {
        if (isLight) {
            Brush.verticalGradient(
                0.0f to Color.White.copy(alpha = 0.92f),
                0.55f to Color.White.copy(alpha = 0.52f),
                1.0f to Color(0xFF9B86E8).copy(alpha = 0.34f)
            )
        } else {
            Brush.verticalGradient(
                0.0f to Color(0xFFF2EAFF).copy(alpha = 0.52f),
                0.55f to Color(0xFFC7B6FF).copy(alpha = 0.28f),
                1.0f to Color(0xFF8B66F5).copy(alpha = 0.20f)
            )
        }
    }

    Popup(
        alignment = alignment,
        offset = offset,
        onDismissRequest = onDismissRequest,
        properties = PopupProperties(focusable = true)
    ) {
        // Native Android 12+ (API 31+) hardware backdrop blur behind the popup window
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val view = LocalView.current
            SideEffect {
                val root = view.rootView
                val lp = root.layoutParams as? WindowManager.LayoutParams
                val wm = view.context.getSystemService(WindowManager::class.java)
                if (lp != null && wm != null && wm.isCrossWindowBlurEnabled) {
                    val targetBlur = (26 * progress.value.coerceIn(0f, 1f)).roundToInt()
                    if (lp.blurBehindRadius != targetBlur ||
                        (lp.flags and WindowManager.LayoutParams.FLAG_BLUR_BEHIND) == 0
                    ) {
                        lp.flags = lp.flags or WindowManager.LayoutParams.FLAG_BLUR_BEHIND
                        lp.blurBehindRadius = targetBlur
                        try {
                            wm.updateViewLayout(root, lp)
                        } catch (_: Throwable) {
                        }
                    }
                }
            }
        }

        Box(
            modifier = Modifier
                .padding(8.dp)
                .graphicsLayer {
                    val p = progress.value.coerceIn(0f, 1f)
                    val s = 0.86f + 0.14f * p
                    scaleX = s
                    scaleY = s
                    translationY = (1f - p) * (-12f)
                    alpha = (p * 1.5f).coerceIn(0f, 1f)
                    transformOrigin = origin
                    compositingStrategy = CompositingStrategy.ModulateAlpha
                }
                .widthIn(min = minWidth, max = maxWidth)
                .shadow(
                    elevation = 20.dp,
                    shape = outerShape,
                    ambientColor = Color(0xFF5B3EC8).copy(alpha = if (isLight) 0.24f else 0.48f),
                    spotColor = Color(0xFF0A0618).copy(alpha = if (isLight) 0.18f else 0.62f)
                )
                .clip(outerShape)
                .background(glassFillBrush)
                .background(sheenBrush)
                .drawWithCache {
                    val innerBorder = Color.White.copy(alpha = if (isLight) 0.38f else 0.10f)
                    onDrawBehind {
                        // Layer 3: Tiled frosted ice-grain micro-texture
                        drawRect(brush = frostNoiseBrush)
                        // Subtle inner frost glow halo
                        drawCircle(
                            brush = Brush.radialGradient(
                                colors = listOf(
                                    Color(0xFFF4B8EE).copy(alpha = if (isLight) 0.18f else 0.11f),
                                    Color.Transparent
                                ),
                                center = Offset(size.width * 0.22f, size.height * 0.18f),
                                radius = size.maxDimension * 0.65f
                            ),
                            radius = size.maxDimension * 0.65f,
                            center = Offset(size.width * 0.22f, size.height * 0.18f)
                        )
                        drawRect(color = innerBorder, alpha = 0.25f)
                    }
                }
                .border(1.25.dp, borderBrush, outerShape)
                .padding(vertical = 8.dp, horizontal = 6.dp)
        ) {
            Column(
                modifier = Modifier
                    .heightIn(max = maxHeight)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                if (showTitle && title != null) {
                    Text(
                        text = title,
                        style = RikoTypography.Overline,
                        color = RikoTextSecondary,
                        fontWeight = FontWeight.SemiBold,
                        letterSpacing = 1.2.sp,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                    )
                }

                items.forEachIndexed { idx, entry ->
                    if (entry.isSectionHeader) {
                        Text(
                            text = entry.label.uppercase(),
                            style = RikoTypography.Caption,
                            color = RikoTextSecondary,
                            fontWeight = FontWeight.SemiBold,
                            letterSpacing = 1.sp,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                        )
                    } else {
                        SeamlessFrostedMenuRow(
                            entry = entry,
                            index = idx,
                            menuProgress = progress,
                            isLight = isLight,
                            verticalPadding = itemVerticalPadding,
                            onInvoke = {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                onDismissRequest()
                                entry.onClick()
                            }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SeamlessFrostedMenuRow(
    entry: RikoGlassMenuEntry,
    index: Int,
    menuProgress: RikoValue,
    isLight: Boolean,
    verticalPadding: Dp,
    onInvoke: () -> Unit
) {
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val pressRiko = animateRiko(if (pressed) 0.96f else 1f, speed = RikoSpeed.FAST)

    val rowShape = RoundedCornerShape(14.dp)
    val rowBg = when {
        pressed && isLight -> Color.White.copy(alpha = 0.50f)
        pressed -> Color.White.copy(alpha = 0.16f)
        entry.selected && isLight -> Color(0xFF7C3AED).copy(alpha = 0.14f)
        entry.selected -> Color(0xFF8B66F5).copy(alpha = 0.24f)
        else -> Color.Transparent
    }

    val iconTint = when {
        entry.accentTint != null -> entry.accentTint
        entry.selected -> RikoPurple
        isLight -> Color(0xFF4B377A)
        else -> Color(0xFFF0EBFF)
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .graphicsLayer {
                val p = menuProgress.value.coerceIn(0f, 1f)
                val staggerDelay = (index * 0.045f).coerceAtMost(0.28f)
                val localP = ((p - staggerDelay) / (1f - staggerDelay)).coerceIn(0f, 1f)
                val ps = pressRiko.value
                scaleX = (0.95f + 0.05f * localP) * ps
                scaleY = (0.95f + 0.05f * localP) * ps
                translationY = (1f - localP) * 8f
                alpha = localP
            }
            .clip(rowShape)
            .background(rowBg)
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                onClick = onInvoke
            )
            .padding(horizontal = 12.dp, vertical = verticalPadding),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (entry.icon != null) {
            Icon(
                imageVector = entry.icon,
                contentDescription = null,
                tint = iconTint,
                modifier = Modifier.size(20.dp)
            )
            Spacer(modifier = Modifier.width(14.dp))
        }

        Text(
            text = entry.label,
            style = RikoTypography.Body,
            color = if (entry.selected) RikoPurple else RikoTextPrimary,
            fontWeight = if (entry.selected) FontWeight.SemiBold else FontWeight.Medium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f)
        )

        if (entry.selected) {
            Spacer(modifier = Modifier.width(8.dp))
            Icon(
                imageVector = Icons.Rounded.Check,
                contentDescription = "Selected",
                tint = RikoPurple,
                modifier = Modifier.size(17.dp)
            )
        }
    }
}
