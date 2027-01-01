package com.rikodev.gamesolver.brain.watersort

import com.rikodev.gamesolver.core.GameState
import com.rikodev.gamesolver.core.Move
import com.rikodev.gamesolver.core.NormalizedPoint
import com.rikodev.gamesolver.core.NormalizedRect
import kotlinx.serialization.Serializable

/**
 * Water Sort বোর্ডের অবস্থা।
 * প্রতিটি টিউবের রঙের তালিকা নিচ থেকে ওপরে (index 0 = সবচেয়ে নিচে, last = সবচেয়ে ওপরে)।
 */
@Serializable
data class WaterSortState(
    val tubes: List<List<String>>,
    val capacity: Int = 4,
    val tubeBoxes: List<NormalizedRect> = emptyList()
) : GameState {

    override val isSolved: Boolean
        get() = tubes.all { tube ->
            tube.isEmpty() || (tube.size == capacity && tube.all { it == tube[0] })
        }

    fun canPour(from: Int, to: Int): Boolean {
        if (from == to) return false
        if (from !in tubes.indices || to !in tubes.indices) return false
        val src = tubes[from]
        val dst = tubes[to]
        if (src.isEmpty() || dst.size >= capacity) return false
        return dst.isEmpty() || dst.last() == src.last()
    }

    fun pourUnits(from: Int, to: Int): Int {
        if (!canPour(from, to)) return 0
        val src = tubes[from]
        val topColor = src.last()
        var run = 0
        for (i in src.indices.reversed()) {
            if (src[i] == topColor) run++ else break
        }
        return minOf(run, capacity - tubes[to].size)
    }

    fun applyMove(from: Int, to: Int): WaterSortState {
        val units = pourUnits(from, to)
        require(units > 0) { "অবৈধ চাল: টিউব $from থেকে টিউব $to-এ ঢালা সম্ভব নয়" }
        val movedColor = tubes[from].last()
        val nextTubes = tubes.mapIndexed { idx, tube ->
            when (idx) {
                from -> tube.dropLast(units)
                to -> tube + List(units) { movedColor }
                else -> tube
            }
        }
        return copy(tubes = nextTubes)
    }

    override fun toDisplayText(): String {
        val sb = StringBuilder()
        tubes.forEachIndexed { idx, colors ->
            val content = if (colors.isEmpty()) "খালি" else colors.joinToString(" -> ")
            sb.append("টিউব ${idx + 1}: [$content]")
            if (idx < tubes.lastIndex) sb.append('\n')
        }
        return sb.toString()
    }
}

/**
 * Water Sort-এর একটি ঢালার চাল (pour move)।
 */
data class WaterSortMove(
    val fromTube: Int,
    val toTube: Int,
    val color: String,
    val units: Int,
    override val sourceRegion: NormalizedRect? = null,
    override val targetRegion: NormalizedRect? = null,
    val targetWasEmpty: Boolean = false,
    val completesTargetTube: Boolean = false
) : Move {

    override val sourcePoint: NormalizedPoint?
        get() = sourceRegion?.center

    override val targetPoint: NormalizedPoint?
        get() = targetRegion?.center

    override val descriptionBn: String
        get() = "টিউব ${fromTube + 1} -> টিউব ${toTube + 1} (${colorNameBn(color)}, $units একক)"

    override val explanationBn: String
        get() = when {
            completesTargetTube ->
                "টিউব ${toTube + 1}-এ ৪টি ${colorNameBn(color)} মিলে পুরো টিউবটি সম্পন্ন হবে"
            targetWasEmpty ->
                "খালি টিউব ${toTube + 1}-এ ${colorNameBn(color)} সরিয়ে নিচের আটকে থাকা রং খুলে দেওয়া হচ্ছে"
            else ->
                "একই রঙের (${colorNameBn(color)}) স্তর একত্র করে নিচের রং মুক্ত করা হচ্ছে"
        }

    companion object {
        fun colorNameBn(color: String): String = when (color.lowercase()) {
            "red" -> "লাল"
            "blue" -> "নীল"
            "yellow" -> "হলুদ"
            "green" -> "সবুজ"
            "purple" -> "বেগুনি"
            "orange" -> "কমলা"
            "teal" -> "ফিরোজা"
            "pink" -> "গোলাপি"
            else -> color
        }
    }
}
