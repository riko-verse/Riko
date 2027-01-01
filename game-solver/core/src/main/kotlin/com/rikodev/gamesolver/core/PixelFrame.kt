package com.rikodev.gamesolver.core

/**
 * প্ল্যাটফর্ম-নিরপেক্ষ ARGB পিক্সেল ফ্রেম (0xAARRGGBB)।
 * Android Bitmap এবং JVM BufferedImage দুই জায়গা থেকেই সরাসরি তৈরি করা যায়।
 */
class PixelFrame(
    val width: Int,
    val height: Int,
    val pixels: IntArray,
    val timestampNanos: Long = System.nanoTime()
) {
    init {
        require(width > 0 && height > 0) { "Invalid frame size: ${width}x${height}" }
        require(pixels.size == width * height) {
            "Pixel array size (${pixels.size}) does not match ${width}x${height}"
        }
    }

    fun getArgb(x: Int, y: Int): Int = pixels[y * width + x]

    fun red(x: Int, y: Int): Int = (pixels[y * width + x] ushr 16) and 0xFF

    fun green(x: Int, y: Int): Int = (pixels[y * width + x] ushr 8) and 0xFF

    fun blue(x: Int, y: Int): Int = pixels[y * width + x] and 0xFF
}
