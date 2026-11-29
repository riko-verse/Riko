package com.rikodev.sync.nexmesh.feature.ui.theme

import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * Refined Frosted Liquid Glass Surface Modifier matching 1000395705.jpg & 1000395729.jpg:
 * - Soft ambient depth shadow
 * - Translucent frosted multi-stop gradient body
 * - Subtle lavender-blue inner ambient refraction glow in bottom-right corner
 * - Luminous top-edge specular sheen & crisp 1.15dp outer glass rim
 */
fun Modifier.liquidGlassSurface(
    shape: Shape,
    topColor: Color = NexMeshColors.GlassSurface,
    bottomColor: Color = NexMeshColors.GlassSurfaceSoft,
    rimTop: Color = NexMeshColors.GlassSpecularTop,
    rimBottom: Color = NexMeshColors.GlassBorderCool,
    shadowColor: Color = Color(0x1C3B4B75),
    elevation: Dp = 8.dp
): Modifier = this
    .shadow(
        elevation = elevation,
        shape = shape,
        ambientColor = shadowColor,
        spotColor = shadowColor,
        clip = false
    )
    .clip(shape)
    .drawWithContent {
        // 1. Frosted translucent body
        drawRect(
            brush = Brush.verticalGradient(
                colors = listOf(topColor, bottomColor)
            )
        )
        // 2. Soft purple-blue glass ambient wash (matching reference glass card 1000395705.jpg)
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(Color(0x1E8F7BFF), Color(0x008F7BFF)),
                center = Offset(size.width * 0.90f, size.height * 0.92f),
                radius = size.maxDimension * 0.65f
            ),
            radius = size.maxDimension * 0.65f,
            center = Offset(size.width * 0.90f, size.height * 0.92f)
        )
        // 3. Top specular reflection band
        drawRect(
            brush = Brush.verticalGradient(
                colors = listOf(
                    rimTop.copy(alpha = 0.42f),
                    Color.Transparent
                ),
                startY = 0f,
                endY = size.height * 0.30f
            ),
            size = Size(size.width, size.height * 0.30f)
        )
        drawContent()
        // 4. Crisp specular glass border
        val strokePx = 1.25.dp.toPx()
        val cornerPx = (size.minDimension * 0.16f).coerceIn(10.dp.toPx(), 26.dp.toPx())
        drawRoundRect(
            brush = Brush.linearGradient(
                colors = listOf(rimTop, rimBottom, rimTop.copy(alpha = 0.48f)),
                start = Offset(0f, 0f),
                end = Offset(size.width, size.height)
            ),
            topLeft = Offset(strokePx / 2f, strokePx / 2f),
            size = Size(size.width - strokePx, size.height - strokePx),
            cornerRadius = CornerRadius(cornerPx, cornerPx),
            style = Stroke(width = strokePx)
        )
    }
