package com.rikodev.business.book.android.core.hardware

import android.content.Intent
import com.rikodev.business.book.android.core.common.Money
import com.rikodev.business.book.android.core.database.HisabDatabase
import com.rikodev.business.book.android.core.database.dao.MemoWithItems
import com.rikodev.business.book.android.core.database.entity.CourierOrderEntity
import com.rikodev.business.book.android.core.hardware.pdf.ReceiptPdfGenerator
import com.rikodev.business.book.android.core.hardware.printer.ReceiptDocument
import com.rikodev.business.book.android.core.hardware.printer.ReceiptLineItem
import com.rikodev.business.book.android.core.hardware.printer.ThermalPrinterDriver
import com.rikodev.business.book.android.core.hardware.sms.SmsDispatchOutcome
import com.rikodev.business.book.android.core.hardware.sms.SmsDispatcher
import com.rikodev.business.book.android.core.subscription.EntitlementManager
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Shared receipt & packing-slip facade for Bluetooth ESC/POS printing, PDF sharing, and SMS receipts.
 */
@Singleton
class ReceiptActionHelper @Inject constructor(
    private val db: HisabDatabase,
    private val entitlements: EntitlementManager,
    private val printer: ThermalPrinterDriver,
    private val pdfGenerator: ReceiptPdfGenerator,
    private val smsDispatcher: SmsDispatcher,
) {
    suspend fun buildMemoDocument(detail: MemoWithItems): ReceiptDocument {
        val memo = detail.memo
        val shop = db.shopDao().firstShop()
        val ent = entitlements.currentEntitlements(memo.shopId)
        return ReceiptDocument(
            shopName = shop?.name.orEmpty(),
            shopPhone = shop?.phone.orEmpty(),
            shopAddress = shop?.address.orEmpty(),
            documentNumber = memo.memoNumber,
            createdAtMs = memo.createdAt,
            customerName = memo.customerNameSnapshot,
            customerPhone = memo.customerPhoneSnapshot,
            items = detail.items.map { item ->
                ReceiptLineItem(
                    name = item.itemNameSnapshot,
                    qty = item.qty,
                    unitPricePoisha = item.unitSellPrice,
                    lineTotalPoisha = item.lineTotal,
                )
            },
            subtotalPoisha = memo.subtotal,
            discountPoisha = memo.discount,
            totalPoisha = memo.totalAmount,
            paidPoisha = memo.paidAmount,
            dueOrCodPoisha = memo.dueAmount,
            isCourierSlip = false,
            consignmentOrQrPayload = memo.memoNumber,
            showFreeWatermark = !ent.brandedPrintWithoutWatermark,
        )
    }

    suspend fun buildCourierSlipDocument(order: CourierOrderEntity): ReceiptDocument {
        val shop = db.shopDao().firstShop()
        val ent = entitlements.currentEntitlements(order.shopId)
        val total = order.codAmount + order.advanceAmount
        val qr = order.consignmentId?.takeIf { it.isNotBlank() }
            ?: order.trackingCode?.takeIf { it.isNotBlank() }
            ?: order.invoiceCode
        return ReceiptDocument(
            shopName = shop?.name.orEmpty(),
            shopPhone = shop?.phone.orEmpty(),
            shopAddress = shop?.address.orEmpty(),
            documentNumber = order.invoiceCode,
            createdAtMs = order.createdAt,
            customerName = order.recipientName,
            customerPhone = order.recipientPhone,
            customerAddress = order.recipientAddress,
            items = listOf(
                ReceiptLineItem(
                    name = order.deliveryStatus?.takeIf { it.isNotBlank() && it != "in_review" } ?: "Courier Parcel",
                    qty = 1.0,
                    unitPricePoisha = total,
                    lineTotalPoisha = total,
                ),
            ),
            subtotalPoisha = total,
            discountPoisha = 0,
            totalPoisha = total,
            paidPoisha = order.advanceAmount,
            dueOrCodPoisha = order.codAmount,
            isCourierSlip = true,
            consignmentOrQrPayload = qr,
            showFreeWatermark = !ent.brandedPrintWithoutWatermark,
        )
    }

    suspend fun printMemo(detail: MemoWithItems): Result<Unit> =
        printer.printReceipt(buildMemoDocument(detail))

    suspend fun shareMemoPdfIntent(detail: MemoWithItems): Intent =
        pdfGenerator.buildSharePdfIntent(buildMemoDocument(detail))

    suspend fun printCourierSlip(order: CourierOrderEntity): Result<Unit> =
        printer.printReceipt(buildCourierSlipDocument(order))

    suspend fun shareCourierPdfIntent(order: CourierOrderEntity): Intent =
        pdfGenerator.buildSharePdfIntent(buildCourierSlipDocument(order))

    suspend fun sendMemoReceiptSms(detail: MemoWithItems): SmsDispatchOutcome {
        val m = detail.memo
        val shopName = db.shopDao().firstShop()?.name ?: "Hisab Book"
        val duePart = if (m.dueAmount > 0) ", বাকি ${Money.format(m.dueAmount)}" else ""
        val body = "$shopName: মেমো #${m.memoNumber}, মোট ${Money.format(m.totalAmount)}, জমা ${Money.format(m.paidAmount)}$duePart। ধন্যবাদ।"
        return smsDispatcher.dispatch(
            shopId = m.shopId,
            rawPhone = m.customerPhoneSnapshot,
            messageBody = body,
            smsType = SmsDispatcher.TYPE_MEMO_RECEIPT,
            isAutomatedCutoffWarning = false,
        )
    }
}
