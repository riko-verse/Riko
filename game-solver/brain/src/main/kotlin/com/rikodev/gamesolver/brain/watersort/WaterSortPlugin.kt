package com.rikodev.gamesolver.brain.watersort

import com.rikodev.gamesolver.core.CoachFeedback
import com.rikodev.gamesolver.core.GamePlugin
import com.rikodev.gamesolver.core.GameProfile
import com.rikodev.gamesolver.core.Goal
import com.rikodev.gamesolver.core.HintLevel
import com.rikodev.gamesolver.core.Move
import com.rikodev.gamesolver.core.PixelFrame
import com.rikodev.gamesolver.vision.WaterSortVision

/**
 * Water Sort গেম প্লাগইন:
 * ভিশন (WaterSortVision) + সলভার (WaterSortSolver) + চাল যাচাই (verify) একসাথে যুক্ত করে।
 */
class WaterSortPlugin(
    private val capacity: Int = 4,
    private val profile: GameProfile = GameProfile.defaultWaterSort(),
    private val vision: WaterSortVision = WaterSortVision(
        capacity = capacity,
        boardRegion = profile.board
    ),
    private val solver: WaterSortSolver = WaterSortSolver()
) : GamePlugin<WaterSortState> {

    fun perceiveWithOutcome(frame: PixelFrame): WaterSortVision.PerceptionOutcome =
        vision.perceiveBoard(frame)

    override fun perceive(frame: PixelFrame): WaterSortState? {
        return when (val outcome = vision.perceiveBoard(frame)) {
            is WaterSortVision.PerceptionOutcome.Success -> WaterSortState(
                tubes = outcome.tubesBottomToTop,
                capacity = capacity,
                tubeBoxes = outcome.tubeNormalizedBoxes
            )
            is WaterSortVision.PerceptionOutcome.Uncertain -> null
        }
    }

    override fun solve(state: WaterSortState, goal: Goal): List<Move> {
        return solver.solve(state, maxMoves = goal.maxMoves) ?: emptyList()
    }

    override fun verify(before: WaterSortState, move: Move, after: WaterSortState): Boolean {
        if (move !is WaterSortMove) return false
        if (!before.canPour(move.fromTube, move.toTube)) return false
        val expected = before.applyMove(move.fromTube, move.toTube)
        return expected.tubes == after.tubes
    }

    /**
     * কোচ মোডের জন্য একক ফ্রেম বিশ্লেষণ করে হিন্ট বা "বুঝতে পারছি না" ফিডব্যাক তৈরি করে।
     */
    fun evaluateForCoach(
        frame: PixelFrame,
        hintLevel: HintLevel = HintLevel.MOVE,
        goal: Goal = Goal()
    ): CoachFeedback {
        return when (val outcome = vision.perceiveBoard(frame)) {
            is WaterSortVision.PerceptionOutcome.Uncertain ->
                CoachFeedback.Uncertain(outcome.reasonBn)

            is WaterSortVision.PerceptionOutcome.Success -> {
                val state = WaterSortState(
                    tubes = outcome.tubesBottomToTop,
                    capacity = capacity,
                    tubeBoxes = outcome.tubeNormalizedBoxes
                )
                if (state.isSolved) {
                    return CoachFeedback.Solved()
                }
                val solution = solver.solve(state, maxMoves = goal.maxMoves)
                if (solution.isNullOrEmpty()) {
                    CoachFeedback.NoSolution()
                } else {
                    CoachFeedback.ActiveHint(
                        move = solution.first(),
                        hintLevel = hintLevel,
                        detectedBoxes = outcome.tubeNormalizedBoxes,
                        remainingMoves = solution.size
                    )
                }
            }
        }
    }
}
