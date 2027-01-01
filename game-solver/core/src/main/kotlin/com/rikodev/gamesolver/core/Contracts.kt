package com.rikodev.gamesolver.core

import kotlinx.serialization.Serializable

/**
 * যেকোনো গেমের বোর্ড বা খেলার অবস্থা।
 */
interface GameState {
    val isSolved: Boolean
    fun toDisplayText(): String
}

/**
 * সলভারের লক্ষ্য বা শর্ত (যেমন বুস্টার ছাড়া লেভেল শেষ করা)।
 */
@Serializable
data class Goal(
    val goal: String = "complete_level",
    val noBoosters: Boolean = true,
    val maxMoves: Int? = null
)

/**
 * একটা একক চাল, যা কোচ মোড দেখাতে পারে বা প্লেয়ার মোড চালাতে পারে।
 */
interface Move {
    val sourcePoint: NormalizedPoint?
    val targetPoint: NormalizedPoint?
    val sourceRegion: NormalizedRect?
    val targetRegion: NormalizedRect?
    val descriptionBn: String
    val explanationBn: String
}

/**
 * কোচ মোডে হিন্টের তিন ধাপ:
 * ১. NUDGE (ইশারা): শুধু কোথায় তাকাতে হবে
 * ২. MOVE (চাল): তীর বা হাইলাইট দিয়ে পরের চাল
 * ৩. EXPLANATION (ব্যাখ্যা): কেন এই চাল, বাংলায় ব্যাখ্যাসহ
 */
enum class HintLevel {
    NUDGE,
    MOVE,
    EXPLANATION
}

/**
 * কোচ মোডের ওভারলে রেন্ডারারের জন্য আউটপুট।
 */
sealed interface CoachFeedback {
    data class Uncertain(
        val reasonBn: String = "বুঝতে পারছি না"
    ) : CoachFeedback

    data class Solved(
        val messageBn: String = "লেভেল সমাধান হয়ে গেছে!"
    ) : CoachFeedback

    data class NoSolution(
        val messageBn: String = "এই অবস্থা থেকে কোনো বৈধ চাল পাওয়া যায়নি"
    ) : CoachFeedback

    data class ActiveHint(
        val move: Move,
        val hintLevel: HintLevel,
        val detectedBoxes: List<NormalizedRect> = emptyList(),
        val remainingMoves: Int = 1
    ) : CoachFeedback

    data class PlayerStatus(
        val messageBn: String,
        val isWarning: Boolean = false
    ) : CoachFeedback
}

/**
 * মূল প্লাগইন চুক্তি: নতুন গেম মানে শুধু নতুন GamePlugin।
 */
interface GamePlugin<S : GameState> {
    /** ফ্রেম থেকে অবস্থা পড়া; নিশ্চিত না হলে null ফিরিয়ে দেবে। */
    fun perceive(frame: PixelFrame): S?

    /** বর্তমান অবস্থা ও লক্ষ্য থেকে চালের তালিকা বের করা। */
    fun solve(state: S, goal: Goal = Goal()): List<Move>

    /** চাল দেওয়ার পর প্রত্যাশিত অবস্থা এলো কিনা যাচাই করা। */
    fun verify(before: S, move: Move, after: S): Boolean
}

/**
 * কোচ মোড বা প্লেয়ার মোডের আউটপুট সিঙ্ক।
 */
fun interface MoveSink {
    suspend fun apply(move: Move)
}
