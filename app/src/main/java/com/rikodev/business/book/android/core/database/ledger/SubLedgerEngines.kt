package com.rikodev.business.book.android.core.database.ledger

import com.rikodev.business.book.android.core.common.Ids
import com.rikodev.business.book.android.core.database.HisabDatabase
import com.rikodev.business.book.android.core.database.entity.LedgerEntryEntity
import com.rikodev.business.book.android.core.database.entity.LedgerEntryType
import com.rikodev.business.book.android.core.database.entity.MemoItemEntity
import com.rikodev.business.book.android.core.database.entity.PaymentChannel
import com.rikodev.business.book.android.core.database.entity.StockMovementEntity
import com.rikodev.business.book.android.core.database.entity.StockReason
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Append-only Stock Ledger Engine (spec §7.2, §10 Phase 1 Task 2).
 * Never mutates or deletes `stock_movements`; `products.cached_stock_qty` is always
 * recomputed deterministically from `SUM(delta_qty)`.
 */
@Singleton
class StockLedgerEngine @Inject constructor(
    private val db: HisabDatabase,
) {
    private val stockDao get() = db.stockMovementDao()
    private val productDao get() = db.productDao()

    suspend fun recordMemoSaleMovements(
        shopId: String,
        memoId: String,
        userId: String,
        items: List<MemoItemEntity>,
        now: Long,
    ) {
        val movements = items
            .filter { it.productId != null }
            .map { item ->
                StockMovementEntity(
                    id = Ids.uuid(),
                    shopId = shopId,
                    productId = item.productId!!,
                    memoId = memoId,
                    deltaQty = -item.qty,
                    reason = StockReason.SALE,
                    createdByUserId = userId,
                    createdAt = now,
                    updatedAt = now,
                )
            }
        if (movements.isNotEmpty()) {
            stockDao.insertAll(movements)
            movements.map { it.productId }.distinct().forEach { productId ->
                productDao.recomputeStock(productId, now)
            }
        }
    }

    suspend fun recordReversalMovements(
        shopId: String,
        memoId: String,
        userId: String,
        now: Long,
    ) {
        val sold = stockDao.forMemo(memoId).filter { it.reason == StockReason.SALE }
        val compensations = sold.map { orig ->
            StockMovementEntity(
                id = Ids.uuid(),
                shopId = shopId,
                productId = orig.productId,
                memoId = memoId,
                deltaQty = -orig.deltaQty,
                reason = StockReason.REVERSAL,
                createdByUserId = userId,
                createdAt = now,
                updatedAt = now,
            )
        }
        if (compensations.isNotEmpty()) {
            stockDao.insertAll(compensations)
            compensations.map { it.productId }.distinct().forEach { productId ->
                productDao.recomputeStock(productId, now)
            }
        }
    }

    suspend fun recordAdjustment(
        shopId: String,
        productId: String,
        userId: String,
        deltaQty: Double,
        reason: StockReason,
        now: Long,
    ) {
        if (deltaQty == 0.0) return
        productDao.byId(productId) ?: throw LedgerException(LedgerError.PRODUCT_NOT_FOUND)
        stockDao.insert(
            StockMovementEntity(
                id = Ids.uuid(),
                shopId = shopId,
                productId = productId,
                deltaQty = deltaQty,
                reason = reason,
                createdByUserId = userId,
                createdAt = now,
                updatedAt = now,
            ),
        )
        productDao.recomputeStock(productId, now)
    }

    suspend fun recomputeProductCache(productId: String, now: Long) {
        productDao.recomputeStock(productId, now)
    }
}

/**
 * Append-only Money Ledger Engine (spec §7.2, §10 Phase 1 Task 2).
 * Never mutates or deletes `ledger_entries`; `parties.cached_due_amount` is always
 * recomputed deterministically from `SUM(due_delta)`.
 */
@Singleton
class MoneyLedgerEngine @Inject constructor(
    private val db: HisabDatabase,
) {
    private val ledgerDao get() = db.ledgerDao()
    private val partyDao get() = db.partyDao()

    suspend fun recordMemoSale(
        shopId: String,
        memoId: String,
        memoNumber: String,
        partyId: String?,
        paidAmount: Long,
        dueAmount: Long,
        channel: PaymentChannel,
        userId: String,
        now: Long,
    ) {
        ledgerDao.insert(
            LedgerEntryEntity(
                id = Ids.uuid(),
                shopId = shopId,
                partyId = partyId,
                memoId = memoId,
                entryType = LedgerEntryType.MEMO_SALE,
                amountDelta = paidAmount,
                dueDelta = dueAmount,
                paymentChannel = channel,
                note = memoNumber,
                createdByUserId = userId,
                createdAt = now,
                updatedAt = now,
            ),
        )
        if (partyId != null) {
            partyDao.recomputeDue(partyId, now)
        }
    }

    suspend fun recordMemoReversal(
        shopId: String,
        memoId: String,
        partyId: String?,
        paidAmount: Long,
        dueAmount: Long,
        channel: PaymentChannel,
        note: String,
        userId: String,
        now: Long,
    ) {
        ledgerDao.insert(
            LedgerEntryEntity(
                id = Ids.uuid(),
                shopId = shopId,
                partyId = partyId,
                memoId = memoId,
                entryType = LedgerEntryType.REVERSAL,
                amountDelta = -paidAmount,
                dueDelta = -dueAmount,
                paymentChannel = channel,
                note = note,
                createdByUserId = userId,
                createdAt = now,
                updatedAt = now,
            ),
        )
        if (partyId != null) {
            partyDao.recomputeDue(partyId, now)
        }
    }

    suspend fun recordDueCollection(
        shopId: String,
        partyId: String,
        amount: Long,
        channel: PaymentChannel,
        note: String,
        userId: String,
        now: Long,
    ) {
        if (amount <= 0) throw LedgerException(LedgerError.AMOUNT_INVALID)
        partyDao.byId(partyId) ?: throw LedgerException(LedgerError.PARTY_REQUIRED)
        ledgerDao.insert(
            LedgerEntryEntity(
                id = Ids.uuid(),
                shopId = shopId,
                partyId = partyId,
                entryType = LedgerEntryType.DUE_COLLECTION,
                amountDelta = amount,
                dueDelta = -amount,
                paymentChannel = channel,
                note = note.trim(),
                createdByUserId = userId,
                createdAt = now,
                updatedAt = now,
            ),
        )
        partyDao.recomputeDue(partyId, now)
    }

    suspend fun recordExpense(
        shopId: String,
        amount: Long,
        channel: PaymentChannel,
        note: String,
        userId: String,
        now: Long,
    ) {
        if (amount <= 0) throw LedgerException(LedgerError.AMOUNT_INVALID)
        ledgerDao.insert(
            LedgerEntryEntity(
                id = Ids.uuid(),
                shopId = shopId,
                entryType = LedgerEntryType.EXPENSE,
                amountDelta = -amount,
                dueDelta = 0,
                paymentChannel = channel,
                note = note.trim(),
                createdByUserId = userId,
                createdAt = now,
                updatedAt = now,
            ),
        )
    }

    suspend fun recomputePartyCache(partyId: String, now: Long) {
        partyDao.recomputeDue(partyId, now)
    }
}
