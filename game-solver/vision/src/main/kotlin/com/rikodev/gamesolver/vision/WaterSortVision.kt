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
        val boxes = overrideTubeBoxes ?: detectTubeBoxes(frame)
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
     * পদ্ধতি: সমান্তরাল উল্লম্ব কাঁচের দেয়াল (vertical glass wall ridge) + নিচের তলা ও ওপরের রিম যাচাই।
     */
    fun detectTubeBoxes(frame: PixelFrame): List<PixelBox> {
        val boardPx = boardRegion.toPixelBox(frame.width, frame.height)
        val w = frame.width
        val h = frame.height

        val dxOut = (w * 0.008).roundToInt().coerceAtLeast(6)   // ~8-9px at 1080w
        val dySmooth = (h * 0.005).roundToInt().coerceAtLeast(8) // ~12px at 2400h
        val minWallRun = (h * 0.14).roundToInt()                 // ~336px at 2400h
        val minTubeW = (w * 0.09).roundToInt()                   // ~97px
        val maxTubeW = (w * 0.23).roundToInt()                   // ~248px

        // ১. বোর্ডের ভেতরে উল্লম্ব দেয়াল পিক্সেল চিহ্নিত করা:
        //    বাম দেয়াল: বামের বাইরের ব্যাকগ্রাউন্ডের সাথে স্পষ্ট পার্থক্য এবং উল্লম্বভাবে মসৃণ স্ট্রোক
        //    ডান দেয়াল: ডানের বাইরের ব্যাকগ্রাউন্ডের সাথে স্পষ্ট পার্থক্য এবং উল্লম্বভাবে মসৃণ স্ট্রোক
        data class VerticalSpan(val x: Int, val yStart: Int, val yEnd: Int, val strength: Double)

        fun findWallSpans(isLeftWall: Boolean): List<VerticalSpan> {
            val rawSpans = ArrayList<VerticalSpan>()
            val xMin = (boardPx.x1 + dxOut + 2).coerceAtLeast(dxOut + 1)
            val xMax = (boardPx.x2 - dxOut - 2).coerceAtMost(w - dxOut - 2)
            val yMin = boardPx.y1.coerceAtLeast(dySmooth + 1)
            val yMax = boardPx.y2.coerceAtMost(h - dySmooth - 2)

            for (x in xMin..xMax) {
                var runStart = -1
                var runContrastSum = 0.0
                var runCount = 0
                var gapTolerance = 0

                for (y in yMin..yMax step 2) {
                    val vDiff = rgbL1(frame, x, y, x, y + dySmooth)
                    val outX = if (isLeftWall) x - dxOut else x + dxOut
                    val outContrast = rgbL1(frame, x, y, outX, y)

                    // কাঁচের বর্ডার উল্লম্বভাবে মসৃণ (vDiff ছোট) কিন্তু বাইরের ব্যাকগ্রাউন্ড থেকে আলাদা (outContrast >= 28)
                    val isWallPixel = vDiff <= 18 && outContrast >= 28
                    if (isWallPixel) {
                        if (runStart < 0) {
                            runStart = y
                            runContrastSum = 0.0
                            runCount = 0
                        }
                        runContrastSum += outContrast
                        runCount++
                        gapTolerance = 0
                    } else if (runStart >= 0) {
                        gapTolerance += 2
                        if (gapTolerance > 18) {
                            val runEnd = y - gapTolerance
                            if (runEnd - runStart >= minWallRun && runCount > 10) {
                                rawSpans.add(
                                    VerticalSpan(
                                        x = x,
                                        yStart = runStart,
                                        yEnd = runEnd,
                                        strength = runContrastSum / runCount
                                    )
                                )
                            }
                            runStart = -1
                            gapTolerance = 0
                        }
                    }
                }
                if (runStart >= 0) {
                    val runEnd = yMax - gapTolerance
                    if (runEnd - runStart >= minWallRun && runCount > 10) {
                        rawSpans.add(
                            VerticalSpan(
                                x = x,
                                yStart = runStart,
                                yEnd = runEnd,
                                strength = runContrastSum / runCount
                            )
                        )
                    }
                }
            }

            // পাশাপাশি x কলামগুলোর (যেমন 7px চওড়া দেয়াল x=80..86) স্প্যানগুলোকে বাইরের কিনারায় একত্র করা
            return clusterByXAndY(
                items = rawSpans,
                xOf = { it.x },
                y1Of = { it.yStart },
                y2Of = { it.yEnd },
                pickRepresentative = { grp ->
                    val edgeX = if (isLeftWall) grp.minOf { it.x } else grp.maxOf { it.x }
                    VerticalSpan(
                        x = edgeX,
                        yStart = grp.minOf { it.yStart },
                        yEnd = grp.maxOf { it.yEnd },
                        strength = grp.maxOf { it.strength }
                    )
                }
            )
        }

        val leftWalls = findWallSpans(isLeftWall = true)
        val rightWalls = findWallSpans(isLeftWall = false)
        if (leftWalls.isEmpty() || rightWalls.isEmpty()) return emptyList()

        val candidateBoxes = ArrayList<PixelBox>()
        val usedRight = BooleanArray(rightWalls.size)

        for (lw in leftWalls) {
            var bestIdx = -1
            var bestWidth = Int.MAX_VALUE
            for (rIdx in rightWalls.indices) {
                if (usedRight[rIdx]) continue
                val rw = rightWalls[rIdx]
                val width = rw.x - lw.x
                if (width !in minTubeW..maxTubeW) continue

                val overlapTop = max(lw.yStart, rw.yStart)
                val overlapBottom = minOf(lw.yEnd, rw.yEnd)
                val overlap = overlapBottom - overlapTop
                if (overlap < minWallRun * 0.80) continue
                if (abs(lw.yStart - rw.yStart) > (h * 0.04)) continue

                // নিচের গোলাকার তলা বা ওপরের রিম যাচাই যাতে দুই টিউবের মাঝের ফাঁক টিউব বলে ভুল না হয়
                val refined = refineTubeVerticalBounds(frame, lw.x, rw.x, overlapTop, overlapBottom)
                    ?: continue

                val aspect = refined.height.toDouble() / refined.width.toDouble()
                if (aspect !in 2.0..4.5) continue

                if (width < bestWidth) {
                    bestWidth = width
                    bestIdx = rIdx
                }
            }

            if (bestIdx >= 0) {
                val rw = rightWalls[bestIdx]
                val refined = refineTubeVerticalBounds(
                    frame,
                    lw.x,
                    rw.x,
                    max(lw.yStart, rw.yStart),
                    minOf(lw.yEnd, rw.yEnd)
                )
                if (refined != null) {
                    usedRight[bestIdx] = true
                    candidateBoxes.add(refined)
                }
            }
        }

        if (candidateBoxes.isEmpty()) return emptyList()

        // ডুপ্লিকেট বা ওভারল্যাপিং বক্স বাদ দেওয়া এবং আকার সামঞ্জস্য যাচাই
        val widths = candidateBoxes.map { it.width }.sorted()
        val medianW = widths[widths.size / 2]
        val heights = candidateBoxes.map { it.height }.sorted()
        val medianH = heights[heights.size / 2]

        val filtered = candidateBoxes.filter { box ->
            abs(box.width - medianW) <= medianW * 0.18 &&
                abs(box.height - medianH) <= medianH * 0.18
        }

        // সারি অনুযায়ী সাজানো: ওপরের সারি আগে, প্রতিটি সারিতে বাম থেকে ডানে
        val rowThreshold = (medianH * 0.45).roundToInt()
        val sortedByY = filtered.sortedBy { it.y1 }
        val rows = ArrayList<MutableList<PixelBox>>()
        for (box in sortedByY) {
            val matchingRow = rows.firstOrNull { row -> abs(row[0].y1 - box.y1) <= rowThreshold }
            if (matchingRow != null) {
                matchingRow.add(box)
            } else {
                rows.add(mutableListOf(box))
            }
        }

        val finalOrdered = ArrayList<PixelBox>(filtered.size)
        for (row in rows) {
            row.sortBy { it.x1 }
            // একই সারিতে ওভারল্যাপ করা ডুপ্লিকেট থাকলে বাদ দেওয়া
            for (box in row) {
                val prev = finalOrdered.lastOrNull()
                if (prev == null || abs(prev.y1 - box.y1) > rowThreshold || box.x1 >= prev.x2 - 8) {
                    finalOrdered.add(box)
                }
            }
        }

        return finalOrdered
    }

    private fun refineTubeVerticalBounds(
        frame: PixelFrame,
        xLeft: Int,
        xRight: Int,
        wallTop: Int,
        wallBottom: Int
    ): PixelBox? {
        val w = xRight - xLeft
        val xMid = (xLeft + xRight) / 2
        val dyOut = (frame.height * 0.006).roundToInt().coerceAtLeast(10)

        // দুই টিউবের মাঝখানের ফাঁকা জায়গা বাদ দিতে: ওপরের রিম অথবা নিচের তলার মাঝখানে কাঁচের বর্ডার থাকতে হবে
        // নিচের তলা খোঁজা: wallBottom থেকে নিচে ~45px পর্যন্ত xMid বরাবর যেখানে নিচের ব্যাকগ্রাউন্ডের সাথে পার্থক্য আছে
        var foundBottom = -1
        val searchBottomStart = (wallBottom - 10).coerceAtLeast(wallTop + w)
        val searchBottomEnd = (wallBottom + (w * 0.45).roundToInt()).coerceAtMost(frame.height - dyOut - 2)
        for (y in searchBottomEnd downTo searchBottomStart) {
            val contrastBelow = rgbL1(frame, xMid, y, xMid, y + dyOut)
            if (contrastBelow >= 26) {
                foundBottom = y
                break
            }
        }
        if (foundBottom < 0) return null

        // ওপরের রিম বা দেয়ালের শুরু খোঁজা
        var foundTop = wallTop
        val searchTopStart = (wallTop - (w * 0.20).roundToInt()).coerceAtLeast(dyOut + 2)
        val searchTopEnd = (wallTop + 20).coerceAtMost(foundBottom - w)
        for (y in searchTopStart..searchTopEnd) {
            val rimContrast = rgbL1(frame, xLeft, y, xLeft, y - dyOut)
            if (rimContrast >= 26) {
                foundTop = y
                break
            }
        }

        // মাঝখানে রিম আছে কিনা বা সত্যিই বাম-ডান দেয়াল টিউব ঘিরে রেখেছে কিনা যাচাই:
        // দুই টিউবের মাঝের ফাঁকে xMid-এর ঠিক নিচে (foundBottom) কোনো কাঁচের তলা থাকে না, তাই foundBottom ইতোমধ্যে তা বাদ দেয়!
        // অতিরিক্ত নিশ্চিতকরণ: রিম অথবা তলায় xMid এবং দেয়ালের বর্ডার রঙের মিল বা রিম কনট্রাস্ট যাচাই
        val hasTopRimAtMid = rgbL1(frame, xMid, foundTop + 2, xMid, (foundTop - dyOut).coerceAtLeast(0)) >= 24
        val bottomCapConsistent = rgbL1(frame, xMid - w / 6, foundBottom - 2, xMid + w / 6, foundBottom - 2) <= 30
        if (!hasTopRimAtMid && !bottomCapConsistent) return null

        return PixelBox(
            x1 = xLeft,
            y1 = foundTop,
            x2 = xRight,
            y2 = foundBottom
        )
    }

    private fun <S> clusterByXAndY(
        items: List<S>,
        xOf: (S) -> Int,
        y1Of: (S) -> Int,
        y2Of: (S) -> Int,
        pickRepresentative: (List<S>) -> S
    ): List<S> {
        if (items.isEmpty()) return emptyList()
        val sorted = items.sortedWith(compareBy({ y1Of(it) / 80 }, { xOf(it) }))
        val groups = ArrayList<MutableList<S>>()

        for (item in sorted) {
            val match = groups.firstOrNull { grp ->
                val last = grp.last()
                val xClose = abs(xOf(item) - xOf(last)) <= 10
                val yOverlap = minOf(y2Of(item), y2Of(last)) - max(y1Of(item), y1Of(last))
                xClose && yOverlap > 120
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
