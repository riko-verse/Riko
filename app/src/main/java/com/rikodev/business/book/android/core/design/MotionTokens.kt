package com.rikodev.business.book.android.core.design

import android.provider.Settings
import androidx.compose.animation.core.AnimationSpec
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.IntOffset

/** Corporate-precision motion tokens (spec §4.3). */
object HisabMotion {
    val StandardSnappy = CubicBezierEasing(0.2f, 0f, 0f, 1f)
    val EntranceOut = CubicBezierEasing(0.05f, 0.7f, 0.1f, 1f)
    val ExitIn = CubicBezierEasing(0.3f, 0f, 1f, 1f)

    const val QuickMs = 140
    const val PressMs = 60
    const val StandardMs = 260
    const val RollMs = 180
    const val SlowMs = 380
    const val StaggerMs = 35
    const val StaggerCapMs = 250
    const val ReducedMs = 150
    const val PressScale = 0.96f

    fun <T> tabSpring() = spring<T>(dampingRatio = 0.85f, stiffness = 300f)
    fun tabSpringOffset() = spring(dampingRatio = 0.85f, stiffness = 300f, visibilityThreshold = IntOffset(1, 1))

    fun <T> quick(): FiniteAnimationSpec<T> = tween(QuickMs, easing = StandardSnappy)
    fun <T> standard(): FiniteAnimationSpec<T> = tween(StandardMs, easing = StandardSnappy)
    fun <T> enter(durationMs: Int = StandardMs, delayMs: Int = 0): FiniteAnimationSpec<T> =
        tween(durationMs, delayMs, EntranceOut)
    fun <T> exit(durationMs: Int = (StandardMs * 0.7f).toInt()): FiniteAnimationSpec<T> =
        tween(durationMs, easing = ExitIn)

    /** Stagger delay for the item at [index], capped so a list never waits > 250 ms. */
    fun staggerDelay(index: Int): Int = (index * StaggerMs).coerceAtMost(StaggerCapMs)

    fun <T> noBounce(): AnimationSpec<T> = spring(dampingRatio = Spring.DampingRatioNoBouncy)
}

/** True when the system animator scale is 0 (Reduce Motion / developer option). */
val LocalReduceMotion = compositionLocalOf { false }

@Composable
fun rememberSystemReduceMotion(): Boolean {
    val context = LocalContext.current
    return remember {
        Settings.Global.getFloat(
            context.contentResolver,
            Settings.Global.ANIMATOR_DURATION_SCALE,
            1f,
        ) == 0f
    }
}

/** Pick the full spec or a plain 150 ms crossfade-friendly tween when motion is reduced. */
@Composable
fun <T> motionSpec(full: FiniteAnimationSpec<T>): FiniteAnimationSpec<T> =
    if (LocalReduceMotion.current) tween(HisabMotion.ReducedMs) else full
