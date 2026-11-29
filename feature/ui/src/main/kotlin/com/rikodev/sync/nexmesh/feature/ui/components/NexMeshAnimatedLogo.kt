package com.rikodev.sync.nexmesh.feature.ui.components

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.StartOffset
import androidx.compose.animation.core.StartOffsetType
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * Lightweight vector-based NexMesh Animated Loading Icon.
 *
 * Faithful to the new NexMesh puzzle-server icon:
 * - Left stack: 4 horizontal rounded server layers (cyan -> sky blue -> indigo -> violet)
 *   with circular status dots. ONLY these 4 layers animate in a staggered Lottie-style
 *   processing cycle (gentle horizontal slide + soft pulse, zero jitter/particles/distortion).
 * - Right structure: purple-blue puzzle/connector arch stays completely static.
 */
@Composable
fun NexMeshAnimatedLogo(
    modifier: Modifier = Modifier,
    size: Dp = 44.dp,
    animate: Boolean = true
) {
    val transition = rememberInfiniteTransition(label = "nexmesh_server_stack")

    val layerPhases = List(4) { index ->
        if (!animate) {
            0f
        } else {
            val phase by transition.animateFloat(
                initialValue = 0f,
                targetValue = 1f,
                animationSpec = infiniteRepeatable(
                    animation = tween(durationMillis = 680, easing = FastOutSlowInEasing),
                    repeatMode = RepeatMode.Reverse,
                    initialStartOffset = StartOffset(
                        offsetMillis = index * 145,
                        offsetType = StartOffsetType.FastForward
                    )
                ),
                label = "server_layer_$index"
            )
            phase
        }
    }

    Canvas(modifier = modifier.size(size)) {
        val w = this.size.width
        val h = this.size.height
        val pad = w * 0.08f
        val contentW = w - pad * 2f
        val contentH = h - pad * 2f

        val barLeft = pad
        val barWidth = contentW * 0.43f
        val gapY = contentH * 0.045f
        val barHeight = (contentH - gapY * 3f) / 4f
        val cornerR = barHeight * 0.24f

        val layerGradients = listOf(
            listOf(Color(0xFF33B8E8), Color(0xFF28E0CE)), // Layer 0: Cyan-Teal
            listOf(Color(0xFF3C7AE8), Color(0xFF2997F5)), // Layer 1: Azure Blue
            listOf(Color(0xFF4254C9), Color(0xFF6B5CF0)), // Layer 2: Indigo-Periwinkle
            listOf(Color(0xFF563BB3), Color(0xFF9F35E8))  // Layer 3: Deep Violet
        )

        val dotColors = listOf(
            Color(0xFF9AF3F0),
            Color(0xFF9DC9FF),
            Color(0xFFB3B7FF),
            Color(0xFFC8A1FF)
        )

        // 1. Draw the 4 staggered animated horizontal server layers (left side)
        for (i in 0 until 4) {
            val phase = layerPhases[i]
            // Subtle horizontal slide (+2.6% width) + tiny vertical lift + gentle brightness pulse
            val dx = if (animate) phase * (contentW * 0.032f) else 0f
            val dy = if (animate) -phase * (contentH * 0.008f) else 0f
            val alpha = if (animate) 0.80f + 0.20f * phase else 1f

            val topY = pad + i * (barHeight + gapY) + dy
            val x = barLeft + dx

            drawRoundRect(
                brush = Brush.horizontalGradient(
                    colors = layerGradients[i],
                    startX = x,
                    endX = x + barWidth
                ),
                topLeft = Offset(x, topY),
                size = Size(barWidth, barHeight),
                cornerRadius = CornerRadius(cornerR, cornerR),
                alpha = alpha
            )

            // Connector tab extending slightly into the puzzle notch on rows 0 and 2
            if (i == 0 || i == 2) {
                val tabW = contentW * 0.11f
                val tabH = barHeight * 0.44f
                val tabY = topY + barHeight * 0.56f
                drawRoundRect(
                    brush = Brush.horizontalGradient(
                        colors = layerGradients[i],
                        startX = x + barWidth - cornerR,
                        endX = x + barWidth + tabW
                    ),
                    topLeft = Offset(x + barWidth - cornerR * 0.6f, tabY),
                    size = Size(tabW + cornerR * 0.6f, tabH),
                    cornerRadius = CornerRadius(tabH * 0.48f, tabH * 0.48f),
                    alpha = alpha
                )
            }

            // Left circular server LED indicator dot
            val dotRadius = barHeight * 0.19f
            drawCircle(
                color = dotColors[i],
                radius = dotRadius,
                center = Offset(x + barWidth * 0.17f, topY + barHeight * 0.5f),
                alpha = if (animate) 0.72f + 0.28f * phase else 0.92f
            )
        }

        // 2. Draw the STATIC right purple-blue puzzle/connector structure
        val rightX = pad + contentW * 0.465f
        val rightW = contentW * 0.535f
        val rightTop = pad
        val rightBottom = pad + contentH
        val rightEnd = rightX + rightW
        val outerR = rightW * 0.30f
        val legW = rightW * 0.38f
        val archTop = rightBottom - contentH * 0.36f
        val archMidX = rightX + rightW * 0.54f
        val archHalfGap = rightW * 0.13f

        val connectorPath = Path().apply {
            moveTo(rightX + outerR * 0.22f, rightTop)
            lineTo(rightEnd - outerR, rightTop)
            quadraticTo(rightEnd, rightTop, rightEnd, rightTop + outerR)
            lineTo(rightEnd, rightBottom - outerR * 0.30f)
            quadraticTo(rightEnd, rightBottom, rightEnd - outerR * 0.30f, rightBottom)
            lineTo(archMidX + archHalfGap + outerR * 0.2f, rightBottom)
            quadraticTo(archMidX + archHalfGap, rightBottom, archMidX + archHalfGap, rightBottom - outerR * 0.35f)
            lineTo(archMidX + archHalfGap, archTop + archHalfGap)
            cubicTo(
                archMidX + archHalfGap, archTop - archHalfGap * 0.4f,
                archMidX - archHalfGap, archTop - archHalfGap * 0.4f,
                archMidX - archHalfGap, archTop + archHalfGap
            )
            lineTo(archMidX - archHalfGap, rightBottom - outerR * 0.35f)
            quadraticTo(archMidX - archHalfGap, rightBottom, archMidX - archHalfGap - outerR * 0.2f, rightBottom)
            lineTo(rightX + outerR * 0.22f, rightBottom)
            quadraticTo(rightX, rightBottom, rightX, rightBottom - outerR * 0.22f)
            // Lower puzzle socket indentation
            lineTo(rightX, pad + contentH * 0.79f)
            cubicTo(
                rightX + rightW * 0.24f, pad + contentH * 0.79f,
                rightX + rightW * 0.24f, pad + contentH * 0.61f,
                rightX, pad + contentH * 0.61f
            )
            // Upper puzzle socket indentation
            lineTo(rightX, pad + contentH * 0.33f)
            cubicTo(
                rightX + rightW * 0.24f, pad + contentH * 0.33f,
                rightX + rightW * 0.24f, pad + contentH * 0.14f,
                rightX, pad + contentH * 0.14f
            )
            lineTo(rightX, rightTop + outerR * 0.22f)
            quadraticTo(rightX, rightTop, rightX + outerR * 0.22f, rightTop)
            close()
        }

        drawPath(
            path = connectorPath,
            brush = Brush.linearGradient(
                colors = listOf(
                    Color(0xFF4A62F0),
                    Color(0xFF6B3EE8),
                    Color(0xFFB325D8),
                    Color(0xFF2B2CB8)
                ),
                start = Offset(rightX, rightTop),
                end = Offset(rightEnd, rightBottom)
            )
        )

        // Subtle geometric sheen facet on the right connector (static, matching icon art)
        val sheenPath = Path().apply {
            moveTo(rightX + legW * 1.05f, rightTop)
            lineTo(rightEnd - outerR, rightTop)
            quadraticTo(rightEnd, rightTop, rightEnd, rightTop + outerR)
            lineTo(rightX + legW * 1.05f, rightTop + contentH * 0.44f)
            close()
        }
        drawPath(
            path = sheenPath,
            brush = Brush.linearGradient(
                colors = listOf(Color(0x2AFFFFFF), Color(0x00FFFFFF)),
                start = Offset(rightX + legW, rightTop),
                end = Offset(rightEnd, rightTop + contentH * 0.42f)
            )
        )
    }
}
