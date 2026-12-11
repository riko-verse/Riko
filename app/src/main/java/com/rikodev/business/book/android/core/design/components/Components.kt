package com.rikodev.business.book.android.core.design.components

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.rikodev.business.book.android.core.design.HisabColors
import com.rikodev.business.book.android.core.design.HisabMotion
import com.rikodev.business.book.android.core.design.HisabShapes
import com.rikodev.business.book.android.core.design.LocalReduceMotion
import com.rikodev.business.book.android.core.design.NumericStyles

/** Scale-to-0.96 press feedback; GPU-only (graphicsLayer). */
fun Modifier.pressScale(interaction: MutableInteractionSource): Modifier = composed {
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed) HisabMotion.PressScale else 1f,
        animationSpec = tween(HisabMotion.PressMs, easing = HisabMotion.StandardSnappy),
        label = "press",
    )
    graphicsLayer { scaleX = scale; scaleY = scale }
}

/** 1dp hairline card — the default container everywhere (spec §4.2). */
@Composable
fun HairlineCard(
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    contentPadding: PaddingValues = PaddingValues(16.dp),
    background: Color = HisabColors.SurfaceCard,
    content: @Composable () -> Unit,
) {
    val interaction = remember { MutableInteractionSource() }
    val base = modifier
        .then(if (onClick != null) Modifier.pressScale(interaction) else Modifier)
        .clip(HisabShapes.Card)
        .background(background)
        .border(BorderStroke(1.dp, HisabColors.BorderHairline), HisabShapes.Card)
        .then(
            if (onClick != null) Modifier.clickable(interactionSource = interaction, indication = null, onClick = onClick)
            else Modifier,
        )
    Box(base.padding(contentPadding)) { content() }
}

enum class BadgeTone { Success, Warning, Danger, Info, Neutral }

private fun toneColors(tone: BadgeTone): Pair<Color, Color> = when (tone) {
    BadgeTone.Success -> HisabColors.SuccessBg to HisabColors.SuccessContent
    BadgeTone.Warning -> HisabColors.WarningBg to HisabColors.WarningContent
    BadgeTone.Danger -> HisabColors.DangerBg to HisabColors.DangerContent
    BadgeTone.Info -> HisabColors.SkySoftTint to HisabColors.PrimaryPressed
    BadgeTone.Neutral -> HisabColors.BgCanvas to HisabColors.TextSecondary
}

/** Pill status badge; color crossfades when the tone changes (e.g. crossing low-stock). */
@Composable
fun StatusBadge(text: String, tone: BadgeTone, modifier: Modifier = Modifier, dot: Boolean = false) {
    val (bgTarget, fgTarget) = toneColors(tone)
    val bg by animateColorAsState(bgTarget, tween(HisabMotion.StandardMs), label = "badgeBg")
    val fg by animateColorAsState(fgTarget, tween(HisabMotion.StandardMs), label = "badgeFg")
    Row(
        modifier
            .clip(HisabShapes.Pill)
            .background(bg)
            .padding(horizontal = 10.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (dot) {
            Box(Modifier.size(6.dp).clip(CircleShape).background(fg))
            Spacer(Modifier.width(6.dp))
        }
        Text(text, style = androidx.compose.material3.MaterialTheme.typography.labelMedium, color = fg, maxLines = 1)
    }
}

/**
 * Odometer: each digit rolls vertically on change (180 ms). Tabular numerals keep width fixed.
 * Falls back to an instant swap when Reduce Motion is on.
 */
@Composable
fun OdometerText(text: String, style: TextStyle, modifier: Modifier = Modifier, color: Color = style.color) {
    val reduce = LocalReduceMotion.current
    Row(modifier) {
        // Key from the right so units digit stays stable when the number grows.
        text.forEachIndexed { index, ch ->
            val keyFromRight = text.length - index
            androidx.compose.runtime.key(keyFromRight) {
                if (!ch.isDigit() || reduce) {
                    Text(ch.toString(), style = style, color = color)
                } else {
                    AnimatedContent(
                        targetState = ch,
                        transitionSpec = {
                            val up = targetState > initialState
                            (slideInVertically(HisabMotion.enter(HisabMotion.RollMs)) { h -> if (up) h else -h } + fadeIn(tween(HisabMotion.RollMs)))
                                .togetherWith(slideOutVertically(HisabMotion.exit(HisabMotion.RollMs)) { h -> if (up) -h else h } + fadeOut(tween(HisabMotion.RollMs / 2)))
                        },
                        label = "odometer",
                    ) { digit -> Text(digit.toString(), style = style, color = color) }
                }
            }
        }
    }
}

/**
 * Segmented pill bar with a spring-gliding active pill (TabSpring 0.85 / 300).
 */
@Composable
fun SegmentedPillBar(
    options: List<String>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    androidx.compose.foundation.layout.BoxWithConstraints(
        modifier
            .fillMaxWidth()
            .clip(HisabShapes.Pill)
            .background(HisabColors.BgCanvas)
            .border(1.dp, HisabColors.BorderHairline, HisabShapes.Pill)
            .padding(4.dp),
    ) {
        val segment = maxWidth / options.size.coerceAtLeast(1)
        val reduce = LocalReduceMotion.current
        val offset by androidx.compose.animation.core.animateDpAsState(
            targetValue = segment * selectedIndex,
            animationSpec = if (reduce) tween(HisabMotion.ReducedMs) else HisabMotion.tabSpring(),
            label = "pill",
        )
        Box(
            Modifier
                .graphicsLayer { translationX = offset.toPx() }
                .width(segment)
                .height(36.dp)
                .clip(HisabShapes.Pill)
                .background(HisabColors.SurfaceCard)
                .border(1.dp, HisabColors.BorderHairline, HisabShapes.Pill),
        )
        Row(Modifier.fillMaxWidth()) {
            options.forEachIndexed { i, label ->
                val selected = i == selectedIndex
                Box(
                    Modifier
                        .weight(1f)
                        .height(36.dp)
                        .clip(HisabShapes.Pill)
                        .clickable { onSelect(i) },
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        label,
                        style = androidx.compose.material3.MaterialTheme.typography.labelLarge,
                        color = if (selected) HisabColors.PrimaryAction else HisabColors.TextSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

/** Tactile +/- stepper; quantity rolls vertically on change. */
@Composable
fun QtyStepper(
    valueText: String,
    onMinus: () -> Unit,
    onPlus: () -> Unit,
    modifier: Modifier = Modifier,
    minusEnabled: Boolean = true,
) {
    Row(
        modifier
            .clip(HisabShapes.Control)
            .border(1.dp, HisabColors.BorderHairline, HisabShapes.Control),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        StepperButton(Icons.Filled.Remove, "-", onMinus, minusEnabled)
        Box(Modifier.width(44.dp), contentAlignment = Alignment.Center) {
            OdometerText(valueText, NumericStyles.Medium)
        }
        StepperButton(Icons.Filled.Add, "+", onPlus, true)
    }
}

@Composable
private fun StepperButton(icon: androidx.compose.ui.graphics.vector.ImageVector, desc: String, onClick: () -> Unit, enabled: Boolean) {
    val interaction = remember { MutableInteractionSource() }
    Box(
        Modifier
            .size(36.dp)
            .pressScale(interaction)
            .clickable(interactionSource = interaction, indication = null, enabled = enabled, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, desc, tint = if (enabled) HisabColors.PrimaryAction else HisabColors.BorderHairline, modifier = Modifier.size(18.dp))
    }
}

@Composable
fun PrimaryButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    leading: (@Composable () -> Unit)? = null,
) {
    val interaction = remember { MutableInteractionSource() }
    Button(
        onClick = onClick,
        enabled = enabled,
        modifier = modifier.height(48.dp).pressScale(interaction),
        interactionSource = interaction,
        shape = HisabShapes.Control,
        colors = ButtonDefaults.buttonColors(
            containerColor = HisabColors.PrimaryAction,
            contentColor = HisabColors.SurfaceCard,
            disabledContainerColor = HisabColors.BorderHairline,
            disabledContentColor = HisabColors.TextSecondary,
        ),
        elevation = ButtonDefaults.buttonElevation(0.dp, 0.dp, 0.dp),
    ) {
        if (leading != null) { leading(); Spacer(Modifier.width(8.dp)) }
        Text(text, style = androidx.compose.material3.MaterialTheme.typography.labelLarge)
    }
}

@Composable
fun SecondaryButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true, danger: Boolean = false) {
    val interaction = remember { MutableInteractionSource() }
    OutlinedButton(
        onClick = onClick,
        enabled = enabled,
        modifier = modifier.height(48.dp).pressScale(interaction),
        interactionSource = interaction,
        shape = HisabShapes.Control,
        border = BorderStroke(1.dp, if (danger) HisabColors.DangerContent.copy(alpha = 0.4f) else HisabColors.BorderHairline),
        colors = ButtonDefaults.outlinedButtonColors(contentColor = if (danger) HisabColors.DangerContent else HisabColors.PrimaryAction),
    ) {
        Text(text, style = androidx.compose.material3.MaterialTheme.typography.labelLarge)
    }
}

/** Sparkline drawn left-to-right with a Canvas path (300 ms). */
@Composable
fun Sparkline(
    values: List<Long>,
    modifier: Modifier = Modifier,
    color: Color = HisabColors.SuccessContent,
    strokeWidth: Dp = 2.dp,
) {
    val reduce = LocalReduceMotion.current
    val progress = remember(values) { androidx.compose.animation.core.Animatable(if (reduce) 1f else 0f) }
    androidx.compose.runtime.LaunchedEffect(values) {
        if (!reduce) progress.animateTo(1f, tween(300, easing = HisabMotion.StandardSnappy))
    }
    Canvas(modifier) {
        if (values.size < 2) return@Canvas
        val max = values.max().toFloat()
        val min = values.min().toFloat()
        val range = (max - min).takeIf { it > 0f } ?: 1f
        val stepX = size.width / (values.size - 1)
        val path = Path()
        values.forEachIndexed { i, v ->
            val x = i * stepX
            val y = size.height - ((v - min) / range) * size.height
            if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
        }
        clipRect(right = size.width * progress.value) {
            drawPath(path, color, style = Stroke(strokeWidth.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
        }
        if (progress.value >= 1f) {
            val lastY = size.height - ((values.last() - min) / range) * size.height
            drawCircle(color, radius = strokeWidth.toPx() * 1.6f, center = Offset(size.width, lastY))
        }
    }
}

@Composable
fun SectionTitle(text: String, modifier: Modifier = Modifier, trailing: (@Composable () -> Unit)? = null) {
    Row(modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(text, style = androidx.compose.material3.MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
        trailing?.invoke()
    }
}

@Composable
fun EmptyState(text: String, modifier: Modifier = Modifier) {
    Column(modifier.fillMaxWidth().padding(32.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
        Text(text, style = androidx.compose.material3.MaterialTheme.typography.bodyMedium, color = HisabColors.TextSecondary)
    }
}

@Composable
fun HairlineDivider(modifier: Modifier = Modifier) {
    Surface(modifier.fillMaxWidth().height(1.dp), color = HisabColors.BorderHairline) {}
}
