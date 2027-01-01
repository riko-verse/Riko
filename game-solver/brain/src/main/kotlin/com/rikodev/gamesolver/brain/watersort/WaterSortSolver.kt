package com.rikodev.gamesolver.brain.watersort

import java.util.PriorityQueue

/**
 * Water Sort অপটিমাল সলভার (ক্যানোনিকাল সিমেট্রি হ্যাশিং + অ্যাডমিসিবল হিউরিস্টিক সহ BFS / A*)।
 * - প্রতিটা টিউবকে বিট-প্যাকড Int হিসেবে রাখে এবং টিউবগুলোর ক্রম সর্ট করে সমতুল্য অবস্থা বাদ দেয়
 * - অ্যাডমিসিবল হিউরিস্টিক h(s) সর্বনিম্ন চালের সমাধান (BFS-সমতুল্য shortest path) নিশ্চিত করে
 */
class WaterSortSolver(
    private val maxExpandedStates: Int = 250_000
) {

    fun solve(initial: WaterSortState, maxMoves: Int? = null): List<WaterSortMove>? {
        if (initial.isSolved) return emptyList()
        val numTubes = initial.tubes.size
        val cap = initial.capacity
        if (numTubes == 0 || cap <= 0 || cap > 8) return null
        if (initial.tubes.any { it.size > cap }) return null

        // রঙের নাম -> 1..K আইডি ম্যাপ
        val idToColor = ArrayList<String>()
        idToColor.add("") // 0 = empty
        val colorToId = HashMap<String, Int>()
        val colorUnitCounts = IntArray(32)

        for (tube in initial.tubes) {
            for (c in tube) {
                val id = colorToId.getOrPut(c) {
                    val next = idToColor.size
                    idToColor.add(c)
                    next
                }
                if (id >= 16) return null // nibble packing supports up to 15 distinct colors
                colorUnitCounts[id]++
            }
        }

        val numColors = idToColor.size - 1
        val targetTubesPerColor = IntArray(numColors + 1) { id ->
            if (id == 0) 0 else (colorUnitCounts[id] + cap - 1) / cap
        }

        // প্রতিটি টিউবকে 32-bit Int-এ প্যাক করা: bit [4*slot .. 4*slot+3] = colorId (slot 0 নিচ থেকে)
        val startPacked = IntArray(numTubes) { t ->
            packTube(initial.tubes[t], colorToId)
        }

        val visitedBestG = HashMap<CanonicalKey, Int>(4096)
        val open = PriorityQueue<SearchNode>()

        val h0 = heuristic(startPacked, cap, numColors, targetTubesPerColor)
        val startKey = CanonicalKey.fromTubes(startPacked)
        visitedBestG[startKey] = 0
        open.add(
            SearchNode(
                tubes = startPacked,
                g = 0,
                f = h0,
                parent = null,
                fromTube = -1,
                toTube = -1,
                colorId = 0,
                units = 0
            )
        )

        var expanded = 0
        while (open.isNotEmpty() && expanded < maxExpandedStates) {
            val current = open.poll()
            val curKey = CanonicalKey.fromTubes(current.tubes)
            val bestKnownG = visitedBestG[curKey]
            if (bestKnownG != null && current.g > bestKnownG) continue

            if (isPackedSolved(current.tubes, cap)) {
                return reconstructMoves(current, initial, idToColor)
            }

            if (maxMoves != null && current.g >= maxMoves) continue
            expanded++

            var usedEmptyTarget = false
            for (to in 0 until numTubes) {
                val dstPacked = current.tubes[to]
                val dstSize = tubeSize(dstPacked, cap)
                if (dstSize >= cap) continue

                val dstEmpty = dstSize == 0
                if (dstEmpty) {
                    if (usedEmptyTarget) continue
                    usedEmptyTarget = true
                }
                val dstTop = if (dstEmpty) 0 else colorAt(dstPacked, dstSize - 1)

                for (from in 0 until numTubes) {
                    if (from == to) continue
                    val srcPacked = current.tubes[from]
                    if (srcPacked == 0) continue

                    val srcSize = tubeSize(srcPacked, cap)
                    val srcTop = colorAt(srcPacked, srcSize - 1)
                    if (!dstEmpty && dstTop != srcTop) continue

                    val srcMono = isMonochromatic(srcPacked, srcSize)
                    // পূর্ণ একরঙা টিউব ভাঙা বা একরঙা টিউব খালি টিউবে ঢালা অপ্রয়োজনীয়
                    if (srcMono && (srcSize == cap || dstEmpty)) continue

                    var topRun = 1
                    var idx = srcSize - 2
                    while (idx >= 0 && colorAt(srcPacked, idx) == srcTop) {
                        topRun++
                        idx--
                    }

                    val pourCount = minOf(topRun, cap - dstSize)
                    val newSrc = removeTopUnits(srcPacked, srcSize, pourCount)
                    val newDst = addTopUnits(dstPacked, dstSize, srcTop, pourCount)

                    val nextTubes = current.tubes.clone()
                    nextTubes[from] = newSrc
                    nextTubes[to] = newDst

                    val nextG = current.g + 1
                    val nextKey = CanonicalKey.fromTubes(nextTubes)
                    val prevG = visitedBestG[nextKey]
                    if (prevG != null && prevG <= nextG) continue

                    visitedBestG[nextKey] = nextG
                    val nextH = heuristic(nextTubes, cap, numColors, targetTubesPerColor)
                    open.add(
                        SearchNode(
                            tubes = nextTubes,
                            g = nextG,
                            f = nextG + nextH,
                            parent = current,
                            fromTube = from,
                            toTube = to,
                            colorId = srcTop,
                            units = pourCount
                        )
                    )
                }
            }
        }

        return null
    }

    private fun reconstructMoves(
        goalNode: SearchNode,
        initial: WaterSortState,
        idToColor: List<String>
    ): List<WaterSortMove> {
        val rawChain = ArrayList<SearchNode>()
        var cur: SearchNode? = goalNode
        while (cur != null && cur.parent != null) {
            rawChain.add(cur)
            cur = cur.parent
        }
        rawChain.reverse()

        val boxes = initial.tubeBoxes
        return rawChain.map { node ->
            val parentTubes = node.parent!!.tubes
            val dstBefore = parentTubes[node.toTube]
            val dstAfter = node.tubes[node.toTube]
            val dstAfterSize = tubeSize(dstAfter, initial.capacity)
            val completesDst = dstAfterSize == initial.capacity &&
                isMonochromatic(dstAfter, dstAfterSize)

            WaterSortMove(
                fromTube = node.fromTube,
                toTube = node.toTube,
                color = idToColor[node.colorId],
                units = node.units,
                sourceRegion = boxes.getOrNull(node.fromTube),
                targetRegion = boxes.getOrNull(node.toTube),
                targetWasEmpty = dstBefore == 0,
                completesTargetTube = completesDst
            )
        }
    }

    private fun heuristic(
        tubes: IntArray,
        cap: Int,
        numColors: Int,
        targetTubesPerColor: IntArray
    ): Int {
        val totalBlocks = IntArray(numColors + 1)
        val bottomBlocks = IntArray(numColors + 1)

        for (packed in tubes) {
            if (packed == 0) continue
            val bottomColor = packed and 0xF
            bottomBlocks[bottomColor]++
            totalBlocks[bottomColor]++

            var prev = bottomColor
            for (slot in 1 until cap) {
                val c = (packed ushr (slot * 4)) and 0xF
                if (c == 0) break
                if (c != prev) {
                    totalBlocks[c]++
                    prev = c
                }
            }
        }

        var h = 0
        for (c in 1..numColors) {
            val anchored = minOf(bottomBlocks[c], targetTubesPerColor[c])
            h += (totalBlocks[c] - anchored).coerceAtLeast(0)
        }
        return h
    }

    private fun packTube(colors: List<String>, colorToId: Map<String, Int>): Int {
        var packed = 0
        for (i in colors.indices) {
            val id = colorToId.getValue(colors[i])
            packed = packed or (id shl (i * 4))
        }
        return packed
    }

    private fun colorAt(packed: Int, slot: Int): Int =
        (packed ushr (slot * 4)) and 0xF

    private fun tubeSize(packed: Int, cap: Int): Int {
        if (packed == 0) return 0
        for (slot in 0 until cap) {
            if (((packed ushr (slot * 4)) and 0xF) == 0) return slot
        }
        return cap
    }

    private fun isMonochromatic(packed: Int, size: Int): Boolean {
        if (size <= 1) return true
        val first = packed and 0xF
        for (slot in 1 until size) {
            if (((packed ushr (slot * 4)) and 0xF) != first) return false
        }
        return true
    }

    private fun isPackedSolved(tubes: IntArray, cap: Int): Boolean {
        for (packed in tubes) {
            if (packed == 0) continue
            val sz = tubeSize(packed, cap)
            if (sz != cap || !isMonochromatic(packed, sz)) return false
        }
        return true
    }

    private fun removeTopUnits(packed: Int, currentSize: Int, count: Int): Int {
        val newSize = currentSize - count
        if (newSize <= 0) return 0
        val mask = (1 shl (newSize * 4)) - 1
        return packed and mask
    }

    private fun addTopUnits(packed: Int, currentSize: Int, colorId: Int, count: Int): Int {
        var res = packed
        for (i in 0 until count) {
            res = res or (colorId shl ((currentSize + i) * 4))
        }
        return res
    }

    private class CanonicalKey(private val sortedTubes: IntArray) {
        private val cachedHash: Int = sortedTubes.contentHashCode()

        override fun hashCode(): Int = cachedHash

        override fun equals(other: Any?): Boolean =
            other is CanonicalKey && sortedTubes.contentEquals(other.sortedTubes)

        companion object {
            fun fromTubes(tubes: IntArray): CanonicalKey {
                val copy = tubes.clone()
                copy.sort()
                return CanonicalKey(copy)
            }
        }
    }

    private class SearchNode(
        val tubes: IntArray,
        val g: Int,
        val f: Int,
        val parent: SearchNode?,
        val fromTube: Int,
        val toTube: Int,
        val colorId: Int,
        val units: Int
    ) : Comparable<SearchNode> {
        override fun compareTo(other: SearchNode): Int {
            val cmpF = f.compareTo(other.f)
            if (cmpF != 0) return cmpF
            // একই f হলে বেশি গভীর (বড় g) নোড আগে দেখে দ্রুত লক্ষ্যে পৌঁছায়
            return other.g.compareTo(g)
        }
    }
}
