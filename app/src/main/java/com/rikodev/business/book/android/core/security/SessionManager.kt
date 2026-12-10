package com.rikodev.business.book.android.core.security

import android.content.Context
import androidx.room.withTransaction
import com.rikodev.business.book.android.R
import com.rikodev.business.book.android.core.common.Clock
import com.rikodev.business.book.android.core.common.Ids
import com.rikodev.business.book.android.core.database.HisabDatabase
import com.rikodev.business.book.android.core.database.entity.MemberRole
import com.rikodev.business.book.android.core.database.entity.PlanTier
import com.rikodev.business.book.android.core.database.entity.ShopEntity
import com.rikodev.business.book.android.core.database.entity.ShopMemberEntity
import com.rikodev.business.book.android.core.database.entity.SubscriptionEntity
import com.rikodev.business.book.android.core.database.entity.SyncStatus
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Bootstraps the local shop on first launch (owner + FREE plan), manages active member session,
 * and supports multi-user Staff/Admin management for Phase 4.
 */
@Singleton
class SessionManager @Inject constructor(
    @ApplicationContext private val context: Context,
    private val db: HisabDatabase,
    private val identity: DeviceIdentity,
    private val vault: SecretVault,
    private val clock: Clock,
) {
    private val _session = MutableStateFlow<Session?>(null)
    val session: StateFlow<Session?> = _session.asStateFlow()
    private val mutex = Mutex()
    private val prefs = context.getSharedPreferences("active_member_prefs", Context.MODE_PRIVATE)

    suspend fun current(): Session = _session.value ?: run { ensure(); session.filterNotNull().first() }

    suspend fun ensure(): Session = mutex.withLock {
        _session.value?.let { return it }
        buildAndPublishSession()
    }

    suspend fun refresh(): Session = mutex.withLock {
        buildAndPublishSession()
    }

    /**
     * Adds an invited Staff or Admin member to the shop roster (`can_view_profit = false` enforced for STAFF).
     */
    suspend fun addShopMember(
        displayName: String,
        role: MemberRole,
        userIdOrEmail: String = "",
        editLockMinutes: Int = 15,
    ): ShopMemberEntity {
        val cur = current()
        require(cur.role != MemberRole.STAFF) { "STAFF cannot add shop members" }
        val now = clock.now()
        val member = ShopMemberEntity(
            id = Ids.uuid(),
            shopId = cur.shopId,
            userId = userIdOrEmail.trim().ifEmpty { Ids.uuid() },
            displayName = displayName.trim(),
            role = role,
            canViewProfit = role != MemberRole.STAFF,
            editLockMinutes = editLockMinutes.coerceIn(1, 120),
            isActive = true,
            createdAt = now,
            updatedAt = now,
            syncStatus = SyncStatus.PENDING_PUSH,
        )
        db.syncAndBackupDao().upsertMembers(listOf(member))
        return member
    }

    suspend fun setMemberActive(memberId: String, active: Boolean) {
        val cur = current()
        require(cur.role != MemberRole.STAFF) { "STAFF cannot modify members" }
        val existing = db.syncAndBackupDao().allMembers(cur.shopId).firstOrNull { it.id == memberId } ?: return
        if (existing.role == MemberRole.OWNER && !active) return // Never lock out the owner!
        val updated = existing.copy(
            isActive = active,
            updatedAt = clock.now(),
            version = existing.version + 1,
            syncStatus = SyncStatus.PENDING_PUSH,
        )
        db.syncAndBackupDao().upsertMembers(listOf(updated))
    }

    /**
     * Switches the active device operator profile (e.g. handing a counter phone to a STAFF member
     * or switching back to OWNER, or binding a signed-in Supabase user).
     */
    suspend fun switchActiveMember(userId: String): Session = mutex.withLock {
        prefs.edit().putString(KEY_ACTIVE_USER_ID, userId).apply()
        buildAndPublishSession()
    }

    private suspend fun buildAndPublishSession(): Session {
        val defaultOwnerId = vault.supabaseUserId.ifBlank { identity.localUserId() }
        val shop = db.shopDao().firstShop() ?: createLocalShop(defaultOwnerId)
        val requestedUserId = prefs.getString(KEY_ACTIVE_USER_ID, null)?.takeIf { it.isNotBlank() }
            ?: defaultOwnerId
        val member = db.shopDao().member(shop.id, requestedUserId)?.takeIf { it.isActive }
            ?: db.shopDao().member(shop.id, shop.ownerUserId)
            ?: createOwner(shop.id, defaultOwnerId)

        val s = Session(
            shopId = shop.id,
            userId = member.userId,
            displayName = member.displayName,
            role = member.role,
            canViewProfit = member.role != MemberRole.STAFF && member.canViewProfit,
            editLockMinutes = member.editLockMinutes,
        )
        _session.value = s
        return s
    }

    private suspend fun createLocalShop(userId: String): ShopEntity = db.withTransaction {
        val now = clock.now()
        val shopId = Ids.uuid()
        val shop = ShopEntity(
            id = shopId,
            shopId = shopId,
            name = context.getString(R.string.default_shop_name),
            ownerUserId = userId,
            createdAt = now,
            updatedAt = now,
        )
        db.shopDao().insertShop(shop)
        db.shopDao().insertSubscription(
            SubscriptionEntity(id = Ids.uuid(), shopId = shopId, plan = PlanTier.FREE, createdAt = now, updatedAt = now),
        )
        shop
    }

    private suspend fun createOwner(shopId: String, userId: String): ShopMemberEntity {
        val now = clock.now()
        val member = ShopMemberEntity(
            id = Ids.uuid(),
            shopId = shopId,
            userId = userId,
            displayName = context.getString(R.string.role_owner),
            role = MemberRole.OWNER,
            canViewProfit = true,
            createdAt = now,
            updatedAt = now,
        )
        db.shopDao().insertMember(member)
        return member
    }

    private companion object {
        const val KEY_ACTIVE_USER_ID = "active_user_id"
    }
}
