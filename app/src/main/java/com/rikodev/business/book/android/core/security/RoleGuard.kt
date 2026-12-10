package com.rikodev.business.book.android.core.security

import com.rikodev.business.book.android.core.database.entity.MemberRole
import com.rikodev.business.book.android.core.database.entity.MemoEntity

/** Who is acting. Phase 1: the local owner; Phase 4 swaps in Supabase auth identity. */
data class Session(
    val shopId: String,
    val userId: String,
    val displayName: String,
    val role: MemberRole,
    val canViewProfit: Boolean,
    val editLockMinutes: Int,
)

/** Owner / Admin / Staff permission checks (spec §7.3). */
object RoleGuard {
    /** STAFF never sees buy price or profit, regardless of the per-member flag. */
    fun canViewProfit(session: Session): Boolean =
        session.role != MemberRole.STAFF && session.canViewProfit

    fun canViewBuyPrice(session: Session): Boolean = canViewProfit(session)

    fun canEditBuyPrice(session: Session): Boolean = session.role != MemberRole.STAFF

    /** STAFF may reverse only memos younger than `edit_lock_minutes`; nobody can hard-delete. */
    fun canReverse(session: Session, memo: MemoEntity, now: Long): Boolean {
        if (session.role != MemberRole.STAFF) return true
        val ageMs = now - memo.createdAt
        return ageMs <= session.editLockMinutes * 60_000L
    }
}
