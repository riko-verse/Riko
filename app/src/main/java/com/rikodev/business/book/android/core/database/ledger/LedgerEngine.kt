package com.rikodev.business.book.android.core.database.ledger

import androidx.room.withTransaction
import com.rikodev.business.book.android.core.common.Clock
import com.rikodev.business.book.android.core.common.Ids
import com.rikodev.business.book.android.core.common.Phones
import com.rikodev.business.book.android.core.database.HisabDatabase
import com.rikodev.business.book.android.core.database.entity.AiAuditLogEntity
import com.rikodev.business.book.android.core.database.entity.AiSource
import com.rikodev.business.book.android.core.database.entity.MemoEntity
import com.rikodev.business.book.android.core.database.entity.MemoItemEntity
import com.rikodev.business.book.android.core.database.entity.MemoStatus
import com.rikodev.business.book.android.core.database.entity.MemoType
import com.rikodev.business.book.android.core.database.entity.PartyEntity
import com.rikodev.business.book.android.core.database.entity.PartyType
import com.rikodev.business.book.android.core.database.entity.PaymentChannel
import com.rikodev.business.book.android.core.database.entity.PaymentMode
import com.rikodev.business.book.android.core.database.entity.StockReason
import com.rikodev.business.book.android.core.security.RoleGuard
import com.rikodev.business.book.android.core.security.Session
import java.time.Instant
import java.time.format.DateTimeFormatter
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Atomic orchestrator across MemoDao + [StockLedgerEngine] + [MoneyLedgerEngine].
 * Every public method executes inside one Room transaction:
 * "Single Entry -> Triple Atomic Update" (spec §1.2 #2).
 */
@Singleton
class LedgerEngine @Inject constructor(
    private val db: HisabDatabase,
    private val clock: Clock,
    private val memoNumbers: MemoNumberGenerator,
    private val stockLedger: StockLedgerEngine,
    private val moneyLedger: MoneyLedgerEngine,
) {
    private val memoDao get() = db.memoDao()
    private val partyDao get() = db.partyDao()
    private val productDao get() = db.productDao()

    suspend fun createMemo(session: Session, draft: MemoDraft): MemoEntity {
        val totals = MemoCalculator.compute(draft)
        return db.withTransaction {
            val now = clock.now()
            val party = resolveParty(session, draft, now)
            if (totals.due > 0 && party == null) throw LedgerException(LedgerError.PARTY_REQUIRED)

            val memo = MemoEntity(
                id = Ids.uuid(),
                shopId = session.shopId,
                memoNumber = memoNumbers.next(draft.memoType, now),
                memoType = draft.memoType,
                partyId = party?.id,
                customerNameSnapshot = draft.customerName.trim().ifEmpty { party?.name.orEmpty() },
                customerPhoneSnapshot = Phones.normalize(draft.customerPhone).ifEmpty { party?.phone.orEmpty() },
                subtotal = totals.subtotal,
                discount = totals.discount,
                totalAmount = totals.total,
                paidAmount = totals.paid,
                dueAmount = totals.due,
                paymentMode = draft.paymentMode,
                paymentChannel = draft.channel,
                createdByUserId = session.userId,
                createdAt = now,
                updatedAt = now,
            )
            memoDao.insertMemo(memo)

            val items = draft.lines.map { line ->
                // Buy price snapshot comes from the catalog at sale time so later cost edits never distort profit.
                val buy = if (line.productId != null) {
                    productDao.byId(line.productId)?.buyPrice ?: throw LedgerException(LedgerError.PRODUCT_NOT_FOUND)
                } else {
                    line.unitBuyPrice
                }
                MemoItemEntity(
                    id = Ids.uuid(),
                    shopId = session.shopId,
                    memoId = memo.id,
                    productId = line.productId,
                    itemNameSnapshot = line.name.trim(),
                    qty = line.qty,
                    unitBuyPriceSnapshot = buy,
                    unitSellPrice = line.unitSellPrice,
                    lineTotal = line.lineTotal,
                    createdAt = now,
                    updatedAt = now,
                )
            }
            memoDao.insertItems(items)

            stockLedger.recordMemoSaleMovements(
                shopId = session.shopId,
                memoId = memo.id,
                userId = session.userId,
                items = items,
                now = now,
            )

            moneyLedger.recordMemoSale(
                shopId = session.shopId,
                memoId = memo.id,
                memoNumber = memo.memoNumber,
                partyId = party?.id,
                paidAmount = totals.paid,
                dueAmount = totals.due,
                channel = draft.channel,
                userId = session.userId,
                now = now,
            )
            memo
        }
    }

    /**
     * Safe Reversal (spec §5.1): zero hard deletes.
     * Marks memo `CANCELLED_REVERSED`, restores catalog stock (`+qty`, `REVERSAL`),
     * and posts a compensating negative `REVERSAL` row in `ledger_entries`.
     */
    suspend fun reverseMemo(session: Session, memoId: String, note: String = ""): MemoEntity {
        val preCheckNow = clock.now()
        val preMemo = memoDao.byId(memoId) ?: throw LedgerException(LedgerError.MEMO_NOT_FOUND)
        if (preMemo.status == MemoStatus.CANCELLED_REVERSED) throw LedgerException(LedgerError.ALREADY_REVERSED)
        if (!RoleGuard.canReverse(session, preMemo, preCheckNow)) {
            // Persist tamper alert outside a rolled-back transaction (spec §7.3).
            db.syncAndBackupDao().insertAuditLog(
                AiAuditLogEntity(
                    id = Ids.uuid(),
                    shopId = preMemo.shopId,
                    actionId = preMemo.id,
                    source = AiSource.IN_APP,
                    keyLabel = "${session.displayName} (${session.role.name})",
                    actionType = "STAFF_TAMPER_BLOCKED",
                    beforeSnapshotJson = """{"memo_number":"${preMemo.memoNumber}","total":${preMemo.totalAmount}}""",
                    afterSnapshotJson = null,
                    outcome = "BLOCKED_EDIT_LOCK_${session.editLockMinutes}M",
                    executedAt = preCheckNow,
                ),
            )
            throw LedgerException(LedgerError.EDIT_LOCKED)
        }

        return db.withTransaction {
            val now = clock.now()
            val memo = memoDao.byId(memoId) ?: throw LedgerException(LedgerError.MEMO_NOT_FOUND)
            if (memo.status == MemoStatus.CANCELLED_REVERSED) throw LedgerException(LedgerError.ALREADY_REVERSED)
            if (!RoleGuard.canReverse(session, memo, now)) throw LedgerException(LedgerError.EDIT_LOCKED)

            memoDao.updateStatus(memo.id, MemoStatus.CANCELLED_REVERSED, now)

            stockLedger.recordReversalMovements(
                shopId = memo.shopId,
                memoId = memo.id,
                userId = session.userId,
                now = now,
            )

            moneyLedger.recordMemoReversal(
                shopId = memo.shopId,
                memoId = memo.id,
                partyId = memo.partyId,
                paidAmount = memo.paidAmount,
                dueAmount = memo.dueAmount,
                channel = memo.paymentChannel,
                note = note.ifBlank { memo.memoNumber },
                userId = session.userId,
                now = now,
            )

            memoDao.byId(memo.id)!!
        }
    }

    /** Party pays back (part of) their baki. */
    suspend fun collectDue(session: Session, partyId: String, amount: Long, channel: PaymentChannel, note: String = "") {
        db.withTransaction {
            val now = clock.now()
            moneyLedger.recordDueCollection(
                shopId = session.shopId,
                partyId = partyId,
                amount = amount,
                channel = channel,
                note = note,
                userId = session.userId,
                now = now,
            )
        }
    }

    suspend fun addExpense(session: Session, amount: Long, channel: PaymentChannel, note: String) {
        db.withTransaction {
            moneyLedger.recordExpense(
                shopId = session.shopId,
                amount = amount,
                channel = channel,
                note = note,
                userId = session.userId,
                now = clock.now(),
            )
        }
    }

    /** Manual stock change from the +/- stepper or restock dialog. */
    suspend fun adjustStock(session: Session, productId: String, delta: Double, reason: StockReason) {
        if (delta == 0.0) return
        db.withTransaction {
            stockLedger.recordAdjustment(
                shopId = session.shopId,
                productId = productId,
                userId = session.userId,
                deltaQty = delta,
                reason = reason,
                now = clock.now(),
            )
        }
    }

    private suspend fun resolveParty(session: Session, draft: MemoDraft, now: Long): PartyEntity? {
        draft.partyId?.let { id -> return partyDao.byId(id) ?: throw LedgerException(LedgerError.PARTY_REQUIRED) }
        val phone = Phones.normalize(draft.customerPhone)
        if (phone.isNotEmpty()) partyDao.findByPhone(session.shopId, phone)?.let { return it }
        val needsParty = draft.paymentMode != PaymentMode.FULL_CASH
        if (!needsParty && phone.isEmpty()) return null
        val name = draft.customerName.trim()
        if (name.isEmpty()) {
            if (needsParty) throw LedgerException(LedgerError.PARTY_REQUIRED)
            return null
        }
        val party = PartyEntity(
            id = Ids.uuid(),
            shopId = session.shopId,
            name = name,
            phone = phone,
            partyType = PartyType.WALK_IN,
            createdAt = now,
            updatedAt = now,
        )
        partyDao.insert(party)
        return party
    }
}

/**
 * Memo numbers: `SM-YYYYMMDD-<DEVICE>-NN` (short) / `CM-…` (courier).
 * Preview lets the Short Memo screen display the upcoming Memo ID immediately.
 */
@Singleton
class MemoNumberGenerator @Inject constructor(
    private val db: HisabDatabase,
    private val clock: Clock,
    private val deviceCode: DeviceCodeProvider,
) {
    private val dateFmt = DateTimeFormatter.ofPattern("yyyyMMdd")

    suspend fun previewNext(type: MemoType, at: Long = clock.now()): String = next(type, at)

    suspend fun next(type: MemoType, at: Long): String {
        val prefixType = if (type == MemoType.COURIER) "CM" else "SM"
        val date = Instant.ofEpochMilli(at).atZone(clock.zone()).format(dateFmt)
        val prefix = "$prefixType-$date-${deviceCode.code()}-"
        var seq = db.memoDao().countWithPrefix(prefix) + 1
        while (true) {
            val candidate = prefix + seq.toString().padStart(2, '0')
            if (!db.memoDao().numberExists(candidate)) return candidate
            seq++
        }
    }
}

fun interface DeviceCodeProvider {
    fun code(): String
}
