package com.rikodev.gamesolver.brain.watersort

import com.rikodev.gamesolver.core.CoachFeedback
import com.rikodev.gamesolver.core.HintLevel
import com.rikodev.gamesolver.core.PixelFrame
import com.rikodev.gamesolver.vision.WaterSortVision
import java.io.File
import javax.imageio.ImageIO
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/**
 * আসল ফোনের (Redmi A2+, 720x1600, কাঠের ব্যাকগ্রাউন্ড) স্ক্রিনশট real-level2.png রিগ্রেশন টেস্ট।
 */
class RealScreenshotVerificationTest {

    private fun locateRealScreenshot(): File {
        val candidates = listOf(
            File("../real-level2.png"),
            File("real-level2.png"),
            File("/home/hatch/workspace/game-solver-vm/real-level2.png")
        )
        return candidates.firstOrNull { it.exists() }
            ?: error("real-level2.png খুঁজে পাওয়া যায়নি")
    }

    @Test
    fun `detects all 3 tubes on wooden background in real-level2 and reads exact colors and solution`() {
        val file = locateRealScreenshot()
        val img = ImageIO.read(file)
        val w = img.width
        val h = img.height
        val pixels = IntArray(w * h)
        img.getRGB(0, 0, w, h, pixels, 0, w)
        val frame = PixelFrame(w, h, pixels)

        val plugin = WaterSortPlugin()

        // Warm-up + মেপে গতি দেখা
        val t0 = System.nanoTime()
        val outcome = plugin.perceiveWithOutcome(frame)
        val coldMs = (System.nanoTime() - t0) / 1_000_000.0

        var warmTotalNs = 0L
        val runs = 15
        repeat(runs) {
            val s = System.nanoTime()
            plugin.evaluateForCoach(frame, HintLevel.EXPLANATION)
            warmTotalNs += (System.nanoTime() - s)
        }
        val warmAvgMs = (warmTotalNs / runs.toDouble()) / 1_000_000.0

        val success = assertIs<WaterSortVision.PerceptionOutcome.Success>(
            outcome,
            "real-level2.png ভিশন ব্যর্থ হয়েছে: $outcome"
        )

        assertEquals(3, success.tubePixelBoxes.size, "কাঠের ব্যাকগ্রাউন্ডে ঠিক ৩টি টিউব পেতে হবে")

        // উপর থেকে নিচে:
        // টিউব ১: বেগুনি, সবুজ, বেগুনি, সবুজ -> নিচ থেকে উপরে: [green, purple, green, purple]
        // টিউব ২: সবুজ, বেগুনি, সবুজ, বেগুনি -> নিচ থেকে উপরে: [purple, green, purple, green]
        // টিউব ৩: খালি -> []
        val expectedBottomToTop = listOf(
            listOf("green", "purple", "green", "purple"),
            listOf("purple", "green", "purple", "green"),
            emptyList()
        )
        assertEquals(expectedBottomToTop, success.tubesBottomToTop)

        // কোচ হিন্ট ও সম্পূর্ণ সমাধান যাচাই
        val state: WaterSortState = assertNotNull(plugin.perceive(frame))
        val moves = assertNotNull(WaterSortSolver().solve(state))
        assertTrue(moves.isNotEmpty())

        var cur: WaterSortState = state
        for (m in moves) {
            val nxt = cur.applyMove(m.fromTube, m.toTube)
            assertTrue(plugin.verify(cur, m, nxt))
            cur = nxt
        }
        assertTrue(cur.isSolved, "real-level2.png সমাধান সম্পন্ন হতে হবে")

        val coachFeedback = plugin.evaluateForCoach(frame, HintLevel.EXPLANATION)
        assertIs<CoachFeedback.ActiveHint>(coachFeedback)

        println(
            "=== real-level2.png (${w}x${h}) পাস ===\n" +
                "  পাওয়া টিউব বক্স (৩টি): ${success.tubePixelBoxes}\n" +
                "  পড়া রং (নিচ->উপর) : ${success.tubesBottomToTop}\n" +
                "  পড়া রং (উপর->নিচ) : ${success.tubesBottomToTop.map { it.reversed() }}\n" +
                "  সমাধান চাল সংখ্যা  : ${moves.size} (প্রথম হিন্ট: ${coachFeedback.move.descriptionBn})\n" +
                "  গতি (JVM)         : cold=${"%.2f".format(coldMs)} ms, warmAvg(vision+solver)=${"%.2f".format(warmAvgMs)} ms"
        )
    }
}
