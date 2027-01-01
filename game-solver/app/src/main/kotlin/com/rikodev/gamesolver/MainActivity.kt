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
import android.widget.LinearLayout
import android.widget.TextView
import com.rikodev.gamesolver.capture.ScreenCaptureService
import com.rikodev.gamesolver.core.HintLevel
import com.rikodev.gamesolver.overlay.CoachOverlayController

/**
 * কোচ মোড MVP কন্ট্রোল স্ক্রিন:
 * - ওভারলে অনুমতি যাচাই
 * - প্রতি সেশনে নতুন MediaProjection অনুমতি চাওয়া (Android 14+ নিয়ম)
 * - হিন্টের তিন ধাপ নির্বাচন (ইশারা / চাল / ব্যাখ্যা)
 * - জরুরি স্টপ
 */
class MainActivity : Activity() {

    private lateinit var overlayController: CoachOverlayController
    private lateinit var coordinator: CoachSessionCoordinator
    private lateinit var statusText: TextView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        overlayController = CoachOverlayController(
            context = applicationContext,
            onEmergencyStop = { stopCoachSession() }
        )
        coordinator = CoachSessionCoordinator(overlayController = overlayController)

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(48, 96, 48, 48)
            setBackgroundColor(Color.rgb(18, 22, 34))
        }

        val title = TextView(this).apply {
            text = "গেম সলভার — কোচ মোড (Water Sort)"
            textSize = 21f
            setTextColor(Color.WHITE)
            setPadding(0, 0, 0, 24)
        }

        statusText = TextView(this).apply {
            text = "অবস্থা: প্রস্তুত"
            textSize = 15f
            setTextColor(Color.rgb(180, 210, 255))
            setPadding(0, 0, 0, 36)
        }

        val overlayBtn = Button(this).apply {
            text = "১. ওভারলে অনুমতি দিন"
            setOnClickListener { requestOverlayPermission() }
        }

        val hintCycleBtn = Button(this).apply {
            text = "হিন্ট ধাপ: ২. চাল (তীর + হাইলাইট)"
            setOnClickListener {
                val next = when (coordinator.hintLevel) {
                    HintLevel.NUDGE -> HintLevel.MOVE
                    HintLevel.MOVE -> HintLevel.EXPLANATION
                    HintLevel.EXPLANATION -> HintLevel.NUDGE
                }
                coordinator.hintLevel = next
                text = when (next) {
                    HintLevel.NUDGE -> "হিন্ট ধাপ: ১. ইশারা"
                    HintLevel.MOVE -> "হিন্ট ধাপ: ২. চাল (তীর + হাইলাইট)"
                    HintLevel.EXPLANATION -> "হিন্ট ধাপ: ৩. বাংলা ব্যাখ্যাসহ চাল"
                }
            }
        }

        val startBtn = Button(this).apply {
            text = "২. কোচ মোড চালু করুন"
            setOnClickListener { startCoachSession() }
        }

        val stopBtn = Button(this).apply {
            text = "জরুরি স্টপ"
            setOnClickListener { stopCoachSession() }
        }

        root.addView(title)
        root.addView(statusText)
        root.addView(overlayBtn)
        root.addView(hintCycleBtn)
        root.addView(startBtn)
        root.addView(stopBtn)
        setContentView(root)
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == REQUEST_MEDIA_PROJECTION) {
            if (resultCode == RESULT_OK && data != null) {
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
                coordinator.start()
                statusText.text = "অবস্থা: কোচ মোড চালু আছে"
            } else {
                statusText.text = "অবস্থা: স্ক্রিন শেয়ার অনুমতি দেওয়া হয়নি"
            }
        }
    }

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

    private fun startCoachSession() {
        if (!Settings.canDrawOverlays(this)) {
            statusText.text = "অবস্থা: আগে ওভারলে অনুমতি দিন"
            requestOverlayPermission()
            return
        }
        val manager = getSystemService(Context.MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
        @Suppress("DEPRECATION")
        startActivityForResult(manager.createScreenCaptureIntent(), REQUEST_MEDIA_PROJECTION)
    }

    private fun stopCoachSession() {
        coordinator.stop()
        startService(ScreenCaptureService.createStopIntent(this))
        statusText.text = "অবস্থা: কোচ মোড বন্ধ করা হয়েছে"
    }

    override fun onDestroy() {
        if (isFinishing) {
            coordinator.stop()
        }
        super.onDestroy()
    }

    companion object {
        private const val REQUEST_MEDIA_PROJECTION = 2001
    }
}
