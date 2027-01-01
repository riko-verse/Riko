package com.rikodev.gamesolver

import com.rikodev.gamesolver.actuator.AccessibilityGesturePerformer
import com.rikodev.gamesolver.actuator.GameSolverAccessibilityService
import com.rikodev.gamesolver.brain.watersort.WaterSortGesturePlanner
import com.rikodev.gamesolver.brain.watersort.WaterSortPlugin
import com.rikodev.gamesolver.capture.ScreenCaptureService
import com.rikodev.gamesolver.core.CoachFeedback
import com.rikodev.gamesolver.core.DemandThrottledFrameSource
import com.rikodev.gamesolver.core.EmergencyStopController
import com.rikodev.gamesolver.core.FrameSettler
import com.rikodev.gamesolver.core.GameProfile
import com.rikodev.gamesolver.core.Goal
import com.rikodev.gamesolver.core.MoveSink
import com.rikodev.gamesolver.core.PlayerLoopEngine
import com.rikodev.gamesolver.core.SafetyGuard
import com.rikodev.gamesolver.overlay.CoachOverlayController
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * প্লেয়ার মোড সেশন সমন্বয়কারী:
 * ScreenCaptureService (চোখ) -> WaterSortPlugin (মাথা) -> AccessibilityGesturePerformer (Player MoveSink)।
 * প্রতি ফ্রেম প্রসেস না করে শুধুমাত্র observe ও থ্রটলড settle ধাপে দরকারমতো ফ্রেম নেয়।
 */
class PlayerSessionCoordinator(
    private val overlayController: CoachOverlayController,
    private val screenWidthProvider: () -> Int,
    private val screenHeightProvider: () -> Int,
    private val emergencyStop: EmergencyStopController = EmergencyStopController.global,
    private val onSessionFinished: (PlayerLoopEngine.LoopResult) -> Unit = {}
) {
    private var scope: CoroutineScope? = null
    private var playerJob: Job? = null

    fun start(targetProfile: GameProfile) {
        stop(resetEmergency = true)

        ScreenCaptureService.frameDemandEnabled = true
        ScreenCaptureService.activeThrottleIntervalMs = targetProfile.throttlePolicy.settlePollIntervalMs

        val guard = SafetyGuard(
            allowedProfiles = mapOf(targetProfile.packageName to targetProfile)
        )
        val plugin = WaterSortPlugin(profile = targetProfile)
        val planner = WaterSortGesturePlanner()

        // মূল প্ল্যানের ধারা ২ অনুযায়ী Player হলো MoveSink-এর দ্বিতীয় ইমপ্লিমেন্টেশন
        val playerMoveSink: MoveSink = AccessibilityGesturePerformer(
            screenWidthProvider = screenWidthProvider,
            screenHeightProvider = screenHeightProvider,
            gesturePlanner = planner,
            emergencyStop = emergencyStop
        )

        val throttledFrames = DemandThrottledFrameSource(
            minIntervalMs = targetProfile.throttlePolicy.settlePollIntervalMs,
            rawFrameProducer = { ScreenCaptureService.latestFrame.value }
        )

        val engine = PlayerLoopEngine(
            plugin = plugin,
            profile = targetProfile,
            safetyGuard = guard,
            moveSink = playerMoveSink,
            gesturePlanner = planner,
            frameSettler = FrameSettler(
                pollIntervalMs = targetProfile.throttlePolicy.settlePollIntervalMs
            ),
            emergencyStop = emergencyStop
        )

        GameSolverAccessibilityService.bindPlayerSafetyWatchdog(
            guard = guard,
            emergencyStop = emergencyStop,
            initialExpectedPackage = targetProfile.packageName
        )

        overlayController.show()
        overlayController.renderFeedback(
            CoachFeedback.PlayerStatus("প্লেয়ার মোড প্রস্তুত হচ্ছে...")
        )

        val sessionScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        scope = sessionScope
        playerJob = sessionScope.launch {
            try {
                var waitAttempts = 0
                while (ScreenCaptureService.latestFrame.value == null &&
                    !emergencyStop.isStopped &&
                    waitAttempts < 25
                ) {
                    delay(80L)
                    waitAttempts++
                }

                val result = engine.run(
                    goal = Goal(goal = "complete_level", noBoosters = true),
                    frameProvider = { throttledFrames.requestFrame() },
                    foregroundAppProvider = { GameSolverAccessibilityService.foregroundApp.value },
                    onEvent = { event -> renderEventOnOverlay(event) }
                )
                onSessionFinished(result)
            } finally {
                ScreenCaptureService.frameDemandEnabled = false
                GameSolverAccessibilityService.clearPlayerSafetyWatchdog()
            }
        }
    }

    fun stop(resetEmergency: Boolean = false) {
        if (!resetEmergency) {
            emergencyStop.trigger("প্লেয়ার সেশন বন্ধ করা হয়েছে")
        }
        ScreenCaptureService.frameDemandEnabled = false
        GameSolverAccessibilityService.clearPlayerSafetyWatchdog()
        playerJob?.cancel()
        playerJob = null
        scope?.cancel()
        scope = null
        if (resetEmergency) {
            emergencyStop.reset()
        } else {
            overlayController.hide()
        }
    }

    private fun renderEventOnOverlay(event: PlayerLoopEngine.LoopStepEvent) {
        when (event) {
            is PlayerLoopEngine.LoopStepEvent.Observed -> Unit

            is PlayerLoopEngine.LoopStepEvent.PlannedSingleMove -> {
                overlayController.renderFeedback(
                    CoachFeedback.PlayerStatus(
                        messageBn = "প্লেয়ার চাল: ${event.move.descriptionBn} (বাকি ~${event.remainingEstimatedMoves})",
                        isWarning = false
                    )
                )
            }

            is PlayerLoopEngine.LoopStepEvent.WaitingForSettle -> {
                overlayController.renderFeedback(
                    CoachFeedback.PlayerStatus(
                        messageBn = "অ্যানিমেশন স্থির হওয়ার অপেক্ষা...",
                        isWarning = false
                    )
                )
            }

            is PlayerLoopEngine.LoopStepEvent.MoveVerified -> {
                overlayController.renderFeedback(
                    CoachFeedback.PlayerStatus(
                        messageBn = "চাল ${event.movesExecuted} সফলভাবে যাচাই হয়েছে",
                        isWarning = false
                    )
                )
            }

            is PlayerLoopEngine.LoopStepEvent.VerificationFailed -> {
                overlayController.renderFeedback(
                    CoachFeedback.PlayerStatus(
                        messageBn = "যাচাই ব্যর্থ (${event.attempt}/${event.maxFailures}): ${event.detailBn}",
                        isWarning = true
                    )
                )
            }

            is PlayerLoopEngine.LoopStepEvent.Finished -> {
                when (val res = event.result) {
                    is PlayerLoopEngine.LoopResult.Completed -> {
                        overlayController.renderFeedback(
                            CoachFeedback.Solved("প্লেয়ার মোড সফল! মোট ${res.movesExecuted} চালে সম্পন্ন")
                        )
                    }

                    is PlayerLoopEngine.LoopResult.Halted -> {
                        overlayController.renderFeedback(
                            CoachFeedback.PlayerStatus(
                                messageBn = "থেমেছে: ${res.reason.messageBn}",
                                isWarning = true
                            )
                        )
                    }
                }
            }
        }
    }
}
