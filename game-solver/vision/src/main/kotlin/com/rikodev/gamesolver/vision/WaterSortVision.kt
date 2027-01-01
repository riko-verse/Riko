package com.rikodev.gamesolver.vision

import com.rikodev.gamesolver.core.NormalizedRect
import com.rikodev.gamesolver.core.PixelBox
import com.rikodev.gamesolver.core.PixelFrame
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Water Sort ভিশন পাইপলাইন:
 * ১. কোনো হার্ডকোডেড বক্স ছাড়াই স্ক্রিন থেকে সব টিউব (ভর্তি ও খালি) শনাক্ত করে
 * ২. গ্লসি হাইলাইট বাদ দিয়ে প্রতিটি স্তরের রং পড়ে
 * ৩. ছায়া-সহনশীল (shading-invariant) ক্লাস্টারিং ও যাচাইয়ের মাধ্যমে বোর্ডের অবস্থা বের করে
 * ৪. অনিশ্চিত হলে ভুল অনুমান না করে Uncertain ("বুঝতে পারছি না") ফেরত দেয়
 */
class WaterSortVision(
    private val capacity: Int = 4,
    private val boardRegion: NormalizedRect = NormalizedRect(0.01f, 0.15f, 0.98f, 0.62f)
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

        // রিম ডিটেক্টরে কোনো হালকা বৃত্তের কারণে ১টি টিউব বাদ পড়লে উল্লম্ব দেয়াল রিজ ডিটেক্টরের সাথে সমন্বয় করে পুনরায় যাচাই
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

        val filledSamples = ArrayList<SlotSample>()
        val slotEmptyMatrix = Array(boxes.size) { BooleanArray(capacity) }

        for (tIdx in boxes.indices) {
            val box = boxes[tIdx]
            if (box.width < 20 || box.height < 60) {
                return PerceptionOutcome.Uncertain("বুঝতে পারছি না: টিউবের আকার অস্বাভাবিক")
            }

            val slotHeight = box.height.toDouble() / capacity.toDouble()
            // গ্লসি বাম হাইলাইট (x: 0..38%) ও বর্ডার এড়িয়ে ডান-মাঝের পরিষ্কার অংশ থেকে রং পড়া
            val xStart = box.x1 + (box.width * 0.46).roundToInt()
            val xEnd = box.x1 + (box.width * 0.82).roundToInt()

            var seenEmptyInTube = false
            for (slot in 0 until capacity) {
                val slotFromTop = capacity - 1 - slot
                val yStart = box.y1 + ((slotFromTop + 0.26) * slotHeight).roundToInt()
                val yEnd = box.y1 + ((slotFromTop + 0.74) * slotHeight).roundToInt()
                val yMid = (yStart + yEnd) / 2

                if (!isPatchConsistent(frame, xStart, yStart, xEnd, yEnd)) {
                    return PerceptionOutcome.Uncertain("বুঝতে পারছি না: টিউবের ভেতরে অস্থির বা ঢাকা ছবি")
                }

                val rgb = ColorScience.sampleMedianRgb(frame, xStart, yStart, xEnd, yEnd, step = 2)
                val hsv = rgb.toHsv()
                val lab = rgb.toLab()

                val bgRgb = sampleOutsideBackground(frame, box, yMid)
                val bgLab = bgRgb.toLab()
                val deltaEToBg = ColorScience.deltaE2000(lab, bgLab)

                val isClearlyEmpty = deltaEToBg < 13.5 ||
                    (hsv.s < 0.18 && hsv.v > 0.80) ||
                    (hsv.v < 0.36 && deltaEToBg < 22.0)

                val isClearlyFilled = deltaEToBg >= 20.0 && hsv.s >= 0.32 && hsv.v >= 0.45

                if (!isClearlyEmpty && !isClearlyFilled) {
                    return PerceptionOutcome.Uncertain("বুঝতে পারছি না: টিউব ${tIdx + 1}-এ রঙের উপস্থিতি অস্পষ্ট")
                }

                if (isClearlyEmpty) {
                    slotEmptyMatrix[tIdx][slot] = true
                    seenEmptyInTube = true
                } else {
                    if (seenEmptyInTube) {
                        // নিচে খালি অথচ ওপরে রং — ঢালার অ্যানিমেশন চলছে
                        return PerceptionOutcome.Uncertain("বুঝতে পারছি না: তরল স্থির হয়নি")
                    }
                    slotEmptyMatrix[tIdx][slot] = false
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

        // ছায়া-নিরপেক্ষ (shading-invariant) ক্লাস্টারিং
        val clusters = clusterFilledSamples(filledSamples)
            ?: return PerceptionOutcome.Uncertain("বুঝতে পারছি না: কাছাকাছি দুই রঙের পার্থক্য নিশ্চিত নয়")

        // প্রতিটি ক্লাস্টারের সদস্য সংখ্যা capacity-র গুণিতক কিনা যাচাই
        for (cluster in clusters) {
            if (cluster.size % capacity != 0) {
                return PerceptionOutcome.Uncertain(
                    "বুঝতে পারছি না: একটি রঙের স্তর সংখ্যা (${cluster.size}) অসামঞ্জস্যপূর্ণ"
                )
            }
        }

        val clusterNames = assignClusterNames(clusters)
            ?: return PerceptionOutcome.Uncertain("বুঝতে পারছি না: রঙের পরিচয় অস্পষ্ট")

        val tubeColors = Array(boxes.size) { ArrayList<String>(capacity) }
        for (cIdx in clusters.indices) {
            val colorName = clusterNames[cIdx]
            for (sample in clusters[cIdx]) {
                // পরে slot ক্রমে সাজাব
                tubeColors[sample.tubeIndex].add("${sample.slotBottomToTop}:$colorName")
            }
        }

        val orderedTubes = tubeColors.map { raw ->
            raw.sortedBy { it.substringBefore(':').toInt() }
                .map { it.substringAfter(':') }
        }

        val normBoxes = boxes.map { it.toNormalized(frame.width, frame.height) }
        return PerceptionOutcome.Success(
            tubesBottomToTop = orderedTubes,
            tubePixelBoxes = boxes,
            tubeNormalizedBoxes = normBoxes
        )
    }

    /**
     * কোনো পূর্বনির্ধারিত স্থানাঙ্ক ছাড়াই স্ক্রিনের বোর্ড অঞ্চল থেকে সব টিউব (খালি টিউবসহ) খুঁজে বের করে।
     * পদ্ধতি:
     * ১. দুই-পাশে কনট্রাস্ট থাকা উল্লম্বভাবে সুষম কাঁচের দেয়াল রিজ (two-sided vertical ridge) শনাক্ত করা
     * ২. দেয়ালের নিজস্ব কাঁচের রং (wallColor) মেপে বাম দেয়াল (ডানে বাঁকানো তলা/রিম) ও ডান দেয়াল (বামে বাঁকানো তলা/রিম) আলাদা করা
     * ৩. বাম ও ডান দেয়াল মিলিয়ে নিখুঁত [x1, y1, x2, y2] বক্স বের করা
     */
    fun detectTubeBoxes(frame: PixelFrame): List<PixelBox> {
        val rimDetected = detectTubesByTopRimAndWalls(frame)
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
     * প্রাথমিক টিউব ডিটেক্টর:
     * প্রতিটি টিউবের মুখের অনুভূমিক কাঁচের রিম বার + সেই একই কাঁচের রঙের বাম/ডান দেয়াল ও নিচের তলা যাচাই করে।
     * এতে খালি ও ভর্তি সব টিউব ১-২ পিক্সেল নিখুঁতভাবে ধরা পড়ে।
     */
    private fun detectTubesByTopRimAndWalls(frame: PixelFrame): List<PixelBox> {
        val boardPx = boardRegion.toPixelBox(frame.width, frame.height)
        val w = frame.width
        val h = frame.height

        val minRimW = (w * 0.11).roundToInt()
        val maxRimW = (w * 0.22).roundToInt()
        val dyAbove = (h * 0.004).roundToInt().coerceAtLeast(8)
        val minWallSpan = (h * 0.15).roundToInt()

        val rawBoxes = ArrayList<PixelBox>()
        val yMin = boardPx.y1.coerceAtLeast(dyAbove + 2)
        val yMax = (boardPx.y2 - minWallSpan).coerceAtLeast(yMin)
        val xMin = boardPx.x1.coerceAtLeast(2)
        val xMax = (boardPx.x2 - 4).coerceAtMost(w - 5)

        for (y in yMin..yMax step 2) {
            var runStart = -1
            for (x in xMin..xMax) {
                val hSmooth = rgbL1(frame, x, y, x + 3, y) <= 14
                val vStep = rgbL1(frame, x, y, x, y - dyAbove) >= 10
                if (hSmooth && vStep) {
                    if (runStart < 0) runStart = x
                } else if (runStart >= 0) {
                    val rimEnd = x + 2
                    val rimW = rimEnd - runStart
                    if (rimW in minRimW..maxRimW) {
                        tryExtractTubeFromRim(frame, runStart, rimEnd, y, minWallSpan)?.let {
                            rawBoxes.add(it)
                        }
                    }
                    runStart = -1
                }
            }
            if (runStart >= 0) {
                val rimEnd = xMax + 2
                val rimW = rimEnd - runStart
                if (rimW in minRimW..maxRimW) {
                    tryExtractTubeFromRim(frame, runStart, rimEnd, y, minWallSpan)?.let {
                        rawBoxes.add(it)
                    }
                }
            }
        }

        if (rawBoxes.isEmpty()) return emptyList()

        // একই টিউবের পরপর রিম সারিগুলো (যেমন y=456, 458, 460) একত্র করা
        val deduped = ArrayList<PixelBox>()
        for (box in rawBoxes.sortedWith(compareBy({ it.y1 }, { it.x1 }))) {
            val duplicate = deduped.any { prev ->
                abs(prev.y1 - box.y1) <= 24 && abs(prev.x1 - box.x1) <= 24
            }
            if (!duplicate) {
                deduped.add(box)
            }
        }

        return orderBoxesInRows(deduped)
    }

    private fun tryExtractTubeFromRim(
        frame: PixelFrame,
        rimX1: Int,
        rimX2: Int,
        rimY: Int,
        minWallSpan: Int
    ): PixelBox? {
        val rimColor = ColorScience.sampleMedianRgb(
            frame = frame,
            xStart = rimX1 + 14,
            yStart = rimY,
            xEnd = (rimX2 - 14).coerceAtLeast(rimX1 + 14),
            yEnd = (rimY + 2).coerceAtMost(frame.height - 1),
            step = 3
        )

        val wallCheckTop = (rimY + 20).coerceAtMost(frame.height - 2)
        val wallCheckBottom = (rimY + minWallSpan).coerceAtMost(frame.height - 2)
        if (wallCheckBottom - wallCheckTop < minWallSpan / 2) return null

        // আসল রিম একটি পাতলা অনুভূমিক কাঁচের বার (~8px পুরু), তাই রিমের ১৪px নিচে আলাদা রং (তরল বা খালি ব্যাকগ্রাউন্ড) থাকে;
        // কিন্তু ওপরের সারির তলার নিচের ফাঁকা ব্যাকগ্রাউন্ডে rimY এবং rimY+14 একই ব্যাকগ্রাউন্ড (পার্থক্য ০), তাই তা বাদ পড়ে।
        val xRimMid = (rimX1 + rimX2) / 2
        val dyBelowRim = (frame.height * 0.006).roundToInt().coerceAtLeast(12)
        if (rgbL1(frame, xRimMid, rimY + 1, xRimMid, (rimY + dyBelowRim).coerceAtMost(frame.height - 1)) < 14) {
            return null
        }

        val dxOut = (frame.width * 0.008).roundToInt().coerceAtLeast(7)
        val yWallMid = (wallCheckTop + wallCheckBottom) / 2
        val insetMax = ((rimX2 - rimX1) * 0.14).roundToInt().coerceAtLeast(16)
        var xLeftOuter = -1
        for (x in rimX1..(rimX1 + insetMax).coerceAtMost(frame.width - 4)) {
            val outX = (x - dxOut).coerceAtLeast(1)
            if (rgbL1(frame, x + 2, yWallMid, outX, yWallMid) >= 11 &&
                isUniformWallStroke(frame, x + 2, wallCheckTop, wallCheckBottom, rimColor)
            ) {
                xLeftOuter = x
                break
            }
        }
        if (xLeftOuter < 0) return null

        var xRightOuter = -1
        for (x in rimX2 downTo (rimX2 - insetMax).coerceAtLeast(4)) {
            val outX = (x + dxOut).coerceAtMost(frame.width - 2)
            if (rgbL1(frame, x - 2, yWallMid, outX, yWallMid) >= 11 &&
                isUniformWallStroke(frame, x - 2, wallCheckTop, wallCheckBottom, rimColor)
            ) {
                xRightOuter = x
                break
            }
        }
        if (xRightOuter < 0) return null

        val tubeW = xRightOuter - xLeftOuter
        if (tubeW < (frame.width * 0.10).roundToInt()) return null

        val xMid = (xLeftOuter + xRightOuter) / 2
        val bottomMin = (rimY + (tubeW * 2.3).roundToInt()).coerceAtMost(frame.height - 3)
        val bottomMax = (rimY + (tubeW * 3.6).roundToInt()).coerceAtMost(frame.height - 3)
        var yBottom = -1
        for (yB in bottomMax downTo bottomMin) {
            if (colorL1(frame, xMid, yB, rimColor) <= 32) {
                yBottom = yB
                break
            }
        }
        if (yBottom < 0) return null

        return PixelBox(
            x1 = xLeftOuter,
            y1 = rimY,
            x2 = xRightOuter,
            y2 = yBottom
        )
    }

    private fun orderBoxesInRows(boxes: List<PixelBox>): List<PixelBox> {
        if (boxes.isEmpty()) return emptyList()
        val widths = boxes.map { it.width }.sorted()
        val medianW = widths[widths.size / 2]
        val heights = boxes.map { it.height }.sorted()
        val medianH = heights[heights.size / 2]

        val filtered = boxes.filter { box ->
            abs(box.width - medianW) <= medianW * 0.16 &&
                abs(box.height - medianH) <= medianH * 0.16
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

    private fun detectTubesByVerticalRidges(frame: PixelFrame): List<PixelBox> {
        val boardPx = boardRegion.toPixelBox(frame.width, frame.height)
        val w = frame.width
        val h = frame.height

        val dxRidge = (w * 0.0065).roundToInt().coerceAtLeast(6)  // ~7px at 1080w (wall thickness ~6-7px)
        val dySmooth = (h * 0.005).roundToInt().coerceAtLeast(8)  // ~12px at 2400h
        val minWallRun = (h * 0.13).roundToInt()                  // ~312px at 2400h
        val minTubeW = (w * 0.11).roundToInt()                    // ~118px
        val maxTubeW = (w * 0.185).roundToInt()                   // ~200px (prevents bridging across neighbor tube gap!)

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
                    totalRows >= 95 &&
                    leftOkRows >= totalRows * 0.65 &&
                    rightOkRows >= totalRows * 0.65
                ) {
                    val wc = ColorScience.sampleMedianRgb(frame, x, runStart + 30, x, runEnd - 30, step = 4)
                    // ভেতরের ৩ পিক্সেল ব্যাকগ্রাউন্ড ফাঁক (moat) বাদ দিতে: দেয়ালের রং অবশ্যই বাইরের ব্যাকগ্রাউন্ড থেকে আলাদা হতে হবে
                    if (isDistinctFromOutsideBackground(frame, x, runStart, runEnd, wc) &&
                        isUniformWallStroke(frame, x, runStart + 24, runEnd - 24, wc)
                    ) {
                        rawColumns.add(WallRidge(x, x, x, runStart, runEnd, wc))
                    }
                }
            }

            for (y in yScanMin..yScanMax step 2) {
                val vDiff = rgbL1(frame, x, y, x, y + dySmooth)
                val leftContrast = rgbL1(frame, x, y, x - dxRidge, y)
                val rightContrast = rgbL1(frame, x, y, x + dxRidge, y)

                val isRidge = vDiff <= 24 && max(leftContrast, rightContrast) >= 18
                if (isRidge) {
                    if (runStart < 0) {
                        runStart = y
                        totalRows = 0
                        leftOkRows = 0
                        rightOkRows = 0
                    }
                    totalRows++
                    if (leftContrast >= 16) leftOkRows++
                    if (rightContrast >= 16) rightOkRows++
                    gapPx = 0
                } else if (runStart >= 0) {
                    gapPx += 2
                    if (gapPx > 32) {
                        tryEmitSpan(y - gapPx)
                        runStart = -1
                        gapPx = 0
                    }
                }
            }
            if (runStart >= 0) {
                tryEmitSpan(yScanMax - gapPx)
            }
        }

        if (rawColumns.size < 2) return emptyList()

        // পাশাপাশি x কলামগুলোকে (যেমন 7px চওড়া দেয়াল x=80..86) একটি করে WallRidge-এ একত্র করা
        val walls = clusterByXAndY(
            items = rawColumns,
            xOf = { it.xCenter },
            y1Of = { it.yStart },
            y2Of = { it.yEnd },
            pickRepresentative = { grp ->
                val minX = grp.minOf { it.xMin }
                val maxX = grp.maxOf { it.xMax }
                val midIdx = grp.size / 2
                val repColor = grp[midIdx].wallColor
                // পুরো ~7px চওড়া স্ট্রোকের আসল বাম ও ডান কিনারা মাপা
                val yProbe = (grp.minOf { it.yStart } + grp.maxOf { it.yEnd }) / 2
                var outerLeft = minX
                while (outerLeft > 1 && colorL1(frame, outerLeft - 1, yProbe, repColor) <= 24) {
                    outerLeft--
                }
                var outerRight = maxX
                while (outerRight < w - 2 && colorL1(frame, outerRight + 1, yProbe, repColor) <= 24) {
                    outerRight++
                }
                WallRidge(
                    xCenter = (outerLeft + outerRight) / 2,
                    xMin = outerLeft,
                    xMax = outerRight,
                    yStart = grp.minOf { it.yStart },
                    yEnd = grp.maxOf { it.yEnd },
                    wallColor = repColor
                )
            }
        )

        // বাম দেয়াল বনাম ডান দেয়াল জোড়া মেলানো: তলা ও ওপরের রিমে কাঁচের রং ভেতরের দিকে বেঁকে গেছে কিনা দেখা
        val candidateBoxes = ArrayList<PixelBox>()
        val sortedWalls = walls.sortedWith(compareBy({ it.yStart / 100 }, { it.xCenter }))
        val usedWall = BooleanArray(sortedWalls.size)

        for (i in sortedWalls.indices) {
            if (usedWall[i]) continue
            val lw = sortedWalls[i]

            var bestRightIdx = -1
            var bestBox: PixelBox? = null

            for (j in i + 1 until sortedWalls.size) {
                if (usedWall[j]) continue
                val rw = sortedWalls[j]
                val outerWidth = rw.xMax - lw.xMin
                if (outerWidth < minTubeW) continue
                if (outerWidth > maxTubeW) {
                    if (abs(rw.yStart - lw.yStart) < h * 0.05) break else continue
                }

                val overlapTop = max(lw.yStart, rw.yStart)
                val overlapBottom = minOf(lw.yEnd, rw.yEnd)
                if (overlapBottom - overlapTop < minWallRun * 0.80) continue
                if (abs(lw.yStart - rw.yStart) > h * 0.04) continue

                val refined = verifyAndRefineTubePair(
                    frame = frame,
                    xLeftOuter = lw.xMin,
                    xRightOuter = rw.xMax,
                    wallTop = overlapTop,
                    wallBottom = overlapBottom,
                    wallColor = lw.wallColor
                )
                if (refined != null) {
                    bestRightIdx = j
                    bestBox = refined
                    break
                }
            }

            if (bestRightIdx >= 0 && bestBox != null) {
                usedWall[i] = true
                usedWall[bestRightIdx] = true
                candidateBoxes.add(bestBox)
            }
        }

        if (candidateBoxes.isEmpty()) return emptyList()

        val widths = candidateBoxes.map { it.width }.sorted()
        val medianW = widths[widths.size / 2]
        val heights = candidateBoxes.map { it.height }.sorted()
        val medianH = heights[heights.size / 2]

        val filtered = candidateBoxes.filter { box ->
            abs(box.width - medianW) <= medianW * 0.16 &&
                abs(box.height - medianH) <= medianH * 0.16
        }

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

    private fun isDistinctFromOutsideBackground(
        frame: PixelFrame,
        x: Int,
        yStart: Int,
        yEnd: Int,
        wallColor: RgbColor
    ): Boolean {
        val yMid = (yStart + yEnd) / 2
        val leftMarginBg = ColorScience.sampleMedianRgb(
            frame = frame,
            xStart = 2,
            yStart = (yMid - 20).coerceAtLeast(0),
            xEnd = 8.coerceAtMost(frame.width - 1),
            yEnd = (yMid + 20).coerceAtMost(frame.height - 1),
            step = 4
        )
        val rightMarginBg = ColorScience.sampleMedianRgb(
            frame = frame,
            xStart = (frame.width - 9).coerceAtLeast(0),
            yStart = (yMid - 20).coerceAtLeast(0),
            xEnd = (frame.width - 3).coerceAtLeast(0),
            yEnd = (yMid + 20).coerceAtMost(frame.height - 1),
            step = 4
        )
        val dLeft = abs(wallColor.r - leftMarginBg.r) + abs(wallColor.g - leftMarginBg.g) + abs(wallColor.b - leftMarginBg.b)
        val dRight = abs(wallColor.r - rightMarginBg.r) + abs(wallColor.g - rightMarginBg.g) + abs(wallColor.b - rightMarginBg.b)
        // ভেতরের ব্যাকগ্রাউন্ড গ্যাপের রং মার্জিন ব্যাকগ্রাউন্ডের সমান (পার্থক্য ~০..১৫), কিন্তু কাঁচের বর্ডার >= ৩০ আলাদা
        return minOf(dLeft, dRight) >= 26
    }

    private fun isUniformWallStroke(
        frame: PixelFrame,
        x: Int,
        yFrom: Int,
        yTo: Int,
        wallColor: RgbColor
    ): Boolean {
        var matches = 0
        var total = 0
        var y = yFrom
        while (y <= yTo) {
            total++
            if (colorL1(frame, x, y, wallColor) <= 28) {
                matches++
            }
            y += 6
        }
        return total > 0 && matches >= total * 0.68
    }

    private fun verifyAndRefineTubePair(
        frame: PixelFrame,
        xLeftOuter: Int,
        xRightOuter: Int,
        wallTop: Int,
        wallBottom: Int,
        wallColor: RgbColor
    ): PixelBox? {
        val tubeW = xRightOuter - xLeftOuter
        val xMid = (xLeftOuter + xRightOuter) / 2
        val xQuarterL = xLeftOuter + tubeW / 4
        val xQuarterR = xRightOuter - tubeW / 4

        // নিচের গোলাকার কাঁচের তলা খোঁজা: যেখানে xMid, xQuarterL ও xQuarterR-এ কাঁচের বর্ডার রং (wallColor) আছে
        // দুই টিউবের মাঝখানের ফাঁকা জায়গায় (gap) কোনো কাঁচের তলা নেই, তাই gap জোড়া এখানেই ১০০% বাদ পড়ে যাবে!
        val bottomSearchStart = (wallBottom - 8).coerceAtLeast(wallTop + tubeW)
        val bottomSearchEnd = (wallBottom + (tubeW * 0.35).roundToInt()).coerceAtMost(frame.height - 4)

        var foundBottom = -1
        for (y in bottomSearchEnd downTo bottomSearchStart) {
            val midDiff = colorL1(frame, xMid, y, wallColor)
            if (midDiff <= 38) {
                // তলার বাঁকানো অংশে আশেপাশেও কাঁচের বর্ডার আছে কিনা দেখা
                val sideNearBottom = (y - (tubeW * 0.04).roundToInt()).coerceAtLeast(wallTop)
                val lOk = minHorizontalColorDiff(frame, xQuarterL, sideNearBottom, y, wallColor) <= 42
                val rOk = minHorizontalColorDiff(frame, xQuarterR, sideNearBottom, y, wallColor) <= 42
                if (lOk && rOk) {
                    foundBottom = y
                    break
                }
            }
        }
        if (foundBottom < 0) return null

        // ওপরের রিম বা দেয়ালের শুরু খোঁজা (wallColor-এর সাথে মিল রেখে)
        val topSearchStart = (wallTop - (tubeW * 0.18).roundToInt()).coerceAtLeast(2)
        val topSearchEnd = (wallTop + 16).coerceAtMost(foundBottom - tubeW)
        var foundTop = wallTop
        for (y in topSearchStart..topSearchEnd) {
            val leftWallMatch = colorL1(frame, xLeftOuter + 3, y, wallColor) <= 42
            val rightWallMatch = colorL1(frame, xRightOuter - 3, y, wallColor) <= 42
            if (leftWallMatch && rightWallMatch) {
                foundTop = y
                break
            }
        }

        val aspect = (foundBottom - foundTop).toDouble() / tubeW.toDouble()
        if (aspect !in 2.2..4.2) return null

        return PixelBox(
            x1 = xLeftOuter,
            y1 = foundTop,
            x2 = xRightOuter,
            y2 = foundBottom
        )
    }

    private fun minHorizontalColorDiff(
        frame: PixelFrame,
        x: Int,
        yFrom: Int,
        yTo: Int,
        target: RgbColor
    ): Int {
        var best = Int.MAX_VALUE
        for (y in minOf(yFrom, yTo)..max(yFrom, yTo)) {
            val d = colorL1(frame, x, y, target)
            if (d < best) best = d
        }
        return best
    }

    private fun colorL1(frame: PixelFrame, x: Int, y: Int, c: RgbColor): Int {
        val p = frame.getArgb(x, y)
        val r = (p ushr 16) and 0xFF
        val g = (p ushr 8) and 0xFF
        val b = p and 0xFF
        return abs(r - c.r) + abs(g - c.g) + abs(b - c.b)
    }

    private fun <S> clusterByXAndY(
        items: List<S>,
        xOf: (S) -> Int,
        y1Of: (S) -> Int,
        y2Of: (S) -> Int,
        canMerge: (S, S) -> Boolean = { _, _ -> true },
        pickRepresentative: (List<S>) -> S
    ): List<S> {
        if (items.isEmpty()) return emptyList()
        val sorted = items.sortedWith(compareBy({ y1Of(it) / 80 }, { xOf(it) }))
        val groups = ArrayList<MutableList<S>>()

        for (item in sorted) {
            val match = groups.firstOrNull { grp ->
                val last = grp.last()
                val xClose = abs(xOf(item) - xOf(last)) <= 8
                val yOverlap = minOf(y2Of(item), y2Of(last)) - max(y1Of(item), y1Of(last))
                xClose && yOverlap > 120 && canMerge(item, last)
            }
            if (match != null) {
                match.add(item)
            } else {
                groups.add(mutableListOf(item))
            }
        }
        return groups.map(pickRepresentative)
    }

    private fun clusterFilledSamples(samples: List<SlotSample>): List<MutableList<SlotSample>>? {
        val clusters = ArrayList<MutableList<SlotSample>>()
        val mergeThreshold = 14.5

        for (sample in samples) {
            var bestClusterIdx = -1
            var bestDist = Double.POSITIVE_INFINITY
            var secondBestDist = Double.POSITIVE_INFINITY

            for (cIdx in clusters.indices) {
                val centroid = clusterCentroidHsv(clusters[cIdx])
                val dist = shadingInvariantDistance(sample.hsv, centroid)
                if (dist < bestDist) {
                    secondBestDist = bestDist
                    bestDist = dist
                    bestClusterIdx = cIdx
                } else if (dist < secondBestDist) {
                    secondBestDist = dist
                }
            }

            if (bestClusterIdx >= 0 && bestDist <= mergeThreshold) {
                // যদি দ্বিতীয় কাছের ক্লাস্টারও প্রায় সমান দূরে থাকে তবে রং অস্পষ্ট
                if (secondBestDist <= mergeThreshold * 1.15 && secondBestDist - bestDist < 4.0) {
                    return null
                }
                clusters[bestClusterIdx].add(sample)
            } else {
                clusters.add(mutableListOf(sample))
            }
        }

        // সব ক্লাস্টারের পারস্পরিক দূরত্ব নিরাপদ সীমার ওপরে আছে কিনা যাচাই
        for (i in clusters.indices) {
            val ci = clusterCentroidHsv(clusters[i])
            for (j in i + 1 until clusters.size) {
                val cj = clusterCentroidHsv(clusters[j])
                if (shadingInvariantDistance(ci, cj) < 16.0) {
                    return null
                }
            }
        }

        return clusters
    }

    private fun assignClusterNames(clusters: List<List<SlotSample>>): List<String>? {
        val assigned = Array(clusters.size) { "" }
        val usedProto = BooleanArray(CANONICAL_PROTOTYPES.size)

        // প্রতিটি ক্লাস্টারের সেন্ট্রয়েডের সাথে সবচেয়ে কাছের রেফারেন্স রঙের মিল খোঁজা
        data class MatchPair(val clusterIdx: Int, val protoIdx: Int, val dist: Double)
        val pairs = ArrayList<MatchPair>()

        for (cIdx in clusters.indices) {
            val centroid = clusterCentroidHsv(clusters[cIdx])
            for (pIdx in CANONICAL_PROTOTYPES.indices) {
                val p = CANONICAL_PROTOTYPES[pIdx]
                val dist = shadingInvariantDistance(centroid, HsvColor(p.h, p.s, p.v))
                pairs.add(MatchPair(cIdx, pIdx, dist))
            }
        }
        pairs.sortBy { it.dist }

        for (pair in pairs) {
            if (assigned[pair.clusterIdx].isNotEmpty() || usedProto[pair.protoIdx]) continue
            if (pair.dist <= 22.0) {
                assigned[pair.clusterIdx] = CANONICAL_PROTOTYPES[pair.protoIdx].name
                usedProto[pair.protoIdx] = true
            }
        }

        // ভবিষ্যতে আসল গেমে নতুন অচেনা রং থাকলে color_1, color_2 নাম দেওয়া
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
        return HsvColor(
            h = meanHue,
            s = sSum / n,
            v = vSum / n
        )
    }

    /**
     * ছায়া-সহনশীল দূরত্ব:
     * আলো-ছায়ায় Value (V) বদলালেও Hue (H) ও Saturation (S) প্রায় অপরিবর্তিত থাকে।
     */
    private fun shadingInvariantDistance(c1: HsvColor, c2: HsvColor): Double {
        val dh = ColorScience.circularHueDiffDeg(c1.h, c2.h)
        val ds = 60.0 * abs(c1.s - c2.s)
        val dv = 10.0 * abs(c1.v - c2.v)
        return sqrt(dh * dh + ds * ds + dv * dv)
    }

    private fun isPatchConsistent(
        frame: PixelFrame,
        xStart: Int,
        yStart: Int,
        xEnd: Int,
        yEnd: Int
    ): Boolean {
        val c1 = ColorScience.sampleMedianRgb(frame, xStart, yStart, (xStart + xEnd) / 2, (yStart + yEnd) / 2, step = 3)
        val c2 = ColorScience.sampleMedianRgb(frame, (xStart + xEnd) / 2, (yStart + yEnd) / 2, xEnd, yEnd, step = 3)
        val de = ColorScience.deltaE2000(c1.toLab(), c2.toLab())
        return de <= 18.0
    }

    private fun sampleOutsideBackground(frame: PixelFrame, box: PixelBox, yMid: Int): RgbColor {
        val margin = (frame.width * 0.011).roundToInt().coerceAtLeast(9)
        val probeX = when {
            box.x1 - margin >= 4 -> box.x1 - margin
            box.x2 + margin < frame.width - 4 -> box.x2 + margin
            else -> 2
        }
        return ColorScience.sampleMedianRgb(
            frame = frame,
            xStart = (probeX - 2).coerceAtLeast(0),
            yStart = (yMid - 6).coerceAtLeast(0),
            xEnd = (probeX + 2).coerceAtMost(frame.width - 1),
            yEnd = (yMid + 6).coerceAtMost(frame.height - 1),
            step = 2
        )
    }

    private fun rgbL1(frame: PixelFrame, x1: Int, y1: Int, x2: Int, y2: Int): Int {
        val p1 = frame.getArgb(x1, y1)
        val p2 = frame.getArgb(x2, y2)
        val dr = abs(((p1 ushr 16) and 0xFF) - ((p2 ushr 16) and 0xFF))
        val dg = abs(((p1 ushr 8) and 0xFF) - ((p2 ushr 8) and 0xFF))
        val db = abs((p1 and 0xFF) - (p2 and 0xFF))
        return dr + dg + db
    }

    companion object {
        private val CANONICAL_PROTOTYPES = listOf(
            ColorPrototype("red", h = 355.5, s = 0.755, v = 0.90),
            ColorPrototype("orange", h = 32.1, s = 1.000, v = 0.95),
            ColorPrototype("yellow", h = 43.5, s = 0.595, v = 0.96),
            ColorPrototype("green", h = 144.0, s = 0.765, v = 0.77),
            ColorPrototype("teal", h = 190.0, s = 1.000, v = 0.85),
            ColorPrototype("blue", h = 216.0, s = 0.772, v = 0.96),
            ColorPrototype("purple", h = 267.3, s = 0.595, v = 0.90),
            ColorPrototype("pink", h = 328.5, s = 0.580, v = 0.98)
        )
    }
}
