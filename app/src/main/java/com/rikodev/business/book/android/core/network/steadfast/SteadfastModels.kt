package com.rikodev.business.book.android.core.network.steadfast

import com.rikodev.business.book.android.core.common.Phones
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
data class SteadfastCreateOrderPayload(
    val invoice: String,
    @SerialName("recipient_name") val recipientName: String,
    @SerialName("recipient_phone") val recipientPhone: String,
    @SerialName("recipient_address") val recipientAddress: String,
    @SerialName("cod_amount") val codAmount: Long,
    @SerialName("item_description") val itemDescription: String = "",
    val note: String = "",
)

@Serializable
data class SteadfastBulkRequest(
    val data: List<SteadfastCreateOrderPayload>,
)

@Serializable
data class SteadfastPickupPayload(
    val note: String = "",
)

@Serializable
data class FraudScoreSummary(
    val safePercent: Int,
    val totalParcels: Int,
    val delivered: Int,
    val cancelled: Int,
    val isSandboxMock: Boolean = false,
)

data class BookedConsignment(
    val invoice: String,
    val consignmentId: String,
    val trackingCode: String,
    val deliveryStatus: String,
)

sealed class InvoiceLookupResult {
    data class Found(
        val consignmentId: String?,
        val trackingCode: String?,
        val deliveryStatus: String,
    ) : InvoiceLookupResult()

    data object NotFound : InvoiceLookupResult()
    data class TransientFailure(val message: String) : InvoiceLookupResult()
}

sealed class CourierApiError(message: String) : Exception(message) {
    class MissingCredentials : CourierApiError("Steadfast API credentials not configured")
    class ValidationFailed(val reason: String) : CourierApiError(reason)
    class TransientNetworkOrServer(message: String) : CourierApiError(message)
    class RejectedByRemote(val code: Int, message: String) : CourierApiError("HTTP $code: $message")
}

/** Pre-flight validation rules (spec §6.3). */
object SteadfastValidator {
    private val INVOICE_REGEX = Regex("^[A-Za-z0-9_-]+$")

    fun validate(payload: SteadfastCreateOrderPayload) {
        if (payload.invoice.isBlank() || !INVOICE_REGEX.matches(payload.invoice)) {
            throw CourierApiError.ValidationFailed("Invalid invoice code: ${payload.invoice}")
        }
        if (!Phones.isValidBdMobile(payload.recipientPhone)) {
            throw CourierApiError.ValidationFailed("Recipient phone must be 11 digits (01XXXXXXXXX)")
        }
        if (payload.recipientName.isBlank() || payload.recipientName.length > 100) {
            throw CourierApiError.ValidationFailed("Recipient name must be 1..100 chars")
        }
        if (payload.recipientAddress.isBlank() || payload.recipientAddress.length > 250) {
            throw CourierApiError.ValidationFailed("Recipient address must be 1..250 chars")
        }
        if (payload.codAmount < 0L) {
            throw CourierApiError.ValidationFailed("COD amount must be >= 0")
        }
    }
}

/** Pluggable courier abstraction (spec §1.3 — v1 ships Steadfast, Pathao/RedX plug in later). */
interface CourierProvider {
    val isSandboxMock: Boolean
    suspend fun createOrder(payload: SteadfastCreateOrderPayload): BookedConsignment
    suspend fun createBulkOrders(payloads: List<SteadfastCreateOrderPayload>): List<BookedConsignment>
    suspend fun checkFraudScore(phone: String): FraudScoreSummary
    suspend fun statusByInvoice(invoice: String): InvoiceLookupResult
    suspend fun statusByCid(consignmentId: String): InvoiceLookupResult
    suspend fun getBalanceTaka(): Long
    suspend fun requestPickup(note: String): String
}
