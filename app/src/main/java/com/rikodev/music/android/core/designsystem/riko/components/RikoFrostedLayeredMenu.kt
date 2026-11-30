package com.rikodev.music.android.core.designsystem.riko.components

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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupProperties
import com.rikodev.motion.RikoSpeed
import com.rikodev.motion.animateRiko
import com.rikodev.motion.rememberRikoValue
import com.rikodev.music.android.core.designsystem.riko.theme.RikoPurple
import com.rikodev.music.android.core.designsystem.riko.theme.RikoTextPrimary
import com.rikodev.music.android.core.designsystem.riko.theme.RikoTextSecondary
import com.rikodev.music.android.core.designsystem.riko.theme.RikoTypography
import com.rikodev.music.android.core.designsystem.theme.LocalIsLightTheme

data class RikoGlassMenuEntry(
    val label: String,
    val icon: ImageVector? = null,
    val selected: Boolean = false,
    val accentTint: Color? = null,
    val isSectionHeader: Boolean = false,
    val onClick: () -> Unit = {}
)

/**
 * Universal Frosted Glassmorphism Layered Menu powered by Riko Motion Engine (`com.rikodev.motion`).
 *  - Smooth critically-damped open AND close animation (Popup stays alive until close settles).
 *  - Zero per-frame recomposition: all scale, translation, alpha, and stagger run inside `graphicsLayer`.
 *  - Adaptive Dark & Light frosted glass layers with inner translucent card rows.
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
    minWidth: Dp = 224.dp,
    maxWidth: Dp = 264.dp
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
    val outerShape = RoundedCornerShape(24.dp)

    val outerBgBrush = remember(isLight) {
        if (isLight) {
            Brush.verticalGradient(
                0f to Color.White.copy(alpha = 0.90f),
                1f to Color(0xFFEDE8FC).copy(alpha = 0.84f)
            )
        } else {
            Brush.verticalGradient(
                0f to Color(0xFF1E153F).copy(alpha = 0.88f),
                1f to Color(0xFF120C27).copy(alpha = 0.84f)
            )
        }
    }
    val sheenBrush = remember(isLight) {
        Brush.linearGradient(
            0.0f to Color.White.copy(alpha = if (isLight) 0.45f else 0.16f),
            0.45f to Color.White.copy(alpha = 0.03f),
            1.0f to Color.White.copy(alpha = if (isLight) 0.18f else 0.07f)
        )
    }
    val borderBrush = remember(isLight) {
        if (isLight) {
            Brush.verticalGradient(
                0f to Color(0xFF7C58E8).copy(alpha = 0.36f),
                1f to Color(0xFF7C58E8).copy(alpha = 0.14f)
            )
        } else {
            Brush.verticalGradient(
                0f to Color(0xFFE7DEFF).copy(alpha = 0.46f),
                1f to Color(0xFF8B66F5).copy(alpha = 0.16f)
            )
        }
    }

    Popup(
        alignment = alignment,
        offset = offset,
        onDismissRequest = onDismissRequest,
        properties = PopupProperties(focusable = true)
    ) {
        Box(
            modifier = Modifier
                .padding(8.dp)
                .graphicsLayer {
                    val p = progress.value.coerceIn(0f, 1f)
                    val s = 0.84f + 0.16f * p
                    scaleX = s
                    scaleY = s
                    translationY = (1f - p) * (-14f)
                    alpha = (p * 1.45f).coerceIn(0f, 1f)
                    transformOrigin = origin
                    compositingStrategy = CompositingStrategy.ModulateAlpha
                }
                .width(minWidth.coerceAtMost(maxWidth))
                .shadow(
                    elevation = 20.dp,
                    shape = outerShape,
                    ambientColor = Color(0xFF4E2BBE).copy(alpha = if (isLight) 0.22f else 0.48f),
                    spotColor = Color(0xFF0A0618).copy(alpha = if (isLight) 0.18f else 0.65f)
                )
                .clip(outerShape)
                .background(outerBgBrush)
                .background(sheenBrush)
                .border(1.15.dp, borderBrush, outerShape)
                .padding(10.dp)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 380.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                if (title != null) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 6.dp, vertical = 2.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = title,
                            style = RikoTypography.Overline,
                            color = RikoTextSecondary,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = 1.2.sp
                        )
                        Box(
                            modifier = Modifier
                                .size(6.dp)
                                .clip(CircleShape)
                                .background(RikoPurple)
                        )
                    }
                }

                items.forEachIndexed { idx, entry ->
                    if (entry.isSectionHeader) {
                        Text(
                            text = entry.label.uppercase(),
                            style = RikoTypography.Caption,
                            color = RikoTextSecondary,
                            fontWeight = FontWeight.SemiBold,
                            letterSpacing = 1.sp,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                        )
                    } else {
                        FrostedLayeredMenuRow(
                            entry = entry,
                            index = idx,
                            menuProgress = progress,
                            isLight = isLight,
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
private fun FrostedLayeredMenuRow(
    entry: RikoGlassMenuEntry,
    index: Int,
    menuProgress: com.rikodev.motion.RikoValue,
    isLight: Boolean,
    onInvoke: () -> Unit
) {
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val pressRiko = animateRiko(if (pressed) 0.95f else 1f, speed = RikoSpeed.FAST)

    val rowShape = RoundedCornerShape(14.dp)
    val rowBg = when {
        entry.selected && isLight -> Color(0xFF7C3AED).copy(alpha = 0.14f)
        entry.selected -> Color(0xFF8B66F5).copy(alpha = 0.24f)
        isLight -> Color(0xFF7C3AED).copy(alpha = 0.055f)
        else -> Color.White.copy(alpha = 0.075f)
    }
    val rowBorder = when {
        entry.selected -> RikoPurple.copy(alpha = 0.55f)
        isLight -> Color(0xFF7C58E8).copy(alpha = 0.14f)
        else -> Color.White.copy(alpha = 0.12f)
    }
    val iconColor = entry.accentTint ?: if (entry.selected) RikoPurple else RikoTextPrimary

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .graphicsLayer {
                val p = menuProgress.value.coerceIn(0f, 1f)
                val staggerDelay = (index * 0.055f).coerceAtMost(0.32f)
                val localP = ((p - staggerDelay) / (1f - staggerDelay)).coerceIn(0f, 1f)
                val ps = pressRiko.value
                scaleX = (0.94f + 0.06f * localP) * ps
                scaleY = (0.94f + 0.06f * localP) * ps
                translationY = (1f - localP) * 10f
                alpha = localP
            }
            .clip(rowShape)
            .background(rowBg)
            .border(0.85.dp, rowBorder, rowShape)
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                onClick = onInvoke
            )
            .padding(horizontal = 10.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (entry.icon != null) {
            Box(
                modifier = Modifier
                    .size(30.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(
                        (entry.accentTint ?: RikoPurple).copy(alpha = if (isLight) 0.12f else 0.18f)
                    ),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = entry.icon,
                    contentDescription = null,
                    tint = iconColor,
                    modifier = Modifier.size(17.dp)
                )
            }
            Spacer(modifier = Modifier.width(10.dp))
        }

        Text(
            text = entry.label,
            style = RikoTypography.Label,
            color = if (entry.selected) RikoPurple else RikoTextPrimary,
            fontWeight = if (entry.selected) FontWeight.SemiBold else FontWeight.Medium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f)
        )

        if (entry.selected) {
            Spacer(modifier = Modifier.width(6.dp))
            Icon(
                imageVector = Icons.Rounded.Check,
                contentDescription = "Selected",
                tint = RikoPurple,
                modifier = Modifier.size(16.dp)
            )
        }
    }
}
