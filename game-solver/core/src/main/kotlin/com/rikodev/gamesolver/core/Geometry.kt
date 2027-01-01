package com.rikodev.gamesolver.core

import kotlinx.serialization.Serializable
import kotlin.math.roundToInt

/**
 * স্ক্রিন সাইজ নিরপেক্ষ শতাংশ স্থানাঙ্ক (0.0 থেকে 1.0)।
 */
@Serializable
data class NormalizedPoint(
    val x: Float,
    val y: Float
) {
    fun isInside(rect: NormalizedRect): Boolean =
        x >= rect.x && x <= rect.x + rect.w && y >= rect.y && y <= rect.y + rect.h
}

/**
 * স্ক্রিনের শতাংশে আয়তক্ষেত্র (x, y, w, h সব 0.0..1.0)।
 */
@Serializable
data class NormalizedRect(
    val x: Float,
    val y: Float,
    val w: Float,
    val h: Float
) {
    val center: NormalizedPoint
        get() = NormalizedPoint(x + w / 2f, y + h / 2f)

    fun toPixelBox(frameWidth: Int, frameHeight: Int): PixelBox {
        val x1 = (x * frameWidth).roundToInt().coerceIn(0, frameWidth)
        val y1 = (y * frameHeight).roundToInt().coerceIn(0, frameHeight)
        val x2 = ((x + w) * frameWidth).roundToInt().coerceIn(x1, frameWidth)
        val y2 = ((y + h) * frameHeight).roundToInt().coerceIn(y1, frameHeight)
        return PixelBox(x1, y1, x2, y2)
    }

    fun intersects(other: NormalizedRect): Boolean {
        val noOverlap = (x + w <= other.x) ||
            (other.x + other.w <= x) ||
            (y + h <= other.y) ||
            (other.y + other.h <= y)
        return !noOverlap
    }

    fun contains(other: NormalizedRect, tolerance: Float = 0.005f): Boolean {
        return other.x >= x - tolerance &&
            other.y >= y - tolerance &&
            (other.x + other.w) <= (x + w + tolerance) &&
            (other.y + other.h) <= (y + h + tolerance)
    }
}

/**
 * পিক্সেল স্থানাঙ্কে বক্স [x1, y1, x2, y2]।
 */
@Serializable
data class PixelBox(
    val x1: Int,
    val y1: Int,
    val x2: Int,
    val y2: Int
) {
    val width: Int get() = (x2 - x1).coerceAtLeast(0)
    val height: Int get() = (y2 - y1).coerceAtLeast(0)
    val centerX: Int get() = (x1 + x2) / 2
    val centerY: Int get() = (y1 + y2) / 2

    fun toNormalized(frameWidth: Int, frameHeight: Int): NormalizedRect {
        require(frameWidth > 0 && frameHeight > 0) { "Frame dimensions must be positive" }
        return NormalizedRect(
            x = x1.toFloat() / frameWidth,
            y = y1.toFloat() / frameHeight,
            w = width.toFloat() / frameWidth,
            h = height.toFloat() / frameHeight
        )
    }
}
