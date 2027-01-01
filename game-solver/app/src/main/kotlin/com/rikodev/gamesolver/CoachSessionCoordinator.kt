package com.rikodev.gamesolver

import com.rikodev.gamesolver.brain.watersort.WaterSortPlugin
import com.rikodev.gamesolver.capture.ScreenCaptureService
import com.rikodev.gamesolver.core.CoachFeedback
import com.rikodev.gamesolver.core.GameProfile
import com.rikodev.gamesolver.core.Goal
import com.rikodev.gamesolver.core.HintLevel
import com.rikodev.gamesolver.core.SafetyGuard
import com.rikodev.gamesolver.overlay.CoachOverlayController
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch

/**
 * কোচ মোডের মূল সমন্বয়কারী:
 * ScreenCaptureService (চোখ) -> WaterSortPlugin (মাথা) -> CoachOverlayController (Coach MoveSink)।
 * ব্যাটারি বাঁচাতে বোর্ড অপরিবর্তিত থাকলে স্বয়ংক্রিয়ভাবে idle backoff বিরতি দেয়।
 */
class CoachSessionCoordinator(
    private val overlayController: CoachOverlayController,
    private val targetProfile: GameProfile = GameProfile.defaultWaterSort(),
    private val plugin: WaterSortPlugin = WaterSortPlugin(profile = targetProfile)
) {
    private val safetyGuard = SafetyGuard(
        allowedProfiles = mapOf(targetProfile.packageName to targetProfile)
    )
    private var scope: CoroutineScope? = null
    private var loopJob: Job? = null

    @Volatile
    var activeForegroundPackage: String = targetProfile.packageName

    @Volatile
    var hintLevel: HintLevel = HintLevel.MOVE
        set(value) {
            field = value
            overlayController.hintLevel = value
        }

    fun start() {
        stop()
        ScreenCaptureService.frameDemandEnabled = true
        ScreenCaptureService.activeThrottleIntervalMs = targetProfile.throttlePolicy.minCaptureIntervalMs

        val sessionScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        scope = sessionScope
        overlayController.hintLevel = hintLevel
        overlayController.show()

        var lastStateSignature: String? = null

        loopJob = sessionScope.launch {
            ScreenCaptureService.latestFrame.collectLatest { frame ->
                if (frame == null) return@collectLatest

                val sessionCheck = safetyGuard.checkSessionAllowed(activeForegroundPackage)
                if (sessionCheck is SafetyGuard.Decision.Blocked) {
                    overlayController.showUncertain(sessionCheck.reasonBn)
                    return@collectLatest
                }

                val t0 = System.nanoTime()
                val feedback = plugin.evaluateForCoach(
                    frame = frame,
                    hintLevel = hintLevel,
                    goal = Goal(goal = "complete_level", noBoosters = true)
                )
                val brainMs = (System.nanoTime() - t0) / 1_000_000.0
                val captureMs = ScreenCaptureService.latestMetrics.value?.captureToPixelFrameMs ?: 0.0
                val totalMs = captureMs + brainMs

                if (feedback is CoachFeedback.ActiveHint) {
                    val moveCheck = safetyGuard.checkMoveAllowed(activeForegroundPackage, feedback.move)
                    if (moveCheck is SafetyGuard.Decision.Blocked) {
                        overlayController.showUncertain(moveCheck.reasonBn, totalMs)
                        return@collectLatest
                    }
                    // একই হিন্ট বারবার থাকলে ক্যাপচার থ্রটল বাড়িয়ে ফোন ঠান্ডা রাখা
                    val sig = feedback.move.descriptionBn
                    ScreenCaptureService.activeThrottleIntervalMs = if (sig == lastStateSignature) {
                        targetProfile.throttlePolicy.coachIdleBackoffMs
                    } else {
                        lastStateSignature = sig
                        targetProfile.throttlePolicy.minCaptureIntervalMs
                    }
                } else {
                    lastStateSignature = null
                    ScreenCaptureService.activeThrottleIntervalMs = targetProfile.throttlePolicy.minCaptureIntervalMs
                }

                overlayController.renderFeedback(feedback, totalMs)
                delay(targetProfile.throttlePolicy.minCaptureIntervalMs)
            }
        }
    }

    fun stop() {
        loopJob?.cancel()
        loopJob = null
        scope?.cancel()
        scope = null
        overlayController.hide()
    }
}
