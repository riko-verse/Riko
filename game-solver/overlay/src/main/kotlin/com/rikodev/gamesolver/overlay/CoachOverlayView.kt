package com.rikodev.gamesolver.overlay

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.DashPathEffect
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.view.View
import com.rikodev.gamesolver.core.CoachFeedback
import com.rikodev.gamesolver.core.HintLevel
import com.rikodev.gamesolver.core.NormalizedPoint
import com.rikodev.gamesolver.core.NormalizedRect
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin

/**
 * কোচ মোডের টাচ-পাসথ্রু ক্যানভাস ভিউ।
 * - কখনো বোর্ডের ভেতরের টাইল বা ওপরের স্কোর/লেভেল বার ঢাকে না (শুধু বাইরের বর্ডার ও রিমে তীর আঁকে)
 * - তিন ধাপের হিন্ট (NUDGE / MOVE / EXPLANATION) এবং অনিশ্চয়তায় "বুঝতে পারছি না" দেখায়
 */
class CoachOverlayView(context: Context) : View(context) {

    private var feedback: CoachFeedback? = null
    private var latencyText: String? = null

    private val detectedBoxPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 3f
        color = Color.argb(110, 140, 200, 255)
        pathEffect = DashPathEffect(floatArrayOf(10f, 8f), 0f)
    }

    private val sourceBorderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 8f
        color = Color.rgb(0, 230, 118)
    }

    private val targetBorderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 8f
        color = Color.rgb(255, 214, 0)
    }

    private val arrowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 9f
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
        color = Color.rgb(0, 229, 255)
    }

    private val bannerBgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = Color.argb(210, 18, 24, 38)
    }

    private val uncertainBgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = Color.argb(220, 120, 32, 32)
    }

    private val bannerTextPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        textSize = 34f
        textAlign = Paint.Align.CENTER
    }

    private val metricsTextPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.argb(210, 180, 255, 200)
        textSize = 24f
        textAlign = Paint.Align.LEFT
    }

    private val arrowPath = Path()
    private val rectBuffer = RectF()

    fun updateFeedback(newFeedback: CoachFeedback?, pipelineLatencyMs: Double? = null) {
        feedback = newFeedback
        latencyText = pipelineLatencyMs?.let { String.format("পাইপলাইন: %.1f ms", it) }
        postInvalidateOnAnimation()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) return

        // গেম বোর্ডের (y: 14%..83%) সম্পূর্ণ বাইরে ওপরের নিরাপদ অংশে স্ট্যাটাস পিল (y ≈ 8.5%..13%)
        latencyText?.let {
            canvas.drawText(it, w * 0.04f, h * 0.088f, metricsTextPaint)
        }

        when (val current = feedback) {
            null -> Unit

            is CoachFeedback.Uncertain -> {
                drawSafeBanner(canvas, w, h, current.reasonBn, isWarning = true)
            }

            is CoachFeedback.Solved -> {
                drawSafeBanner(canvas, w, h, current.messageBn, isWarning = false)
            }

            is CoachFeedback.NoSolution -> {
                drawSafeBanner(canvas, w, h, current.messageBn, isWarning = true)
            }

            is CoachFeedback.PlayerStatus -> {
                drawSafeBanner(canvas, w, h, current.messageBn, isWarning = current.isWarning)
            }

            is CoachFeedback.ActiveHint -> {
                for (box in current.detectedBoxes) {
                    setExpandedBorderRect(box, w, h, paddingPx = 4f)
                    canvas.drawRoundRect(rectBuffer, 18f, 18f, detectedBoxPaint)
                }

                val move = current.move
                // ১. ইশারা (NUDGE): শুধু উৎস টিউবের বাইরের বর্ডার হাইলাইট (ভেতরের রং না ঢেকে)
                move.sourceRegion?.let { src ->
                    setExpandedBorderRect(src, w, h, paddingPx = 8f)
                    canvas.drawRoundRect(rectBuffer, 24f, 24f, sourceBorderPaint)
                }

                if (current.hintLevel == HintLevel.NUDGE) {
                    drawSafeBanner(canvas, w, h, "ইশারা: সবুজ চিহ্নিত টিউবটি দেখুন", isWarning = false)
                    return
                }

                // ২. চাল (MOVE): গন্তব্য টিউব বর্ডার + ওপরের রিম থেকে রিমে বাঁকা তীর
                move.targetRegion?.let { dst ->
                    setExpandedBorderRect(dst, w, h, paddingPx = 8f)
                    canvas.drawRoundRect(rectBuffer, 24f, 24f, targetBorderPaint)
                }

                val start = topRimAnchor(move.sourceRegion, move.sourcePoint)
                val end = topRimAnchor(move.targetRegion, move.targetPoint)
                if (start != null && end != null) {
                    drawCurvedArrow(
                        canvas = canvas,
                        x1 = start.x * w,
                        y1 = start.y * h,
                        x2 = end.x * w,
                        y2 = end.y * h
                    )
                }

                // ৩. ব্যাখ্যা (EXPLANATION): চালের কারণ বাংলায় দেখানো
                val bannerMsg = if (current.hintLevel == HintLevel.EXPLANATION) {
                    "${move.descriptionBn} — ${move.explanationBn}"
                } else {
                    "${move.descriptionBn} (বাকি ${current.remainingMoves} চাল)"
                }
                drawSafeBanner(canvas, w, h, bannerMsg, isWarning = false)
            }
        }
    }

    private fun topRimAnchor(region: NormalizedRect?, fallback: NormalizedPoint?): NormalizedPoint? {
        if (region != null) {
            return NormalizedPoint(
                x = region.x + region.w / 2f,
                y = (region.y - 0.008f).coerceAtLeast(0.01f)
            )
        }
        return fallback
    }

    private fun setExpandedBorderRect(norm: NormalizedRect, w: Float, h: Float, paddingPx: Float) {
        rectBuffer.set(
            norm.x * w - paddingPx,
            norm.y * h - paddingPx,
            (norm.x + norm.w) * w + paddingPx,
            (norm.y + norm.h) * h + paddingPx
        )
    }

    private fun drawCurvedArrow(
        canvas: Canvas,
        x1: Float,
        y1: Float,
        x2: Float,
        y2: Float
    ) {
        val midX = (x1 + x2) / 2f
        val arcLift = (min(y1, y2) - 70f).coerceAtLeast(30f)
        arrowPath.reset()
        arrowPath.moveTo(x1, y1)
        arrowPath.quadTo(midX, arcLift, x2, y2)
        canvas.drawPath(arrowPath, arrowPaint)

        val angle = atan2((y2 - arcLift).toDouble(), (x2 - midX).toDouble())
        val headLen = 28.0
        val headSpread = Math.toRadians(28.0)

        val hx1 = (x2 - headLen * cos(angle - headSpread)).toFloat()
        val hy1 = (y2 - headLen * sin(angle - headSpread)).toFloat()
        val hx2 = (x2 - headLen * cos(angle + headSpread)).toFloat()
        val hy2 = (y2 - headLen * sin(angle + headSpread)).toFloat()

        canvas.drawLine(x2, y2, hx1, hy1, arrowPaint)
        canvas.drawLine(x2, y2, hx2, hy2, arrowPaint)
    }

    private fun drawSafeBanner(
        canvas: Canvas,
        w: Float,
        h: Float,
        text: String,
        isWarning: Boolean
    ) {
        val top = h * 0.095f
        val bottom = h * 0.132f
        rectBuffer.set(w * 0.04f, top, w * 0.96f, bottom)
        canvas.drawRoundRect(
            rectBuffer,
            22f,
            22f,
            if (isWarning) uncertainBgPaint else bannerBgPaint
        )
        val textY = (top + bottom) / 2f - (bannerTextPaint.descent() + bannerTextPaint.ascent()) / 2f
        canvas.drawText(text, w / 2f, textY, bannerTextPaint)
    }
}
