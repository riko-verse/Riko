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
import com.rikodev.motion.RikoValue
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
 * Seamless Ultra-Translucent Frosted Glass Menu (v16 — Exact Reference Match).
 *  - Powered by Riko Motion Engine (`com.rikodev.motion`) for butter-smooth open & close
 *    with zero per-frame recompositions (`graphicsLayer` only).
 *  - Single seamless translucent frosted-glass sheet (no heavy boxed rows), luminous 1.2dp rim,
 *    clean crisp icons + high-contrast text, and full Dark/Light adaptive translucency.
 *  - Fully editable sizing (`minWidth`, `maxWidth`, `maxHeight`, `cornerRadius`, `itemVerticalPadding`)
 *    and automatic wrap-content height so 3-item menus stay compact and 7-item menus stay sleek.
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

    // Ultra-translucent seamless frosted glass fill (lets artwork & silk softly glow through)
    val glassFillBrush = remember(isLight) {
        if (isLight) {
            Brush.verticalGradient(
                0.0f to Color(0xFFFCFAFF).copy(alpha = 0.62f),
                0.55f to Color(0xFFF6F2FF).copy(alpha = 0.54f),
                1.0f to Color(0xFFEDE6FF).copy(alpha = 0.50f)
            )
        } else {
            Brush.verticalGradient(
                0.0f to Color(0xFF1D143D).copy(alpha = 0.66f),
                0.55f to Color(0xFF140D2C).copy(alpha = 0.60f),
                1.0f to Color(0xFF0E0922).copy(alpha = 0.58f)
            )
        }
    }

    // Diagonal optical glass light-sheen
    val sheenBrush = remember(isLight) {
        Brush.linearGradient(
            0.0f to Color.White.copy(alpha = if (isLight) 0.42f else 0.14f),
            0.45f to Color.White.copy(alpha = if (isLight) 0.08f else 0.03f),
            1.0f to Color.White.copy(alpha = if (isLight) 0.22f else 0.06f)
        )
    }

    // Luminous top-bright specular glass border
    val borderBrush = remember(isLight) {
        if (isLight) {
            Brush.verticalGradient(
                0.0f to Color.White.copy(alpha = 0.85f),
                0.6f to Color.White.copy(alpha = 0.45f),
                1.0f to Color(0xFF9B86E8).copy(alpha = 0.24f)
            )
        } else {
            Brush.verticalGradient(
                0.0f to Color(0xFFE7DEFF).copy(alpha = 0.44f),
                0.6f to Color(0xFFB8A6F5).copy(alpha = 0.22f),
                1.0f to Color(0xFF7C58E8).copy(alpha = 0.14f)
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
                    elevation = 18.dp,
                    shape = outerShape,
                    ambientColor = Color(0xFF5B3EC8).copy(alpha = if (isLight) 0.20f else 0.44f),
                    spotColor = Color(0xFF0A0618).copy(alpha = if (isLight) 0.16f else 0.58f)
                )
                .clip(outerShape)
                .background(glassFillBrush)
                .background(sheenBrush)
                .border(1.2.dp, borderBrush, outerShape)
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
        pressed && isLight -> Color.White.copy(alpha = 0.42f)
        pressed -> Color.White.copy(alpha = 0.14f)
        entry.selected && isLight -> Color(0xFF7C3AED).copy(alpha = 0.12f)
        entry.selected -> Color(0xFF8B66F5).copy(alpha = 0.22f)
        else -> Color.Transparent
    }

    val iconTint = when {
        entry.accentTint != null -> entry.accentTint
        entry.selected -> RikoPurple
        isLight -> Color(0xFF5B488A)
        else -> Color(0xFFEDE8FF)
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
