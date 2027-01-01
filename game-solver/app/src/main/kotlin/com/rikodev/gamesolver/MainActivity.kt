package com.rikodev.gamesolver

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.media.projection.MediaProjectionManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.view.Gravity
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import com.rikodev.gamesolver.actuator.GameSolverAccessibilityService
import com.rikodev.gamesolver.capture.ScreenCaptureService
import com.rikodev.gamesolver.core.EmergencyStopController
import com.rikodev.gamesolver.core.GameProfile
import com.rikodev.gamesolver.core.HintLevel
import com.rikodev.gamesolver.core.PlayerLoopEngine
import com.rikodev.gamesolver.overlay.CoachOverlayController

/**
 * গেম সলভার অ্যাপ কন্ট্রোল স্ক্রিন (কোচ মোড + প্লেয়ার মোড):
 * - ওভারলে এবং AccessibilityService অনুমতি যাচাই
 * - ব্যবহারকারীর নির্ধারিত গেম প্যাকেজ Allowlist
 * - প্রতি সেশনে নতুন MediaProjection অনুমতি চাওয়া (Android 14+ নিয়ম)
 * - জরুরি স্টপ (ভাসমান বোতাম + নোটিফিকেশন + অ্যাপ বোতাম)
 */
class MainActivity : Activity() {

    private enum class RunMode { COACH, PLAYER }

    private lateinit var overlayController: CoachOverlayController
    private lateinit var coachCoordinator: CoachSessionCoordinator
    private lateinit var playerCoordinator: PlayerSessionCoordinator
    private lateinit var statusText: TextView
    private lateinit var packageInput: EditText

    private var pendingMode: RunMode = RunMode.COACH

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        overlayController = CoachOverlayController(
            context = applicationContext,
            onEmergencyStop = { stopAllSessions("ভাসমান জরুরি স্টপ বোতামে বন্ধ করা হয়েছে") }
        )
        coachCoordinator = CoachSessionCoordinator(overlayController = overlayController)
        playerCoordinator = PlayerSessionCoordinator(
            overlayController = overlayController,
            screenWidthProvider = { resources.displayMetrics.widthPixels },
            screenHeightProvider = { resources.displayMetrics.heightPixels },
            onSessionFinished = { result ->
                runOnUiThread {
                    statusText.text = when (result) {
                        is PlayerLoopEngine.LoopResult.Completed ->
                            "অবস্থা: প্লেয়ার মোডে ${result.movesExecuted} চালে লেভেল সম্পন্ন!"
                        is PlayerLoopEngine.LoopResult.Halted ->
                            "অবস্থা: প্লেয়ার থেমেছে — ${result.reason.messageBn}"
                    }
                }
            }
        )

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(48, 80, 48, 48)
            setBackgroundColor(Color.rgb(18, 22, 34))
        }

        val title = TextView(this).apply {
            text = "গেম সলভার — কোচ ও প্লেয়ার মোড (Water Sort)"
            textSize = 20f
            setTextColor(Color.WHITE)
            setPadding(0, 0, 0, 20)
        }

        statusText = TextView(this).apply {
            text = "অবস্থা: প্রস্তুত"
            textSize = 14f
            setTextColor(Color.rgb(180, 210, 255))
            setPadding(0, 0, 0, 24)
        }

        val pkgLabel = TextView(this).apply {
            text = "Allowlist গেম প্যাকেজ (শুধু এই গেমে কাজ করবে):"
            textSize = 13f
            setTextColor(Color.rgb(200, 205, 220))
        }

        packageInput = EditText(this).apply {
            setText("com.example.watersort")
            setTextColor(Color.WHITE)
            setHintTextColor(Color.GRAY)
            hint = "যেমন: com.example.watersort"
        }

        val overlayBtn = Button(this).apply {
            text = "১. ওভারলে অনুমতি দিন"
            setOnClickListener { requestOverlayPermission() }
        }

        val accessibilityBtn = Button(this).apply {
            text = "২. প্লেয়ার মোডের Accessibility অনুমতি দিন"
            setOnClickListener { openAccessibilitySettings() }
        }

        val sideloadNote = TextView(this).apply {
            text = "Sideload নোট: APK থেকে ইনস্টল করলে Android 13+-এ প্রথমে App info -> ⋮ -> Allow restricted settings চাপুন, তারপর Accessibility চালু করুন। মাল্টিপ্লেয়ার ডিফল্টে বন্ধ (শুধু নিজের প্রাইভেট রুমে ও জেনে-রাজি বন্ধুদের সাথে অনুমোদিত)।"
            textSize = 12f
            setTextColor(Color.rgb(255, 218, 140))
            setPadding(0, 12, 0, 16)
        }

        val hintCycleBtn = Button(this).apply {
            text = "কোচ হিন্ট ধাপ: ২. চাল (তীর + হাইলাইট)"
            setOnClickListener {
                val next = when (coachCoordinator.hintLevel) {
                    HintLevel.NUDGE -> HintLevel.MOVE
                    HintLevel.MOVE -> HintLevel.EXPLANATION
                    HintLevel.EXPLANATION -> HintLevel.NUDGE
                }
                coachCoordinator.hintLevel = next
                text = when (next) {
                    HintLevel.NUDGE -> "কোচ হিন্ট ধাপ: ১. ইশারা"
                    HintLevel.MOVE -> "কোচ হিন্ট ধাপ: ২. চাল (তীর + হাইলাইট)"
                    HintLevel.EXPLANATION -> "কোচ হিন্ট ধাপ: ৩. বাংলা ব্যাখ্যাসহ চাল"
                }
            }
        }

        val startCoachBtn = Button(this).apply {
            text = "কোচ মোড চালু করুন (শুধু হিন্ট)"
            setOnClickListener { prepareAndRequestCapture(RunMode.COACH) }
        }

        val startPlayerBtn = Button(this).apply {
            text = "প্লেয়ার মোড চালু করুন (নিজে চাল দেবে)"
            setOnClickListener { prepareAndRequestCapture(RunMode.PLAYER) }
        }

        val stopBtn = Button(this).apply {
            text = "জরুরি স্টপ"
            setOnClickListener { stopAllSessions("জরুরি স্টপ বোতামে বন্ধ করা হয়েছে") }
        }

        root.addView(title)
        root.addView(statusText)
        root.addView(pkgLabel)
        root.addView(packageInput)
        root.addView(overlayBtn)
        root.addView(accessibilityBtn)
        root.addView(sideloadNote)
        root.addView(hintCycleBtn)
        root.addView(startCoachBtn)
        root.addView(startPlayerBtn)
        root.addView(stopBtn)
        setContentView(root)
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == REQUEST_MEDIA_PROJECTION) {
            if (resultCode == RESULT_OK && data != null) {
                val allowedPkg = currentAllowedPackage()
                if (allowedPkg == null) {
                    statusText.text = "অবস্থা: বৈধ গেম প্যাকেজের নাম লিখুন"
                    return
                }
                val profile = GameProfile.defaultWaterSort(packageName = allowedPkg)
                EmergencyStopController.global.reset()

                val metrics = resources.displayMetrics
                val startIntent = ScreenCaptureService.createStartIntent(
                    context = this,
                    resultCode = resultCode,
                    resultData = data,
                    width = metrics.widthPixels,
                    height = metrics.heightPixels,
                    densityDpi = metrics.densityDpi
                )
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    startForegroundService(startIntent)
                } else {
                    startService(startIntent)
                }

                when (pendingMode) {
                    RunMode.COACH -> {
                        playerCoordinator.stop(resetEmergency = true)
                        coachCoordinator = CoachSessionCoordinator(
                            overlayController = overlayController,
                            targetProfile = profile
                        ).also {
                            it.activeForegroundPackage = allowedPkg
                            it.start()
                        }
                        statusText.text = "অবস্থা: কোচ মোড চালু আছে ($allowedPkg)"
                    }

                    RunMode.PLAYER -> {
                        coachCoordinator.stop()
                        playerCoordinator.start(targetProfile = profile)
                        statusText.text = "অবস্থা: প্লেয়ার মোড চালু আছে ($allowedPkg)"
                    }
                }
            } else {
                statusText.text = "অবস্থা: স্ক্রিন শেয়ার অনুমতি দেওয়া হয়নি"
            }
        }
    }

    private fun currentAllowedPackage(): String? =
        packageInput.text?.toString()?.trim()?.takeIf { it.contains('.') && !it.contains(' ') }

    private fun requestOverlayPermission() {
        if (Settings.canDrawOverlays(this)) {
            statusText.text = "অবস্থা: ওভারলে অনুমতি ইতোমধ্যে দেওয়া আছে"
            return
        }
        val intent = Intent(
            Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
            Uri.parse("package:$packageName")
        )
        startActivity(intent)
    }

    private fun openAccessibilitySettings() {
        if (GameSolverAccessibilityService.instance.value != null) {
            statusText.text = "অবস্থা: প্লেয়ার মোডের Accessibility সার্ভিস চালু আছে"
            return
        }
        startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
    }

    private fun prepareAndRequestCapture(mode: RunMode) {
        if (currentAllowedPackage() == null) {
            statusText.text = "অবস্থা: Allowlist-এ বৈধ গেম প্যাকেজ দিন"
            return
        }
        if (!Settings.canDrawOverlays(this)) {
            statusText.text = "অবস্থা: আগে ওভারলে অনুমতি দিন"
            requestOverlayPermission()
            return
        }
        if (mode == RunMode.PLAYER && GameSolverAccessibilityService.instance.value == null) {
            statusText.text = "অবস্থা: প্লেয়ার মোডের জন্য আগে Accessibility সার্ভিস চালু করুন"
            openAccessibilitySettings()
            return
        }
        pendingMode = mode
        val manager = getSystemService(Context.MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
        @Suppress("DEPRECATION")
        startActivityForResult(manager.createScreenCaptureIntent(), REQUEST_MEDIA_PROJECTION)
    }

    private fun stopAllSessions(reasonBn: String) {
        EmergencyStopController.global.trigger(reasonBn)
        coachCoordinator.stop()
        playerCoordinator.stop(resetEmergency = false)
        startService(ScreenCaptureService.createStopIntent(this))
        statusText.text = "অবস্থা: $reasonBn"
    }

    override fun onDestroy() {
        if (isFinishing) {
            coachCoordinator.stop()
            playerCoordinator.stop(resetEmergency = false)
        }
        super.onDestroy()
    }

    companion object {
        private const val REQUEST_MEDIA_PROJECTION = 2001
    }
}
