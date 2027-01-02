package com.rikodev.gamesolver.vision

import com.rikodev.gamesolver.core.NormalizedRect
import com.rikodev.gamesolver.core.PixelBox
import com.rikodev.gamesolver.core.PixelFrame
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Water Sort ভিশন পাইপলাইন (সিন্থেটিক + আসল গেমের ৩ডি কাঁচের টিউব ও কাঠের/ব্যস্ত ব্যাকগ্রাউন্ড সহনশীল):
 * ১. ফ্ল্যাট রিম এবং আসল গেমের ৩ডি উপবৃত্তাকার রিম ও ১.৫px পাতলা কাঁচের ধার (specular glass edge) উভয়ই শনাক্ত করে
 * ২. টিউবের ওপরের খালি হেডস্পেস (headspace) স্বয়ংক্রিয়ভাবে মেপে ৪টি স্তরের সঠিক উচ্চতা বের করে
 * ৩. ঘষা কাঁচের (frosted glass over wood/pattern) ভেতর দিয়ে দেখা যাওয়া ব্যাকগ্রাউন্ডকে খালি হিসেবে চেনে
 * ৪. দ্রুততার জন্য শুধুমাত্র ROI স্ক্যান, প্রিমিটিভ অ্যারে ও আর্লি-এক্সিট ব্যবহার করে (< ২৫ms JVM, < ১০০ms Redmi A2+)
 */
class WaterSortVision(
    private val capacity: Int = 4,
    private val boardRegion: NormalizedRect = NormalizedRect(0.01f, 0.15f, 0.98f, 0.68f)
) {

    sealed interface PerceptionOutcome {
        data class Success(
            val tubesBottomToTop: List<List<String>>,
            val tubePixelBoxes: List<PixelBox>,
            val tubeNormalizedBoxes: List<NormalizedRect>
        ) : PerceptionOutcome

        data class Uncertain(
            val reasonBn: String = "বুঝতে পারছি না"
        ) : PerceptionOutcome
    }

    private data class ColorPrototype(
        val name: String,
        val h: Double,
        val s: Double,
        val v: Double
    )

    private data class SlotSample(
        val tubeIndex: Int,
        val slotBottomToTop: Int,
        val rgb: RgbColor,
        val hsv: HsvColor,
        val lab: LabColor
    )

    fun perceiveBoard(
        frame: PixelFrame,
        overrideTubeBoxes: List<PixelBox>? = null
    ): PerceptionOutcome {
        if (overrideTubeBoxes != null) {
            return perceiveWithBoxes(frame, overrideTubeBoxes)
        }

        val rimBoxes = detectTubesByTopRimAndWalls(frame)
        if (rimBoxes.size >= 3) {
            val primary = perceiveWithBoxes(frame, rimBoxes)
            if (primary is PerceptionOutcome.Success) {
                return primary
            }
        }

        val ridgeBoxes = detectTubesByVerticalRidges(frame)
        val mergedBoxes = mergeComplementaryBoxes(rimBoxes, ridgeBoxes)
        return perceiveWithBoxes(frame, mergedBoxes)
    }

    private fun perceiveWithBoxes(
        frame: PixelFrame,
        boxes: List<PixelBox>
    ): PerceptionOutcome {
        if (boxes.size < 3) {
            return PerceptionOutcome.Uncertain("বুঝতে পারছি না: পর্যাপ্ত টিউব খুঁজে পাওয়া যায়নি (${boxes.size})")
        }

        // ধাপ ১: প্রতিটি টিউবের উল্লম্ব প্রোফাইল স্ক্যান করে আসল গেমের খালি হেডস্পেস (headspace) স্বয়ংক্রিয়ভাবে মাপা।
        // সিন্থেটিক গেমে রঙিন তরল প্রায় y1+3% থেকেই শুরু হয়, কিন্তু আসল গেমে (যেমন real-level2.png) ওপরের ~22% খালি কাঁচের মুখ থাকে।
        val calibratedTopFrac = calibrateLiquidTopFraction(frame, boxes)
        val calibratedBottomFrac = 0.985
        val usableFrac = (calibratedBottomFrac - calibratedTopFrac).coerceAtLeast(0.50)
        val slotFracSpan = usableFrac / capacity.toDouble()

        val filledSamples = ArrayList<SlotSample>(boxes.size * capacity)

        for (tIdx in boxes.indices) {
            val box = boxes[tIdx]
            if (box.width < 16 || box.height < 50) {
                return PerceptionOutcome.Uncertain("বুঝতে পারছি না: টিউবের আকার অস্বাভাবিক")
            }

            // বাম হাইলাইট (0..40%) এবং ডান ৩ডি কাঁচের প্রতিফলন (75..100%) এড়িয়ে মাঝের পরিষ্কার অংশ (45%..71%)
            val xStart = box.x1 + (box.width * 0.45).roundToInt()
            val xEnd = (box.x1 + (box.width * 0.71).roundToInt()).coerceAtLeast(xStart + 2)

            var seenEmptyInTube = false
            for (slot in 0 until capacity) {
                val slotFromTop = capacity - 1 - slot
                val fracTop = calibratedTopFrac + slotFromTop * slotFracSpan
                val yStart = box.y1 + ((fracTop + 0.30 * slotFracSpan) * box.height).roundToInt()
                val yEnd = (box.y1 + ((fracTop + 0.70 * slotFracSpan) * box.height).roundToInt())
                    .coerceAtLeast(yStart + 2)
                val yMid = (yStart + yEnd) / 2

                val rgb = ColorScience.sampleMedianRgb(frame, xStart, yStart, xEnd, yEnd, step = 2)
                val hsv = rgb.toHsv()
                val lab = rgb.toLab()

                val minFrostedDe = minFrostedDeltaEToOutsideBg(frame, box, yMid, lab)

                val emptyDeLimit = if (hsv.s >= 0.68) 10.5 else 14.0
                val isClearlyEmpty = minFrostedDe < emptyDeLimit ||
                    (hsv.s < 0.18 && hsv.v > 0.80) ||
                    (hsv.v < 0.36 && minFrostedDe < 21.0)

                val isClearlyFilled = !isClearlyEmpty && minFrostedDe >= 11.5 && hsv.s >= 0.26 && hsv.v >= 0.38

                if (!isClearlyEmpty && !isClearlyFilled) {
                    return PerceptionOutcome.Uncertain("বুঝতে পারছি না: টিউব ${tIdx + 1}-এ রঙের উপস্থিতি অস্পষ্ট")
                }

                if (isClearlyEmpty) {
                    seenEmptyInTube = true
                } else {
                    // ভর্তি তরলের ভেতরে অপ্রত্যাশিত ঢাকা বস্তু বা স্প্ল্যাশ আছে কিনা যাচাই (খালি টিউবে কাঠের আঁশ থাকতে পারে)
                    if (!isPatchConsistent(frame, xStart, yStart, xEnd, yEnd)) {
                        return PerceptionOutcome.Uncertain("বুঝতে পারছি না: টিউবের ভেতরে অস্থির বা ঢাকা ছবি")
                    }
                    if (seenEmptyInTube) {
                        return PerceptionOutcome.Uncertain("বুঝতে পারছি না: তরল স্থির হয়নি")
                    }
                    filledSamples.add(SlotSample(tIdx, slot, rgb, hsv, lab))
                }
            }
        }

        if (filledSamples.isEmpty()) {
            return PerceptionOutcome.Uncertain("বুঝতে পারছি না: সব টিউব খালি")
        }

        if (filledSamples.size % capacity != 0) {
            return PerceptionOutcome.Uncertain(
                "বুঝতে পারছি না: মোট রঙের স্তর (${filledSamples.size}) ধারণক্ষমতার ($capacity) গুণিতক নয়"
            )
        }

        val clusters = clusterFilledSamples(filledSamples)
            ?: return PerceptionOutcome.Uncertain("বুঝতে পারছি না: কাছাকাছি দুই রঙের পার্থক্য নিশ্চিত নয়")

        for (cluster in clusters) {
            if (cluster.size % capacity != 0) {
                return PerceptionOutcome.Uncertain(
                    "বুঝতে পারছি না: একটি রঙের স্তর সংখ্যা (${cluster.size}) অসামঞ্জস্যপূর্ণ"
                )
            }
        }

        val clusterNames = assignClusterNames(clusters)
            ?: return PerceptionOutcome.Uncertain("বুঝতে পারছি না: রঙের পরিচয় অস্পষ্ট")

        val orderedTubes = List(boxes.size) { ArrayList<Pair<Int, String>>(capacity) }
        for (cIdx in clusters.indices) {
            val colorName = clusterNames[cIdx]
            for (sample in clusters[cIdx]) {
                orderedTubes[sample.tubeIndex].add(sample.slotBottomToTop to colorName)
            }
        }

        val finalTubes = orderedTubes.map { pairs ->
            pairs.sortBy { it.first }
            pairs.map { it.second }
        }

        val normBoxes = boxes.map { it.toNormalized(frame.width, frame.height) }
        return PerceptionOutcome.Success(
            tubesBottomToTop = finalTubes,
            tubePixelBoxes = boxes,
            tubeNormalizedBoxes = normBoxes
        )
    }

    /**
     * বোর্ডের সব টিউবে কোথা থেকে তরল শুরু হয়েছে তা মেপে হেডস্পেস ও স্তরের উচ্চতা বের করে:
     * - সিন্থেটিক গেমে রিমের নিচেই (~3%) তরল শুরু হলে 0.015 ফেরত দেয়।
     * - আসল ৩ডি গেমে ওপরে খালি হেডস্পেস (>= 14%) এবং মেনিস্কাস ডোম থাকলে ভেতরের রঙের সন্ধিস্থল (layer boundary)
     *   কিংবা ডোম অফসেট হিসাব করে ৪টি স্তরের নিখুঁত শীর্ষ সীমানা বের করে।
     */
    private fun calibrateLiquidTopFraction(frame: PixelFrame, boxes: List<PixelBox>): Double {
        var minFoundTopFrac = 1.0
        val slices = 36
        val transitionFracs = ArrayList<Double>()

        for (box in boxes) {
            val xStart = box.x1 + (box.width * 0.46).roundToInt()
            val xEnd = (box.x1 + (box.width * 0.70).roundToInt()).coerceAtLeast(xStart + 1)

            var prevFilledLab: LabColor? = null
            var prevFilledFrac = -1.0

            for (s in 1 until slices) {
                val frac = 0.03 + (0.93 * s) / slices.toDouble()
                val y = (box.y1 + frac * box.height).roundToInt().coerceIn(0, frame.height - 1)
                val rgb = ColorScience.sampleMedianRgb(
                    frame = frame,
                    xStart = xStart,
                    yStart = (y - 1).coerceAtLeast(0),
                    xEnd = xEnd,
                    yEnd = (y + 1).coerceAtMost(frame.height - 1),
                    step = 2
                )
                val hsv = rgb.toHsv()
                val lab = rgb.toLab()
                val isFilled = hsv.s >= 0.26 && hsv.v >= 0.38 &&
                    minFrostedDeltaEToOutsideBg(frame, box, y, lab) >= 16.5

                if (isFilled) {
                    if (frac < minFoundTopFrac) {
                        minFoundTopFrac = frac
                    }
                    val pLab = prevFilledLab
                    if (pLab != null && (frac - prevFilledFrac) <= 0.04 &&
                        ColorScience.deltaE2000(pLab, lab) >= 22.0
                    ) {
                        val boundaryFrac = (prevFilledFrac + frac) * 0.5
                        if (transitionFracs.none { abs(it - boundaryFrac) < 0.06 }) {
                            transitionFracs.add(boundaryFrac)
                        }
                    }
                    prevFilledLab = lab
                    prevFilledFrac = frac
                } else {
                    prevFilledLab = null
                }
            }
        }

        if (minFoundTopFrac > 0.90) return 0.015
        // সিন্থেটিক বা হেডস্পেসহীন টিউব: প্রায় ওপর থেকেই তরল শুরু
        if (minFoundTopFrac < 0.13) return 0.015

        // আসল গেমে পাশাপাশি দুই রঙের সন্ধিস্থল পাওয়া গেলে সেখান থেকে একক স্তরের প্রকৃত উচ্চতা বের করা
        if (transitionFracs.size >= 2) {
            transitionFracs.sort()
            val diffs = ArrayList<Double>()
            for (i in 0 until transitionFracs.size - 1) {
                val d = transitionFracs[i + 1] - transitionFracs[i]
                if (d in 0.11..0.24) diffs.add(d)
            }
            if (diffs.isNotEmpty()) {
                diffs.sort()
                val unitSpan = diffs[diffs.size / 2]
                return (0.985 - capacity * unitSpan).coerceIn(0.14, 0.34)
            }
        }

        // একরঙা স্তর থাকলে ৩ডি মেনিস্কাস ডোম (~5%) বাদ দিয়ে শীর্ষ ধরা
        return (minFoundTopFrac + 0.045).coerceIn(0.14, 0.32)
    }

    /**
     * ঘষা বা স্বচ্ছ কাঁচের (frosted/clear glass) ভেতর দিয়ে দেখা যাওয়া কাঠের বা নকশা ব্যাকগ্রাউন্ডের সাথে ন্যূনতম পার্থক্য মাপে।
     */
    private fun minFrostedDeltaEToOutsideBg(
        frame: PixelFrame,
        box: PixelBox,
        yMid: Int,
        sampleLab: LabColor
    ): Double {
        val margin = (frame.width * 0.012).roundToInt().coerceAtLeast(8)
        var bestDe = Double.POSITIVE_INFINITY

        val candidateXs = IntArray(2)
        var candidateCount = 0
        if (box.x1 - margin >= 3) candidateXs[candidateCount++] = box.x1 - margin
        if (box.x2 + margin < frame.width - 3) candidateXs[candidateCount++] = box.x2 + margin
        if (candidateCount == 0) candidateXs[candidateCount++] = 2

        for (i in 0 until candidateCount) {
            val px = candidateXs[i]
            // চেকারবোর্ড বা অনুভূমিক কাঠের তক্তার উভয় ছায়া ধরতে বাইরে ৩টি উচ্চতায় (yMid-16, yMid, yMid+16) ব্যাকগ্রাউন্ড পরীক্ষা
            for (yOff in BG_Y_OFFSETS) {
                val cy = (yMid + yOff).coerceIn(4, frame.height - 5)
                val bg = ColorScience.sampleMedianRgb(
                    frame = frame,
                    xStart = (px - 2).coerceAtLeast(0),
                    yStart = (cy - 4).coerceAtLeast(0),
                    xEnd = (px + 2).coerceAtMost(frame.width - 1),
                    yEnd = (cy + 4).coerceAtMost(frame.height - 1),
                    step = 2
                )
                var alphaIdx = 0
                while (alphaIdx < FROST_ALPHAS.size) {
                    val a = FROST_ALPHAS[alphaIdx]
                    val inv = 1.0 - a
                    val fr = (bg.r * inv + 180.0 * a).roundToInt()
                    val fg = (bg.g * inv + 180.0 * a).roundToInt()
                    val fb = (bg.b * inv + 183.0 * a).roundToInt()
                    val de = ColorScience.deltaE2000(sampleLab, ColorScience.rgbToLab(fr, fg, fb))
                    if (de < bestDe) bestDe = de
                    alphaIdx++
                }
            }
        }
        return bestDe
    }

    fun detectTubeBoxes(frame: PixelFrame): List<PixelBox> {
        val rimDetected = detectTubesByTopRimAndWalls(frame)
        if (rimDetected.size >= 3) {
            val primaryCheck = perceiveWithBoxes(frame, rimDetected)
            if (primaryCheck is PerceptionOutcome.Success) {
                return rimDetected
            }
        }
        val ridgeDetected = detectTubesByVerticalRidges(frame)
        return mergeComplementaryBoxes(rimDetected, ridgeDetected)
    }

    private fun mergeComplementaryBoxes(
        primary: List<PixelBox>,
        secondary: List<PixelBox>
    ): List<PixelBox> {
        if (primary.isEmpty()) return secondary
        if (secondary.isEmpty()) return primary

        val combined = ArrayList<PixelBox>(primary.size + secondary.size)
        combined.addAll(primary)
        for (cand in secondary) {
            val overlapsExisting = combined.any { existing ->
                abs(existing.centerX - cand.centerX) < minOf(existing.width, cand.width) * 0.65 &&
                    abs(existing.centerY - cand.centerY) < minOf(existing.height, cand.height) * 0.65
            }
            if (!overlapsExisting) {
                combined.add(cand)
            }
        }
        return orderBoxesInRows(combined)
    }

    /**
     * দ্রুত ও সর্বজনীন টিউব ডিটেক্টর:
     * সিন্থেটিক ফ্ল্যাট রিম এবং আসল গেমের ৩ডি উপবৃত্তাকার রিম + ১.৫px পাতলা স্পেকুলার কাঁচের দেয়াল উভয়ই খুঁজে বের করে।
     * ৩ থেকে ১৪+ টিউব সমর্থনের জন্য প্রস্থ সীমা 5.8%..22% রাখা হয়েছে।
     */
    private fun detectTubesByTopRimAndWalls(frame: PixelFrame): List<PixelBox> {
        val boardPx = boardRegion.toPixelBox(frame.width, frame.height)
        val w = frame.width
        val h = frame.height
        val pixels = frame.pixels

        val minRimW = (w * 0.058).roundToInt().coerceAtLeast(36)
        val maxRimW = (w * 0.225).roundToInt()
        val dyAboveNear = (h * 0.0045).roundToInt().coerceAtLeast(7)
        val dyAboveFar = (h * 0.0125).roundToInt().coerceAtLeast(16)
        val minWallSpan = (h * 0.12).roundToInt()

        val rawBoxes = ArrayList<PixelBox>()
        val yMin = boardPx.y1.coerceAtLeast(dyAboveFar + 2)
        val yMax = (boardPx.y2 - minWallSpan).coerceAtLeast(yMin)
        val xMin = boardPx.x1.coerceAtLeast(2)
        val xMax = (boardPx.x2 - 4).coerceAtMost(w - 5)

        val yStep = if (h >= 1400) 2 else 1

        var y = yMin
        while (y <= yMax) {
            // পরের রিম সারিগুলোর অপ্রয়োজনীয় রি-চেক এড়াতে পাওয়া বক্সের রিমে দ্রুত স্কিপ নয়, লাইন স্ক্যান হালকা রাখা
            val rowOff = y * w
            val aboveNearOff = (y - dyAboveNear) * w
            val aboveFarOff = (y - dyAboveFar) * w

            var runStart = -1
            var x = xMin
            while (x <= xMax) {
                val p = pixels[rowOff + x]
                val r = (p ushr 16) and 0xFF
                val g = (p ushr 8) and 0xFF
                val b = p and 0xFF

                // কাঁচের রিম অবশ্যই উজ্জ্বল ও কম-স্যাচুরেটেড (রঙিন বোতাম বা কাঠের তক্তা শুরুতেই বাদ পড়ে)
                val minCh = min(r, min(g, b))
                val maxCh = max(r, max(g, b))
                val isGlassTone = minCh >= 125 && maxCh >= 152 && (maxCh - minCh) <= 80

                var validRimPx = false
                if (isGlassTone) {
                    val pNext = pixels[rowOff + x + 3]
                    val hDiff = abs(r - ((pNext ushr 16) and 0xFF)) +
                        abs(g - ((pNext ushr 8) and 0xFF)) +
                        abs(b - (pNext and 0xFF))
                    if (hDiff <= 34) {
                        val pUp1 = pixels[aboveNearOff + x]
                        val vDiff1 = abs(r - ((pUp1 ushr 16) and 0xFF)) +
                            abs(g - ((pUp1 ushr 8) and 0xFF)) +
                            abs(b - (pUp1 and 0xFF))
                        if (vDiff1 >= 10) {
                            validRimPx = true
                        } else {
                            // ৩ডি উপবৃত্তাকার রিমের নিচের ঠোঁটের ক্ষেত্রে dyAboveFar ওপরে ব্যাকগ্রাউন্ড থাকে
                            val pUp2 = pixels[aboveFarOff + x]
                            val vDiff2 = abs(r - ((pUp2 ushr 16) and 0xFF)) +
                                abs(g - ((pUp2 ushr 8) and 0xFF)) +
                                abs(b - (pUp2 and 0xFF))
                            validRimPx = vDiff2 >= 14
                        }
                    }
                }

                if (validRimPx) {
                    if (runStart < 0) runStart = x
                } else if (runStart >= 0) {
                    val rimEnd = x + 2
                    val rimW = rimEnd - runStart
                    if (rimW in minRimW..maxRimW) {
                        if (!isNearExistingCandidate(rawBoxes, runStart, y)) {
                            tryExtractTubeFromRim(frame, runStart, rimEnd, y)?.let {
                                rawBoxes.add(it)
                            }
                        }
                    }
                    runStart = -1
                }
                x++
            }
            if (runStart >= 0) {
                val rimEnd = xMax + 2
                val rimW = rimEnd - runStart
                if (rimW in minRimW..maxRimW && !isNearExistingCandidate(rawBoxes, runStart, y)) {
                    tryExtractTubeFromRim(frame, runStart, rimEnd, y)?.let {
                        rawBoxes.add(it)
                    }
                }
            }
            y += yStep
        }

        if (rawBoxes.isEmpty()) return emptyList()
        return orderBoxesInRows(rawBoxes)
    }

    private fun isNearExistingCandidate(existing: List<PixelBox>, rimX1: Int, rimY: Int): Boolean {
        for (i in existing.indices.reversed()) {
            val b = existing[i]
            if (rimY - b.y1 > 28) break
            if (abs(b.y1 - rimY) <= 26 && abs(b.x1 - rimX1) <= 24) return true
        }
        return false
    }

    private fun tryExtractTubeFromRim(
        frame: PixelFrame,
        rimX1: Int,
        rimX2: Int,
        rimY: Int
    ): PixelBox? {
        val approxW = rimX2 - rimX1
        val xRimMid = (rimX1 + rimX2) / 2
        val dyBelowRim = (frame.height * 0.011).roundToInt().coerceIn(12, 26)
        val dyBelowRim2 = (dyBelowRim / 2).coerceAtLeast(8)

        // পাতলা রিম যাচাই: রিমের নিচে তরল বা খালি ব্যাকগ্রাউন্ড থাকে (পার্থক্য >= 14)
        val stepBelow1 = rgbL1(frame, xRimMid, rimY + 1, xRimMid, (rimY + dyBelowRim).coerceAtMost(frame.height - 1))
        val stepBelow2 = rgbL1(frame, xRimMid, rimY + 1, xRimMid, (rimY + dyBelowRim2).coerceAtMost(frame.height - 1))
        if (max(stepBelow1, stepBelow2) < 13) return null

        // ৩ডি উপবৃত্তাকার রিম হলে আসল শীর্ষ ঠোঁট (upper lip) কয়েক পিক্সেল ওপরে থাকে (নিচে গহ্বরের কনট্রাস্টও থাকতে হবে যাতে হালকা থিমের বৃত্তের কিনারা রিম বলে ভুল না হয়)
        var actualTopY = rimY
        val lookUpMax = (approxW * 0.24).roundToInt().coerceAtMost(20)
        for (dy in lookUpMax downTo 2 step 2) {
            val yTest = rimY - dy
            if (yTest < 4) continue
            if (isBrightGlassPixel(frame, xRimMid, yTest) &&
                rgbL1(frame, xRimMid, yTest, xRimMid, (yTest - 6).coerceAtLeast(0)) >= 14 &&
                rgbL1(frame, xRimMid, yTest, xRimMid, (yTest + 5).coerceAtMost(frame.height - 1)) >= 10
            ) {
                actualTopY = yTest
                break
            }
        }

        val wallCheckTop = (rimY + (approxW * 0.22).roundToInt()).coerceAtMost(frame.height - 4)
        val wallCheckSpan = (approxW * 2.15).roundToInt().coerceAtLeast(80)
        val wallCheckBottom = (wallCheckTop + wallCheckSpan).coerceAtMost(frame.height - 4)
        if (wallCheckBottom - wallCheckTop < 60) return null

        val dxOut = (approxW * 0.09).roundToInt().coerceIn(5, 11)
        val insetMax = (approxW * 0.14).roundToInt().coerceAtLeast(10)

        var xLeftOuter = -1
        val leftStart = (rimX1 - 2).coerceAtLeast(dxOut + 2)
        val leftEnd = (rimX1 + insetMax).coerceAtMost(frame.width - 6)
        for (x in leftStart..leftEnd) {
            if (hasSpecularGlassWall(frame, x, wallCheckTop, wallCheckBottom, isLeft = true, dxOut = dxOut)) {
                xLeftOuter = x
                break
            }
        }
        if (xLeftOuter < 0) return null

        var xRightOuter = -1
        val rightStart = (rimX2 + 2).coerceAtMost(frame.width - dxOut - 3)
        val rightEnd = (rimX2 - insetMax).coerceAtLeast(xLeftOuter + 24)
        for (x in rightStart downTo rightEnd) {
            if (hasSpecularGlassWall(frame, x, wallCheckTop, wallCheckBottom, isLeft = false, dxOut = dxOut)) {
                xRightOuter = x
                break
            }
        }
        if (xRightOuter < 0) return null

        val tubeW = xRightOuter - xLeftOuter
        if (tubeW < (frame.width * 0.055).roundToInt()) return null

        val xMid = (xLeftOuter + xRightOuter) / 2
        val bottomMin = (actualTopY + (tubeW * 2.25).roundToInt()).coerceAtMost(frame.height - 8)
        val bottomMax = (actualTopY + (tubeW * 4.05).roundToInt()).coerceAtMost(frame.height - 8)
        if (bottomMax <= bottomMin) return null

        val outLeftX = (xLeftOuter - dxOut).coerceAtLeast(1)
        val outRightX = (xRightOuter + dxOut).coerceAtMost(frame.width - 2)

        var yBottom = -1
        for (yB in bottomMax downTo bottomMin) {
            if (isBrightGlassPixel(frame, xMid, yB)) {
                val belowContrast = max(
                    rgbL1(frame, xMid, yB, xMid, (yB + 5).coerceAtMost(frame.height - 1)),
                    rgbL1(frame, xMid, yB, xMid, (yB + 9).coerceAtMost(frame.height - 1))
                )
                // হালকা/সাদা থিমেও দুই সারির ফাঁকা জায়গা বাদ দিতে: yB-এর ওপরে দেয়ালের বাইরের সাথে কনট্রাস্টসহ অবিচ্ছিন্ন ধার থাকতে হবে
                val yNearBottom = (yB - (tubeW * 0.35).roundToInt()).coerceAtLeast(wallCheckTop)
                val wallsReachBottom = hasGlassWallAtY(frame, xLeftOuter, yNearBottom, outLeftX) &&
                    hasGlassWallAtY(frame, xRightOuter, yNearBottom, outRightX)
                if (belowContrast >= 14 && wallsReachBottom) {
                    yBottom = yB
                    break
                }
            }
        }
        if (yBottom < 0) return null

        val aspect = (yBottom - actualTopY).toDouble() / tubeW.toDouble()
        if (aspect !in 2.2..4.6) return null

        return PixelBox(
            x1 = xLeftOuter,
            y1 = actualTopY,
            x2 = xRightOuter,
            y2 = yBottom
        )
    }

    /**
     * ১.৫px পাতলা আসল কাঁচের ধার কিংবা ৭px মোটা সিন্থেটিক কাঁচের দেয়াল যাচাই করে:
     * x-এর আশেপাশে [-1..+1] উইন্ডোতে উজ্জ্বল কাঁচের পিক্সেল এবং বাইরের ব্যাকগ্রাউন্ডের সাথে স্পষ্ট কনট্রাস্ট থাকতে হবে।
     */
    private fun hasSpecularGlassWall(
        frame: PixelFrame,
        xWall: Int,
        yFrom: Int,
        yTo: Int,
        isLeft: Boolean,
        dxOut: Int
    ): Boolean {
        val steps = 20
        val dy = ((yTo - yFrom) / steps).coerceAtLeast(3)
        var hits = 0
        var total = 0
        val outX = if (isLeft) (xWall - dxOut).coerceAtLeast(1) else (xWall + dxOut).coerceAtMost(frame.width - 2)

        var y = yFrom
        while (y <= yTo) {
            total++
            var matchedAtY = false
            for (dx in -1..1) {
                val x = (xWall + dx).coerceIn(1, frame.width - 2)
                if (isBrightGlassPixel(frame, x, y) && rgbL1(frame, x, y, outX, y) >= 12) {
                    matchedAtY = true
                    break
                }
            }
            if (matchedAtY) hits++
            y += dy
        }
        return total > 0 && hits >= total * 0.68
    }

    private fun hasGlassWallAtY(frame: PixelFrame, xCenter: Int, y: Int, outX: Int): Boolean {
        for (dx in -2..2) {
            val x = (xCenter + dx).coerceIn(0, frame.width - 1)
            if (isBrightGlassPixel(frame, x, y) && rgbL1(frame, x, y, outX, y) >= 11) {
                return true
            }
        }
        return false
    }

    private fun isBrightGlassPixel(frame: PixelFrame, x: Int, y: Int): Boolean {
        val p = frame.pixels[y * frame.width + x]
        val r = (p ushr 16) and 0xFF
        val g = (p ushr 8) and 0xFF
        val b = p and 0xFF
        val minCh = min(r, min(g, b))
        val maxCh = max(r, max(g, b))
        return minCh >= 115 && maxCh >= 150
    }

    private fun orderBoxesInRows(boxes: List<PixelBox>): List<PixelBox> {
        if (boxes.isEmpty()) return emptyList()
        val deduped = ArrayList<PixelBox>(boxes.size)
        for (b in boxes.sortedWith(compareBy({ it.y1 }, { it.x1 }))) {
            val dup = deduped.any { prev ->
                abs(prev.centerX - b.centerX) <= min(prev.width, b.width) * 0.55 &&
                    abs(prev.centerY - b.centerY) <= min(prev.height, b.height) * 0.55
            }
            if (!dup) deduped.add(b)
        }

        val widths = deduped.map { it.width }.sorted()
        val medianW = widths[widths.size / 2]
        val heights = deduped.map { it.height }.sorted()
        val medianH = heights[heights.size / 2]

        val filtered = deduped.filter { box ->
            abs(box.width - medianW) <= medianW * 0.20 &&
                abs(box.height - medianH) <= medianH * 0.20
        }
        if (filtered.isEmpty()) return emptyList()

        val rowThreshold = (medianH * 0.45).roundToInt()
        val rows = ArrayList<MutableList<PixelBox>>()
        for (box in filtered.sortedBy { it.y1 }) {
            val row = rows.firstOrNull { abs(it[0].y1 - box.y1) <= rowThreshold }
            if (row != null) row.add(box) else rows.add(mutableListOf(box))
        }

        val ordered = ArrayList<PixelBox>(filtered.size)
        for (row in rows) {
            row.sortBy { it.x1 }
            for (box in row) {
                val prev = ordered.lastOrNull()
                if (prev == null || abs(prev.y1 - box.y1) > rowThreshold || box.x1 >= prev.x2 - 8) {
                    ordered.add(box)
                }
            }
        }
        return ordered
    }

    /**
     * ফলব্যাক উল্লম্ব রিজ ডিটেক্টর (খোলা মুখের রিমহীন U-টিউবের জন্য):
     * শুধুমাত্র উজ্জ্বল কাঁচের বর্ডার স্ট্রোক গ্রহণ করে যাতে কাঠের তক্তার কালো ফাঁটল টিউব বলে ভুল না হয়।
     */
    private fun detectTubesByVerticalRidges(frame: PixelFrame): List<PixelBox> {
        val boardPx = boardRegion.toPixelBox(frame.width, frame.height)
        val w = frame.width
        val h = frame.height

        val dxRidge = (w * 0.0065).roundToInt().coerceAtLeast(5)
        val dySmooth = (h * 0.005).roundToInt().coerceAtLeast(8)
        val minWallRun = (h * 0.12).roundToInt()
        val minTubeW = (w * 0.058).roundToInt().coerceAtLeast(36)
        val maxTubeW = (w * 0.195).roundToInt()

        data class WallRidge(
            val xCenter: Int,
            val xMin: Int,
            val xMax: Int,
            val yStart: Int,
            val yEnd: Int,
            val wallColor: RgbColor
        )

        val rawColumns = ArrayList<WallRidge>()
        val xScanMin = (boardPx.x1 + dxRidge + 2).coerceAtLeast(dxRidge + 1)
        val xScanMax = (boardPx.x2 - dxRidge - 2).coerceAtMost(w - dxRidge - 2)
        val yScanMin = boardPx.y1.coerceAtLeast(dySmooth + 1)
        val yScanMax = boardPx.y2.coerceAtMost(h - dySmooth - 2)

        for (x in xScanMin..xScanMax) {
            var runStart = -1
            var totalRows = 0
            var leftOkRows = 0
            var rightOkRows = 0
            var gapPx = 0

            fun tryEmitSpan(runEnd: Int) {
                if (runEnd - runStart >= minWallRun &&
                    totalRows >= 70 &&
                    leftOkRows >= totalRows * 0.65 &&
                    rightOkRows >= totalRows * 0.65
                ) {
                    val wc = ColorScience.sampleMedianRgb(frame, x, runStart + 20, x, runEnd - 20, step = 4)
                    val minCh = min(wc.r, min(wc.g, wc.b))
                    val maxCh = max(wc.r, max(wc.g, wc.b))
                    if (minCh >= 115 && maxCh >= 150) {
                        rawColumns.add(WallRidge(x, x, x, runStart, runEnd, wc))
                    }
                }
            }

            var y = yScanMin
            while (y <= yScanMax) {
                val isBright = isBrightGlassPixel(frame, x, y)
                val vDiff = if (isBright) rgbL1(frame, x, y, x, y + dySmooth) else 999
                val leftContrast = if (isBright) rgbL1(frame, x, y, x - dxRidge, y) else 0
                val rightContrast = if (isBright) rgbL1(frame, x, y, x + dxRidge, y) else 0

                val isRidge = isBright && vDiff <= 28 && max(leftContrast, rightContrast) >= 16
                if (isRidge) {
                    if (runStart < 0) {
                        runStart = y
                        totalRows = 0
                        leftOkRows = 0
                        rightOkRows = 0
                    }
                    totalRows++
                    if (leftContrast >= 14) leftOkRows++
                    if (rightContrast >= 14) rightOkRows++
                    gapPx = 0
                } else if (runStart >= 0) {
                    gapPx += 3
                    if (gapPx > 30) {
                        tryEmitSpan(y - gapPx)
                        runStart = -1
                        gapPx = 0
                    }
                }
                y += 3
            }
            if (runStart >= 0) {
                tryEmitSpan(yScanMax - gapPx)
            }
        }

        if (rawColumns.size < 2) return emptyList()

        val sortedCols = rawColumns.sortedWith(compareBy({ it.yStart / 80 }, { it.xCenter }))
        val groups = ArrayList<MutableList<WallRidge>>()
        for (col in sortedCols) {
            val match = groups.firstOrNull { grp ->
                val last = grp.last()
                val xClose = abs(col.xCenter - last.xCenter) <= 8
                val yOverlap = min(col.yEnd, last.yEnd) - max(col.yStart, last.yStart)
                xClose && yOverlap > 90
            }
            if (match != null) match.add(col) else groups.add(mutableListOf(col))
        }

        val walls = groups.map { grp ->
            val minX = grp.minOf { it.xMin }
            val maxX = grp.maxOf { it.xMax }
            WallRidge(
                xCenter = (minX + maxX) / 2,
                xMin = minX,
                xMax = maxX,
                yStart = grp.minOf { it.yStart },
                yEnd = grp.maxOf { it.yEnd },
                wallColor = grp[grp.size / 2].wallColor
            )
        }.sortedWith(compareBy({ it.yStart / 100 }, { it.xCenter }))

        val candidateBoxes = ArrayList<PixelBox>()
        val usedWall = BooleanArray(walls.size)

        for (i in walls.indices) {
            if (usedWall[i]) continue
            val lw = walls[i]
            for (j in i + 1 until walls.size) {
                if (usedWall[j]) continue
                val rw = walls[j]
                val outerW = rw.xMax - lw.xMin
                if (outerW < minTubeW) continue
                if (outerW > maxTubeW) {
                    if (abs(rw.yStart - lw.yStart) < h * 0.05) break else continue
                }
                val overlapTop = max(lw.yStart, rw.yStart)
                val overlapBottom = min(lw.yEnd, rw.yEnd)
                if (overlapBottom - overlapTop < minWallRun * 0.75) continue
                if (abs(lw.yStart - rw.yStart) > h * 0.05) continue

                val xMid = (lw.xMin + rw.xMax) / 2
                val bottomEnd = (overlapBottom + (outerW * 0.42).roundToInt()).coerceAtMost(h - 8)
                var foundBottom = -1
                for (yB in bottomEnd downTo overlapBottom - 8) {
                    if (isBrightGlassPixel(frame, xMid, yB) &&
                        rgbL1(frame, xMid, yB, xMid, (yB + 6).coerceAtMost(h - 1)) >= 14
                    ) {
                        foundBottom = yB
                        break
                    }
                }
                if (foundBottom < 0) continue

                val aspect = (foundBottom - overlapTop).toDouble() / outerW.toDouble()
                if (aspect !in 2.1..4.6) continue

                usedWall[i] = true
                usedWall[j] = true
                candidateBoxes.add(PixelBox(lw.xMin, overlapTop, rw.xMax, foundBottom))
                break
            }
        }

        return orderBoxesInRows(candidateBoxes)
    }

    private fun clusterFilledSamples(samples: List<SlotSample>): List<MutableList<SlotSample>>? {
        val clusters = ArrayList<MutableList<SlotSample>>()
        val mergeThreshold = 13.0

        for (sample in samples) {
            var bestClusterIdx = -1
            var bestDist = Double.POSITIVE_INFINITY
            var secondBestDist = Double.POSITIVE_INFINITY

            for (cIdx in clusters.indices) {
                val centroid = clusterCentroidHsv(clusters[cIdx])
                val dist = boardClusterDistance(sample.hsv, centroid)
                if (dist < bestDist) {
                    secondBestDist = bestDist
                    bestDist = dist
                    bestClusterIdx = cIdx
                } else if (dist < secondBestDist) {
                    secondBestDist = dist
                }
            }

            if (bestClusterIdx >= 0 && bestDist <= mergeThreshold) {
                if (secondBestDist <= mergeThreshold * 1.12 && secondBestDist - bestDist < 3.2) {
                    return null
                }
                clusters[bestClusterIdx].add(sample)
            } else {
                clusters.add(mutableListOf(sample))
            }
        }

        // কোনো ক্লাস্টারে ৮টি স্তর (যেমন blue + navy একসাথে মিলে গেলে) থাকলে CIE Lab / Value অনুযায়ী ২টি ৪-স্তরের ক্লাস্টারে ভাগ করা
        val refined = ArrayList<MutableList<SlotSample>>(clusters.size + 2)
        for (cluster in clusters) {
            if (cluster.size == capacity * 2) {
                val splitPair = trySplitMergedColorPair(cluster) ?: return null
                refined.add(splitPair.first)
                refined.add(splitPair.second)
            } else {
                refined.add(cluster)
            }
        }

        for (i in refined.indices) {
            val ci = clusterCentroidHsv(refined[i])
            for (j in i + 1 until refined.size) {
                val cj = clusterCentroidHsv(refined[j])
                if (boardClusterDistance(ci, cj) < 11.5) {
                    return null
                }
            }
        }

        return refined
    }

    /**
     * যদি কাছাকাছি হিউ-এর দুটি আলাদা রং (যেমন হালকা নীল ও গাঢ় নেভি নীল) একটি ৮-সদস্যের ক্লাস্টারে একত্র হয়,
     * তবে তাদের উজ্জ্বলতা ও পারসেপচুয়াল দূরত্ব স্পষ্ট হলে দুটি ৪-সদস্যের ক্লাস্টারে ভাগ করে, অস্পষ্ট হলে null দেয়।
     */
    private fun trySplitMergedColorPair(cluster: List<SlotSample>): Pair<MutableList<SlotSample>, MutableList<SlotSample>>? {
        if (cluster.size != capacity * 2) return null
        val byLightness = cluster.sortedBy { it.lab.l }
        val darkHalf = byLightness.subList(0, capacity).toMutableList()
        val brightHalf = byLightness.subList(capacity, capacity * 2).toMutableList()

        val darkCenter = clusterCentroidHsv(darkHalf)
        val brightCenter = clusterCentroidHsv(brightHalf)
        val interDist = boardClusterDistance(darkCenter, brightCenter)
        if (interDist < 11.5) {
            return null
        }

        val maxDarkIntra = darkHalf.maxOf { boardClusterDistance(it.hsv, darkCenter) }
        val maxBrightIntra = brightHalf.maxOf { boardClusterDistance(it.hsv, brightCenter) }
        if (interDist <= max(maxDarkIntra, maxBrightIntra) * 1.45) {
            return null
        }
        return darkHalf to brightHalf
    }

    private fun assignClusterNames(clusters: List<List<SlotSample>>): List<String>? {
        val assigned = Array(clusters.size) { "" }
        val usedProto = BooleanArray(CANONICAL_PROTOTYPES.size)

        data class MatchPair(val clusterIdx: Int, val protoIdx: Int, val dist: Double)
        val pairs = ArrayList<MatchPair>(clusters.size * CANONICAL_PROTOTYPES.size)

        for (cIdx in clusters.indices) {
            val centroid = clusterCentroidHsv(clusters[cIdx])
            for (pIdx in CANONICAL_PROTOTYPES.indices) {
                val p = CANONICAL_PROTOTYPES[pIdx]
                val dist = prototypeNamingDistance(centroid, HsvColor(p.h, p.s, p.v))
                pairs.add(MatchPair(cIdx, pIdx, dist))
            }
        }
        pairs.sortBy { it.dist }

        for (pair in pairs) {
            if (assigned[pair.clusterIdx].isNotEmpty() || usedProto[pair.protoIdx]) continue
            if (pair.dist <= 26.0) {
                assigned[pair.clusterIdx] = CANONICAL_PROTOTYPES[pair.protoIdx].name
                usedProto[pair.protoIdx] = true
            }
        }

        var customIdx = 1
        for (i in assigned.indices) {
            if (assigned[i].isEmpty()) {
                assigned[i] = "color_${customIdx++}"
            }
        }
        return assigned.toList()
    }

    private fun clusterCentroidHsv(samples: List<SlotSample>): HsvColor {
        var sinSum = 0.0
        var cosSum = 0.0
        var sSum = 0.0
        var vSum = 0.0
        for (smp in samples) {
            val rad = Math.toRadians(smp.hsv.h)
            sinSum += sin(rad)
            cosSum += cos(rad)
            sSum += smp.hsv.s
            vSum += smp.hsv.v
        }
        val n = samples.size.toDouble()
        var meanHue = Math.toDegrees(atan2(sinSum / n, cosSum / n))
        if (meanHue < 0.0) meanHue += 360.0
        return HsvColor(h = meanHue, s = sSum / n, v = vSum / n)
    }

    private fun boardClusterDistance(c1: HsvColor, c2: HsvColor): Double {
        val dh = ColorScience.circularHueDiffDeg(c1.h, c2.h)
        val ds = 50.0 * abs(c1.s - c2.s)
        val dv = 28.0 * abs(c1.v - c2.v)
        return sqrt(dh * dh + ds * ds + dv * dv)
    }

    /** আসল গেমে প্যাস্টেল বনাম উজ্জ্বল রঙের নাম মেলাতে Hue ও Value উভয়ই বিবেচনা করে (যাতে blue ও navy আলাদা থাকে)। */
    private fun prototypeNamingDistance(c1: HsvColor, c2: HsvColor): Double {
        val dh = ColorScience.circularHueDiffDeg(c1.h, c2.h)
        val ds = 30.0 * abs(c1.s - c2.s)
        val dv = 28.0 * abs(c1.v - c2.v)
        return sqrt(dh * dh + ds * ds + dv * dv)
    }

    private fun isPatchConsistent(
        frame: PixelFrame,
        xStart: Int,
        yStart: Int,
        xEnd: Int,
        yEnd: Int
    ): Boolean {
        val xm = (xStart + xEnd) / 2
        val ym = (yStart + yEnd) / 2
        val c1 = ColorScience.sampleMedianRgb(frame, xStart, yStart, xm, ym, step = 2)
        val c2 = ColorScience.sampleMedianRgb(frame, xm, ym, xEnd, yEnd, step = 2)
        val de = ColorScience.deltaE2000(c1.toLab(), c2.toLab())
        return de <= 24.0
    }

    private fun rgbL1(frame: PixelFrame, x1: Int, y1: Int, x2: Int, y2: Int): Int {
        val pixels = frame.pixels
        val fw = frame.width
        val p1 = pixels[y1 * fw + x1]
        val p2 = pixels[y2 * fw + x2]
        return abs(((p1 ushr 16) and 0xFF) - ((p2 ushr 16) and 0xFF)) +
            abs(((p1 ushr 8) and 0xFF) - ((p2 ushr 8) and 0xFF)) +
            abs((p1 and 0xFF) - (p2 and 0xFF))
    }

    companion object {
        private val FROST_ALPHAS = doubleArrayOf(0.0, 0.14, 0.28, 0.40)
        private val BG_Y_OFFSETS = intArrayOf(-16, 0, 16)

        private val CANONICAL_PROTOTYPES = listOf(
            ColorPrototype("red", h = 355.5, s = 0.755, v = 0.90),
            ColorPrototype("orange", h = 29.0, s = 0.960, v = 0.95),
            ColorPrototype("yellow", h = 45.0, s = 0.620, v = 0.96),
            ColorPrototype("green", h = 140.0, s = 0.650, v = 0.78),
            ColorPrototype("teal", h = 188.0, s = 0.920, v = 0.85),
            ColorPrototype("blue", h = 216.0, s = 0.772, v = 0.96),
            ColorPrototype("purple", h = 265.0, s = 0.540, v = 0.86),
            ColorPrototype("magenta", h = 298.0, s = 0.780, v = 0.88),
            ColorPrototype("pink", h = 328.5, s = 0.580, v = 0.98),
            ColorPrototype("brown", h = 22.0, s = 0.620, v = 0.48),
            ColorPrototype("olive", h = 68.0, s = 0.820, v = 0.68),
            ColorPrototype("lime", h = 99.0, s = 0.740, v = 0.88),
            ColorPrototype("navy", h = 236.0, s = 0.780, v = 0.54)
        )
    }
}
