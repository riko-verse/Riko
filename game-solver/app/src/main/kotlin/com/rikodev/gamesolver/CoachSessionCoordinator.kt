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
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch

/**
 * কোচ মোডের মূল সমন্বয়কারী:
 * ScreenCaptureService (চোখ) -> WaterSortPlugin (মাথা) -> CoachOverlayController (কোচ আউটপুট)।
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
        val sessionScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        scope = sessionScope
        overlayController.hintLevel = hintLevel
        overlayController.show()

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
                }

                overlayController.renderFeedback(feedback, totalMs)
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
