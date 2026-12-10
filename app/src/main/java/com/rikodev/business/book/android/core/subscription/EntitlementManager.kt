package com.rikodev.business.book.android.core.subscription

import com.rikodev.business.book.android.core.common.Clock
import com.rikodev.business.book.android.core.common.Ids
import com.rikodev.business.book.android.core.database.HisabDatabase
import com.rikodev.business.book.android.core.database.entity.PlanTier
import com.rikodev.business.book.android.core.database.entity.SubscriptionEntity
import com.rikodev.business.book.android.core.database.entity.SubscriptionStatus
import com.rikodev.business.book.android.core.database.entity.SyncStatus
import com.rikodev.business.book.android.core.security.SecretVault
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import java.security.MessageDigest
import java.util.Locale
import javax.inject.Inject
import javax.inject.Singleton

data class ShopEntitlements(
    val effectivePlan: PlanTier,
    val isInOfflineGrace: Boolean,
    val graceEndsAtMs: Long?,
    val canCloudSync: Boolean,
    val canManageStaff: Boolean,
    val canSteadfastAutopilot: Boolean,
    val canCutoffSimAutoQueue: Boolean,
    val brandedPrintWithoutWatermark: Boolean,
    val fullInteractiveCharts: Boolean,
    val canInAppAiGateway: Boolean,
    val canExternalAiBridge: Boolean,
) {
    companion object {
        fun forTier(tier: PlanTier, inGrace: Boolean = false, graceUntil: Long? = null): ShopEntitlements {
            val paid = tier == PlanTier.PREMIUM || tier == PlanTier.RIKO_OWNER
            return ShopEntitlements(
                effectivePlan = tier,
                isInOfflineGrace = inGrace,
                graceEndsAtMs = graceUntil,
                canCloudSync = paid,
                canManageStaff = paid,
                canSteadfastAutopilot = paid,
                canCutoffSimAutoQueue = paid,
                brandedPrintWithoutWatermark = paid,
                fullInteractiveCharts = paid,
                canInAppAiGateway = paid,
                canExternalAiBridge = tier == PlanTier.RIKO_OWNER,
            )
        }
    }
}

/**
 * Verifies structured Riko License Keys (bKash / Nagad manual admin activation, spec §8 #4).
 *
 * Key format: `RIKO-<PRO|OWN>-<SHOP6>-<CHK6>`
 * where `<SHOP6>` = first 6 uppercase alphanumeric chars of `shopId`,
 * and `<CHK6>` = first 6 uppercase hex chars of `SHA-256("HISAB_V1|<TIER>|<SHOP6>")`.
 * Structured cleanly so Google Play Billing tokens plug into the exact same subscription record later.
 */
object LicenseVerifier {
    private val KEY_PATTERN = Regex("^RIKO-(PRO|OWN)-([A-Z0-9]{6})-([A-F0-9]{6})$")

    fun generateKeyForShop(shopId: String, tier: PlanTier): String {
        val code = when (tier) {
            PlanTier.RIKO_OWNER -> "OWN"
            else -> "PRO"
        }
        val shop6 = normalizeShopPrefix(shopId)
        val chk = computeChecksum(code, shop6)
        return "RIKO-$code-$shop6-$chk"
    }

    fun verify(rawKey: String, shopId: String): PlanTier? {
        val normalized = rawKey.trim().uppercase(Locale.US)
        val m = KEY_PATTERN.matchEntire(normalized) ?: return null
        val tierCode = m.groupValues[1]
        val shopPart = m.groupValues[2]
        val providedChk = m.groupValues[3]

        if (shopPart != normalizeShopPrefix(shopId)) return null
        if (providedChk != computeChecksum(tierCode, shopPart)) return null

        return if (tierCode == "OWN") PlanTier.RIKO_OWNER else PlanTier.PREMIUM
    }

    fun sha256Hex(input: String): String {
        val bytes = MessageDigest.getInstance("SHA-256").digest(input.toByteArray(Charsets.UTF_8))
        return bytes.joinToString("") { "%02X".format(it) }
    }

    private fun normalizeShopPrefix(shopId: String): String =
        shopId.filter { it.isLetterOrDigit() }.uppercase(Locale.US).padEnd(6, '0').take(6)

    private fun computeChecksum(tierCode: String, shop6: String): String =
        sha256Hex("HISAB_V1|$tierCode|$shop6").take(6)
}

/**
 * Free + Premium + RikoOwner entitlement resolver with 7-day encrypted offline grace period (spec §8).
 * Guarantees zero server calls for Free plan users.
 */
@Singleton
class EntitlementManager @Inject constructor(
    private val db: HisabDatabase,
    private val vault: SecretVault,
    private val clock: Clock,
) {
    fun observeEntitlements(shopId: String): Flow<ShopEntitlements> =
        db.shopDao().observeSubscription(shopId).map { sub -> evaluate(sub) }

    suspend fun currentEntitlements(shopId: String): ShopEntitlements {
        val sub = db.syncAndBackupDao().subscriptionForShop(shopId)
        return evaluate(sub)
    }

    suspend fun canUseCloudSync(shopId: String): Boolean =
        currentEntitlements(shopId).canCloudSync

    /**
     * Activates Premium / RikoOwner using a verified Riko License Key and initializes
     * the 30-day active window + 7-day encrypted offline grace cache.
     */
    suspend fun activateWithLicenseKey(shopId: String, rawKey: String, durationDays: Int = 30): Result<PlanTier> {
        val tier = LicenseVerifier.verify(rawKey, shopId)
            ?: return Result.failure(IllegalArgumentException("Invalid Riko License Key for this shop"))

        val now = clock.now()
        val expiresAt = now + durationDays * DAY_MS
        val graceUntil = now + OFFLINE_GRACE_MS
        val keyHash = LicenseVerifier.sha256Hex(rawKey.trim().uppercase(Locale.US))

        val existing = db.syncAndBackupDao().subscriptionForShop(shopId)
        val updated = SubscriptionEntity(
            id = existing?.id ?: Ids.uuid(),
            shopId = shopId,
            plan = tier,
            status = SubscriptionStatus.ACTIVE,
            expiresAt = expiresAt,
            offlineGraceUntil = graceUntil,
            licenseKeyHash = keyHash,
            entitlementsJson = """{"plan":"${tier.name}"}""",
            createdAt = existing?.createdAt ?: now,
            updatedAt = now,
            version = (existing?.version ?: 0) + 1,
            syncStatus = SyncStatus.PENDING_PUSH,
        )
        db.syncAndBackupDao().upsertSubscriptions(listOf(updated))

        // Persist encrypted offline grace cache in SecretVault
        vault.cachedPlanName = tier.name
        vault.offlineGraceUntilMs = graceUntil
        vault.licenseKeyHash = keyHash
        return Result.success(tier)
    }

    /** Refreshes the 7-day encrypted offline grace window whenever an active paid plan syncs online. */
    fun refreshOfflineGraceIfActive(sub: SubscriptionEntity) {
        val now = clock.now()
        val activePaid = (sub.plan == PlanTier.PREMIUM || sub.plan == PlanTier.RIKO_OWNER) &&
            (sub.expiresAt == null || sub.expiresAt > now) &&
            sub.status != SubscriptionStatus.EXPIRED
        if (activePaid) {
            vault.cachedPlanName = sub.plan.name
            vault.offlineGraceUntilMs = now + OFFLINE_GRACE_MS
        }
    }

    private fun evaluate(sub: SubscriptionEntity?): ShopEntitlements {
        val now = clock.now()
        if (sub != null && sub.plan != PlanTier.FREE) {
            val notExpired = sub.expiresAt == null || sub.expiresAt >= now
            if (notExpired && sub.status == SubscriptionStatus.ACTIVE) {
                refreshOfflineGraceIfActive(sub)
                return ShopEntitlements.forTier(sub.plan, inGrace = false, graceUntil = vault.offlineGraceUntilMs)
            }
            // Check DB or encrypted SecretVault 7-day offline grace period
            val graceLimit = maxOf(sub.offlineGraceUntil ?: 0L, vault.offlineGraceUntilMs)
            if (graceLimit >= now) {
                return ShopEntitlements.forTier(sub.plan, inGrace = true, graceUntil = graceLimit)
            }
        } else {
            // Even if DB row hasn't synced yet, honor encrypted SecretVault 7-day grace
            val cachedTier = runCatching { PlanTier.valueOf(vault.cachedPlanName) }.getOrDefault(PlanTier.FREE)
            if (cachedTier != PlanTier.FREE && vault.offlineGraceUntilMs >= now) {
                return ShopEntitlements.forTier(cachedTier, inGrace = true, graceUntil = vault.offlineGraceUntilMs)
            }
        }
        return ShopEntitlements.forTier(PlanTier.FREE)
    }

    companion object {
        const val DAY_MS = 86_400_000L
        const val OFFLINE_GRACE_MS = 7 * DAY_MS
    }
}
