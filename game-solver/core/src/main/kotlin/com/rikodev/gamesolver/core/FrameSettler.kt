package com.rikodev.gamesolver.core

import kotlinx.coroutines.delay
import kotlin.math.abs

/**
 * ব্যাটারি ও তাপমাত্রা সাশ্রয়ী অন-ডিমান্ড ফ্রেম সোর্স থ্রটলার:
 * উচ্চ-ফ্রেমরেট ফিড থেকে প্রতি ফ্রেম না নিয়ে শুধুমাত্র minIntervalMs পার হলে নতুন ফ্রেম প্রসেস করে।
 */
class DemandThrottledFrameSource(
    private val minIntervalMs: Long = FrameThrottlePolicy().minCaptureIntervalMs,
    private val timeProviderMs: () -> Long = { System.currentTimeMillis() },
    private val rawFrameProducer: suspend () -> PixelFrame?
) {
    private var lastSampledAtMs: Long = Long.MIN_VALUE
    private var cachedFrame: PixelFrame? = null

    var rawProducerReads: Int = 0
        private set

    var throttledSkips: Int = 0
        private set

    init {
        require(minIntervalMs >= FrameThrottlePolicy.MIN_ALLOWED_SETTLE_POLL_MS) {
            "থ্রটল বিরতি অন্তত ${FrameThrottlePolicy.MIN_ALLOWED_SETTLE_POLL_MS}ms হতে হবে"
        }
    }

    suspend fun requestFrame(forceFresh: Boolean = false): PixelFrame? {
        val now = timeProviderMs()
        if (!forceFresh &&
            cachedFrame != null &&
            lastSampledAtMs != Long.MIN_VALUE &&
            (now - lastSampledAtMs) < minIntervalMs
        ) {
            throttledSkips++
            return cachedFrame
        }
        rawProducerReads++
        lastSampledAtMs = now
        cachedFrame = rawFrameProducer()
        return cachedFrame
    }
}

/**
 * চাল দেওয়ার পর অ্যানিমেশন থামা (ফ্রেম স্থির হওয়া) পর্যন্ত অপেক্ষা করার ইউটিলিটি।
 * - ব্যাটারি ও গরম কমাতে pollIntervalMs >= MIN_ALLOWED_SETTLE_POLL_MS বাধ্যতামূলক রাখে (কখনো টাইট লুপ চালায় না)
 * - একই ফ্রেম রেফারেন্স বা timestamp আসলে অপ্রয়োজনীয় পিক্সেল তুলনা এড়িয়ে যায়
 * - প্রতি ছোট বিরতিতে shouldAbort() পরীক্ষা করে যাতে জরুরি স্টপ সাথে সাথে কাজ করে।
 */
class FrameSettler(
    private val pollIntervalMs: Long = FrameThrottlePolicy().settlePollIntervalMs,
    private val maxWaitMs: Long = 3_000L,
    private val requiredStableChecks: Int = 2,
    private val sampleStepPx: Int = 12,
    private val pixelChangeL1Threshold: Int = 18,
    private val maxChangedPixelRatio: Double = 0.015,
    private val timeProviderMs: () -> Long = { System.currentTimeMillis() },
    private val sleeper: suspend (Long) -> Unit = { ms -> if (ms > 0) delay(ms) }
) {
    init {
        require(pollIntervalMs >= FrameThrottlePolicy.MIN_ALLOWED_SETTLE_POLL_MS) {
            "ব্যাটারি সুরক্ষায় FrameSettler pollIntervalMs অন্তত ${FrameThrottlePolicy.MIN_ALLOWED_SETTLE_POLL_MS}ms হতে হবে (দেওয়া হয়েছে ${pollIntervalMs}ms)"
        }
    }

    var totalFramesCompared: Int = 0
        private set

    sealed interface SettleResult {
        data class Settled(
            val frame: PixelFrame,
            val elapsedMs: Long
        ) : SettleResult

        data class TimedOut(
            val lastFrame: PixelFrame?,
            val elapsedMs: Long
        ) : SettleResult

        data object Aborted : SettleResult
    }

    suspend fun awaitSettled(
        boardRect: NormalizedRect,
        initialSettleMs: Long,
        frameProvider: suspend () -> PixelFrame?,
        shouldAbort: () -> Boolean
    ): SettleResult {
        val startMs = timeProviderMs()

        // প্রাথমিক settle_ms অপেক্ষা (ছোট স্লাইসে যাতে জরুরি স্টপ সাথে সাথে কাজ করে, এই সময়ে কোনো ফ্রেম প্রসেস হয় না)
        if (!sleepInterruptibly(initialSettleMs, shouldAbort)) {
            return SettleResult.Aborted
        }

        var previousFrame: PixelFrame? = frameProvider()
        var stableStreak = 0

        while (true) {
            if (shouldAbort()) return SettleResult.Aborted
            val elapsed = (timeProviderMs() - startMs).coerceAtLeast(0L)
            if (elapsed >= maxWaitMs) {
                return SettleResult.TimedOut(previousFrame, elapsed)
            }

            // থ্রটলড পোলিং বিরতি: প্রতি ফ্রেমে CPU না জ্বালিয়ে নির্দিষ্ট বিরতিতে ফ্রেম নেওয়া
            if (!sleepInterruptibly(pollIntervalMs, shouldAbort)) {
                return SettleResult.Aborted
            }

            val currentFrame = frameProvider()
            if (currentFrame == null) {
                stableStreak = 0
                continue
            }

            val prev = previousFrame
            if (prev != null &&
                prev.width == currentFrame.width &&
                prev.height == currentFrame.height &&
                areFramesStableInBoard(prev, currentFrame, boardRect)
            ) {
                stableStreak++
                if (stableStreak >= requiredStableChecks) {
                    val doneElapsed = (timeProviderMs() - startMs).coerceAtLeast(0L)
                    return SettleResult.Settled(currentFrame, doneElapsed)
                }
            } else {
                stableStreak = 0
            }
            previousFrame = currentFrame
        }
    }

    fun areFramesStableInBoard(
        f1: PixelFrame,
        f2: PixelFrame,
        boardRect: NormalizedRect
    ): Boolean {
        if (f1 === f2) return true
        if (f1.width != f2.width || f1.height != f2.height) return false
        totalFramesCompared++

        val box = boardRect.toPixelBox(f1.width, f1.height)
        val step = sampleStepPx.coerceAtLeast(1)

        var totalSamples = 0
        var changedSamples = 0

        var y = box.y1
        while (y < box.y2) {
            var x = box.x1
            while (x < box.x2) {
                totalSamples++
                val p1 = f1.getArgb(x, y)
                val p2 = f2.getArgb(x, y)
                val l1 = abs(((p1 ushr 16) and 0xFF) - ((p2 ushr 16) and 0xFF)) +
                    abs(((p1 ushr 8) and 0xFF) - ((p2 ushr 8) and 0xFF)) +
                    abs((p1 and 0xFF) - (p2 and 0xFF))
                if (l1 > pixelChangeL1Threshold) {
                    changedSamples++
                }
                x += step
            }
            y += step
        }

        if (totalSamples == 0) return true
        val changedRatio = changedSamples.toDouble() / totalSamples.toDouble()
        return changedRatio <= maxChangedPixelRatio
    }

    private suspend fun sleepInterruptibly(
        durationMs: Long,
        shouldAbort: () -> Boolean
    ): Boolean {
        if (durationMs <= 0L) return !shouldAbort()
        val slice = minOf(50L, durationMs)
        var remaining = durationMs
        while (remaining > 0L) {
            if (shouldAbort()) return false
            val wait = minOf(slice, remaining)
            sleeper(wait)
            remaining -= wait
        }
        return !shouldAbort()
    }
}
