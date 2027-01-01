package com.rikodev.gamesolver.brain.watersort

import com.rikodev.gamesolver.core.GesturePlan
import com.rikodev.gamesolver.core.GestureSpec
import com.rikodev.gamesolver.core.GestureStep
import com.rikodev.gamesolver.core.Move
import com.rikodev.gamesolver.core.MoveGesturePlanner

/**
 * Water Sort চালের জন্য নির্ধারিত (deterministic) জেসচার প্ল্যানার:
 * উৎস টিউবের কেন্দ্রে ট্যাপ -> সংক্ষিপ্ত স্থির বিরতি -> গন্তব্য টিউবের কেন্দ্রে ট্যাপ।
 * ডিটেকশন এড়ানোর কোনো র‍্যান্ডম জিটার বা হিউম্যানাইজেশন এখানে নেই।
 */
class WaterSortGesturePlanner(
    private val tapDurationMs: Long = GestureSpec.DEFAULT_TAP_DURATION_MS,
    private val interTapDelayMs: Long = GestureSpec.DEFAULT_INTER_TAP_DELAY_MS
) : MoveGesturePlanner {

    override fun plan(move: Move): GesturePlan? {
        if (move !is WaterSortMove) return null
        val src = move.sourcePoint ?: return null
        val dst = move.targetPoint ?: return null

        return GesturePlan(
            steps = listOf(
                GestureStep.Dispatch(GestureSpec.tap(src, tapDurationMs)),
                GestureStep.Pause(interTapDelayMs),
                GestureStep.Dispatch(GestureSpec.tap(dst, tapDurationMs))
            ),
            descriptionBn = move.descriptionBn
        )
    }
}
