package com.rikodev.gamesolver.vision

import com.rikodev.gamesolver.core.PixelFrame
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

data class RgbColor(val r: Int, val g: Int, val b: Int) {
    fun toHsv(): HsvColor = ColorScience.rgbToHsv(r, g, b)
    fun toLab(): LabColor = ColorScience.rgbToLab(r, g, b)
}

data class HsvColor(
    val h: Double, // 0..360
    val s: Double, // 0..1
    val v: Double  // 0..1
)

data class LabColor(
    val l: Double,
    val a: Double,
    val b: Double
) {
    val chroma: Double get() = hypot(a, b)
    val hueDeg: Double
        get() {
            val deg = Math.toDegrees(atan2(b, a))
            return if (deg < 0.0) deg + 360.0 else deg
        }
}

/**
 * রঙের ছায়া বা আলোর তারতম্য সহনশীল পারসেপচুয়াল কালার ইউটিলিটি (sRGB -> HSV, CIE L*a*b*, CIEDE2000)।
 */
object ColorScience {

    fun rgbToHsv(r: Int, g: Int, b: Int): HsvColor {
        val rf = r / 255.0
        val gf = g / 255.0
        val bf = b / 255.0
        val cMax = max(rf, max(gf, bf))
        val cMin = min(rf, min(gf, bf))
        val delta = cMax - cMin

        val h = when {
            delta < 1e-6 -> 0.0
            cMax == rf -> 60.0 * (((gf - bf) / delta) % 6.0)
            cMax == gf -> 60.0 * (((bf - rf) / delta) + 2.0)
            else -> 60.0 * (((rf - gf) / delta) + 4.0)
        }.let { if (it < 0.0) it + 360.0 else it }

        val s = if (cMax < 1e-6) 0.0 else delta / cMax
        return HsvColor(h = h, s = s, v = cMax)
    }

    fun rgbToLab(r: Int, g: Int, b: Int): LabColor {
        val rl = srgbToLinear(r / 255.0)
        val gl = srgbToLinear(g / 255.0)
        val bl = srgbToLinear(b / 255.0)

        // D65 reference white
        val x = (rl * 0.4124564 + gl * 0.3575761 + bl * 0.1804375) / 0.95047
        val y = (rl * 0.2126729 + gl * 0.7151522 + bl * 0.0721750) / 1.00000
        val z = (rl * 0.0193339 + gl * 0.1191920 + bl * 0.9503041) / 1.08883

        val fx = labF(x)
        val fy = labF(y)
        val fz = labF(z)

        return LabColor(
            l = 116.0 * fy - 16.0,
            a = 500.0 * (fx - fy),
            b = 200.0 * (fy - fz)
        )
    }

    fun circularHueDiffDeg(h1: Double, h2: Double): Double {
        val diff = abs(h1 - h2) % 360.0
        return if (diff > 180.0) 360.0 - diff else diff
    }

    /**
     * CIEDE2000 পারসেপচুয়াল দূরত্ব।
     */
    fun deltaE2000(c1: LabColor, c2: LabColor): Double {
        val avgL = (c1.l + c2.l) / 2.0
        val c1ab = hypot(c1.a, c1.b)
        val c2ab = hypot(c2.a, c2.b)
        val avgCab = (c1ab + c2ab) / 2.0

        val g = 0.5 * (1.0 - sqrt(avgCab.pow(7) / (avgCab.pow(7) + 25.0.pow(7))))
        val a1p = (1.0 + g) * c1.a
        val a2p = (1.0 + g) * c2.a
        val c1p = hypot(a1p, c1.b)
        val c2p = hypot(a2p, c2.b)
        val avgCp = (c1p + c2p) / 2.0

        val h1p = if (c1p < 1e-9) 0.0 else Math.toDegrees(atan2(c1.b, a1p)).let { if (it < 0) it + 360.0 else it }
        val h2p = if (c2p < 1e-9) 0.0 else Math.toDegrees(atan2(c2.b, a2p)).let { if (it < 0) it + 360.0 else it }

        val dLp = c2.l - c1.l
        val dCp = c2p - c1p

        val dhp = when {
            c1p * c2p < 1e-9 -> 0.0
            abs(h2p - h1p) <= 180.0 -> h2p - h1p
            h2p - h1p > 180.0 -> h2p - h1p - 360.0
            else -> h2p - h1p + 360.0
        }
        val dHp = 2.0 * sqrt(c1p * c2p) * sin(Math.toRadians(dhp / 2.0))

        val avgHp = when {
            c1p * c2p < 1e-9 -> h1p + h2p
            abs(h1p - h2p) <= 180.0 -> (h1p + h2p) / 2.0
            h1p + h2p < 360.0 -> (h1p + h2p + 360.0) / 2.0
            else -> (h1p + h2p - 360.0) / 2.0
        }

        val t = 1.0 -
            0.17 * cos(Math.toRadians(avgHp - 30.0)) +
            0.24 * cos(Math.toRadians(2.0 * avgHp)) +
            0.32 * cos(Math.toRadians(3.0 * avgHp + 6.0)) -
            0.20 * cos(Math.toRadians(4.0 * avgHp - 63.0))

        val dTheta = 30.0 * exp(-((avgHp - 275.0) / 25.0).pow(2))
        val rc = 2.0 * sqrt(avgCp.pow(7) / (avgCp.pow(7) + 25.0.pow(7)))
        val sl = 1.0 + (0.015 * (avgL - 50.0).pow(2)) / sqrt(20.0 + (avgL - 50.0).pow(2))
        val sc = 1.0 + 0.045 * avgCp
        val sh = 1.0 + 0.015 * avgCp * t
        val rt = -sin(2.0 * dTheta * PI / 180.0) * rc

        val lTerm = dLp / sl
        val cTerm = dCp / sc
        val hTerm = dHp / sh
        return sqrt(lTerm * lTerm + cTerm * cTerm + hTerm * hTerm + rt * cTerm * hTerm)
    }

    /**
     * একটি আয়তাকার অঞ্চল থেকে গ্লসি হাইলাইট বা বর্ডার নয়েজ বাদ দিয়ে চ্যানেল-ভিত্তিক মিডিয়ান RGB নেয়।
     */
    fun sampleMedianRgb(
        frame: PixelFrame,
        xStart: Int,
        yStart: Int,
        xEnd: Int,
        yEnd: Int,
        step: Int = 2
    ): RgbColor {
        val xs = xStart.coerceIn(0, frame.width - 1)
        val xe = xEnd.coerceIn(xs, frame.width - 1)
        val ys = yStart.coerceIn(0, frame.height - 1)
        val ye = yEnd.coerceIn(ys, frame.height - 1)

        val rs = ArrayList<Int>(128)
        val gs = ArrayList<Int>(128)
        val bs = ArrayList<Int>(128)

        var y = ys
        while (y <= ye) {
            var x = xs
            while (x <= xe) {
                val argb = frame.getArgb(x, y)
                rs.add((argb ushr 16) and 0xFF)
                gs.add((argb ushr 8) and 0xFF)
                bs.add(argb and 0xFF)
                x += step
            }
            y += step
        }

        if (rs.isEmpty()) return RgbColor(0, 0, 0)
        rs.sort()
        gs.sort()
        bs.sort()
        val mid = rs.size / 2
        return RgbColor(rs[mid], gs[mid], bs[mid])
    }

    private fun srgbToLinear(c: Double): Double =
        if (c <= 0.04045) c / 12.92 else ((c + 0.055) / 1.055).pow(2.4)

    private fun labF(t: Double): Double {
        val delta = 6.0 / 29.0
        return if (t > delta * delta * delta) {
            t.pow(1.0 / 3.0)
        } else {
            t / (3.0 * delta * delta) + 4.0 / 29.0
        }
    }
}
