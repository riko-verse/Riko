package com.rikodev.gamesolver.core

import kotlin.test.Test
import kotlin.test.assertIs
import kotlin.test.assertTrue

class SafetyGuardUnitTest {

    private val profile = GameProfile.defaultWaterSort("com.example.watersort")
    private val guard = SafetyGuard(
        allowedProfiles = mapOf(
            profile.packageName to profile,
            "com.example.banned" to profile.copy(packageName = "com.example.banned", hasBanSystem = true),
            "com.example.multi" to profile.copy(packageName = "com.example.multi", multiplayer = true)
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
    fun `blocks games with ban systems or default multiplayer`() {
        assertIs<SafetyGuard.Decision.Blocked>(guard.checkSessionAllowed("com.example.banned"))
        assertIs<SafetyGuard.Decision.Blocked>(guard.checkSessionAllowed("com.example.multi"))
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

        // নিচের বোতাম/শপ অঞ্চলে (y = 0.90) ট্যাপ ব্লক হতে হবে
        val shopZoneMove = DummyMove(
            sourcePoint = NormalizedPoint(0.25f, 0.35f),
            targetPoint = NormalizedPoint(0.50f, 0.90f)
        )
        val decision = guard.checkMoveAllowed("com.example.watersort", shopZoneMove)
        assertIs<SafetyGuard.Decision.Blocked>(decision)
        assertTrue(decision.reasonBn.isNotBlank())
    }
}
