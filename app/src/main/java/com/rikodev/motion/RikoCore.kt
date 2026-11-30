package com.rikodev.motion

import androidx.compose.foundation.MutatorMutex
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.MotionDurationScale
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.yield
import kotlin.math.E
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.min

/** Speed (spring omega). Boro = druto. */
object RikoSpeed {
    const val SOFT = 18f
    const val NORMAL = 24f
    const val FAST = 30f

    /** Motion budget: rest theke cholle ek frame e laf <= maxStepPx rakhar chesta. */
    fun forTravel(travelPx: Float, hz: Float, maxStepPx: Float): Float =
        if (travelPx <= 0f) FAST
        else (maxStepPx * E.toFloat() * hz / travelPx).coerceIn(SOFT, FAST)
}

/** Frame atke gele animation er ghori shabhabik frame er 1.5 gun er beshi agay na. */
class RikoElasticClock(hz: Float) {
    private var cadence = 1f / hz

    fun tick(realDt: Float): Float {
        if (realDt <= 0f) return 0f
        val dt = min(realDt, min(cadence * 1.5f, 0.05f))
        val seen = realDt.coerceIn(1f / 240f, 1f / 30f)
        cadence = if (seen < cadence) seen else cadence + (seen - cadence) * 0.25f
        return dt
    }
}

/** Animation cholar somoy bhari UI update ke wait korano. */
object RikoMotionGate {
    private val running = MutableStateFlow(0)

    suspend fun awaitIdle(timeoutMs: Long = 600) {
        withTimeoutOrNull(timeoutMs) {
            do {
                running.first { it == 0 }
                yield()
            } while (running.value != 0)
        }
    }

    internal suspend fun hold(block: suspend () -> Unit) {
        running.update { it + 1 }
        try {
            block()
        } finally {
            running.update { it - 1 }
        }
    }
}

/**
 * Engine er mul jinish: je kono Float (progress, px, dp, degree) animate kore.
 * Notun call purono animation thamay; value ar velocity theke jay.
 * threshold: koto kachhe gele "pouche geche". 0..1 hole 0.002f, px hole 0.5f.
 */
@Stable
class RikoValue(
    initial: Float,
    private val threshold: Float = 0.002f,
    private val refreshRate: () -> Float = { 60f },
) {
    var value by mutableFloatStateOf(initial)
        private set
    var velocity = 0f // unit / second
        private set
    var target = initial
        private set

    private val mutex = MutatorMutex()

    suspend fun animateTo(
        to: Float,
        initialVelocity: Float? = null, // finger chharar velocity
        speed: () -> Float = { RikoSpeed.NORMAL },
    ) = mutex.mutate {
        target = to
        if (initialVelocity != null) velocity = initialVelocity
        // System er animation scale (reduced motion) mana hocche
        val scale = currentCoroutineContext()[MotionDurationScale]?.scaleFactor ?: 1f
        if (scale > 0f && !settled(to, scale)) RikoMotionGate.hold {
            val hz = refreshRate().coerceAtLeast(30f)
            val clock = RikoElasticClock(hz)
            var last = 0L
            while (!settled(to, scale)) {
                withFrameNanos { now ->
                    val real = if (last == 0L) 1f / 120f else clock.tick((now - last) / 1e9f)
                    last = now
                    step(to, speed(), real / scale, scale)
                }
            }
        }
        value = to
        velocity = 0f
    }

    /** Sathe sathe boshao (animation chara). */
    suspend fun snapTo(to: Float) = mutex.mutate {
        target = to
        value = to
        velocity = 0f
    }

    /** Drag er jonno: finger jotota, value tototai. */
    suspend fun dragBy(delta: Float, min: Float = 0f, max: Float = 1f) = mutex.mutate {
        value = (value + delta).coerceIn(min, max)
        target = value
        velocity = 0f
    }

    private fun settled(to: Float, scale: Float) =
        abs(value - to) < threshold && abs(velocity * scale) < threshold * 25f

    // Critically damped spring. velocity real second e rakha hoy, hisab spring er ghorite.
    private fun step(to: Float, omega: Float, dt: Float, scale: Float) {
        val v = velocity * scale
        val y = value - to
        val c = v + omega * y
        val decay = exp(-omega * dt)
        value = to + (y + c * dt) * decay
        velocity = (v - omega * c * dt) * decay / scale
    }
}
