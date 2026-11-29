package com.rikodev.sync.nexmesh.feature.ui.components

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * Complete 16-icon Native Jetpack Compose Glassmorphism Icon Pack,
 * faithfully ported from Radoan's glass-icon-set.html:
 * - Exact 8 color families (back solid gradient + frosted glass front gradient)
 * - Dual-layer overlapping frosted refraction + milky sheen + white specular rim
 * - Crisp white interior symbol glyphs
 * - Damped spring press/release physics when interactive
 */
enum class GlassIconType {
    HOME,
    SETTINGS,
    SHARE,
    CLOUD,
    FILE,
    SERVER,
    DEVICES,
    SHIELD,
    LINK,
    QR,
    FILE_CODE,
    FOLDER,
    IMAGE,
    VIDEO,
    WARNING,
    SUCCESS
}

private data class GlassIconPalette(
    val backStart: Color,
    val backEnd: Color,
    val glassTop: Color,
    val glassBottom: Color
)

private val IconPalettes = mapOf(
    "orange" to GlassIconPalette(Color(0xFFFFAA16), Color(0xFFF26100), Color(0xFFFFE3CC), Color(0xFFFFA766)),
    "purple" to GlassIconPalette(Color(0xFF9448D8), Color(0xFF4B148F), Color(0xFFE7DAFF), Color(0xFFB495EE)),
    "coral" to GlassIconPalette(Color(0xFFFF6748), Color(0xFFE5203A), Color(0xFFFFDCD8), Color(0xFFFF8F88)),
    "cobalt" to GlassIconPalette(Color(0xFF3457F2), Color(0xFF0A1CB0), Color(0xFFD5E2FF), Color(0xFF86A5F6)),
    "green" to GlassIconPalette(Color(0xFF7DCB1E), Color(0xFF2B8610), Color(0xFFD3FADD), Color(0xFF74DC91)),
    "emerald" to GlassIconPalette(Color(0xFF18BD70), Color(0xFF057343), Color(0xFFD0F8E4), Color(0xFF67D9A4)),
    "yellow" to GlassIconPalette(Color(0xFFFFCF00), Color(0xFFEF9F00), Color(0xFFFFF1B4), Color(0xFFFFCB2E)),
    "amber" to GlassIconPalette(Color(0xFFFFB000), Color(0xFFEA6C00), Color(0xFFFFE9BA), Color(0xFFFFB321))
)

@Composable
fun GlassIcon(
    type: GlassIconType,
    modifier: Modifier = Modifier,
    size: Dp = 28.dp,
    active: Boolean = true,
    onClick: (() -> Unit)? = null
) {
    var pressed by remember { mutableStateOf(false) }
    val pressProgress by animateFloatAsState(
        targetValue = if (pressed) 1f else 0f,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioMediumBouncy,
            stiffness = Spring.StiffnessMedium
        ),
        label = "glass_icon_spring"
    )

    val interactiveModifier = if (onClick != null) {
        modifier.pointerInput(onClick) {
            detectTapGestures(
                onPress = {
                    pressed = true
                    tryAwaitRelease()
                    pressed = false
                },
                onTap = { onClick() }
            )
        }
    } else {
        modifier
    }

    Canvas(modifier = interactiveModifier.size(size)) {
        val s = this.size.minDimension / 100f
        val alpha = if (active) 1f else 0.72f
        val liftY = -4.2f * pressProgress * s
        val tiltDeg = 3.2f * pressProgress

        translate(top = liftY) {
            rotate(degrees = tiltDeg) {
                when (type) {
                    GlassIconType.HOME -> drawHomeIcon(s, pressProgress, alpha)
                    GlassIconType.SETTINGS -> drawSettingsIcon(s, pressProgress, alpha)
                    GlassIconType.SHARE -> drawShareIcon(s, pressProgress, alpha)
                    GlassIconType.CLOUD -> drawCloudIcon(s, pressProgress, alpha)
                    GlassIconType.FILE -> drawFileIcon(s, pressProgress, alpha)
                    GlassIconType.SERVER -> drawServerIcon(s, pressProgress, alpha)
                    GlassIconType.DEVICES -> drawDevicesIcon(s, pressProgress, alpha)
                    GlassIconType.SHIELD -> drawShieldIcon(s, pressProgress, alpha)
                    GlassIconType.LINK -> drawLinkIcon(s, pressProgress, alpha)
                    GlassIconType.QR -> drawQrIcon(s, pressProgress, alpha)
                    GlassIconType.FILE_CODE -> drawFileCodeIcon(s, pressProgress, alpha)
                    GlassIconType.FOLDER -> drawFolderIcon(s, pressProgress, alpha)
                    GlassIconType.IMAGE -> drawImageIcon(s, pressProgress, alpha)
                    GlassIconType.VIDEO -> drawVideoIcon(s, pressProgress, alpha)
                    GlassIconType.WARNING -> drawWarningIcon(s, pressProgress, alpha)
                    GlassIconType.SUCCESS -> drawSuccessIcon(s, pressProgress, alpha)
                }
            }
        }
    }
}

private fun DrawScope.drawFrostedSingle(
    path: Path,
    palette: GlassIconPalette,
    glowCenter: Offset,
    glowRadius: Float,
    s: Float,
    p: Float,
    alpha: Float
) {
    clipPath(path) {
        drawRect(
            brush = Brush.linearGradient(
                colors = listOf(palette.glassTop, palette.glassBottom),
                start = Offset(20f * s, 16f * s),
                end = Offset(78f * s, 86f * s)
            ),
            alpha = alpha
        )
        // Inner soft glow drifting slightly on press
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(palette.backStart.copy(alpha = 0.88f * alpha), palette.backEnd.copy(alpha = 0f)),
                center = Offset(glowCenter.x - 4f * p * s, glowCenter.y + 3f * p * s),
                radius = glowRadius * 1.45f
            ),
            radius = glowRadius * 1.45f,
            center = Offset(glowCenter.x - 4f * p * s, glowCenter.y + 3f * p * s)
        )
        // Milky frosted glass highlight
        drawRect(
            brush = Brush.linearGradient(
                colors = listOf(Color(0x78FFFFFF), Color(0x1CFFFFFF), Color(0x12FFFFFF)),
                start = Offset(12f * s, 12f * s),
                end = Offset(86f * s, 86f * s)
            ),
            alpha = alpha
        )
    }
    // Crisp specular glass rim
    drawPath(
        path = path,
        brush = Brush.linearGradient(
            colors = listOf(Color(0xF0FFFFFF), Color(0x55FFFFFF), Color(0xAAFFFFFF)),
            start = Offset(12f * s, 12f * s),
            end = Offset(88f * s, 88f * s)
        ),
        style = Stroke(width = 2.2f * s),
        alpha = alpha
    )
}

private fun DrawScope.drawFrostedDual(
    backPath: Path,
    frontPath: Path,
    palette: GlassIconPalette,
    push: Offset,
    s: Float,
    p: Float,
    alpha: Float
) {
    // 1. Solid saturated back accent layer
    translate(left = push.x * p * s, top = push.y * p * s) {
        drawPath(
            path = backPath,
            brush = Brush.linearGradient(
                colors = listOf(palette.backStart, palette.backEnd),
                start = Offset(20f * s, 12f * s),
                end = Offset(86f * s, 84f * s)
            ),
            alpha = alpha
        )
    }

    // 2. Frosted translucent front glass layer with inner refraction
    translate(left = -push.x * 0.35f * p * s, top = -push.y * 0.35f * p * s) {
        clipPath(frontPath) {
            drawRect(
                brush = Brush.linearGradient(
                    colors = listOf(palette.glassTop, palette.glassBottom),
                    start = Offset(22f * s, 20f * s),
                    end = Offset(68f * s, 88f * s)
                ),
                alpha = 0.90f * alpha
            )
            // Soft refracted bleed of the back layer inside the frosted glass
            translate(left = push.x * 1.35f * p * s, top = push.y * 1.35f * p * s) {
                drawPath(
                    path = backPath,
                    brush = Brush.linearGradient(
                        colors = listOf(palette.backStart.copy(alpha = 0.42f * alpha), palette.backEnd.copy(alpha = 0.28f * alpha)),
                        start = Offset(20f * s, 14f * s),
                        end = Offset(82f * s, 82f * s)
                    )
                )
            }
            // Milky glass wash
            drawRect(
                brush = Brush.linearGradient(
                    colors = listOf(Color(0x74FFFFFF), Color(0x28FFFFFF), Color(0x10FFFFFF)),
                    start = Offset(14f * s, 18f * s),
                    end = Offset(78f * s, 86f * s)
                ),
                alpha = alpha
            )
        }
        // Luminous glass rim
        drawPath(
            path = frontPath,
            color = Color(0xE8FFFFFF),
            style = Stroke(width = 2.0f * s),
            alpha = alpha
        )
    }
}

private fun roundRectPath(x: Float, y: Float, w: Float, h: Float, r: Float, s: Float): Path = Path().apply {
    addRoundRect(RoundRect(x * s, y * s, (x + w) * s, (y + h) * s, CornerRadius(r * s, r * s)))
}

private fun docPath(x: Float, y: Float, s: Float): Path = Path().apply {
    val r = 7f * s
    moveTo(x * s + r, y * s)
    lineTo((x + 33f) * s, y * s)
    lineTo((x + 51f) * s, (y + 18f) * s)
    lineTo((x + 51f) * s, (y + 62f) * s - r)
    quadraticTo((x + 51f) * s, (y + 62f) * s, (x + 51f) * s - r, (y + 62f) * s)
    lineTo(x * s + r, (y + 62f) * s)
    quadraticTo(x * s, (y + 62f) * s, x * s, (y + 62f) * s - r)
    lineTo(x * s, y * s + r)
    quadraticTo(x * s, y * s, x * s + r, y * s)
    close()
}

private fun DrawScope.drawHomeIcon(s: Float, p: Float, alpha: Float) {
    val pal = IconPalettes.getValue("orange")
    val house = Path().apply {
        moveTo(50f * s, 17f * s)
        lineTo(83f * s, 45f * s)
        lineTo(83f * s, 82f * s)
        quadraticTo(83f * s, 87f * s, 77f * s, 87f * s)
        lineTo(23f * s, 87f * s)
        quadraticTo(17f * s, 87f * s, 17f * s, 82f * s)
        lineTo(17f * s, 45f * s)
        close()
    }
    drawFrostedSingle(house, pal, Offset(62f * s, 42f * s), 26f * s, s, p, alpha)
    drawRoundRect(
        color = Color.White,
        topLeft = Offset(42f * s, 58f * s),
        size = Size(16f * s, 23f * s),
        cornerRadius = CornerRadius(8f * s, 8f * s),
        alpha = alpha
    )
}

private fun gearPath(cx: Float, cy: Float, outer: Float, inner: Float, teeth: Int, turnDeg: Float, s: Float): Path {
    val path = Path()
    val step = 360f / teeth
    for (i in 0 until teeth) {
        val offsets = listOf(-0.34f to inner, -0.18f to outer, 0.18f to outer, 0.34f to inner)
        offsets.forEachIndexed { idx, (off, rad) ->
            val a = ((turnDeg + (i + off) * step - 90f) * PI / 180.0)
            val px = (cx + rad * cos(a).toFloat()) * s
            val py = (cy + rad * sin(a).toFloat()) * s
            if (i == 0 && idx == 0) path.moveTo(px, py) else path.lineTo(px, py)
        }
    }
    path.close()
    return path
}

private fun DrawScope.drawSettingsIcon(s: Float, p: Float, alpha: Float) {
    val pal = IconPalettes.getValue("purple")
    val back = gearPath(60f, 44f, 30f, 23.5f, 8, 12f, s)
    val front = gearPath(44f, 55f, 31f, 24.5f, 8, 0f, s)
    drawFrostedDual(back, front, pal, Offset(3.5f, -2.5f), s, p, alpha)
    drawCircle(Color.White, radius = 10f * s, center = Offset(44f * s, 55f * s), alpha = alpha)
}

private fun DrawScope.drawShareIcon(s: Float, p: Float, alpha: Float) {
    val pal = IconPalettes.getValue("coral")
    val circle = Path().apply { addOval(Rect(18f * s, 20f * s, 82f * s, 84f * s)) }
    drawFrostedSingle(circle, pal, Offset(62f * s, 42f * s), 25f * s, s, p, alpha)
    drawLine(Color.White, Offset(38f * s, 52f * s), Offset(59f * s, 40f * s), strokeWidth = 4.4f * s, cap = StrokeCap.Round, alpha = alpha)
    drawLine(Color.White, Offset(38f * s, 52f * s), Offset(59f * s, 64f * s), strokeWidth = 4.4f * s, cap = StrokeCap.Round, alpha = alpha)
    drawCircle(Color.White, 6.8f * s, Offset(37f * s, 52f * s), alpha = alpha)
    drawCircle(Color.White, 6.8f * s, Offset(60f * s, 39.5f * s), alpha = alpha)
    drawCircle(Color.White, 6.8f * s, Offset(60f * s, 64.5f * s), alpha = alpha)
}

private fun cloudPath(ox: Float, oy: Float, scale: Float, s: Float): Path = Path().apply {
    fun x(v: Float) = (ox + v * scale) * s
    fun y(v: Float) = (oy + v * scale) * s
    moveTo(x(22f), y(76f))
    cubicTo(x(11f), y(76f), x(4f), y(68f), x(4f), y(58f))
    cubicTo(x(4f), y(49f), x(11f), y(42f), x(20f), y(41f))
    cubicTo(x(23f), y(28f), x(34f), y(20f), x(47f), y(20f))
    cubicTo(x(59f), y(20f), x(69f), y(27f), x(72f), y(38f))
    cubicTo(x(82f), y(39f), x(89f), y(47f), x(89f), y(57f))
    cubicTo(x(89f), y(68f), x(80f), y(76f), x(69f), y(76f))
    close()
}

private fun DrawScope.drawCloudIcon(s: Float, p: Float, alpha: Float) {
    val pal = IconPalettes.getValue("cobalt")
    val back = cloudPath(26f, 2f, 0.78f, s)
    val front = cloudPath(5f, 10f, 0.88f, s)
    drawFrostedDual(back, front, pal, Offset(3.5f, -3.5f), s, p, alpha)
    val arrow = Path().apply {
        moveTo(46f * s, 69f * s)
        lineTo(46f * s, 49f * s)
        moveTo(37f * s, 57f * s)
        lineTo(46f * s, 48f * s)
        lineTo(55f * s, 57f * s)
    }
    drawPath(arrow, Color.White, style = Stroke(5.6f * s, cap = StrokeCap.Round, join = StrokeJoin.Round), alpha = alpha)
}

private fun DrawScope.drawFileIcon(s: Float, p: Float, alpha: Float) {
    val pal = IconPalettes.getValue("cobalt")
    val back = docPath(32f, 14f, s)
    val front = docPath(19f, 24f, s)
    drawFrostedDual(back, front, pal, Offset(3.5f, -3f), s, p, alpha)
    drawLine(Color.White, Offset(31f * s, 55f * s), Offset(57f * s, 55f * s), 4.8f * s, StrokeCap.Round, alpha = alpha)
    drawLine(Color.White, Offset(31f * s, 65f * s), Offset(57f * s, 65f * s), 4.8f * s, StrokeCap.Round, alpha = alpha)
    drawLine(Color.White, Offset(31f * s, 75f * s), Offset(46f * s, 75f * s), 4.8f * s, StrokeCap.Round, alpha = alpha)
}

private fun DrawScope.drawServerIcon(s: Float, p: Float, alpha: Float) {
    val pal = IconPalettes.getValue("purple")
    val back = roundRectPath(34f, 15f, 52f, 60f, 16f, s)
    val front = Path().apply {
        addRoundRect(RoundRect(15f * s, 26f * s, 75f * s, 43f * s, CornerRadius(7.5f * s, 7.5f * s)))
        addRoundRect(RoundRect(15f * s, 46f * s, 75f * s, 63f * s, CornerRadius(7.5f * s, 7.5f * s)))
        addRoundRect(RoundRect(15f * s, 66f * s, 75f * s, 83f * s, CornerRadius(7.5f * s, 7.5f * s)))
    }
    drawFrostedDual(back, front, pal, Offset(4f, -3.5f), s, p, alpha)
    listOf(34.5f, 54.5f, 74.5f).forEach { cy ->
        drawCircle(Color.White, 3.2f * s, Offset(26f * s, cy * s), alpha = alpha)
        drawLine(Color.White, Offset(47f * s, cy * s), Offset(64f * s, cy * s), 4.2f * s, StrokeCap.Round, alpha = alpha)
    }
}

private fun DrawScope.drawDevicesIcon(s: Float, p: Float, alpha: Float) {
    val pal = IconPalettes.getValue("green")
    val back = Path().apply {
        addRoundRect(RoundRect(10f * s, 20f * s, 74f * s, 65f * s, CornerRadius(10f * s, 10f * s)))
        addRoundRect(RoundRect(25f * s, 73f * s, 57f * s, 80f * s, CornerRadius(3f * s, 3f * s)))
    }
    val front = roundRectPath(47f, 34f, 37f, 54f, 11f, s)
    drawFrostedDual(back, front, pal, Offset(-4f, -3f), s, p, alpha)
    drawLine(Color.White, Offset(60.5f * s, 42f * s), Offset(70.5f * s, 42f * s), 3.8f * s, StrokeCap.Round, alpha = alpha)
    drawLine(Color.White, Offset(59f * s, 79f * s), Offset(72f * s, 79f * s), 4.2f * s, StrokeCap.Round, alpha = alpha)
    val wifi = Path().apply {
        moveTo(56.5f * s, 59.5f * s)
        quadraticTo(65.5f * s, 51f * s, 74.5f * s, 59.5f * s)
        moveTo(60.8f * s, 64.6f * s)
        quadraticTo(65.5f * s, 60.4f * s, 70.2f * s, 64.6f * s)
    }
    drawPath(wifi, Color.White, style = Stroke(3.6f * s, cap = StrokeCap.Round), alpha = alpha)
    drawCircle(Color.White, 2.9f * s, Offset(65.5f * s, 69.8f * s), alpha = alpha)
}

private fun shieldPath(ox: Float, oy: Float, s: Float): Path = Path().apply {
    fun x(v: Float) = (v + ox) * s
    fun y(v: Float) = (v + oy) * s
    moveTo(x(46f), y(19f))
    cubicTo(x(56f), y(26f), x(66f), y(29f), x(75f), y(30f))
    cubicTo(x(75f), y(57f), x(67f), y(73f), x(46f), y(85f))
    cubicTo(x(25f), y(73f), x(17f), y(57f), x(17f), y(30f))
    cubicTo(x(26f), y(29f), x(36f), y(26f), x(46f), y(19f))
    close()
}

private fun DrawScope.drawShieldIcon(s: Float, p: Float, alpha: Float) {
    val pal = IconPalettes.getValue("coral")
    val back = shieldPath(-8f, 7f, s)
    val front = shieldPath(5f, -1f, s)
    drawFrostedDual(back, front, pal, Offset(-4f, 2.5f), s, p, alpha)
    // Lock shackle + body
    drawArc(
        color = Color.White,
        startAngle = 180f,
        sweepAngle = 180f,
        useCenter = false,
        topLeft = Offset(43.5f * s, 36.5f * s),
        size = Size(15f * s, 15f * s),
        style = Stroke(4.5f * s, cap = StrokeCap.Round),
        alpha = alpha
    )
    drawRoundRect(
        color = Color.White,
        topLeft = Offset(38f * s, 49f * s),
        size = Size(26f * s, 20f * s),
        cornerRadius = CornerRadius(5.5f * s, 5.5f * s),
        alpha = alpha
    )
}

private fun DrawScope.drawLinkIcon(s: Float, p: Float, alpha: Float) {
    val pal = IconPalettes.getValue("orange")
    val front = roundRectPath(17f, 20f, 66f, 66f, 24f, s)
    drawFrostedSingle(front, pal, Offset(62f * s, 44f * s), 24f * s, s, p, alpha)
    rotate(degrees = -45f, pivot = Offset(50f * s, 53f * s)) {
        drawRoundRect(
            color = Color.White,
            topLeft = Offset(30f * s, 45f * s),
            size = Size(23f * s, 15f * s),
            cornerRadius = CornerRadius(7.5f * s, 7.5f * s),
            style = Stroke(4.5f * s),
            alpha = alpha
        )
        drawRoundRect(
            color = Color.White,
            topLeft = Offset(47f * s, 45f * s),
            size = Size(23f * s, 15f * s),
            cornerRadius = CornerRadius(7.5f * s, 7.5f * s),
            style = Stroke(4.5f * s),
            alpha = alpha
        )
    }
}

private fun DrawScope.drawQrIcon(s: Float, p: Float, alpha: Float) {
    val pal = IconPalettes.getValue("purple")
    val front = roundRectPath(17f, 20f, 66f, 66f, 18f, s)
    drawFrostedSingle(front, pal, Offset(62f * s, 44f * s), 24f * s, s, p, alpha)
    listOf(29f to 32f, 54f to 32f, 29f to 57f).forEach { (x, y) ->
        drawRoundRect(
            color = Color.White,
            topLeft = Offset(x * s, y * s),
            size = Size(16f * s, 16f * s),
            cornerRadius = CornerRadius(3.5f * s, 3.5f * s),
            style = Stroke(3.6f * s),
            alpha = alpha
        )
        drawRoundRect(
            color = Color.White,
            topLeft = Offset((x + 5f) * s, (y + 5f) * s),
            size = Size(6f * s, 6f * s),
            cornerRadius = CornerRadius(1.2f * s, 1.2f * s),
            alpha = alpha
        )
    }
    listOf(54f to 57f, 64f to 57f, 59f to 63f, 54f to 68f, 65f to 68f).forEach { (x, y) ->
        drawRoundRect(
            color = Color.White,
            topLeft = Offset(x * s, y * s),
            size = Size(5.5f * s, 5.5f * s),
            cornerRadius = CornerRadius(1.2f * s, 1.2f * s),
            alpha = alpha
        )
    }
}

private fun DrawScope.drawFileCodeIcon(s: Float, p: Float, alpha: Float) {
    val pal = IconPalettes.getValue("coral")
    val back = docPath(33f, 16f, s)
    val front = docPath(19f, 24f, s)
    drawFrostedDual(back, front, pal, Offset(4f, -1.5f), s, p, alpha)
    val code = Path().apply {
        moveTo(36f * s, 57f * s); lineTo(29f * s, 65f * s); lineTo(36f * s, 73f * s)
        moveTo(53f * s, 57f * s); lineTo(60f * s, 65f * s); lineTo(53f * s, 73f * s)
        moveTo(48f * s, 54f * s); lineTo(41f * s, 76f * s)
    }
    drawPath(code, Color.White, style = Stroke(4.5f * s, cap = StrokeCap.Round, join = StrokeJoin.Round), alpha = alpha)
}

private fun DrawScope.drawFolderIcon(s: Float, p: Float, alpha: Float) {
    val pal = IconPalettes.getValue("yellow")
    val back = Path().apply {
        moveTo(23f * s, 26f * s)
        quadraticTo(23f * s, 18f * s, 31f * s, 18f * s)
        lineTo(45f * s, 18f * s)
        lineTo(53f * s, 27f * s)
        lineTo(76f * s, 27f * s)
        quadraticTo(84f * s, 27f * s, 84f * s, 35f * s)
        lineTo(84f * s, 64f * s)
        quadraticTo(84f * s, 72f * s, 76f * s, 72f * s)
        lineTo(31f * s, 72f * s)
        quadraticTo(23f * s, 72f * s, 23f * s, 64f * s)
        close()
    }
    val front = roundRectPath(13f, 39f, 64f, 44f, 12f, s)
    drawFrostedDual(back, front, pal, Offset(2.5f, -4.5f), s, p, alpha)
    drawLine(Color.White, Offset(26f * s, 70f * s), Offset(46f * s, 70f * s), 5.2f * s, StrokeCap.Round, alpha = alpha)
    drawCircle(Color.White, 4f * s, Offset(63f * s, 70f * s), alpha = alpha)
}

private fun DrawScope.drawImageIcon(s: Float, p: Float, alpha: Float) {
    val pal = IconPalettes.getValue("cobalt")
    val back = roundRectPath(29f, 18f, 58f, 50f, 14f, s)
    val front = roundRectPath(14f, 29f, 63f, 54f, 15f, s)
    drawFrostedDual(back, front, pal, Offset(3.5f, -3f), s, p, alpha)
    drawCircle(Color.White, 5.8f * s, Offset(59f * s, 44f * s), alpha = alpha)
    val hills = Path().apply {
        moveTo(25f * s, 72f * s)
        lineTo(40f * s, 53f * s)
        lineTo(49f * s, 63f * s)
        lineTo(56f * s, 56f * s)
        lineTo(68f * s, 72f * s)
        close()
    }
    drawPath(hills, Color.White, alpha = alpha)
}

private fun DrawScope.drawVideoIcon(s: Float, p: Float, alpha: Float) {
    val pal = IconPalettes.getValue("green")
    val back = Path().apply {
        moveTo(52f * s, 52f * s)
        lineTo(86f * s, 29f * s)
        lineTo(86f * s, 75f * s)
        close()
    }
    val front = roundRectPath(12f, 28f, 58f, 50f, 15f, s)
    drawFrostedDual(back, front, pal, Offset(5f, -1f), s, p, alpha)
    val play = Path().apply {
        moveTo(35f * s, 41f * s)
        lineTo(54f * s, 53f * s)
        lineTo(35f * s, 65f * s)
        close()
    }
    drawPath(play, Color.White, alpha = alpha)
}

private fun DrawScope.drawWarningIcon(s: Float, p: Float, alpha: Float) {
    val pal = IconPalettes.getValue("amber")
    val tri = Path().apply {
        moveTo(50f * s, 18f * s)
        lineTo(86f * s, 82f * s)
        lineTo(14f * s, 82f * s)
        close()
    }
    drawFrostedSingle(tri, pal, Offset(56f * s, 54f * s), 22f * s, s, p, alpha)
    drawRoundRect(
        color = Color.White,
        topLeft = Offset(46f * s, 42f * s),
        size = Size(8f * s, 21f * s),
        cornerRadius = CornerRadius(4f * s, 4f * s),
        alpha = alpha
    )
    drawCircle(Color.White, 4.6f * s, Offset(50f * s, 73f * s), alpha = alpha)
}

private fun DrawScope.drawSuccessIcon(s: Float, p: Float, alpha: Float) {
    val pal = IconPalettes.getValue("emerald")
    val badge = Path().apply { addOval(Rect(18f * s, 21f * s, 82f * s, 85f * s)) }
    drawFrostedSingle(badge, pal, Offset(60f * s, 44f * s), 24f * s, s, p, alpha)
    val check = Path().apply {
        moveTo(34f * s, 54f * s)
        lineTo(44.5f * s, 64.5f * s)
        lineTo(66f * s, 43f * s)
    }
    drawPath(check, Color.White, style = Stroke(6.8f * s, cap = StrokeCap.Round, join = StrokeJoin.Round), alpha = alpha)
}
