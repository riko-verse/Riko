package com.rikodev.gamesolver.overlay

import android.content.Context
import android.graphics.Color
import android.graphics.PixelFormat
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.view.Gravity
import android.view.WindowManager
import android.widget.TextView
import com.rikodev.gamesolver.core.CoachFeedback
import com.rikodev.gamesolver.core.EmergencyStopController
import com.rikodev.gamesolver.core.HintLevel
import com.rikodev.gamesolver.core.Move
import com.rikodev.gamesolver.core.MoveSink

/**
 * ওভারলে উইন্ডো কন্ট্রোলার + জরুরি স্টপ ভাসমান বোতাম + Coach MoveSink।
 *
 * Android 12+ Untrusted Touch নিয়ম অনুযায়ী:
 * TYPE_APPLICATION_OVERLAY + FLAG_NOT_TOUCHABLE উইন্ডোতে alpha <= 0.8f রাখা বাধ্যতামূলক,
 * যাতে গেমের ওপর আপনার কোনো টাচ ব্লক না হয়।
 */
class CoachOverlayController(
    private val context: Context,
    private val onEmergencyStop: () -> Unit = {}
) : MoveSink {

    private val windowManager = context.getSystemService(Context.WINDOW_SERVICE) as WindowManager
    private val mainHandler = Handler(Looper.getMainLooper())

    private var overlayView: CoachOverlayView? = null
    private var stopButtonView: TextView? = null

    @Volatile
    var hintLevel: HintLevel = HintLevel.MOVE

    fun canDrawOverlays(): Boolean = Settings.canDrawOverlays(context)

    fun show() {
        if (!canDrawOverlays()) return
        mainHandler.post {
            attachHintOverlayIfNeeded()
            attachEmergencyStopButtonIfNeeded()
        }
    }

    fun hide() {
        mainHandler.post {
            overlayView?.let { view ->
                runCatching { windowManager.removeView(view) }
            }
            overlayView = null

            stopButtonView?.let { btn ->
                runCatching { windowManager.removeView(btn) }
            }
            stopButtonView = null
        }
    }

    fun renderFeedback(feedback: CoachFeedback?, pipelineLatencyMs: Double? = null) {
        mainHandler.post {
            overlayView?.updateFeedback(feedback, pipelineLatencyMs)
        }
    }

    fun showUncertain(reasonBn: String = "বুঝতে পারছি না", pipelineLatencyMs: Double? = null) {
        renderFeedback(CoachFeedback.Uncertain(reasonBn), pipelineLatencyMs)
    }

    override suspend fun apply(move: Move) {
        renderFeedback(
            CoachFeedback.ActiveHint(
                move = move,
                hintLevel = hintLevel
            )
        )
    }

    private fun attachHintOverlayIfNeeded() {
        if (overlayView != null) return
        val view = CoachOverlayView(context)
        val type = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
        } else {
            @Suppress("DEPRECATION")
            WindowManager.LayoutParams.TYPE_PHONE
        }

        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.MATCH_PARENT,
            type,
            WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        ).apply {
            // Android 12+ untrusted touch pass-through: alpha অবশ্যই 0.8 বা তার কম হতে হবে
            alpha = PASSTHROUGH_OVERLAY_ALPHA
            gravity = Gravity.TOP or Gravity.START
        }

        windowManager.addView(view, params)
        overlayView = view
    }

    private fun attachEmergencyStopButtonIfNeeded() {
        if (stopButtonView != null) return
        val button = TextView(context).apply {
            text = "স্টপ"
            setTextColor(Color.WHITE)
            textSize = 13f
            setBackgroundColor(Color.argb(225, 198, 40, 40))
            setPadding(26, 14, 26, 14)
            setOnClickListener {
                EmergencyStopController.global.trigger("ভাসমান জরুরি স্টপ বোতাম চাপা হয়েছে")
                hide()
                onEmergencyStop()
            }
        }

        val type = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
        } else {
            @Suppress("DEPRECATION")
            WindowManager.LayoutParams.TYPE_PHONE
        }

        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            type,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.BOTTOM or Gravity.END
            x = 24
            y = 140
        }

        windowManager.addView(button, params)
        stopButtonView = button
    }

    companion object {
        /** Android 12+ এ টাচ পাস-থ্রু নিশ্চিত করতে সর্বোচ্চ 0.8f অনুমোদিত। */
        const val PASSTHROUGH_OVERLAY_ALPHA = 0.78f
    }
}
