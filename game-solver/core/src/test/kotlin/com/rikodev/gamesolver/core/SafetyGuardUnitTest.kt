package com.rikodev.gamesolver.core

import java.io.File
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue

class SafetyGuardUnitTest {

    private val profile = GameProfile.defaultWaterSort("com.example.watersort")
    private val guard = SafetyGuard(
        allowedProfiles = mapOf(
            profile.packageName to profile,
            "com.example.banned" to profile.copy(
                packageName = "com.example.banned",
                hasBanSystem = true,
                multiplayer = true,
                multiplayerConsent = MultiplayerConsentConfig(
                    enabled = true,
                    isOwnPrivateRoom = true,
                    allFriendsInformedAndConsented = true
                )
            ),
            "com.example.multi.off" to profile.copy(
                packageName = "com.example.multi.off",
                multiplayer = true
            ),
            "com.example.multi.public" to profile.copy(
                packageName = "com.example.multi.public",
                multiplayer = true,
                multiplayerConsent = MultiplayerConsentConfig(
                    enabled = true,
                    isOwnPrivateRoom = false,
                    allFriendsInformedAndConsented = true
                )
            ),
            "com.example.multi.unconsented" to profile.copy(
                packageName = "com.example.multi.unconsented",
                multiplayer = true,
                multiplayerConsent = MultiplayerConsentConfig(
                    enabled = true,
                    isOwnPrivateRoom = true,
                    allFriendsInformedAndConsented = false
                )
            ),
            "com.example.multi.private.consented" to profile.copy(
                packageName = "com.example.multi.private.consented",
                multiplayer = true,
                multiplayerConsent = MultiplayerConsentConfig(
                    enabled = true,
                    isOwnPrivateRoom = true,
                    allFriendsInformedAndConsented = true
                )
            )
        )
    )

    private data class DummyMove(
        override val sourcePoint: NormalizedPoint?,
        override val targetPoint: NormalizedPoint?,
        override val sourceRegion: NormalizedRect? = null,
        override val targetRegion: NormalizedRect? = null,
        override val descriptionBn: String = "ডামি চাল",
        override val explanationBn: String = "পরীক্ষা"
    ) : Move

    @Test
    fun `blocks non-allowlisted foreground app and payment screens`() {
        assertIs<SafetyGuard.Decision.Allowed>(guard.checkSessionAllowed("com.example.watersort"))
        assertIs<SafetyGuard.Decision.Blocked>(guard.checkSessionAllowed("com.other.app"))
        assertIs<SafetyGuard.Decision.Blocked>(guard.checkSessionAllowed("com.android.vending"))
    }

    @Test
    fun `enforces multiplayer private-room and friend-consent rule and bans ban-system games`() {
        // ব্যান সিস্টেম থাকলে প্রাইভেট রুম ও সম্মতি থাকলেও নিষিদ্ধ
        assertIs<SafetyGuard.Decision.Blocked>(guard.checkSessionAllowed("com.example.banned"))

        // মাল্টিপ্লেয়ার ডিফল্টে বন্ধ
        assertIs<SafetyGuard.Decision.Blocked>(guard.checkSessionAllowed("com.example.multi.off"))

        // মাল্টিপ্লেয়ার চালু হলেও পাবলিক রুম হলে নিষিদ্ধ
        assertIs<SafetyGuard.Decision.Blocked>(guard.checkSessionAllowed("com.example.multi.public"))

        // নিজের রুম হলেও বন্ধুরা জেনে-রাজি না থাকলে নিষিদ্ধ
        assertIs<SafetyGuard.Decision.Blocked>(guard.checkSessionAllowed("com.example.multi.unconsented"))

        // শুধুমাত্র নিজের প্রাইভেট রুম + সব বন্ধু জেনে-রাজি + ব্যান সিস্টেম নেই -> অনুমোদিত
        assertIs<SafetyGuard.Decision.Allowed>(guard.checkSessionAllowed("com.example.multi.private.consented"))
    }

    @Test
    fun `blocks moves outside board or inside blocked zones`() {
        val validMove = DummyMove(
            sourcePoint = NormalizedPoint(0.25f, 0.35f),
            targetPoint = NormalizedPoint(0.65f, 0.35f)
        )
        assertIs<SafetyGuard.Decision.Allowed>(
            guard.checkMoveAllowed("com.example.watersort", validMove)
        )

        val shopZoneMove = DummyMove(
            sourcePoint = NormalizedPoint(0.25f, 0.35f),
            targetPoint = NormalizedPoint(0.50f, 0.90f)
        )
        val decision = guard.checkMoveAllowed("com.example.watersort", shopZoneMove)
        assertIs<SafetyGuard.Decision.Blocked>(decision)
        assertTrue(decision.reasonBn.isNotBlank())
    }

    @Test
    fun `sideload accessibility config never declares isAccessibilityTool`() {
        val candidates = listOf(
            File("../actuator/src/main/res/xml/accessibility_service_config.xml"),
            File("actuator/src/main/res/xml/accessibility_service_config.xml"),
            File("/home/hatch/workspace/game-solver-vm/actuator/src/main/res/xml/accessibility_service_config.xml")
        )
        val xmlFile = candidates.firstOrNull { it.exists() }
            ?: error("accessibility_service_config.xml খুঁজে পাওয়া যায়নি")
        val xmlText = xmlFile.readText()
        assertTrue(xmlText.contains("canPerformGestures=\"true\""))
        assertFalse(
            xmlText.contains("isAccessibilityTool=\"true\""),
            "প্ল্যানের ধারা ১০ অনুযায়ী isAccessibilityTool ঘোষণা করা যাবে না"
        )
    }
}
