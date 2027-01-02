package com.rikodev.gamesolver.capture

import android.graphics.Bitmap
import android.media.Image
import com.rikodev.gamesolver.core.PixelFrame
import java.nio.ByteOrder

/**
 * ফ্রেম ক্যাপচার এবং পাইপলাইন লেটেন্সি পরিমাপক।
 */
data class CaptureMetrics(
    val captureToPixelFrameMs: Double,
    val totalFrameIndex: Long,
    val droppedFrames: Long,
    val width: Int,
    val height: Int
)

/**
 * Redmi A2+ (Android Go) দুর্বল ফোনের জন্য অপটিমাইজ করা ফ্রেম রূপান্তরকারী:
 * ১. ডাবল-বাফারড IntArray পুল ব্যবহার করে যাতে প্রতি ফ্রেমে ৪–১০ মেগাবাইট নতুন অ্যারে ও ByteArray বরাদ্দ (GC pause) না হয়।
 * ২. ১০৮০p বা তার বেশি চওড়া স্ক্রিন হলে সরাসরি বাফার থেকেই ২x ডাউনস্কেল করে (৪ গুণ কম পিক্সেল কপি),
 *    আর ৭২০p (Redmi A2+) হলে ৩২-বিট IntBuffer রিড দিয়ে দ্রুত রূপান্তর করে।
 */
object BitmapFrameConverter {

    const val DEFAULT_MAX_WORKING_WIDTH = 720

    private val bufferLock = Any()
    private var poolBufferA: IntArray = IntArray(0)
    private var poolBufferB: IntArray = IntArray(0)
    private var useBufferA: Boolean = true
    private var scratchRowBytes: ByteArray = ByteArray(0)

    private fun acquirePooledPixels(requiredSize: Int): IntArray {
        synchronized(bufferLock) {
            return if (useBufferA) {
                if (poolBufferA.size != requiredSize) {
                    poolBufferA = IntArray(requiredSize)
                }
                useBufferA = false
                poolBufferA
            } else {
                if (poolBufferB.size != requiredSize) {
                    poolBufferB = IntArray(requiredSize)
                }
                useBufferA = true
                poolBufferB
            }
        }
    }

    private fun acquireRowBytes(rowStride: Int): ByteArray {
        synchronized(bufferLock) {
            if (scratchRowBytes.size < rowStride) {
                scratchRowBytes = ByteArray(rowStride)
            }
            return scratchRowBytes
        }
    }

    fun fromBitmap(bitmap: Bitmap, timestampNanos: Long = System.nanoTime()): PixelFrame {
        val width = bitmap.width
        val height = bitmap.height
        val pixels = acquirePooledPixels(width * height)
        bitmap.getPixels(pixels, 0, width, 0, 0, width, height)
        return PixelFrame(
            width = width,
            height = height,
            pixels = pixels,
            timestampNanos = timestampNanos
        )
    }

    fun fromRgbaImage(
        image: Image,
        maxWorkingWidth: Int = DEFAULT_MAX_WORKING_WIDTH
    ): PixelFrame {
        val srcW = image.width
        val srcH = image.height
        val plane = image.planes[0]
        val buffer = plane.buffer
        val pixelStride = plane.pixelStride
        val rowStride = plane.rowStride

        // বড় স্ক্রিনে (যেমন 1080x2400 -> 540x1200) সরাসরি বাফার থেকে ডাউনস্কেল; 720x1600-এ scale=1 যাতে ১.৫px কাঁচের ধার অক্ষত থাকে
        val scale = if (maxWorkingWidth > 0 && srcW >= maxWorkingWidth * 2) {
            (srcW / maxWorkingWidth).coerceAtLeast(1)
        } else {
            1
        }

        val dstW = srcW / scale
        val dstH = srcH / scale
        val pixels = acquirePooledPixels(dstW * dstH)

        buffer.rewind()

        // ফাস্ট পাথ: pixelStride == 4 এবং rowStride ৪ দ্বারা বিভাজ্য হলে ৩২-বিট IntBuffer থেকে সরাসরি ABGR -> ARGB রূপান্তর
        if (scale == 1 && pixelStride == 4 && (rowStride and 3) == 0) {
            val intBuf = buffer.order(ByteOrder.LITTLE_ENDIAN).asIntBuffer()
            val rowInts = rowStride ushr 2
            var dstOffset = 0
            for (y in 0 until dstH) {
                intBuf.position(y * rowInts)
                for (x in 0 until dstW) {
                    val abgr = intBuf.get()
                    // Little-endian RGBA bytes -> 0xAABBGGRR; swap R and B -> 0xAARRGGBB
                    pixels[dstOffset + x] = (abgr and -16711936) or // 0xFF00FF00
                        ((abgr and 0xFF) shl 16) or
                        ((abgr ushr 16) and 0xFF)
                }
                dstOffset += dstW
            }
            return PixelFrame(
                width = dstW,
                height = dstH,
                pixels = pixels,
                timestampNanos = image.timestamp
            )
        }

        val rowBytes = acquireRowBytes(rowStride)
        for (dy in 0 until dstH) {
            val sy = dy * scale
            buffer.position(sy * rowStride)
            val bytesToRead = minOf(rowStride, buffer.remaining())
            buffer.get(rowBytes, 0, bytesToRead)
            val rowOffset = dy * dstW
            val stepBytes = pixelStride * scale
            var byteIndex = 0
            for (dx in 0 until dstW) {
                val r = rowBytes[byteIndex].toInt() and 0xFF
                val g = rowBytes[byteIndex + 1].toInt() and 0xFF
                val b = rowBytes[byteIndex + 2].toInt() and 0xFF
                val a = rowBytes[byteIndex + 3].toInt() and 0xFF
                pixels[rowOffset + dx] = (a shl 24) or (r shl 16) or (g shl 8) or b
                byteIndex += stepBytes
            }
        }

        return PixelFrame(
            width = dstW,
            height = dstH,
            pixels = pixels,
            timestampNanos = image.timestamp
        )
    }
}

fun Bitmap.toPixelFrame(): PixelFrame = BitmapFrameConverter.fromBitmap(this)
