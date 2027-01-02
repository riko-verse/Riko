package com.rikodev.gamesolver.core

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * মাল্টিপ্লেয়ার নীতি (ধারা ৯):
 * ডিফল্টে বন্ধ; চালু করলেও শুধুমাত্র নিজের প্রাইভেট রুমে এবং জেনে-রাজি বন্ধুদের সাথে অনুমোদিত।
 */
@Serializable
data class MultiplayerConsentConfig(
    val enabled: Boolean = false,
    @SerialName("own_private_room")
    val isOwnPrivateRoom: Boolean = false,
    @SerialName("friends_informed_and_consented")
    val allFriendsInformedAndConsented: Boolean = false
) {
    val isEthicallyPermitted: Boolean
        get() = enabled && isOwnPrivateRoom && allFriendsInformedAndConsented
}

/**
 * ব্যাটারি ও তাপমাত্রা নিয়ন্ত্রণের জন্য থ্রটলিং নীতি (ধারা ১৩):
 * প্রতি ফ্রেম প্রসেস না করে দরকারমতো ফ্রেম নেওয়া এবং settle যাচাইয়ে ন্যূনতম বিরতি বজায় রাখা।
 */
@Serializable
data class FrameThrottlePolicy(
    @SerialName("min_capture_interval_ms")
    val minCaptureIntervalMs: Long = 350L,
    @SerialName("settle_poll_interval_ms")
    val settlePollIntervalMs: Long = 140L,
    @SerialName("coach_idle_backoff_ms")
    val coachIdleBackoffMs: Long = 700L
) {
    init {
        require(minCaptureIntervalMs >= MIN_ALLOWED_INTERVAL_MS) {
            "ব্যাটারি সুরক্ষায় minCaptureIntervalMs অন্তত ${MIN_ALLOWED_INTERVAL_MS}ms হতে হবে"
        }
        require(settlePollIntervalMs >= MIN_ALLOWED_SETTLE_POLL_MS) {
            "ব্যাটারি সুরক্ষায় settlePollIntervalMs অন্তত ${MIN_ALLOWED_SETTLE_POLL_MS}ms হতে হবে"
        }
    }

    companion object {
        const val MIN_ALLOWED_INTERVAL_MS = 50L
        const val MIN_ALLOWED_SETTLE_POLL_MS = 40L
    }
}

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
    @SerialName("multiplayer_consent")
    val multiplayerConsent: MultiplayerConsentConfig = MultiplayerConsentConfig(),
    @SerialName("has_ban_system")
    val hasBanSystem: Boolean = false,
    @SerialName("throttle_policy")
    val throttlePolicy: FrameThrottlePolicy = FrameThrottlePolicy()
) {
    companion object {
        fun defaultWaterSort(packageName: String = "com.example.watersort"): GameProfile =
            GameProfile(
                packageName = packageName,
                type = "puzzle.water_sort",
                board = NormalizedRect(x = 0.02f, y = 0.14f, w = 0.96f, h = 0.69f),
                elements = listOf("tube", "color_layer", "undo_button"),
                gestures = mapOf("pour" to "tap(source) -> tap(target)"),
                blockedZones = listOf("shop", "buy_button", "top_bar", "bottom_controls"),
                blockedRects = listOf(
                    NormalizedRect(x = 0f, y = 0f, w = 1f, h = 0.13f),
                    NormalizedRect(x = 0f, y = 0.84f, w = 1f, h = 0.16f)
                ),
                settleMs = 600L,
                multiplayer = false,
                multiplayerConsent = MultiplayerConsentConfig(enabled = false),
                hasBanSystem = false
            )
    }
}

/**
 * সামনের অ্যাপ ও উইন্ডোর তথ্য (AccessibilityService থেকে পাওয়া)।
 */
data class ForegroundAppSnapshot(
    val packageName: String?,
    val windowClassOrTitle: String? = null
)

/**
 * সেফটি ও ফেয়ার প্লে নিয়ম যাচাইকারী।
 */
class SafetyGuard(
    private val allowedProfiles: Map<String, GameProfile>,
    private val sessionMultiplayerOverride: MultiplayerConsentConfig? = null
) {
    sealed interface Decision {
        data object Allowed : Decision
        data class Blocked(val reasonBn: String) : Decision
    }

    companion object {
        private val PAYMENT_PACKAGES = setOf(
            "com.android.vending",
            "com.google.android.gms.wallet",
            "com.google.android.apps.walletnfcrel",
            "com.google.android.apps.nbu.paisa.user",
            "com.bKash.customerapp",
            "com.konasl.nagad"
        )

        private val PAYMENT_WINDOW_KEYWORDS = listOf(
            "proxybillingactivity",
            "billingactivity",
            "phonesky",
            "googleplaybilling",
            "inappbilling",
            "payment",
            "purchase"
        )
    }

    fun checkSessionAllowed(
        foregroundPackage: String?,
        windowClassOrTitle: String? = null
    ): Decision {
        if (foregroundPackage.isNullOrBlank()) {
            return Decision.Blocked("সামনের অ্যাপ চেনা যাচ্ছে না")
        }
        if (foregroundPackage in PAYMENT_PACKAGES || isPaymentWindowHint(windowClassOrTitle)) {
            return Decision.Blocked("পেমেন্ট স্ক্রিন চালু হয়েছে — নিরাপত্তা নিয়মে বন্ধ")
        }
        val profile = allowedProfiles[foregroundPackage]
            ?: return Decision.Blocked("এই অ্যাপ Allowlist-এ নেই: $foregroundPackage")

        if (profile.hasBanSystem) {
            return Decision.Blocked("ব্যান সিস্টেম থাকা গেমে কোচ ও প্লেয়ার দুই মোডই নিষিদ্ধ")
        }

        if (profile.multiplayer) {
            val consent = sessionMultiplayerOverride ?: profile.multiplayerConsent
            if (!consent.enabled) {
                return Decision.Blocked("মাল্টিপ্লেয়ার গেমে ডিফল্টভাবে বন্ধ")
            }
            if (!consent.isOwnPrivateRoom || !consent.allFriendsInformedAndConsented) {
                return Decision.Blocked(
                    "মাল্টিপ্লেয়ার শুধুমাত্র নিজের প্রাইভেট রুমে এবং জেনে-রাজি বন্ধুদের সাথে অনুমোদিত"
                )
            }
        }
        return Decision.Allowed
    }

    fun checkMoveAllowed(
        foregroundPackage: String?,
        move: Move,
        windowClassOrTitle: String? = null
    ): Decision {
        val sessionDecision = checkSessionAllowed(foregroundPackage, windowClassOrTitle)
        if (sessionDecision is Decision.Blocked) return sessionDecision

        val profile = allowedProfiles.getValue(foregroundPackage!!)
        val points = listOfNotNull(move.sourcePoint, move.targetPoint)
        for (pt in points) {
            val ptCheck = checkPointInsideBoardAndSafe(pt, profile)
            if (ptCheck is Decision.Blocked) return ptCheck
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

    fun checkGesturePlanAllowed(
        foregroundPackage: String?,
        plan: GesturePlan,
        windowClassOrTitle: String? = null
    ): Decision {
        val sessionDecision = checkSessionAllowed(foregroundPackage, windowClassOrTitle)
        if (sessionDecision is Decision.Blocked) return sessionDecision

        val profile = allowedProfiles.getValue(foregroundPackage!!)
        val points = plan.allDispatchedPoints()
        if (points.isEmpty()) {
            return Decision.Blocked("জেসচার প্ল্যানে কোনো বৈধ বিন্দু নেই")
        }
        for (pt in points) {
            val ptCheck = checkPointInsideBoardAndSafe(pt, profile)
            if (ptCheck is Decision.Blocked) return ptCheck
        }
        return Decision.Allowed
    }

    private fun checkPointInsideBoardAndSafe(pt: NormalizedPoint, profile: GameProfile): Decision {
        if (pt.x !in 0f..1f || pt.y !in 0f..1f) {
            return Decision.Blocked("চালের স্থানাঙ্ক স্ক্রিনের সীমার (0..1) বাইরে")
        }
        if (!pt.isInside(profile.board)) {
            return Decision.Blocked("চালের স্থানাঙ্ক বোর্ডের বাইরে গেছে")
        }
        if (profile.blockedRects.any { pt.isInside(it) }) {
            return Decision.Blocked("চালের স্থানাঙ্ক নিষিদ্ধ অঞ্চলে (blocked_zones) পড়েছে")
        }
        return Decision.Allowed
    }

    private fun isPaymentWindowHint(hint: String?): Boolean {
        if (hint.isNullOrBlank()) return false
        val lower = hint.lowercase()
        return PAYMENT_WINDOW_KEYWORDS.any { lower.contains(it) }
    }
}
