package com.rikodev.gamesolver.capture

import android.app.Activity
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.PixelFormat
import android.graphics.drawable.Icon
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.media.ImageReader
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.os.Build
import android.os.Handler
import android.os.HandlerThread
import android.os.IBinder
import com.rikodev.gamesolver.core.EmergencyStopController
import com.rikodev.gamesolver.core.PixelFrame
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.concurrent.atomic.AtomicLong

/**
 * Android 14/15 নিয়ম মেনে MediaProjection Foreground Service।
 * - প্রতি সেশনে নতুন MediaProjection টোকেন ব্যবহার করে
 * - স্ক্রিন লক বা সেশন বন্ধ হলে MediaProjection.Callback.onStop()-এ সাথে সাথে রিসোর্স ছেড়ে দেয়
 * - ব্যাটারি ও তাপমাত্রা বাঁচাতে minFrameIntervalMs অনুযায়ী ফ্রেম থ্রটল করে
 * - নোটিফিকেশন থেকেই জরুরি স্টপ (Emergency Stop) বোতাম দেয়
 */
class ScreenCaptureService : Service() {

    private var mediaProjection: MediaProjection? = null
    private var virtualDisplay: VirtualDisplay? = null
    private var imageReader: ImageReader? = null
    private var captureThread: HandlerThread? = null
    private var captureHandler: Handler? = null

    private val frameCounter = AtomicLong(0L)
    private val droppedCounter = AtomicLong(0L)
    @Volatile
    private var lastProcessedAtMs: Long = 0L

    private val projectionCallback = object : MediaProjection.Callback() {
        override fun onStop() {
            stopCaptureInternal("স্ক্রিন ক্যাপচার বন্ধ হয়েছে (স্ক্রিন লক বা অনুমতি প্রত্যাহার)")
            stopSelf()
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> {
                EmergencyStopController.global.trigger("নোটিফিকেশনে জরুরি স্টপ চাপা হয়েছে")
                stopCaptureInternal("জরুরি স্টপ চাপায় ক্যাপচার বন্ধ হয়েছে")
                stopSelf()
                return START_NOT_STICKY
            }

            ACTION_START -> {
                val resultCode = intent.getIntExtra(EXTRA_RESULT_CODE, Activity.RESULT_CANCELED)
                val resultData: Intent? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    intent.getParcelableExtra(EXTRA_RESULT_DATA, Intent::class.java)
                } else {
                    @Suppress("DEPRECATION")
                    intent.getParcelableExtra(EXTRA_RESULT_DATA)
                }
                val width = intent.getIntExtra(EXTRA_WIDTH, 1080).coerceAtLeast(240)
                val height = intent.getIntExtra(EXTRA_HEIGHT, 2400).coerceAtLeast(320)
                val densityDpi = intent.getIntExtra(EXTRA_DENSITY_DPI, 420).coerceAtLeast(120)
                val intervalMs = intent.getLongExtra(EXTRA_MIN_INTERVAL_MS, DEFAULT_FRAME_INTERVAL_MS)

                if (resultData == null) {
                    stopSelf()
                    return START_NOT_STICKY
                }

                startForegroundWithNotification()
                startProjection(resultCode, resultData, width, height, densityDpi, intervalMs)
                return START_NOT_STICKY
            }
        }
        return START_NOT_STICKY
    }

    private fun startForegroundWithNotification() {
        createNotificationChannel()
        val stopIntent = Intent(this, ScreenCaptureService::class.java).apply {
            action = ACTION_STOP
        }
        val stopPendingIntent = PendingIntent.getService(
            this,
            0,
            stopIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val stopAction = Notification.Action.Builder(
            Icon.createWithResource(this, android.R.drawable.ic_media_pause),
            "জরুরি স্টপ",
            stopPendingIntent
        ).build()

        val notification: Notification = Notification.Builder(this, CHANNEL_ID)
            .setContentTitle("গেম সলভার কোচ মোড চালু")
            .setContentText("স্ক্রিন দেখে পরের চালের হিন্ট তৈরি হচ্ছে")
            .setSmallIcon(android.R.drawable.ic_menu_compass)
            .setOngoing(true)
            .addAction(stopAction)
            .build()

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(
                NOTIFICATION_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION
            )
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
    }

    private fun startProjection(
        resultCode: Int,
        resultData: Intent,
        width: Int,
        height: Int,
        densityDpi: Int,
        minIntervalMs: Long
    ) {
        stopCaptureInternal(null)

        val manager = getSystemService(Context.MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
        val projection = manager.getMediaProjection(resultCode, resultData) ?: run {
            stopSelf()
            return
        }

        val thread = HandlerThread("GameSolverCaptureThread").apply { start() }
        val handler = Handler(thread.looper)

        projection.registerCallback(projectionCallback, handler)

        val reader = ImageReader.newInstance(width, height, PixelFormat.RGBA_8888, 2)
        activeThrottleIntervalMs = minIntervalMs.coerceAtLeast(MIN_FRAME_INTERVAL_MS)
        reader.setOnImageAvailableListener({ ir ->
            val image = ir.acquireLatestImage() ?: return@setOnImageAvailableListener
            try {
                // ব্যাটারি ও গরম কমানো: যখন সেশন পজ/সেটলিংয়ে ফ্রেম দরকার নেই অথবা থ্রটল বিরতি পার হয়নি, পিক্সেল কপি ছাড়াই বাদ দেওয়া
                if (!frameDemandEnabled) {
                    droppedCounter.incrementAndGet()
                    return@setOnImageAvailableListener
                }
                val nowMs = System.currentTimeMillis()
                if (nowMs - lastProcessedAtMs < activeThrottleIntervalMs) {
                    droppedCounter.incrementAndGet()
                    return@setOnImageAvailableListener
                }
                lastProcessedAtMs = nowMs

                val t0 = System.nanoTime()
                val pixelFrame = BitmapFrameConverter.fromRgbaImage(image)
                val elapsedMs = (System.nanoTime() - t0) / 1_000_000.0
                val idx = frameCounter.incrementAndGet()

                _latestFrame.value = pixelFrame
                _latestMetrics.value = CaptureMetrics(
                    captureToPixelFrameMs = elapsedMs,
                    totalFrameIndex = idx,
                    droppedFrames = droppedCounter.get(),
                    width = pixelFrame.width,
                    height = pixelFrame.height
                )
            } finally {
                image.close()
            }
        }, handler)

        val display = projection.createVirtualDisplay(
            "GameSolverCoachCapture",
            width,
            height,
            densityDpi,
            DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR,
            reader.surface,
            null,
            handler
        )

        mediaProjection = projection
        imageReader = reader
        virtualDisplay = display
        captureThread = thread
        captureHandler = handler
        _isCapturing.value = true
        _stopReason.value = null
    }

    private fun stopCaptureInternal(reasonBn: String?) {
        _isCapturing.value = false
        if (reasonBn != null) {
            _stopReason.value = reasonBn
        }
        virtualDisplay?.release()
        virtualDisplay = null

        imageReader?.setOnImageAvailableListener(null, null)
        imageReader?.close()
        imageReader = null

        mediaProjection?.let { proj ->
            runCatching { proj.unregisterCallback(projectionCallback) }
            runCatching { proj.stop() }
        }
        mediaProjection = null

        captureThread?.quitSafely()
        captureThread = null
        captureHandler = null
    }

    override fun onDestroy() {
        stopCaptureInternal("সার্ভিস বন্ধ হয়েছে")
        super.onDestroy()
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                "গেম সলভার স্ক্রিন ক্যাপচার",
                NotificationManager.IMPORTANCE_LOW
            )
            val nm = getSystemService(NotificationManager::class.java)
            nm.createNotificationChannel(channel)
        }
    }

    companion object {
        const val ACTION_START = "com.rikodev.gamesolver.capture.ACTION_START"
        const val ACTION_STOP = "com.rikodev.gamesolver.capture.ACTION_STOP"

        const val EXTRA_RESULT_CODE = "extra_result_code"
        const val EXTRA_RESULT_DATA = "extra_result_data"
        const val EXTRA_WIDTH = "extra_width"
        const val EXTRA_HEIGHT = "extra_height"
        const val EXTRA_DENSITY_DPI = "extra_density_dpi"
        const val EXTRA_MIN_INTERVAL_MS = "extra_min_interval_ms"

        const val DEFAULT_FRAME_INTERVAL_MS = 350L
        const val MIN_FRAME_INTERVAL_MS = 50L
        private const val CHANNEL_ID = "game_solver_capture_channel"
        private const val NOTIFICATION_ID = 1001

        @Volatile
        var frameDemandEnabled: Boolean = true

        @Volatile
        var activeThrottleIntervalMs: Long = DEFAULT_FRAME_INTERVAL_MS

        private val _latestFrame = MutableStateFlow<PixelFrame?>(null)
        val latestFrame: StateFlow<PixelFrame?> = _latestFrame.asStateFlow()

        private val _latestMetrics = MutableStateFlow<CaptureMetrics?>(null)
        val latestMetrics: StateFlow<CaptureMetrics?> = _latestMetrics.asStateFlow()

        private val _isCapturing = MutableStateFlow(false)
        val isCapturing: StateFlow<Boolean> = _isCapturing.asStateFlow()

        private val _stopReason = MutableStateFlow<String?>(null)
        val stopReason: StateFlow<String?> = _stopReason.asStateFlow()

        fun createStartIntent(
            context: Context,
            resultCode: Int,
            resultData: Intent,
            width: Int,
            height: Int,
            densityDpi: Int,
            minIntervalMs: Long = DEFAULT_FRAME_INTERVAL_MS
        ): Intent = Intent(context, ScreenCaptureService::class.java).apply {
            action = ACTION_START
            putExtra(EXTRA_RESULT_CODE, resultCode)
            putExtra(EXTRA_RESULT_DATA, resultData)
            putExtra(EXTRA_WIDTH, width)
            putExtra(EXTRA_HEIGHT, height)
            putExtra(EXTRA_DENSITY_DPI, densityDpi)
            putExtra(EXTRA_MIN_INTERVAL_MS, minIntervalMs)
        }

        fun createStopIntent(context: Context): Intent =
            Intent(context, ScreenCaptureService::class.java).apply {
                action = ACTION_STOP
            }
    }
}
