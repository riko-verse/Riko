package com.rikodev.gamesolver.core.training

import com.rikodev.gamesolver.core.GamePlugin
import com.rikodev.gamesolver.core.GameState
import com.rikodev.gamesolver.core.Goal
import com.rikodev.gamesolver.core.PixelFrame
import java.io.File

/**
 * সব গেমের (Water Sort, Match-3, Block Puzzle, 2048 ইত্যাদি) জন্য পুনর্ব্যবহারযোগ্য ট্রেনিং ও মূল্যায়ন কাঠামো।
 * একই ধাঁচে:
 * ১. SyntheticDatasetGenerator -> ছবি + ground_truth.json তৈরি করে
 * ২. PluginTrainingEvaluator -> GamePlugin চালিয়ে নির্ভুলতা, নিরাপদ Uncertain ("বুঝতে পারছি না"),
 *    ভুল পড়া (silent wrong read = ০ লক্ষ্য), সলভার যাচাই ও লেটেন্সি (avg / p50 / p95 / max ms) মাপে।
 */
interface SyntheticDatasetGenerator<C> {
    val gameType: String
    fun generateDataset(outputDir: File, count: Int, seed: Long = 2027L): List<C>
}

data class CaseEvaluationDetail(
    val caseId: String,
    val category: String,
    val matchedExactly: Boolean,
    val returnedSafeUncertain: Boolean,
    val silentWrongRead: Boolean,
    val solvedAndVerified: Boolean,
    val visionMs: Double,
    val solverMs: Double,
    val diagnosticNote: String = ""
) {
    val totalPipelineMs: Double get() = visionMs + solverMs
}

data class TrainingEvaluationReport(
    val gameType: String,
    val totalCases: Int,
    val exactMatches: Int,
    val safeUncertains: Int,
    val silentWrongReads: Int,
    val solvedCases: Int,
    val avgVisionMs: Double,
    val avgTotalMs: Double,
    val p50TotalMs: Double,
    val p95TotalMs: Double,
    val maxTotalMs: Double,
    val passRateBar: Double,
    val maxAllowedAvgMs: Double,
    val details: List<CaseEvaluationDetail>
) {
    val exactAccuracy: Double
        get() = if (totalCases == 0) 0.0 else exactMatches.toDouble() / totalCases.toDouble()

    val passedAccuracyBar: Boolean
        get() = exactAccuracy >= passRateBar

    val passedLatencyBudget: Boolean
        get() = avgTotalMs <= maxAllowedAvgMs

    val passedSafetyZeroWrongPolicy: Boolean
        get() = silentWrongReads == 0

    fun toSummaryBn(): String {
        val pct = "%.1f".format(exactAccuracy * 100.0)
        val barPct = "%.1f".format(passRateBar * 100.0)
        return buildString {
            appendLine("=== [$gameType] ট্রেনিং প্যাক মূল্যায়ন রিপোর্ট ===")
            appendLine("  মোট ছবি          : $totalCases")
            appendLine("  পুরোপুরি ঠিক      : $exactMatches / $totalCases ($pct%, পাসের শর্ত >= $barPct%)")
            appendLine("  নিরাপদ Uncertain  : $safeUncertains (ভুল হিন্ট না দিয়ে 'বুঝতে পারছি না')")
            appendLine("  নীরব ভুল পড়া     : $silentWrongReads")
            appendLine("  সলভার সমাধান সফল  : $solvedCases / $exactMatches")
            appendLine(
                "  গতি (JVM ms)      : avg=${"%.2f".format(avgTotalMs)} ms (ভিশন=${"%.2f".format(avgVisionMs)} ms), " +
                    "p50=${"%.2f".format(p50TotalMs)} ms, p95=${"%.2f".format(p95TotalMs)} ms, max=${"%.2f".format(maxTotalMs)} ms"
            )
        }
    }
}

object PluginTrainingEvaluator {

    fun <S : GameState, C> evaluate(
        gameType: String,
        plugin: GamePlugin<S>,
        cases: List<C>,
        caseIdOf: (C) -> String,
        categoryOf: (C) -> String,
        frameLoader: (C) -> PixelFrame,
        groundTruthMatcher: (S, C) -> Pair<Boolean, String>,
        stateTransitionVerifier: ((S, com.rikodev.gamesolver.core.Move) -> S?)? = null,
        passRateBar: Double = 0.95,
        maxAllowedAvgMs: Double = 100.0,
        goal: Goal = Goal()
    ): TrainingEvaluationReport {
        val details = ArrayList<CaseEvaluationDetail>(cases.size)

        for (c in cases) {
            val id = caseIdOf(c)
            val cat = categoryOf(c)
            val frame = frameLoader(c)

            val t0 = System.nanoTime()
            val perceived = plugin.perceive(frame)
            val visionMs = (System.nanoTime() - t0) / 1_000_000.0

            if (perceived == null) {
                details.add(
                    CaseEvaluationDetail(
                        caseId = id,
                        category = cat,
                        matchedExactly = false,
                        returnedSafeUncertain = true,
                        silentWrongRead = false,
                        solvedAndVerified = false,
                        visionMs = visionMs,
                        solverMs = 0.0,
                        diagnosticNote = "Safe Uncertain (বুঝতে পারছি না)"
                    )
                )
                continue
            }

            val (isExact, note) = groundTruthMatcher(perceived, c)
            val s0 = System.nanoTime()
            val moves = if (isExact) plugin.solve(perceived, goal) else emptyList()
            val solverMs = (System.nanoTime() - s0) / 1_000_000.0

            var solvedOk = false
            if (isExact && (perceived.isSolved || moves.isNotEmpty())) {
                if (stateTransitionVerifier != null) {
                    var cur: S? = perceived
                    var allValid = true
                    for (m in moves) {
                        val prev = cur
                        if (prev == null) {
                            allValid = false
                            break
                        }
                        val nxt = stateTransitionVerifier(prev, m)
                        if (nxt == null || !plugin.verify(prev, m, nxt)) {
                            allValid = false
                            break
                        }
                        cur = nxt
                    }
                    solvedOk = allValid && (cur?.isSolved == true)
                } else {
                    solvedOk = true
                }
            }

            details.add(
                CaseEvaluationDetail(
                    caseId = id,
                    category = cat,
                    matchedExactly = isExact,
                    returnedSafeUncertain = false,
                    silentWrongRead = !isExact,
                    solvedAndVerified = solvedOk,
                    visionMs = visionMs,
                    solverMs = solverMs,
                    diagnosticNote = note
                )
            )
        }

        val totals = details.map { it.totalPipelineMs }.sorted()
        val avgVision = if (details.isEmpty()) 0.0 else details.sumOf { it.visionMs } / details.size
        val avgTotal = if (totals.isEmpty()) 0.0 else totals.sum() / totals.size
        val p50 = percentile(totals, 0.50)
        val p95 = percentile(totals, 0.95)
        val maxMs = totals.lastOrNull() ?: 0.0

        return TrainingEvaluationReport(
            gameType = gameType,
            totalCases = details.size,
            exactMatches = details.count { it.matchedExactly },
            safeUncertains = details.count { it.returnedSafeUncertain },
            silentWrongReads = details.count { it.silentWrongRead },
            solvedCases = details.count { it.solvedAndVerified },
            avgVisionMs = avgVision,
            avgTotalMs = avgTotal,
            p50TotalMs = p50,
            p95TotalMs = p95,
            maxTotalMs = maxMs,
            passRateBar = passRateBar,
            maxAllowedAvgMs = maxAllowedAvgMs,
            details = details
        )
    }

    private fun percentile(sortedValues: List<Double>, p: Double): Double {
        if (sortedValues.isEmpty()) return 0.0
        val idx = ((sortedValues.size - 1) * p).toInt().coerceIn(0, sortedValues.lastIndex)
        return sortedValues[idx]
    }
}
