package com.rikodev.business.book.android.core.database.ledger

import com.rikodev.business.book.android.core.common.Money
import com.rikodev.business.book.android.core.common.Phones
import com.rikodev.business.book.android.core.database.entity.PaymentMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class MoneyAndCalculatorTest {

    @Test
    fun `money parses bengali digits and formats with indian lakh grouping`() {
        assertEquals(125_050L, Money.parse("১২৫০.৫০"))
        assertEquals(12_500_000L, Money.parse("1,25,000"))
        assertEquals("৳ 1,25,000", Money.format(12_500_000L))
        assertEquals("৳ 48,500.50", Money.format(4_850_050L))
        assertEquals("-৳ 300", Money.format(-30_000L))
        assertNull(Money.parse("abc"))
    }

    @Test
    fun `phone normalization handles country code spaces dashes and bengali numerals`() {
        assertEquals("01711223344", Phones.normalize("+880 1711-223344"))
        assertEquals("01911223344", Phones.normalize("০১৯১১-২২৩৩৪৪"))
        assertTrue(Phones.isValidBdMobile("01711223344"))
    }

    @Test
    fun `memo calculator computes cash due and partial accurately`() {
        val lines = listOf(
            MemoLineDraft(productId = "p1", name = "Chandelier", qty = 2.0, unitSellPrice = 620_000L, unitBuyPrice = 400_000L),
            MemoLineDraft(productId = null, name = "Fitting Charge", qty = 1.0, unitSellPrice = 50_000L),
        )
        // Subtotal = 12,400 + 500 = 12,900 ৳ (1,290,000 poisha), discount = 400 ৳ -> total = 12,500 ৳
        val cash = MemoCalculator.compute(
            MemoDraft(lines = lines, paymentMode = PaymentMode.FULL_CASH, discount = 40_000L),
        )
        assertEquals(1_290_000L, cash.subtotal)
        assertEquals(1_250_000L, cash.total)
        assertEquals(1_250_000L, cash.paid)
        assertEquals(0L, cash.due)

        val due = MemoCalculator.compute(
            MemoDraft(lines = lines, paymentMode = PaymentMode.FULL_DUE, discount = 40_000L),
        )
        assertEquals(0L, due.paid)
        assertEquals(1_250_000L, due.due)

        val partial = MemoCalculator.compute(
            MemoDraft(lines = lines, paymentMode = PaymentMode.PARTIAL, discount = 40_000L, paidInput = 500_000L),
        )
        assertEquals(500_000L, partial.paid)
        assertEquals(750_000L, partial.due)
    }

    @Test
    fun `memo calculator rejects invalid partial and excessive discount`() {
        val line = listOf(MemoLineDraft("p1", "Bulb", 1.0, 10_000L))
        assertLedgerError(LedgerError.EMPTY_ITEMS) {
            MemoCalculator.compute(MemoDraft(emptyList(), PaymentMode.FULL_CASH))
        }
        assertLedgerError(LedgerError.DISCOUNT_TOO_LARGE) {
            MemoCalculator.compute(MemoDraft(line, PaymentMode.FULL_CASH, discount = 20_000L))
        }
        assertLedgerError(LedgerError.PARTIAL_AMOUNT_INVALID) {
            MemoCalculator.compute(MemoDraft(line, PaymentMode.PARTIAL, paidInput = 10_000L))
        }
    }

    private fun assertLedgerError(expected: LedgerError, block: () -> Unit) {
        try {
            block()
            fail("Expected LedgerException($expected)")
        } catch (e: LedgerException) {
            assertEquals(expected, e.error)
        }
    }
}
