package com.rikodev.gamesolver.core

/**
 * প্লেয়ার মোডের মূল অবস্থা-যন্ত্র (State Machine):
 * observe -> plan (on-device solver) -> একটা মাত্র চাল (MoveSink.apply) -> settle -> verify -> recompute।
 *
 * মূল প্ল্যানের ধারা ২ অনুযায়ী ছোট চুক্তি অক্ষুণ্ণ রাখে:
 * GamePlugin (perceive / solve / verify) + MoveSink (কোচ বা প্লেয়ার)।
 */
class PlayerLoopEngine<S : GameState>(
    private val plugin: GamePlugin<S>,
    private val profile: GameProfile,
    private val safetyGuard: SafetyGuard,
    private val moveSink: MoveSink,
    private val gesturePlanner: MoveGesturePlanner? = null,
    private val frameSettler: FrameSettler = FrameSettler(
        pollIntervalMs = profile.throttlePolicy.settlePollIntervalMs
    ),
    private val emergencyStop: EmergencyStopController = EmergencyStopController.global,
    private val maxConsecutiveFailures: Int = 3,
    private val maxTotalAttempts: Int = 150
) {
    /** আগের কনস্ট্রাক্টর সামঞ্জস্যের জন্য: সরাসরি GesturePerformer MoveSink তৈরি করে নেয়। */
    constructor(
        plugin: GamePlugin<S>,
        profile: GameProfile,
        safetyGuard: SafetyGuard,
        gesturePlanner: MoveGesturePlanner,
        actuator: GestureActuator,
        frameSettler: FrameSettler = FrameSettler(
            pollIntervalMs = profile.throttlePolicy.settlePollIntervalMs
        ),
        emergencyStop: EmergencyStopController = EmergencyStopController.global,
        maxConsecutiveFailures: Int = 3,
        maxTotalAttempts: Int = 150
    ) : this(
        plugin = plugin,
        profile = profile,
        safetyGuard = safetyGuard,
        moveSink = GesturePerformer(gesturePlanner = gesturePlanner, actuator = actuator),
        gesturePlanner = gesturePlanner,
        frameSettler = frameSettler,
        emergencyStop = emergencyStop,
        maxConsecutiveFailures = maxConsecutiveFailures,
        maxTotalAttempts = maxTotalAttempts
    )

    sealed interface HaltReason {
        val messageBn: String

        data class EmergencyStopped(override val messageBn: String) : HaltReason
        data class SafetyBlocked(override val messageBn: String) : HaltReason
        data class UncertainBoard(override val messageBn: String) : HaltReason
        data class NoSolution(override val messageBn: String) : HaltReason
        data class MissingMoveCoordinates(override val messageBn: String) : HaltReason
        data class ConsecutiveFailuresExceeded(
            val failureCount: Int,
            override val messageBn: String
        ) : HaltReason
        data class AttemptLimitExceeded(override val messageBn: String) : HaltReason
    }

    sealed interface LoopResult {
        data class Completed(
            val movesExecuted: Int,
            val totalAttempts: Int
        ) : LoopResult

        data class Halted(
            val reason: HaltReason,
            val movesExecuted: Int,
            val consecutiveFailures: Int
        ) : LoopResult
    }

    sealed interface LoopStepEvent {
        data class Observed(val stateText: String) : LoopStepEvent
        data class PlannedSingleMove(val move: Move, val remainingEstimatedMoves: Int) : LoopStepEvent
        data class WaitingForSettle(val move: Move) : LoopStepEvent
        data class MoveVerified(val move: Move, val movesExecuted: Int) : LoopStepEvent
        data class VerificationFailed(val attempt: Int, val maxFailures: Int, val detailBn: String) : LoopStepEvent
        data class Finished(val result: LoopResult) : LoopStepEvent
    }

    suspend fun run(
        goal: Goal = Goal(),
        frameProvider: suspend () -> PixelFrame?,
        foregroundAppProvider: () -> ForegroundAppSnapshot,
        onEvent: (LoopStepEvent) -> Unit = {}
    ): LoopResult {
        var movesExecuted = 0
        var consecutiveFailures = 0
        var totalAttempts = 0
        var verifiedSettledFrame: PixelFrame? = null

        fun checkAbortOrSafety(): HaltReason? {
            if (emergencyStop.isStopped) {
                val msg = emergencyStop.stopReasonBn.value ?: "জরুরি স্টপ চাপা হয়েছে"
                return HaltReason.EmergencyStopped(msg)
            }
            val fg = foregroundAppProvider()
            val decision = safetyGuard.checkSessionAllowed(fg.packageName, fg.windowClassOrTitle)
            if (decision is SafetyGuard.Decision.Blocked) {
                return HaltReason.SafetyBlocked(decision.reasonBn)
            }
            return null
        }

        while (totalAttempts < maxTotalAttempts) {
            checkAbortOrSafety()?.let { reason ->
                return finishWith(LoopResult.Halted(reason, movesExecuted, consecutiveFailures), onEvent)
            }

            // ১. দেখো (Observe — দরকারমতো একটি ফ্রেম নেওয়া)
            val frame = verifiedSettledFrame ?: frameProvider()
            verifiedSettledFrame = null

            if (frame == null) {
                val reason = HaltReason.UncertainBoard("বুঝতে পারছি না: স্ক্রিন ফ্রেম পাওয়া যায়নি — ট্যাপ বন্ধ")
                return finishWith(LoopResult.Halted(reason, movesExecuted, consecutiveFailures), onEvent)
            }

            val beforeState = plugin.perceive(frame)
            if (beforeState == null) {
                val reason = HaltReason.UncertainBoard("বোর্ড বুঝতে পারছি না — আন্দাজে ট্যাপ না করে থামা হয়েছে")
                return finishWith(LoopResult.Halted(reason, movesExecuted, consecutiveFailures), onEvent)
            }

            onEvent(LoopStepEvent.Observed(beforeState.toDisplayText()))

            if (beforeState.isSolved) {
                return finishWith(LoopResult.Completed(movesExecuted, totalAttempts), onEvent)
            }

            // ২. পরিকল্পনা করো (Plan — শুধুমাত্র অন-ডিভাইস সলভার)
            val solution = plugin.solve(beforeState, goal)
            if (solution.isEmpty()) {
                val reason = HaltReason.NoSolution("এই অবস্থা থেকে কোনো সমাধান পাওয়া যায়নি")
                return finishWith(LoopResult.Halted(reason, movesExecuted, consecutiveFailures), onEvent)
            }

            // ৩. একটা মাত্র চাল নাও এবং MoveSink.apply(singleMove) দিয়ে চালাও
            val singleMove = solution.first()
            if (singleMove.sourcePoint == null || singleMove.targetPoint == null) {
                val reason = HaltReason.MissingMoveCoordinates("চালের স্ক্রিন স্থানাঙ্ক নির্ধারণ করা যায়নি")
                return finishWith(LoopResult.Halted(reason, movesExecuted, consecutiveFailures), onEvent)
            }

            checkAbortOrSafety()?.let { reason ->
                return finishWith(LoopResult.Halted(reason, movesExecuted, consecutiveFailures), onEvent)
            }
            val fgNow = foregroundAppProvider()
            val moveCheck = safetyGuard.checkMoveAllowed(fgNow.packageName, singleMove, fgNow.windowClassOrTitle)
            if (moveCheck is SafetyGuard.Decision.Blocked) {
                val reason = HaltReason.SafetyBlocked(moveCheck.reasonBn)
                return finishWith(LoopResult.Halted(reason, movesExecuted, consecutiveFailures), onEvent)
            }

            if (gesturePlanner != null) {
                val planned = gesturePlanner.plan(singleMove)
                    ?: return finishWith(
                        LoopResult.Halted(
                            HaltReason.MissingMoveCoordinates("চালের জেসচার প্ল্যান তৈরি করা যায়নি"),
                            movesExecuted,
                            consecutiveFailures
                        ),
                        onEvent
                    )
                val planCheck = safetyGuard.checkGesturePlanAllowed(
                    fgNow.packageName,
                    planned,
                    fgNow.windowClassOrTitle
                )
                if (planCheck is SafetyGuard.Decision.Blocked) {
                    val reason = HaltReason.SafetyBlocked(planCheck.reasonBn)
                    return finishWith(LoopResult.Halted(reason, movesExecuted, consecutiveFailures), onEvent)
                }
            }

            onEvent(LoopStepEvent.PlannedSingleMove(singleMove, solution.size))
            totalAttempts++

            val dispatched = try {
                moveSink.apply(singleMove)
                true
            } catch (_: GestureDispatchException) {
                false
            }

            checkAbortOrSafety()?.let { reason ->
                return finishWith(LoopResult.Halted(reason, movesExecuted, consecutiveFailures), onEvent)
            }

            if (!dispatched) {
                consecutiveFailures++
                onEvent(
                    LoopStepEvent.VerificationFailed(
                        attempt = consecutiveFailures,
                        maxFailures = maxConsecutiveFailures,
                        detailBn = "MoveSink জেসচার পাঠানো ব্যর্থ হয়েছে"
                    )
                )
                if (consecutiveFailures >= maxConsecutiveFailures) {
                    val reason = HaltReason.ConsecutiveFailuresExceeded(
                        failureCount = consecutiveFailures,
                        messageBn = "পরপর $consecutiveFailures বার ব্যর্থ হওয়ায় প্লেয়ার মোড থামানো হয়েছে"
                    )
                    return finishWith(LoopResult.Halted(reason, movesExecuted, consecutiveFailures), onEvent)
                }
                continue
            }

            // ৪. অ্যানিমেশন থামা পর্যন্ত থ্রটলড অপেক্ষা (Settle)
            onEvent(LoopStepEvent.WaitingForSettle(singleMove))
            val settleResult = frameSettler.awaitSettled(
                boardRect = profile.board,
                initialSettleMs = profile.settleMs,
                frameProvider = frameProvider,
                shouldAbort = { checkAbortOrSafety() != null }
            )

            checkAbortOrSafety()?.let { reason ->
                return finishWith(LoopResult.Halted(reason, movesExecuted, consecutiveFailures), onEvent)
            }

            val settledFrame = when (settleResult) {
                is FrameSettler.SettleResult.Aborted -> {
                    val reason = checkAbortOrSafety()
                        ?: HaltReason.EmergencyStopped("অপেক্ষা চলাকালীন সেশন বন্ধ হয়েছে")
                    return finishWith(LoopResult.Halted(reason, movesExecuted, consecutiveFailures), onEvent)
                }

                is FrameSettler.SettleResult.TimedOut -> {
                    consecutiveFailures++
                    onEvent(
                        LoopStepEvent.VerificationFailed(
                            attempt = consecutiveFailures,
                            maxFailures = maxConsecutiveFailures,
                            detailBn = "নির্ধারিত সময়ে অ্যানিমেশন স্থির হয়নি"
                        )
                    )
                    if (consecutiveFailures >= maxConsecutiveFailures) {
                        val reason = HaltReason.ConsecutiveFailuresExceeded(
                            failureCount = consecutiveFailures,
                            messageBn = "পরপর $consecutiveFailures বার ফ্রেম স্থির/যাচাই ব্যর্থ হওয়ায় থামানো হয়েছে"
                        )
                        return finishWith(LoopResult.Halted(reason, movesExecuted, consecutiveFailures), onEvent)
                    }
                    continue
                }

                is FrameSettler.SettleResult.Settled -> settleResult.frame
            }

            // ৫. প্রত্যাশিত অবস্থা এলো কিনা মেলাও (Verify)
            val afterState = plugin.perceive(settledFrame)
            if (afterState == null) {
                val reason = HaltReason.UncertainBoard("চালের পরের বোর্ড বুঝতে পারছি না — নিরাপত্তার জন্য থামা হয়েছে")
                return finishWith(LoopResult.Halted(reason, movesExecuted, consecutiveFailures), onEvent)
            }

            val verified = plugin.verify(beforeState, singleMove, afterState)
            if (verified) {
                consecutiveFailures = 0
                movesExecuted++
                onEvent(LoopStepEvent.MoveVerified(singleMove, movesExecuted))
                if (afterState.isSolved) {
                    return finishWith(LoopResult.Completed(movesExecuted, totalAttempts), onEvent)
                }
                verifiedSettledFrame = settledFrame
            } else {
                // ৬. না মিললে ব্যর্থতা গণনা ও পরের ইটারেশনে নতুন করে হিসাব (Recompute); ৩ বার হলে থামা
                consecutiveFailures++
                onEvent(
                    LoopStepEvent.VerificationFailed(
                        attempt = consecutiveFailures,
                        maxFailures = maxConsecutiveFailures,
                        detailBn = "প্রত্যাশিত বোর্ড অবস্থা মেলেনি"
                    )
                )
                if (consecutiveFailures >= maxConsecutiveFailures) {
                    val reason = HaltReason.ConsecutiveFailuresExceeded(
                        failureCount = consecutiveFailures,
                        messageBn = "পরপর $consecutiveFailures বার প্রত্যাশিত অবস্থা না মেলায় প্লেয়ার মোড থামানো হয়েছে"
                    )
                    return finishWith(LoopResult.Halted(reason, movesExecuted, consecutiveFailures), onEvent)
                }
                verifiedSettledFrame = settledFrame
            }
        }

        val reason = HaltReason.AttemptLimitExceeded("সর্বোচ্চ চাল সীমা ($maxTotalAttempts) অতিক্রম করায় থামানো হয়েছে")
        return finishWith(LoopResult.Halted(reason, movesExecuted, consecutiveFailures), onEvent)
    }

    private fun finishWith(
        result: LoopResult,
        onEvent: (LoopStepEvent) -> Unit
    ): LoopResult {
        onEvent(LoopStepEvent.Finished(result))
        return result
    }
}
