package com.rikodev.gamesolver.actuator

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.content.Intent
import android.view.accessibility.AccessibilityEvent
import com.rikodev.gamesolver.core.EmergencyStopController
import com.rikodev.gamesolver.core.ForegroundAppSnapshot
import com.rikodev.gamesolver.core.GesturePerformer
import com.rikodev.gamesolver.core.GesturePlan
import com.rikodev.gamesolver.core.GestureStep
import com.rikodev.gamesolver.core.MoveGesturePlanner
import com.rikodev.gamesolver.core.SafetyGuard
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume

/**
 * প্লেয়ার মোডের AccessibilityService:
 * - dispatchGesture দিয়ে একক চালের জেসচার চালায়
 * - সামনের অ্যাপ বা উইন্ডো বদলালে সাথে সাথে শনাক্ত করে এবং সক্রিয় প্লেয়ার সেশনে Allowlist-এর বাইরে বা পেমেন্ট স্ক্রিন এলেই জরুরি স্টপ ট্রিগার করে।
 */
class GameSolverAccessibilityService : AccessibilityService() {

    override fun onServiceConnected() {
        super.onServiceConnected()
        _instance.value = this
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event == null) return
        if (event.eventType != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) return

        val pkg = event.packageName?.toString()?.takeIf { it.isNotBlank() } ?: return
        val cls = event.className?.toString()

        // আমাদের নিজস্ব ওভারলে ভিউ (TYPE_APPLICATION_OVERLAY) যুক্ত হলে তা আসল সামনের অ্যাপ পরিবর্তন নয়;
        // কিন্তু ব্যবহারকারী MainActivity খুলে অ্যাপে ফিরলে সেটি ধরা হবে।
        if (pkg == packageName && (cls == null || !cls.contains("Activity"))) {
            return
        }

        val snapshot = ForegroundAppSnapshot(
            packageName = pkg,
            windowClassOrTitle = cls
        )
        _foregroundApp.value = snapshot

        // প্লেয়ার সেশন চলাকালে সামনের অ্যাপ বদলালে বা পেমেন্ট স্ক্রিন এলে সাথে সাথে জরুরি স্টপ
        val guard = activeSessionGuard
        if (guard != null) {
            val check = guard.checkSessionAllowed(snapshot.packageName, snapshot.windowClassOrTitle)
            if (check is SafetyGuard.Decision.Blocked) {
                activeEmergencyStop?.trigger(check.reasonBn)
            }
        }
    }

    override fun onInterrupt() {
        activeEmergencyStop?.trigger("অ্যাক্সেসিবিলিটি সার্ভিস ইন্টারাপ্ট হয়েছে")
    }

    override fun onUnbind(intent: Intent?): Boolean {
        _instance.value = null
        activeEmergencyStop?.trigger("অ্যাক্সেসিবিলিটি সার্ভিস বিচ্ছিন্ন হয়েছে")
        return super.onUnbind(intent)
    }

    override fun onDestroy() {
        _instance.value = null
        super.onDestroy()
    }

    suspend fun executeGesturePlan(
        plan: GesturePlan,
        screenWidth: Int,
        screenHeight: Int,
        emergencyStop: EmergencyStopController = EmergencyStopController.global
    ): Boolean {
        for (step in plan.steps) {
            if (emergencyStop.isStopped) return false
            when (step) {
                is GestureStep.Pause -> {
                    val slice = 30L
                    var remaining = step.durationMs
                    while (remaining > 0L) {
                        if (emergencyStop.isStopped) return false
                        val wait = minOf(slice, remaining)
                        delay(wait)
                        remaining -= wait
                    }
                }

                is GestureStep.Dispatch -> {
                    val chain = AndroidGestureBuilder.buildChain(
                        spec = step.gesture,
                        screenWidth = screenWidth,
                        screenHeight = screenHeight
                    )
                    if (!dispatchSingleDescription(chain.initialGesture, emergencyStop)) {
                        return false
                    }
                    for (followUp in chain.followUpGestures) {
                        if (emergencyStop.isStopped) return false
                        if (!dispatchSingleDescription(followUp, emergencyStop)) {
                            return false
                        }
                    }
                }
            }
        }
        return !emergencyStop.isStopped
    }

    private suspend fun dispatchSingleDescription(
        description: GestureDescription,
        emergencyStop: EmergencyStopController
    ): Boolean {
        if (emergencyStop.isStopped) return false
        return suspendCancellableCoroutine { cont ->
            val callback = object : GestureResultCallback() {
                override fun onCompleted(gestureDescription: GestureDescription?) {
                    if (cont.isActive) {
                        cont.resume(!emergencyStop.isStopped)
                    }
                }

                override fun onCancelled(gestureDescription: GestureDescription?) {
                    if (cont.isActive) {
                        cont.resume(false)
                    }
                }
            }

            val accepted = dispatchGesture(description, callback, null)
            if (!accepted && cont.isActive) {
                cont.resume(false)
            }
        }
    }

    companion object {
        private val _instance = MutableStateFlow<GameSolverAccessibilityService?>(null)
        val instance: StateFlow<GameSolverAccessibilityService?> = _instance.asStateFlow()

        private val _foregroundApp = MutableStateFlow(ForegroundAppSnapshot(packageName = null))
        val foregroundApp: StateFlow<ForegroundAppSnapshot> = _foregroundApp.asStateFlow()

        @Volatile
        private var activeSessionGuard: SafetyGuard? = null

        @Volatile
        private var activeEmergencyStop: EmergencyStopController? = null

        fun bindPlayerSafetyWatchdog(
            guard: SafetyGuard,
            emergencyStop: EmergencyStopController,
            initialExpectedPackage: String? = null
        ) {
            if (_foregroundApp.value.packageName == null && initialExpectedPackage != null) {
                _foregroundApp.value = ForegroundAppSnapshot(packageName = initialExpectedPackage)
            }
            activeEmergencyStop = emergencyStop
            activeSessionGuard = guard
        }

        fun clearPlayerSafetyWatchdog() {
            activeSessionGuard = null
            activeEmergencyStop = null
        }
    }
}

/**
 * Player মোডের GesturePerformer (MoveSink ইমপ্লিমেন্টেশন):
 * কোচ মোডের CoachOverlayController-এর সমান্তরাল আউটপুট সিঙ্ক, যা ট্যাপ, হোল্ড, বাঁকা ড্র্যাগ,
 * hold-then-drag (continueStroke) এবং দুই-আঙুলসহ সব জেসচার AccessibilityService দিয়ে চালায়।
 */
class AccessibilityGesturePerformer(
    private val screenWidthProvider: () -> Int,
    private val screenHeightProvider: () -> Int,
    gesturePlanner: MoveGesturePlanner,
    private val emergencyStop: EmergencyStopController = EmergencyStopController.global
) : GesturePerformer(
    gesturePlanner = gesturePlanner,
    actuator = { plan ->
        val service = GameSolverAccessibilityService.instance.value
        val width = screenWidthProvider()
        val height = screenHeightProvider()
        if (service == null || width <= 0 || height <= 0) {
            false
        } else {
            service.executeGesturePlan(
                plan = plan,
                screenWidth = width,
                screenHeight = height,
                emergencyStop = emergencyStop
            )
        }
    },
    screenWidthProvider = screenWidthProvider,
    screenHeightProvider = screenHeightProvider
)
