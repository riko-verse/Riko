package com.rikodev.gamesolver.brain.watersort

import com.rikodev.gamesolver.core.CoachFeedback
import com.rikodev.gamesolver.core.PixelBox
import com.rikodev.gamesolver.core.PixelFrame
import com.rikodev.gamesolver.vision.WaterSortVision
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.File
import javax.imageio.ImageIO
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class WaterSortTestPackVerificationTest {

    @Serializable
    data class GroundTruthPack(
        @SerialName("capacity_per_tube") val capacityPerTube: Int,
        val cases: List<GroundTruthCase>
    )

    @Serializable
    data class GroundTruthCase(
        val file: String,
        val theme: String,
        @SerialName("hard_shading") val hardShading: Boolean,
        @SerialName("image_size") val imageSize: List<Int>,
        @SerialName("tube_boxes_xyxy") val tubeBoxesXyxy: List<List<Int>>,
        @SerialName("tubes_bottom_to_top") val tubesBottomToTop: List<List<String>>,
        @SerialName("empty_tubes") val emptyTubes: Int,
        val solvable: Boolean,
        @SerialName("solution_length") val solutionLength: Int
    )

    private val json = Json { ignoreUnknownKeys = true }

    private fun locateTestPackDir(): File {
        val candidates = listOf(
            File("../test-pack"),
            File("test-pack"),
            File("/home/hatch/workspace/game-solver-vm/test-pack")
        )
        return candidates.firstOrNull { File(it, "ground_truth.json").exists() }
            ?: error("test-pack directory not found from working dir ${File(".").absolutePath}")
    }

    private fun loadPngAsPixelFrame(file: File): PixelFrame {
        val img = ImageIO.read(file) ?: error("Failed to read image: ${file.absolutePath}")
        val w = img.width
        val h = img.height
        val pixels = IntArray(w * h)
        img.getRGB(0, 0, w, h, pixels, 0, w)
        return PixelFrame(width = w, height = h, pixels = pixels)
    }

    @Test
    fun `verifies all 12 synthetic screenshots end-to-end with automatic tube detection and BFS solver`() {
        val packDir = locateTestPackDir()
        val gt = json.decodeFromString<GroundTruthPack>(
            File(packDir, "ground_truth.json").readText()
        )

        val plugin = WaterSortPlugin(capacity = gt.capacityPerTube)
        val solver = WaterSortSolver()

        var exactMatches = 0
        val reportLines = ArrayList<String>()
        reportLines.add("=== Water Sort Test Pack (12 Screenshots) যাচাই রিপোর্ট ===")

        for ((idx, testCase) in gt.cases.withIndex()) {
            val imgFile = File(packDir, testCase.file)
            val frame = loadPngAsPixelFrame(imgFile)

            val t0 = System.nanoTime()
            val outcome = plugin.perceiveWithOutcome(frame)
            val visionMs = (System.nanoTime() - t0) / 1_000_000.0

            reportLines.add(
                "\n[${idx + 1}/${gt.cases.size}] ${testCase.file} (theme=${testCase.theme}, hard_shading=${testCase.hardShading}) [ভিশন: ${"%.1f".format(visionMs)} ms]"
            )

            when (outcome) {
                is WaterSortVision.PerceptionOutcome.Uncertain -> {
                    reportLines.add("  ফলাফল: UNCERTAIN -> ${outcome.reasonBn}")
                    reportLines.add("  সঠিক অবস্থা : ${testCase.tubesBottomToTop}")
                }

                is WaterSortVision.PerceptionOutcome.Success -> {
                    val perceived = outcome.tubesBottomToTop
                    val expected = testCase.tubesBottomToTop
                    val isExact = perceived == expected

                    // টিউব বক্সের সংখ্যা ও অবস্থানও যাচাই করা
                    val boxesMatch = outcome.tubePixelBoxes.size == testCase.tubeBoxesXyxy.size &&
                        outcome.tubePixelBoxes.zip(testCase.tubeBoxesXyxy).all { (det, exp) ->
                            abs(det.x1 - exp[0]) <= 12 &&
                                abs(det.y1 - exp[1]) <= 16 &&
                                abs(det.x2 - exp[2]) <= 12 &&
                                abs(det.y2 - exp[3]) <= 16
                        }

                    if (isExact) {
                        exactMatches++
                    }

                    reportLines.add("  বক্স মিল: $boxesMatch (পাওয়া টিউব=${outcome.tubePixelBoxes.size}, আসল=${testCase.tubeBoxesXyxy.size})")
                    reportLines.add("  পড়া অবস্থা : $perceived")
                    reportLines.add("  সঠিক অবস্থা : $expected")

                    if (!isExact) {
                        val diffs = ArrayList<String>()
                        val maxT = maxOf(perceived.size, expected.size)
                        for (t in 0 until maxT) {
                            val pTube = perceived.getOrNull(t)
                            val eTube = expected.getOrNull(t)
                            if (pTube != eTube) {
                                diffs.add("টিউব ${t + 1}: পড়া=$pTube বনাম সঠিক=$eTube")
                            }
                        }
                        reportLines.add("  পার্থক্য: ${diffs.joinToString("; ")}")
                    }

                    val perceivedState = WaterSortState(
                        tubes = perceived,
                        capacity = gt.capacityPerTube,
                        tubeBoxes = outcome.tubeNormalizedBoxes
                    )
                    val s0 = System.nanoTime()
                    val moves = solver.solve(perceivedState)
                    val solveMs = (System.nanoTime() - s0) / 1_000_000.0
                    assertNotNull(moves, "${testCase.file}: সলভার সমাধান খুঁজে পায়নি")

                    // সমাধানের প্রতিটি চাল চালিয়ে সত্যিই সমাধান হয় কিনা যাচাই
                    var cur = perceivedState
                    for (m in moves) {
                        val nxt = cur.applyMove(m.fromTube, m.toTube)
                        assertTrue(plugin.verify(cur, m, nxt), "${testCase.file}: চাল যাচাই ব্যর্থ $m")
                        cur = nxt
                    }
                    assertTrue(cur.isSolved, "${testCase.file}: সব চাল শেষে বোর্ড সমাধান হয়নি")

                    reportLines.add(
                        "  সলভার: ${moves.size} চালে সমাধান (ground_truth=${testCase.solutionLength} চাল, সময়=${"%.1f".format(solveMs)} ms)"
                    )
                }
            }
        }

        reportLines.add("\n=== সারসংক্ষেপ: মোট পুরোপুরি ঠিক = $exactMatches / ${gt.cases.size} (পাসের শর্ত: >= 11/${gt.cases.size}) ===")
        println(reportLines.joinToString("\n"))

        assertTrue(
            exactMatches >= 11,
            "পাসের শর্ত পূরণ হয়নি: ১২টার মধ্যে অন্তত ১১টা ঠিক হতে হবে, পাওয়া গেছে $exactMatches/12"
        )
    }

    @Test
    fun `returns uncertain instead of wrong move when frame is unreadable or mid-animation`() {
        val plugin = WaterSortPlugin()

        // ১. কালো বা অচেনা স্ক্রিনে null এবং কোচ ফিডব্যাকে "বুঝতে পারছি না" দিতে হবে
        val blackFrame = PixelFrame(width = 360, height = 800, pixels = IntArray(360 * 800) { 0xFF101218.toInt() })
        assertNull(plugin.perceive(blackFrame))
        val blackFeedback = plugin.evaluateForCoach(blackFrame)
        assertIs<CoachFeedback.Uncertain>(blackFeedback)
        assertTrue(blackFeedback.reasonBn.contains("বুঝতে পারছি না"))

        // ২. একটি আসল লেভেলের একটি রঙের ঘর ঢেকে দিলে (যাতে রঙের সংখ্যা ৪-এর গুণিতক না থাকে) ভুল চাল না দিয়ে "বুঝতে পারছি না" বলবে
        val packDir = locateTestPackDir()
        val corrupted = loadPngAsPixelFrame(File(packDir, "screenshots/level_01.png"))
        // টিউব ১-এর সবচেয়ে ওপরের স্তরকে ব্যাকগ্রাউন্ড রঙে মুছে ফেলা (১৫টি রঙিন ঘর থাকবে, যা ৪-এর গুণিতক নয়)
        val bgArgb = corrupted.getArgb(20, 500)
        for (y in 465..585) {
            for (x in 88..242) {
                corrupted.pixels[y * corrupted.width + x] = bgArgb
            }
        }
        assertNull(plugin.perceive(corrupted))
        val corruptedFeedback = plugin.evaluateForCoach(corrupted)
        assertIs<CoachFeedback.Uncertain>(corruptedFeedback)
        assertTrue(corruptedFeedback.reasonBn.contains("বুঝতে পারছি না"))
    }

    private fun maxOf(a: Int, b: Int): Int = if (a >= b) a else b
}
