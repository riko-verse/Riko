package com.rikodev.business.book.android.core.network.steadfast

import androidx.room.withTransaction
import com.rikodev.business.book.android.core.common.Clock
import com.rikodev.business.book.android.core.common.Ids
import com.rikodev.business.book.android.core.common.Money
import com.rikodev.business.book.android.core.common.Phones
import com.rikodev.business.book.android.core.database.HisabDatabase
import com.rikodev.business.book.android.core.database.entity.AdvanceStatus
import com.rikodev.business.book.android.core.database.entity.BookingStatus
import com.rikodev.business.book.android.core.database.entity.CourierOrderEntity
import com.rikodev.business.book.android.core.database.entity.MemoType
import com.rikodev.business.book.android.core.database.entity.PaymentMode
import com.rikodev.business.book.android.core.database.entity.SyncStatus
import com.rikodev.business.book.android.core.database.ledger.LedgerEngine
import com.rikodev.business.book.android.core.database.ledger.MemoDraft
import com.rikodev.business.book.android.core.database.ledger.MemoLineDraft
import com.rikodev.business.book.android.core.database.ledger.MemoNumberGenerator
import com.rikodev.business.book.android.core.security.Session
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.roundToLong

data class NewCourierOrderInput(
    val recipientName: String,
    val recipientPhone: String,
    val recipientAddress: String,
    val itemDescription: String,
    val codAmountPoisha: Long,
    val advanceAmountPoisha: Long = 0,
    val advancePaidNow: Boolean = false,
    val note: String = "",
)

/**
 * Enforces the Mandatory Zero-Duplicate Booking State Machine & 60s Status Cache Guard (spec §6.4).
 *
 * State transitions:
 *   DRAFT / READY -> BOOKING_IN_FLIGHT (persisted to Room BEFORE HTTP call)
 *      ├── HTTP 200 -> Save consignment_id & tracking_code -> BOOKED
 *      └── Timeout / 5xx -> Mark VERIFY_REQUIRED
 *            └── Retry MUST call GET /status_by_invoice/{invoice_code} FIRST:
 *                  ├── Found -> Save CID -> BOOKED (Duplicate prevented!)
 *                  ├── NotFound (404) -> Safe to call POST /create_order
 *                  └── TransientFailure -> Remain VERIFY_REQUIRED (Never blind-POST!)
 */
@Singleton
class SteadfastBookingCoordinator @Inject constructor(
    private val db: HisabDatabase,
    private val provider: CourierProvider,
    private val ledgerEngine: LedgerEngine,
    private val memoNumbers: MemoNumberGenerator,
    private val clock: Clock,
    private val json: Json,
) {
    private val courierDao get() = db.courierOrderDao()
    private val partyDao get() = db.partyDao()
    private val bookingMutex = Mutex()

    /**
     * Creates a Courier Order + linked Memo atomically.
     * VIP Trust Guard (spec §5.2): if the phone belongs to a `DECORATION_VIP` or `WHOLESALE` party,
     * `advance_status` defaults automatically to `WAIVED_VIP` and `booking_status` to `READY`.
     */
    suspend fun createCourierOrder(session: Session, input: NewCourierOrderInput): CourierOrderEntity {
        val cleanPhone = Phones.normalize(input.recipientPhone)
        val totalPoisha = input.codAmountPoisha + input.advanceAmountPoisha
        return db.withTransaction {
            val now = clock.now()
            val matchedParty = if (cleanPhone.isNotEmpty()) {
                partyDao.findByPhone(session.shopId, cleanPhone)
            } else null

            val isVip = matchedParty?.partyType?.isTrusted == true
            val advStatus = when {
                isVip -> AdvanceStatus.WAIVED_VIP
                input.advanceAmountPoisha <= 0L || input.advancePaidNow -> AdvanceStatus.PAID
                else -> AdvanceStatus.PENDING
            }
            val initialBookingStatus = if (advStatus == AdvanceStatus.PENDING) BookingStatus.DRAFT else BookingStatus.READY

            // Record linked Courier Memo in ledger so sales/receivable stay unified
            val paymentMode = when {
                totalPoisha <= 0L -> PaymentMode.FULL_CASH
                input.advancePaidNow && input.advanceAmountPoisha > 0L && input.codAmountPoisha > 0L -> PaymentMode.PARTIAL
                input.codAmountPoisha == 0L -> PaymentMode.FULL_CASH
                else -> PaymentMode.FULL_DUE
            }
            val memo = if (totalPoisha > 0L) {
                ledgerEngine.createMemo(
                    session,
                    MemoDraft(
                        lines = listOf(
                            MemoLineDraft(
                                productId = null,
                                name = input.itemDescription.ifBlank { "Courier Parcel" },
                                qty = 1.0,
                                unitSellPrice = totalPoisha,
                            ),
                        ),
                        paymentMode = paymentMode,
                        paidInput = if (paymentMode == PaymentMode.PARTIAL) input.advanceAmountPoisha else 0L,
                        partyId = matchedParty?.id,
                        customerName = input.recipientName,
                        customerPhone = cleanPhone,
                        memoType = MemoType.COURIER,
                    ),
                )
            } else null

            val invoiceCode = memo?.memoNumber ?: memoNumbers.next(MemoType.COURIER, now)
            val entity = CourierOrderEntity(
                id = Ids.uuid(),
                shopId = session.shopId,
                memoId = memo?.id,
                invoiceCode = invoiceCode,
                recipientName = input.recipientName.trim(),
                recipientPhone = cleanPhone,
                recipientAddress = input.recipientAddress.trim(),
                codAmount = input.codAmountPoisha,
                advanceAmount = input.advanceAmountPoisha,
                advanceStatus = advStatus,
                bookingStatus = initialBookingStatus,
                deliveryStatus = input.itemDescription.trim().takeIf { it.isNotEmpty() },
                createdAt = now,
                updatedAt = now,
            )
            courierDao.insert(entity)
            entity
        }
    }

    suspend fun markAdvancePaid(orderId: String): CourierOrderEntity? {
        val cur = courierDao.byId(orderId) ?: return null
        if (cur.advanceStatus == AdvanceStatus.PAID) return cur
        val nextBooking = if (cur.bookingStatus == BookingStatus.DRAFT) BookingStatus.READY else cur.bookingStatus
        val updated = cur.copy(
            advanceStatus = AdvanceStatus.PAID,
            bookingStatus = nextBooking,
            updatedAt = clock.now(),
            version = cur.version + 1,
            syncStatus = SyncStatus.PENDING_PUSH,
        )
        courierDao.update(updated)
        return updated
    }

    suspend fun fetchAndCacheFraudScore(orderId: String): FraudScoreSummary {
        val cur = courierDao.byId(orderId) ?: throw IllegalArgumentException("Order not found")
        val summary = provider.checkFraudScore(cur.recipientPhone)
        val encoded = json.encodeToString(summary)
        courierDao.update(
            cur.copy(
                fraudScoreSnapshot = encoded,
                updatedAt = clock.now(),
                version = cur.version + 1,
                syncStatus = SyncStatus.PENDING_PUSH,
            ),
        )
        return summary
    }

    /**
     * Dispatches a single order through the Zero-Duplicate Booking State Machine.
     */
    suspend fun dispatchOrder(orderId: String, itemDescription: String = "", note: String = ""): CourierOrderEntity =
        bookingMutex.withLock {
            val current = courierDao.byId(orderId) ?: throw IllegalArgumentException("Courier order not found")
            if (current.bookingStatus == BookingStatus.BOOKED) return@withLock current

            // Step 1: If previous attempt timed out (VERIFY_REQUIRED or crashed during BOOKING_IN_FLIGHT),
            // MUST check GET /status_by_invoice/{invoice_code} BEFORE calling POST /create_order!
            if (current.bookingStatus == BookingStatus.VERIFY_REQUIRED ||
                current.bookingStatus == BookingStatus.BOOKING_IN_FLIGHT
            ) {
                when (val lookup = provider.statusByInvoice(current.invoiceCode)) {
                    is InvoiceLookupResult.Found -> {
                        val now = clock.now()
                        val recovered = current.copy(
                            bookingStatus = BookingStatus.BOOKED,
                            consignmentId = lookup.consignmentId ?: current.consignmentId,
                            trackingCode = lookup.trackingCode ?: current.trackingCode,
                            deliveryStatus = lookup.deliveryStatus,
                            lastStatusSyncAt = now,
                            updatedAt = now,
                            version = current.version + 1,
                            syncStatus = SyncStatus.PENDING_PUSH,
                        )
                        courierDao.update(recovered)
                        return@withLock recovered
                    }
                    is InvoiceLookupResult.TransientFailure -> {
                        // Still unsure if remote received it — refuse blind POST!
                        throw CourierApiError.TransientNetworkOrServer(
                            "Verification still unreachable (${lookup.message}); duplicate prevented.",
                        )
                    }
                    InvoiceLookupResult.NotFound -> {
                        // Confirmed 404 on Steadfast -> safe to proceed to POST /create_order
                    }
                }
            }

            // Step 2: Validate payload BEFORE locking BOOKING_IN_FLIGHT
            val codTaka = Money.toTaka(current.codAmount).roundToLong()
            val payload = SteadfastCreateOrderPayload(
                invoice = current.invoiceCode,
                recipientName = current.recipientName,
                recipientPhone = current.recipientPhone,
                recipientAddress = current.recipientAddress,
                codAmount = codTaka,
                itemDescription = itemDescription,
                note = note,
            )
            SteadfastValidator.validate(payload)

            // Step 3: Persist BOOKING_IN_FLIGHT lock in Room
            val lockTime = clock.now()
            val inFlight = current.copy(
                bookingStatus = BookingStatus.BOOKING_IN_FLIGHT,
                updatedAt = lockTime,
                version = current.version + 1,
                syncStatus = SyncStatus.PENDING_PUSH,
            )
            courierDao.update(inFlight)

            // Step 4: Execute POST /create_order
            try {
                val booked = provider.createOrder(payload)
                val doneTime = clock.now()
                val saved = inFlight.copy(
                    bookingStatus = BookingStatus.BOOKED,
                    consignmentId = booked.consignmentId,
                    trackingCode = booked.trackingCode,
                    deliveryStatus = booked.deliveryStatus,
                    lastStatusSyncAt = doneTime,
                    updatedAt = doneTime,
                    version = inFlight.version + 1,
                    syncStatus = SyncStatus.PENDING_PUSH,
                )
                courierDao.update(saved)
                saved
            } catch (e: CourierApiError.TransientNetworkOrServer) {
                // Network timeout / 5xx -> transition to VERIFY_REQUIRED!
                val errTime = clock.now()
                courierDao.update(
                    inFlight.copy(
                        bookingStatus = BookingStatus.VERIFY_REQUIRED,
                        updatedAt = errTime,
                        version = inFlight.version + 1,
                        syncStatus = SyncStatus.PENDING_PUSH,
                    ),
                )
                throw e
            } catch (e: Exception) {
                // Definitive 4xx rejection -> revert to READY so user can edit & retry cleanly
                val errTime = clock.now()
                courierDao.update(
                    inFlight.copy(
                        bookingStatus = BookingStatus.READY,
                        updatedAt = errTime,
                        version = inFlight.version + 1,
                        syncStatus = SyncStatus.PENDING_PUSH,
                    ),
                )
                throw e
            }
        }

    /**
     * Bulk dispatch up to 500 READY orders. Orders in VERIFY_REQUIRED are routed individually
     * through `dispatchOrder` first so invoice verification is never bypassed!
     */
    suspend fun dispatchBulk(orderIds: List<String>): Int {
        var bookedCount = 0
        val freshReady = mutableListOf<CourierOrderEntity>()
        for (id in orderIds.distinct()) {
            val ord = courierDao.byId(id) ?: continue
            when (ord.bookingStatus) {
                BookingStatus.BOOKED -> Unit
                BookingStatus.VERIFY_REQUIRED, BookingStatus.BOOKING_IN_FLIGHT -> {
                    runCatching { dispatchOrder(ord.id) }.onSuccess { bookedCount++ }
                }
                else -> freshReady += ord
            }
        }
        if (freshReady.isEmpty()) return bookedCount

        val payloads = freshReady.mapNotNull { ord ->
            val p = SteadfastCreateOrderPayload(
                invoice = ord.invoiceCode,
                recipientName = ord.recipientName,
                recipientPhone = ord.recipientPhone,
                recipientAddress = ord.recipientAddress,
                codAmount = Money.toTaka(ord.codAmount).roundToLong(),
            )
            runCatching { SteadfastValidator.validate(p); ord to p }.getOrNull()
        }
        if (payloads.isEmpty()) return bookedCount

        val lockNow = clock.now()
        payloads.forEach { (ord, _) ->
            courierDao.update(ord.copy(bookingStatus = BookingStatus.BOOKING_IN_FLIGHT, updatedAt = lockNow))
        }

        try {
            val results = provider.createBulkOrders(payloads.map { it.second })
            val byInv = results.associateBy { it.invoice }
            val doneNow = clock.now()
            payloads.forEach { (ord, _) ->
                val hit = byInv[ord.invoiceCode]
                if (hit != null) {
                    courierDao.update(
                        ord.copy(
                            bookingStatus = BookingStatus.BOOKED,
                            consignmentId = hit.consignmentId,
                            trackingCode = hit.trackingCode,
                            deliveryStatus = hit.deliveryStatus,
                            lastStatusSyncAt = doneNow,
                            updatedAt = doneNow,
                            version = ord.version + 1,
                            syncStatus = SyncStatus.PENDING_PUSH,
                        ),
                    )
                    bookedCount++
                } else {
                    courierDao.update(ord.copy(bookingStatus = BookingStatus.VERIFY_REQUIRED, updatedAt = doneNow))
                }
            }
        } catch (e: CourierApiError.TransientNetworkOrServer) {
            val errNow = clock.now()
            payloads.forEach { (ord, _) ->
                courierDao.update(ord.copy(bookingStatus = BookingStatus.VERIFY_REQUIRED, updatedAt = errNow))
            }
            throw e
        }
        return bookedCount
    }

    /**
     * Refreshes delivery status with the mandatory 60-second cooldown per consignment (spec §6.4).
     * Returns true if a remote call was made, false if served from the 60s cache window.
     */
    suspend fun refreshDeliveryStatus(orderId: String): Boolean {
        val cur = courierDao.byId(orderId) ?: return false
        val now = clock.now()
        val last = cur.lastStatusSyncAt
        if (last != null && (now - last) < STATUS_CACHE_COOLDOWN_MS) {
            return false
        }
        val lookup = if (!cur.consignmentId.isNullOrBlank()) {
            provider.statusByCid(cur.consignmentId)
        } else {
            provider.statusByInvoice(cur.invoiceCode)
        }
        if (lookup is InvoiceLookupResult.Found) {
            courierDao.update(
                cur.copy(
                    consignmentId = lookup.consignmentId ?: cur.consignmentId,
                    trackingCode = lookup.trackingCode ?: cur.trackingCode,
                    deliveryStatus = lookup.deliveryStatus,
                    bookingStatus = if (lookup.consignmentId != null) BookingStatus.BOOKED else cur.bookingStatus,
                    lastStatusSyncAt = now,
                    updatedAt = now,
                    version = cur.version + 1,
                    syncStatus = SyncStatus.PENDING_PUSH,
                ),
            )
            return true
        }
        return false
    }

    companion object {
        const val STATUS_CACHE_COOLDOWN_MS = 60_000L
    }
}
