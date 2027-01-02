package com.rikodev.gamesolver.brain.watersort

import com.rikodev.gamesolver.core.PixelBox
import com.rikodev.gamesolver.core.PixelFrame
import com.rikodev.gamesolver.core.training.SyntheticDatasetGenerator
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.awt.image.BufferedImage
import java.io.File
import java.util.Random
import javax.imageio.ImageIO
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * ধাপ ২ ও ধাপ ৪: Water Sort-এর বাস্তবধর্মী ও বৈচিত্র্যময় সিন্থেটিক ডেটাসেট জেনারেটর।
 * - ব্যাকগ্রাউন্ড: উল্লম্ব কাঠ (real-level2 ধাঁচ), অনুভূমিক কাঠ, ব্যস্ত নকশা/ওয়ালপেপার, গ্রেডিয়েন্ট, ডার্ক ও লাইট থিম
 * - টিউব স্টাইল: আসল ৩ডি কাঁচের টিউব (৩ডি উপবৃত্তাকার মুখ, ২০%+ খালি হেডস্পেস, ১.৫-২px পাতলা কাঁচের ধার, ঘষা কাঁচ ও ঝিলিক)
 *   এবং ফ্ল্যাট কার্টুন টিউব — উভয়ই
 * - টিউব সংখ্যা: ৩ থেকে ১৪ পর্যন্ত (১ সারি, ২ সারি এবং ৩ সারি লেআউট)
 * - খালি টিউব: শুরুতে, মাঝখানে, শেষে ও ছড়িয়ে থাকা অবস্থায় (১ থেকে ৩টি খালি টিউব)
 * - রেজোলিউশন: 720x1600 (Redmi A2+ দুর্বল ফোন) এবং 1080x2400 উভয়ই
 */
class WaterSortSyntheticGenerator : SyntheticDatasetGenerator<WaterSortSyntheticGenerator.GeneratedWaterSortCase> {

    override val gameType: String = "puzzle.water_sort"

    @Serializable
    data class GeneratedPackManifest(
        @SerialName("game_type") val gameType: String,
        @SerialName("capacity_per_tube") val capacityPerTube: Int,
        val cases: List<GeneratedWaterSortCase>
    )

    @Serializable
    data class GeneratedWaterSortCase(
        val file: String,
        val theme: String,
        @SerialName("tube_style") val tubeStyle: String,
        @SerialName("hard_shading") val hardShading: Boolean,
        @SerialName("image_size") val imageSize: List<Int>,
        @SerialName("tube_count") val tubeCount: Int,
        @SerialName("empty_tube_indices") val emptyTubeIndices: List<Int>,
        @SerialName("tube_boxes_xyxy") val tubeBoxesXyxy: List<List<Int>>,
        @SerialName("tubes_bottom_to_top") val tubesBottomToTop: List<List<String>>,
        @SerialName("solution_length") val solutionLength: Int
    )

    private data class PaletteColor(val name: String, val r: Int, val g: Int, val b: Int)

    private val palette = listOf(
        PaletteColor("purple", 142, 107, 196),
        PaletteColor("green", 112, 203, 134),
        PaletteColor("red", 232, 58, 70),
        PaletteColor("blue", 58, 134, 255),
        PaletteColor("yellow", 252, 208, 96),
        PaletteColor("orange", 250, 132, 8),
        PaletteColor("teal", 0, 182, 214),
        PaletteColor("pink", 255, 106, 182),
        PaletteColor("lime", 115, 224, 58),
        PaletteColor("navy", 46, 72, 178),
        PaletteColor("magenta", 206, 52, 216),
        PaletteColor("olive", 154, 173, 31)
    )

    private val themes = listOf(
        "wood_vertical",
        "wood_horizontal",
        "busy_pattern",
        "gradient_dusk",
        "dark_slate",
        "light_pastel"
    )

    private val json = Json { prettyPrint = true }

    override fun generateDataset(
        outputDir: File,
        count: Int,
        seed: Long
    ): List<GeneratedWaterSortCase> {
        require(count >= 50) { "অন্তত ৫০টি ছবির প্যাক তৈরি করতে হবে (দেওয়া হয়েছে $count)" }
        val screenshotsDir = File(outputDir, "screenshots")
        screenshotsDir.mkdirs()

        val rng = Random(seed)
        val fastGenSolver = WaterSortSolver(maxExpandedStates = 30_000)
        val cases = ArrayList<GeneratedWaterSortCase>(count)

        // ৩ থেকে ১৪ পর্যন্ত সব টিউব সংখ্যা যেন সমানভাবে কভার হয়
        val tubeCountsCycle = intArrayOf(3, 4, 5, 6, 7, 8, 9, 10, 11, 12, 13, 14)

        for (idx in 0 until count) {
            val tubeCount = tubeCountsCycle[idx % tubeCountsCycle.size]
            val emptyCount = when {
                tubeCount <= 4 -> 1
                tubeCount <= 6 -> if (idx % 2 == 0) 1 else 2
                tubeCount <= 11 -> 2
                else -> if (idx % 3 == 0) 3 else 2
            }
            val colorCount = tubeCount - emptyCount
            val theme = themes[idx % themes.size]
            val tubeStyle = if (idx % 3 != 2) "real_3d_glass" else "flat_rimmed"
            val hardShading = (idx % 2 == 1)
            // অর্ধেক ছবি Redmi A2+ মাপের 720x1600, অর্ধেক 1080x2400
            val (imgW, imgH) = if (idx % 2 == 0) (720 to 1600) else (1080 to 2400)

            val (tubes, solLen) = generateSolvableBoard(
                tubeCount = tubeCount,
                colorCount = colorCount,
                emptyCount = emptyCount,
                rng = rng,
                solver = fastGenSolver
            )
            val emptyIndices = tubes.indices.filter { tubes[it].isEmpty() }
            val boxes = computeLayoutBoxes(tubeCount, imgW, imgH)

            val frame = renderCaseFrame(
                width = imgW,
                height = imgH,
                theme = theme,
                tubeStyle = tubeStyle,
                hardShading = hardShading,
                boxes = boxes,
                tubesBottomToTop = tubes,
                levelNum = idx + 1,
                rng = rng
            )

            val relPath = "screenshots/level_%03d.png".format(idx + 1)
            savePixelFrameAsPng(frame, File(outputDir, relPath))

            cases.add(
                GeneratedWaterSortCase(
                    file = relPath,
                    theme = theme,
                    tubeStyle = tubeStyle,
                    hardShading = hardShading,
                    imageSize = listOf(imgW, imgH),
                    tubeCount = tubeCount,
                    emptyTubeIndices = emptyIndices,
                    tubeBoxesXyxy = boxes.map { listOf(it.x1, it.y1, it.x2, it.y2) },
                    tubesBottomToTop = tubes,
                    solutionLength = solLen
                )
            )
        }

        val manifest = GeneratedPackManifest(
            gameType = gameType,
            capacityPerTube = 4,
            cases = cases
        )
        File(outputDir, "ground_truth.json").writeText(json.encodeToString(manifest))
        return cases
    }

    private fun generateSolvableBoard(
        tubeCount: Int,
        colorCount: Int,
        emptyCount: Int,
        rng: Random,
        solver: WaterSortSolver
    ): Pair<List<List<String>>, Int> {
        val chosenColors = palette.shuffled(rng).take(colorCount).map { it.name }

        val maxTries = if (colorCount <= 8) 12 else 3
        repeat(maxTries) {
            val pool = ArrayList<String>(colorCount * 4)
            for (c in chosenColors) {
                repeat(4) { pool.add(c) }
            }
            pool.shuffle(rng)

            val filledTubes = ArrayList<List<String>>(colorCount)
            for (t in 0 until colorCount) {
                val slice = pool.subList(t * 4, (t + 1) * 4).toMutableList()
                if (slice.all { it == slice[0] }) {
                    val otherIdx = ((t + 1) % colorCount) * 4
                    val tmp = slice[0]
                    slice[0] = pool[otherIdx]
                    pool[otherIdx] = tmp
                }
                filledTubes.add(slice.toList())
            }

            val emptyPositions = (0 until tubeCount).shuffled(rng).take(emptyCount).toSet()
            val allTubes = ArrayList<List<String>>(tubeCount)
            var fCursor = 0
            for (pos in 0 until tubeCount) {
                if (pos in emptyPositions) {
                    allTubes.add(emptyList())
                } else {
                    allTubes.add(filledTubes[fCursor++])
                }
            }

            val state = WaterSortState(tubes = allTubes, capacity = 4)
            if (!state.isSolved) {
                val sol = solver.solve(state)
                if (sol != null && sol.isNotEmpty()) {
                    return allTubes to sol.size
                }
            }
        }

        // বড় লেভেলের (৯–১২ রং) জন্য নিশ্চিত সমাধানযোগ্য সাইক্লিক মিক্স + খালি টিউব র‍্যান্ডম স্থানে বসানো
        val mixedFilled = ArrayList<List<String>>(colorCount)
        for (i in 0 until colorCount) {
            val c0 = chosenColors[i]
            val c1 = chosenColors[(i + 1) % colorCount]
            val c2 = chosenColors[(i + 2) % colorCount]
            val c3 = chosenColors[(i + (if (colorCount > 3) 3 else 1)) % colorCount]
            mixedFilled.add(listOf(c0, c1, c2, c3))
        }
        mixedFilled.shuffle(rng)
        val emptyPositions = (0 until tubeCount).shuffled(rng).take(emptyCount).toSet()
        val arranged = ArrayList<List<String>>(tubeCount)
        var cursor = 0
        for (pos in 0 until tubeCount) {
            if (pos in emptyPositions) arranged.add(emptyList()) else arranged.add(mixedFilled[cursor++])
        }
        val sol = solver.solve(WaterSortState(arranged, 4)) ?: emptyList()
        return arranged to sol.size
    }

    private fun computeLayoutBoxes(tubeCount: Int, w: Int, h: Int): List<PixelBox> {
        val rowCounts: List<Int> = when {
            tubeCount <= 5 -> listOf(tubeCount)
            tubeCount <= 10 -> {
                val top = (tubeCount + 1) / 2
                listOf(top, tubeCount - top)
            }
            else -> {
                // ১১ থেকে ১৪ টিউব: ৩ সারি (যেমন ৫+৫+৪)
                val r1 = 5
                val r2 = 5
                val r3 = tubeCount - 10
                listOf(r1, r2, r3)
            }
        }

        val maxCols = rowCounts.max()
        val tubeW = when {
            maxCols <= 3 -> (w * 0.105).roundToInt()
            maxCols == 4 -> (w * 0.135).roundToInt()
            else -> (w * 0.118).roundToInt()
        }
        val aspect = if (rowCounts.size == 3) 2.85 else 3.55
        val tubeH = (tubeW * aspect).roundToInt()

        val rowGap = if (rowCounts.size == 3) (h * 0.032).roundToInt() else (h * 0.055).roundToInt()
        val totalGridH = rowCounts.size * tubeH + (rowCounts.size - 1) * rowGap
        val startY = ((h * 0.48).roundToInt() - totalGridH / 2).coerceAtLeast((h * 0.18).roundToInt())

        val boxes = ArrayList<PixelBox>(tubeCount)
        for ((rIdx, cols) in rowCounts.withIndex()) {
            val y1 = startY + rIdx * (tubeH + rowGap)
            val y2 = y1 + tubeH
            val colGap = ((w * 0.84 - cols * tubeW) / (cols + 1).coerceAtLeast(1)).roundToInt()
                .coerceIn((w * 0.03).roundToInt(), (w * 0.12).roundToInt())
            val rowTotalW = cols * tubeW + (cols - 1) * colGap
            val startX = (w - rowTotalW) / 2
            for (c in 0 until cols) {
                val x1 = startX + c * (tubeW + colGap)
                boxes.add(PixelBox(x1, y1, x1 + tubeW, y2))
            }
        }
        return boxes
    }

    fun renderCaseFrame(
        width: Int,
        height: Int,
        theme: String,
        tubeStyle: String,
        hardShading: Boolean,
        boxes: List<PixelBox>,
        tubesBottomToTop: List<List<String>>,
        levelNum: Int,
        rng: Random
    ): PixelFrame {
        val pixels = IntArray(width * height)
        drawBackground(pixels, width, height, theme, levelNum)
        drawHudDistractors(pixels, width, height, theme)

        val colorMap = palette.associateBy { it.name }

        for (tIdx in boxes.indices) {
            val box = boxes[tIdx]
            val colors = tubesBottomToTop[tIdx]
            if (tubeStyle == "real_3d_glass") {
                drawReal3dTube(pixels, width, height, box, colors, colorMap, hardShading, rng)
            } else {
                drawFlatRimmedTube(pixels, width, height, box, colors, colorMap, hardShading, rng)
            }
        }

        return PixelFrame(width = width, height = height, pixels = pixels)
    }

    private fun drawBackground(pixels: IntArray, w: Int, h: Int, theme: String, seedOffset: Int) {
        when (theme) {
            "wood_vertical" -> {
                val plankW = (w / 7).coerceAtLeast(60)
                for (y in 0 until h) {
                    val row = y * w
                    for (x in 0 until w) {
                        val plankIdx = x / plankW
                        val inPlankX = x % plankW
                        val isSeam = inPlankX <= 2 || inPlankX >= plankW - 2
                        if (isSeam) {
                            pixels[row + x] = packRgb(80, 30, 6)
                        } else {
                            val grain = (sin((x * 0.11) + sin(y * 0.018 + plankIdx) * 2.6) * 14.0).roundToInt()
                            val baseR = 136 + (plankIdx % 3) * 6 + grain
                            val baseG = 71 + (plankIdx % 3) * 4 + (grain * 0.6).roundToInt()
                            val baseB = 36 + (plankIdx % 2) * 3 + (grain * 0.35).roundToInt()
                            pixels[row + x] = packRgb(baseR, baseG, baseB)
                        }
                    }
                }
            }

            "wood_horizontal" -> {
                val plankH = (h / 12).coerceAtLeast(80)
                for (y in 0 until h) {
                    val row = y * w
                    val plankIdx = y / plankH
                    val inPlankY = y % plankH
                    val isSeam = inPlankY <= 2
                    for (x in 0 until w) {
                        if (isSeam) {
                            pixels[row + x] = packRgb(74, 34, 12)
                        } else {
                            val grain = (sin((y * 0.12) + cos(x * 0.015 + plankIdx) * 2.4) * 13.0).roundToInt()
                            pixels[row + x] = packRgb(144 + grain, 82 + grain / 2, 42 + grain / 3)
                        }
                    }
                }
            }

            "busy_pattern" -> {
                val tile = (w / 14).coerceAtLeast(36)
                for (y in 0 until h) {
                    val row = y * w
                    for (x in 0 until w) {
                        val cx = (x / tile + y / tile + seedOffset) % 2
                        val wave = ((sin(x * 0.04) + cos(y * 0.04)) * 9.0).roundToInt()
                        val r = (if (cx == 0) 34 else 48) + wave
                        val g = (if (cx == 0) 28 else 40) + wave
                        val b = (if (cx == 0) 64 else 82) + wave
                        pixels[row + x] = packRgb(r, g, b)
                    }
                }
            }

            "gradient_dusk" -> {
                for (y in 0 until h) {
                    val fy = y.toDouble() / h.toDouble()
                    val r = (24 + fy * 70).roundToInt()
                    val g = (30 + fy * 34).roundToInt()
                    val b = (78 + (1.0 - fy) * 52).roundToInt()
                    val col = packRgb(r, g, b)
                    val row = y * w
                    for (x in 0 until w) pixels[row + x] = col
                }
            }

            "light_pastel" -> {
                val c1x = (w * 0.28).toInt(); val c1y = (h * 0.42).toInt(); val rad = (w * 0.38).toInt()
                val radSq = rad * rad
                for (y in 0 until h) {
                    val row = y * w
                    val dy = y - c1y
                    for (x in 0 until w) {
                        val dx = x - c1x
                        val inCircle = dx * dx + dy * dy <= radSq
                        pixels[row + x] = if (inCircle) packRgb(226, 234, 248) else packRgb(240, 244, 250)
                    }
                }
            }

            else -> {
                val base = packRgb(18, 22, 38)
                pixels.fill(base)
            }
        }
    }

    private fun drawHudDistractors(pixels: IntArray, w: Int, h: Int, theme: String) {
        // ওপরের লেভেল বার ও বোতাম (y < 12%) এবং নিচের কন্ট্রোল বোতাম (y > 87%) — বোর্ডের বাইরে বিভ্রান্তিকর উপাদান
        val hudColor = if (theme == "light_pastel") packRgb(255, 255, 255) else packRgb(42, 92, 210)
        fillRect(pixels, w, h, (w * 0.06).toInt(), (h * 0.04).toInt(), (w * 0.26).toInt(), (h * 0.09).toInt(), hudColor)
        fillRect(pixels, w, h, (w * 0.74).toInt(), (h * 0.04).toInt(), (w * 0.94).toInt(), (h * 0.09).toInt(), hudColor)
        fillRect(pixels, w, h, (w * 0.10).toInt(), (h * 0.89).toInt(), (w * 0.34).toInt(), (h * 0.94).toInt(), hudColor)
        fillRect(pixels, w, h, (w * 0.66).toInt(), (h * 0.89).toInt(), (w * 0.90).toInt(), (h * 0.94).toInt(), hudColor)
    }

    /**
     * real-level2.png ধাঁচের আসল ৩ডি কাঁচের টিউব:
     * - ওপরে ৩ডি উপবৃত্তাকার রুপালি রিম + ২২% খালি ঘষা-কাঁচের হেডস্পেস
     * - পরস্পর সংলগ্ন ৪টি তরল স্তর, বাম ও ডান দিকে সিলিন্ড্রিকাল কাঁচের ঝিলিক এবং ১.৫-২px পাতলা উজ্জ্বল কাঁচের ধার
     */
    private fun drawReal3dTube(
        pixels: IntArray,
        w: Int,
        h: Int,
        box: PixelBox,
        colors: List<String>,
        colorMap: Map<String, PaletteColor>,
        hardShading: Boolean,
        rng: Random
    ) {
        val tw = box.width
        val th = box.height
        val rimH = (th * 0.055).roundToInt().coerceIn(8, 18)
        val headspaceTop = box.y1 + rimH
        val liquidFullTop = box.y1 + (th * 0.24).roundToInt()
        val liquidBottom = box.y2 - 2
        val unitH = (liquidBottom - liquidFullTop) / 4.0

        // ১. ঘষা কাঁচের অভ্যন্তর (খালি টিউব ও হেডস্পেস)
        for (y in headspaceTop..liquidBottom) {
            val row = y * w
            val bottomArcInset = computeBottomArcInset(y, box)
            val xl = box.x1 + 2 + bottomArcInset
            val xr = box.x2 - 2 - bottomArcInset
            for (x in xl..xr) {
                val relX = (x - box.x1).toDouble() / tw.toDouble()
                val frostAlpha = when {
                    relX in 0.14..0.28 -> 0.30 // বাম কাঁচের সাদা ঝিলিক
                    else -> 0.18
                }
                pixels[row + x] = blendRgb(pixels[row + x], 182, 182, 186, frostAlpha)
            }
        }

        // ২. তরলের স্তরসমূহ (নিচ থেকে ওপরে, কোনো ফাঁক ছাড়াই সংলগ্ন)
        for (slot in colors.indices) {
            val base = colorMap.getValue(colors[slot])
            val shadeScale = if (hardShading) (0.86 + rng.nextDouble() * 0.20) else 1.0
            val sr = (base.r * shadeScale).roundToInt().coerceIn(0, 255)
            val sg = (base.g * shadeScale).roundToInt().coerceIn(0, 255)
            val sb = (base.b * shadeScale).roundToInt().coerceIn(0, 255)

            val slotFromTop = 3 - slot
            val yTop = (liquidFullTop + slotFromTop * unitH).roundToInt()
            val yBot = (liquidFullTop + (slotFromTop + 1) * unitH).roundToInt().coerceAtMost(liquidBottom)

            for (y in yTop..yBot) {
                val row = y * w
                val inset = computeBottomArcInset(y, box)
                val xl = box.x1 + 2 + inset
                val xr = box.x2 - 2 - inset
                val isMeniscus = (slot == colors.lastIndex && y <= yTop + 3)

                for (x in xl..xr) {
                    val relX = (x - box.x1).toDouble() / tw.toDouble()
                    var r = if (isMeniscus) (sr * 0.80).roundToInt() else sr
                    var g = if (isMeniscus) (sg * 0.80).roundToInt() else sg
                    var b = if (isMeniscus) (sb * 0.80).roundToInt() else sb

                    // বাম ও ডান সিলিন্ড্রিকাল ঝিলিক (মাঝের 44%..72% পরিষ্কার থাকে, ঠিক আসল গেমের মতো)
                    if (relX in 0.08..0.34) {
                        val gloss = 0.24 * (1.0 - abs(relX - 0.21) / 0.14).coerceAtLeast(0.0)
                        val mixed = blendRgb(packRgb(r, g, b), 245, 248, 255, gloss)
                        r = (mixed ushr 16) and 0xFF; g = (mixed ushr 8) and 0xFF; b = mixed and 0xFF
                    } else if (relX >= 0.82) {
                        val mixed = blendRgb(packRgb(r, g, b), 230, 235, 250, 0.20)
                        r = (mixed ushr 16) and 0xFF; g = (mixed ushr 8) and 0xFF; b = mixed and 0xFF
                    }
                    pixels[row + x] = packRgb(r, g, b)
                }
            }
        }

        // ৩. ৩ডি উপবৃত্তাকার রুপালি মুখের রিম (upper lip + hollow + lower lip)
        for (dy in 0 until rimH) {
            val y = (box.y1 + dy).coerceIn(0, h - 1)
            val row = y * w
            val isHollow = dy in (rimH / 3)..(rimH * 2 / 3 - 1)
            for (x in (box.x1 - 1).coerceAtLeast(0)..(box.x2 + 1).coerceAtMost(w - 1)) {
                val edge = x <= box.x1 + 3 || x >= box.x2 - 3
                val rimRgb = if (isHollow && !edge) {
                    blendRgb(pixels[row + x], 150, 155, 162, 0.65)
                } else {
                    packRgb(178, 186, 195)
                }
                pixels[row + x] = rimRgb
            }
        }

        // ৪. ২px পাতলা উজ্জ্বল কাঁচের বাম-ডান দেয়াল ও গোলাকার U-তলা
        for (y in (box.y1 + rimH)..box.y2.coerceAtMost(h - 1)) {
            val inset = computeBottomArcInset(y, box)
            val xl = (box.x1 + inset).coerceIn(0, w - 2)
            val xr = (box.x2 - inset).coerceIn(1, w - 1)
            val row = y * w
            if (y >= box.y2 - 2) {
                for (x in xl..xr) {
                    pixels[row + x] = blendRgb(pixels[row + x], 228, 224, 226, 0.80)
                }
            } else {
                pixels[row + xl] = blendRgb(pixels[row + xl], 208, 206, 212, 0.82)
                pixels[row + xl + 1] = blendRgb(pixels[row + xl + 1], 198, 200, 208, 0.68)
                pixels[row + xr] = blendRgb(pixels[row + xr], 224, 224, 230, 0.84)
                pixels[row + xr - 1] = blendRgb(pixels[row + xr - 1], 202, 206, 215, 0.68)
            }
        }
    }

    private fun drawFlatRimmedTube(
        pixels: IntArray,
        w: Int,
        h: Int,
        box: PixelBox,
        colors: List<String>,
        colorMap: Map<String, PaletteColor>,
        hardShading: Boolean,
        rng: Random
    ) {
        val glass = packRgb(196, 214, 248)
        val slotH = box.height / 4.0

        for (slot in colors.indices) {
            val base = colorMap.getValue(colors[slot])
            val scale = if (hardShading) (0.86 + rng.nextDouble() * 0.18) else 1.0
            val col = packRgb(
                (base.r * scale).roundToInt(),
                (base.g * scale).roundToInt(),
                (base.b * scale).roundToInt()
            )
            val hiCol = blendRgb(col, 255, 255, 255, 0.25)
            val sTop = 3 - slot
            val y1 = (box.y1 + sTop * slotH + 6).roundToInt()
            val y2 = (box.y1 + (sTop + 1) * slotH - 5).roundToInt()
            fillRect(pixels, w, h, box.x1 + 5, y1, box.x2 - 5, y2, col)
            fillRect(pixels, w, h, box.x1 + 9, y1 + 3, box.x1 + (box.width * 0.28).roundToInt(), y2 - 3, hiCol)
        }

        fillRect(pixels, w, h, box.x1 - 3, box.y1, box.x2 + 3, box.y1 + 5, glass)
        fillRect(pixels, w, h, box.x1, box.y1, box.x1 + 4, box.y2, glass)
        fillRect(pixels, w, h, box.x2 - 4, box.y1, box.x2, box.y2, glass)
        fillRect(pixels, w, h, box.x1, box.y2 - 4, box.x2, box.y2, glass)
    }

    private fun computeBottomArcInset(y: Int, box: PixelBox): Int {
        val radius = (box.width * 0.34).roundToInt().coerceAtLeast(8)
        val arcStart = box.y2 - radius
        if (y <= arcStart) return 0
        val dy = (y - arcStart).toDouble().coerceAtMost(radius.toDouble())
        val horiz = sqrt((radius * radius - dy * dy).coerceAtLeast(0.0))
        return (radius - horiz).roundToInt().coerceIn(0, box.width / 2 - 3)
    }

    private fun fillRect(pixels: IntArray, w: Int, h: Int, x1: Int, y1: Int, x2: Int, y2: Int, argb: Int) {
        val xs = x1.coerceIn(0, w - 1); val xe = x2.coerceIn(0, w - 1)
        val ys = y1.coerceIn(0, h - 1); val ye = y2.coerceIn(0, h - 1)
        for (y in ys..ye) {
            val row = y * w
            for (x in xs..xe) pixels[row + x] = argb
        }
    }

    private fun blendRgb(bgArgb: Int, fgR: Int, fgG: Int, fgB: Int, alpha: Double): Int {
        val br = (bgArgb ushr 16) and 0xFF
        val bg = (bgArgb ushr 8) and 0xFF
        val bb = bgArgb and 0xFF
        val inv = 1.0 - alpha
        return packRgb(
            (br * inv + fgR * alpha).roundToInt(),
            (bg * inv + fgG * alpha).roundToInt(),
            (bb * inv + fgB * alpha).roundToInt()
        )
    }

    private fun packRgb(r: Int, g: Int, b: Int): Int =
        (0xFF shl 24) or
            (r.coerceIn(0, 255) shl 16) or
            (g.coerceIn(0, 255) shl 8) or
            b.coerceIn(0, 255)

    companion object {
        fun savePixelFrameAsPng(frame: PixelFrame, file: File) {
            file.parentFile?.mkdirs()
            val img = BufferedImage(frame.width, frame.height, BufferedImage.TYPE_INT_RGB)
            img.setRGB(0, 0, frame.width, frame.height, frame.pixels, 0, frame.width)
            ImageIO.write(img, "png", file)
        }
    }
}
