package com.rikodev.motion

import android.view.View
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.GraphicsLayerScope
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp

private fun View.hz() = display?.refreshRate ?: 60f

/** Nijer moto control er jonno (drag, custom effect). */
@Composable
fun rememberRikoValue(initial: Float, threshold: Float = 0.002f): RikoValue {
    val view = LocalView.current
    return remember(view) { RikoValue(initial, threshold) { view.hz() } }
}

/** target bodlalei animate hobe. Porbi .value diye, graphicsLayer / draw er vitore. */
@Composable
fun animateRiko(
    target: Float,
    threshold: Float = 0.002f,
    speed: Float = RikoSpeed.NORMAL,
): RikoValue {
    val riko = rememberRikoValue(target, threshold)
    val currentSpeed by rememberUpdatedState(speed)
    LaunchedEffect(riko, target) { riko.animateTo(target) { currentSpeed } }
    return riko
}

/**
 * Effect = (1) koto px nore, speed thik korar jonno (2) progress 0..1 e layer kemon dekhabe.
 * Notun effect lagle shudhu ekta notun RikoFx banabi. Engine bodlate hobe na.
 */
@Stable
class RikoFx(
    val travel: Density.(IntSize) -> Float,
    val apply: GraphicsLayerScope.(p: Float) -> Unit,
) {
    companion object {
        /** Menu, popup, dialog */
        fun pop(origin: TransformOrigin = TransformOrigin.Center, from: Float = 0.86f) = RikoFx(
            travel = { (1f - from) * maxOf(it.width, it.height) },
        ) { p ->
            val s = from + (1f - from) * p
            scaleX = s
            scaleY = s
            alpha = (p * 1.6f).coerceIn(0f, 1f)
            transformOrigin = origin
            compositingStrategy = CompositingStrategy.ModulateAlpha // shadow kate na
        }

        /** Niche theke: bottom bar, mini player, sheet */
        fun fromBottom() = RikoFx(travel = { it.height.toFloat() }) { p ->
            translationY = (1f - p) * size.height
            alpha = if (p <= 0f) 0f else 1f
        }

        /** Upor theke: top bar, banner */
        fun fromTop() = RikoFx(travel = { it.height.toFloat() }) { p ->
            translationY = -(1f - p) * size.height
            alpha = if (p <= 0f) 0f else 1f
        }

        /** Pash theke: drawer. fromRight = false hole bam theke */
        fun fromSide(fromRight: Boolean = false) = RikoFx(travel = { it.width.toFloat() }) { p ->
            translationX = (if (fromRight) 1f else -1f) * (1f - p) * size.width
            alpha = if (p <= 0f) 0f else 1f
        }

        /** Screen transition: halka utha + fade */
        fun screen() = RikoFx(travel = { 24.dp.toPx() }) { p ->
            translationY = (1f - p) * 24.dp.toPx()
            alpha = p.coerceIn(0f, 1f)
        }

        fun fade() = RikoFx(travel = { 0f }) { p -> alpha = p.coerceIn(0f, 1f) }
    }
}

/**
 * Show/hide er universal container.
 * keepWarm = true: bondho obosthayo compose hoye thake (menu, bar).
 * keepWarm = false: puro lukale content muche jay (boro screen).
 */
@Composable
fun RikoVisibility(
    visible: Boolean,
    modifier: Modifier = Modifier,
    fx: RikoFx = RikoFx.pop(),
    keepWarm: Boolean = true,
    content: @Composable () -> Unit,
) {
    val view = LocalView.current
    val riko = rememberRikoValue(if (visible) 1f else 0f)
    val currentFx by rememberUpdatedState(fx)
    val layerSize = remember { intArrayOf(0, 0) }

    LaunchedEffect(riko, visible) {
        riko.animateTo(if (visible) 1f else 0f) {
            val px = currentFx.travel(Density(view.resources.displayMetrics.density),
                IntSize(layerSize[0], layerSize[1]))
            RikoSpeed.forTravel(px, view.hz(), 8f * view.resources.displayMetrics.density)
        }
    }

    val shown by remember(visible, riko) { derivedStateOf { visible || riko.value > 0f } }
    if (!keepWarm && !shown) return

    Layout(
        modifier = modifier,
        content = {
            Box(
                Modifier
                    .pointerInput(visible) {
                        if (!visible) awaitPointerEventScope {
                            while (true) {
                                awaitPointerEvent(PointerEventPass.Initial)
                                    .changes.forEach { it.consume() }
                            }
                        }
                    }
                    .graphicsLayer { currentFx.apply(this, riko.value.coerceIn(0f, 1f)) },
                propagateMinConstraints = true,
            ) { content() }
        },
    ) { measurables, constraints ->
        val placeable = measurables.first().measure(constraints)
        layerSize[0] = placeable.width
        layerSize[1] = placeable.height
        layout(placeable.width, placeable.height) {
            if (shown) placeable.place(0, 0)
        }
    }
}
