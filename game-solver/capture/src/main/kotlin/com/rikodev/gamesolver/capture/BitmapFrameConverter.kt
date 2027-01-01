package com.rikodev.gamesolver.capture

import android.graphics.Bitmap
import android.media.Image
import com.rikodev.gamesolver.core.PixelFrame

/**
 * ফ্রেম ক্যাপচার এবং পাইপলাইন লেটেন্সি পরিমাপক (Roadmap ধাপ ০)।
 */
data class CaptureMetrics(
    val captureToPixelFrameMs: Double,
    val totalFrameIndex: Long,
    val droppedFrames: Long,
    val width: Int,
    val height: Int
)

/**
 * Android Bitmap এবং ImageReader-এর RGBA_8888 Image থেকে PixelFrame রূপান্তরকারী।
 * rowStride padding সঠিকভাবে সামলায় যাতে যেকোনো ডিভাইসের স্ক্রিন প্রস্থে ছবি বিকৃত না হয়।
 */
object BitmapFrameConverter {

    fun fromBitmap(bitmap: Bitmap, timestampNanos: Long = System.nanoTime()): PixelFrame {
        val width = bitmap.width
        val height = bitmap.height
        val pixels = IntArray(width * height)
        bitmap.getPixels(pixels, 0, width, 0, 0, width, height)
        return PixelFrame(
            width = width,
            height = height,
            pixels = pixels,
            timestampNanos = timestampNanos
        )
    }

    fun fromRgbaImage(image: Image): PixelFrame {
        val width = image.width
        val height = image.height
        val plane = image.planes[0]
        val buffer = plane.buffer
        val pixelStride = plane.pixelStride
        val rowStride = plane.rowStride
        val pixels = IntArray(width * height)

        buffer.rewind()
        val rowBytes = ByteArray(rowStride)
        for (y in 0 until height) {
            val bytesToRead = if (y == height - 1) {
                minOf(rowStride, buffer.remaining())
            } else {
                rowStride
            }
            buffer.get(rowBytes, 0, bytesToRead)
            val rowOffset = y * width
            var byteIndex = 0
            for (x in 0 until width) {
                val r = rowBytes[byteIndex].toInt() and 0xFF
                val g = rowBytes[byteIndex + 1].toInt() and 0xFF
                val b = rowBytes[byteIndex + 2].toInt() and 0xFF
                val a = rowBytes[byteIndex + 3].toInt() and 0xFF
                pixels[rowOffset + x] = (a shl 24) or (r shl 16) or (g shl 8) or b
                byteIndex += pixelStride
            }
        }

        return PixelFrame(
            width = width,
            height = height,
            pixels = pixels,
            timestampNanos = image.timestamp
        )
    }
}

fun Bitmap.toPixelFrame(): PixelFrame = BitmapFrameConverter.fromBitmap(this)
