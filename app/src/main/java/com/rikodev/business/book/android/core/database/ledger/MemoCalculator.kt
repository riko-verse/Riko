package com.rikodev.business.book.android.core.database.ledger

import com.rikodev.business.book.android.core.common.Qty
import com.rikodev.business.book.android.core.database.entity.MemoType
import com.rikodev.business.book.android.core.database.entity.PaymentChannel
import com.rikodev.business.book.android.core.database.entity.PaymentMode

/** One memo line before saving. productId == null → Quick Custom Item. */
data class MemoLineDraft(
    val productId: String?,
    val name: String,
    val qty: Double,
    val unitSellPrice: Long,
    val unitBuyPrice: Long = 0,
) {
    val lineTotal: Long get() = Qty.lineTotal(qty, unitSellPrice)
}

data class MemoDraft(
    val lines: List<MemoLineDraft>,
    val paymentMode: PaymentMode,
    val discount: Long = 0,
    /** Only used for PARTIAL. */
    val paidInput: Long = 0,
    val partyId: String? = null,
    val customerName: String = "",
    val customerPhone: String = "",
    val channel: PaymentChannel = PaymentChannel.CASH,
    val memoType: MemoType = MemoType.SHORT_LOCAL,
)

data class MemoTotals(
    val subtotal: Long,
    val discount: Long,
    val total: Long,
    val paid: Long,
    val due: Long,
)

enum class LedgerError {
    EMPTY_ITEMS,
    INVALID_LINE,
    DISCOUNT_TOO_LARGE,
    PARTIAL_AMOUNT_INVALID,
    PARTY_REQUIRED,
    MEMO_NOT_FOUND,
    ALREADY_REVERSED,
    EDIT_LOCKED,
    AMOUNT_INVALID,
    PRODUCT_NOT_FOUND,
    NAME_REQUIRED,
}

class LedgerException(val error: LedgerError) : IllegalStateException(error.name)

/**
 * Pure memo math (spec §5.1). No I/O so it is fully unit-testable.
 *  FULL_CASH → paid = total, due = 0
 *  FULL_DUE  → paid = 0,     due = total
 *  PARTIAL   → paid = X,     due = total − X   (0 < X < total)
 */
object MemoCalculator {
    fun compute(draft: MemoDraft): MemoTotals {
        if (draft.lines.isEmpty()) throw LedgerException(LedgerError.EMPTY_ITEMS)
        draft.lines.forEach { line ->
            if (line.qty <= 0.0 || line.unitSellPrice < 0 || line.unitBuyPrice < 0 || line.name.isBlank()) {
                throw LedgerException(LedgerError.INVALID_LINE)
            }
        }
        val subtotal = draft.lines.sumOf { it.lineTotal }
        if (draft.discount < 0 || draft.discount > subtotal) throw LedgerException(LedgerError.DISCOUNT_TOO_LARGE)
        val total = subtotal - draft.discount
        val (paid, due) = when (draft.paymentMode) {
            PaymentMode.FULL_CASH -> total to 0L
            PaymentMode.FULL_DUE -> 0L to total
            PaymentMode.PARTIAL -> {
                if (draft.paidInput <= 0 || draft.paidInput >= total) {
                    throw LedgerException(LedgerError.PARTIAL_AMOUNT_INVALID)
                }
                draft.paidInput to (total - draft.paidInput)
            }
        }
        return MemoTotals(subtotal, draft.discount, total, paid, due)
    }

    /** Non-throwing preview for live UI totals. */
    fun preview(draft: MemoDraft): MemoTotals {
        val subtotal = draft.lines.filter { it.qty > 0 }.sumOf { it.lineTotal }
        val discount = draft.discount.coerceIn(0, subtotal)
        val total = subtotal - discount
        val paid = when (draft.paymentMode) {
            PaymentMode.FULL_CASH -> total
            PaymentMode.FULL_DUE -> 0
            PaymentMode.PARTIAL -> draft.paidInput.coerceIn(0, total)
        }
        return MemoTotals(subtotal, discount, total, paid, total - paid)
    }
}
