package com.rikodev.gamesolver.brain.watersort

import com.rikodev.gamesolver.core.PixelFrame
import com.rikodev.gamesolver.core.training.PluginTrainingEvaluator
import java.io.File
import javax.imageio.ImageIO
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * ধাপ ২ ও ধাপ ৩ যাচাই:
 * ৬০টি বৈচিত্র্যময় ছবির সিন্থেটিক প্যাক (কাঠ, ব্যস্ত নকশা, গ্রেডিয়েন্ট, ডার্ক, লাইট; ৩–১৪ টিউব; ৩ডি কাঁচ ও ফ্ল্যাট টিউব;
 * নানা স্থানে খালি টিউব; 720x1600 ও 1080x2400) তৈরি ও যাচাই।
 * পাস শর্ত: অন্তত ৯৫% পুরোপুরি ঠিক, ০টি নীরব ভুল হিন্ট, গড় গতি < ১০০ ms।
 */
class WaterSortExtendedTrainingTest {

    private fun resolvePackDir(): File {
        val workspaceRoot = listOf(
            File("/home/hatch/workspace/game-solver-vm"),
            File(".."),
            File(".")
        ).first { File(it, "settings.gradle.kts").exists() }
        return File(workspaceRoot, "training-packs/watersort-60")
    }

    @Test
    fun `generates 60-image diverse training pack and passes at least 95 percent accuracy under 100ms`() {
        val packDir = resolvePackDir()
        val generator = WaterSortSyntheticGenerator()
        val cases = generator.generateDataset(outputDir = packDir, count = 60, seed = 20270102L)

        assertEquals(60, cases.size)
        assertTrue(File(packDir, "ground_truth.json").exists())

        val plugin = WaterSortPlugin()

        // JIT warm-up (২টি ফ্রেমে)
        val warmImg = ImageIO.read(File(packDir, cases.first().file))
        val warmPx = IntArray(warmImg.width * warmImg.height)
        warmImg.getRGB(0, 0, warmImg.width, warmImg.height, warmPx, 0, warmImg.width)
        repeat(3) { plugin.perceive(PixelFrame(warmImg.width, warmImg.height, warmPx)) }

        val report = PluginTrainingEvaluator.evaluate(
            gameType = generator.gameType,
            plugin = plugin,
            cases = cases,
            caseIdOf = { "${it.file} (${it.theme}, ${it.tubeStyle}, tubes=${it.tubeCount})" },
            categoryOf = { it.theme },
            frameLoader = { c ->
                val img = ImageIO.read(File(packDir, c.file))
                val px = IntArray(img.width * img.height)
                img.getRGB(0, 0, img.width, img.height, px, 0, img.width)
                PixelFrame(img.width, img.height, px)
            },
            groundTruthMatcher = { perceived, expected ->
                val exact = perceived.tubes == expected.tubesBottomToTop
                val note = if (exact) {
                    "OK"
                } else {
                    "পাওয়া=${perceived.tubes.size} টিউব (${perceived.tubes}) বনাম আসল=${expected.tubesBottomToTop.size} (${expected.tubesBottomToTop})"
                }
                exact to note
            },
            stateTransitionVerifier = { state, move ->
                if (move is WaterSortMove && state.canPour(move.fromTube, move.toTube)) {
                    state.applyMove(move.fromTube, move.toTube)
                } else {
                    null
                }
            },
            passRateBar = 0.95,
            maxAllowedAvgMs = 100.0
        )

        println(report.toSummaryBn())
        for (d in report.details.filter { !it.matchedExactly }) {
            println("  [NON-EXACT] ${d.caseId}: uncertain=${d.returnedSafeUncertain}, wrong=${d.silentWrongRead} -> ${d.diagnosticNote}")
        }

        // থিম অনুযায়ী ব্রেকডাউন ছাপানো
        val byTheme = report.details.groupBy { it.category }
        for ((theme, list) in byTheme) {
            val ok = list.count { it.matchedExactly }
            val avgMs = list.sumOf { it.totalPipelineMs } / list.size
            println("  থিম %-16s : %2d / %2d ঠিক (avg=%.2f ms)".format(theme, ok, list.size, avgMs))
        }

        assertTrue(
            report.passedAccuracyBar,
            "৯৫% পাসের শর্ত পূরণ হয়নি: পাওয়া গেছে ${report.exactMatches}/${report.totalCases} (${report.exactAccuracy * 100}%)"
        )
        assertEquals(
            0,
            report.silentWrongReads,
            "ভুল হিন্ট দেওয়ার চেয়ে 'বুঝতে পারছি না' বলা ভালো — কিন্তু নীরব ভুল পড়া পাওয়া গেছে: ${report.silentWrongReads}"
        )
        assertEquals(
            report.exactMatches,
            report.solvedCases,
            "সব পড়া বোর্ডের সমাধান যাচাই সফল হতে হবে"
        )
        assertTrue(
            report.passedLatencyBudget,
            "গড় পাইপলাইন গতি ১০০ms-এর নিচে থাকতে হবে, পাওয়া গেছে ${report.avgTotalMs}ms"
        )
    }
}
