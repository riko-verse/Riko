package com.rikodev.gamesolver.core

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * গেম প্রোফাইল (স্থানাঙ্ক শতাংশে, যাতে সব স্ক্রিন সাইজে কাজ করে)।
 */
@Serializable
data class GameProfile(
    @SerialName("package")
    val packageName: String,
    val type: String,
    val board: NormalizedRect,
    val elements: List<String> = emptyList(),
    val gestures: Map<String, String> = emptyMap(),
    @SerialName("blocked_zones")
    val blockedZones: List<String> = emptyList(),
    @SerialName("blocked_rects")
    val blockedRects: List<NormalizedRect> = emptyList(),
    @SerialName("settle_ms")
    val settleMs: Long = 600L,
    val multiplayer: Boolean = false,
    @SerialName("has_ban_system")
    val hasBanSystem: Boolean = false
) {
    companion object {
        fun defaultWaterSort(packageName: String = "com.example.watersort"): GameProfile =
            GameProfile(
                packageName = packageName,
                type = "puzzle.water_sort",
                board = NormalizedRect(x = 0.02f, y = 0.15f, w = 0.96f, h = 0.62f),
                elements = listOf("tube", "color_layer", "undo_button"),
                gestures = mapOf("pour" to "tap(source) -> tap(target)"),
                blockedZones = listOf("shop", "buy_button", "top_bar", "bottom_controls"),
                blockedRects = listOf(
                    NormalizedRect(x = 0f, y = 0f, w = 1f, h = 0.14f),
                    NormalizedRect(x = 0f, y = 0.80f, w = 1f, h = 0.20f)
                ),
                settleMs = 600L,
                multiplayer = false,
                hasBanSystem = false
            )
    }
}

/**
 * সেফটি ও ফেয়ার প্লে নিয়ম যাচাইকারী।
 */
class SafetyGuard(
    private val allowedProfiles: Map<String, GameProfile>,
    private val allowPrivateMultiplayer: Boolean = false
) {
    sealed interface Decision {
        data object Allowed : Decision
        data class Blocked(val reasonBn: String) : Decision
    }

    companion object {
        private val PAYMENT_PACKAGES = setOf(
            "com.android.vending",
            "com.google.android.gms.wallet"
        )
    }

    fun checkSessionAllowed(foregroundPackage: String?): Decision {
        if (foregroundPackage.isNullOrBlank()) {
            return Decision.Blocked("সামনের অ্যাপ চেনা যাচ্ছে না")
        }
        if (foregroundPackage in PAYMENT_PACKAGES) {
            return Decision.Blocked("পেমেন্ট স্ক্রিন চালু হয়েছে — নিরাপত্তা নিয়মে বন্ধ")
        }
        val profile = allowedProfiles[foregroundPackage]
            ?: return Decision.Blocked("এই অ্যাপ Allowlist-এ নেই: $foregroundPackage")

        if (profile.hasBanSystem) {
            return Decision.Blocked("ব্যান সিস্টেম থাকা গেমে কোচ ও প্লেয়ার দুই মোডই নিষিদ্ধ")
        }
        if (profile.multiplayer && !allowPrivateMultiplayer) {
            return Decision.Blocked("মাল্টিপ্লেয়ার গেমে ডিফল্টভাবে বন্ধ")
        }
        return Decision.Allowed
    }

    fun checkMoveAllowed(foregroundPackage: String?, move: Move): Decision {
        val sessionDecision = checkSessionAllowed(foregroundPackage)
        if (sessionDecision is Decision.Blocked) return sessionDecision

        val profile = allowedProfiles.getValue(foregroundPackage!!)
        val points = listOfNotNull(move.sourcePoint, move.targetPoint)
        for (pt in points) {
            if (!pt.isInside(profile.board)) {
                return Decision.Blocked("চালের স্থানাঙ্ক বোর্ডের বাইরে গেছে")
            }
            if (profile.blockedRects.any { pt.isInside(it) }) {
                return Decision.Blocked("চালের স্থানাঙ্ক নিষিদ্ধ অঞ্চলে (blocked_zones) পড়েছে")
            }
        }

        val regions = listOfNotNull(move.sourceRegion, move.targetRegion)
        for (region in regions) {
            if (!profile.board.contains(region, tolerance = 0.02f)) {
                return Decision.Blocked("চালের অঞ্চল বোর্ডের সীমানার বাইরে")
            }
            if (profile.blockedRects.any { it.intersects(region) }) {
                return Decision.Blocked("চালের অঞ্চল নিষিদ্ধ অঞ্চলের সাথে মিলেছে")
            }
        }
        return Decision.Allowed
    }
}
