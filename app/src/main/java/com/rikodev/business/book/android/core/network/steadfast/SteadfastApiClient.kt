package com.rikodev.business.book.android.core.network.steadfast

import com.rikodev.business.book.android.core.common.Phones
import com.rikodev.business.book.android.core.security.SecretVault
import io.ktor.client.HttpClient
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.statement.HttpResponse
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.contentType
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import java.io.IOException
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.roundToInt
import kotlin.math.roundToLong

/**
 * Official Steadfast Packzy v1 API client (`https://portal.packzy.com/api/v1`, spec §6.1–6.3).
 * Also supports an explicitly flagged Sandbox Mock mode (`SecretVault.steadfastSandboxMode`)
 * when live merchant keys have not been entered yet (pre-flight decision A5).
 */
@Singleton
class SteadfastApiClient @Inject constructor(
    private val http: HttpClient,
    private val json: Json,
    private val vault: SecretVault,
) : CourierProvider {

    // MOCK: In-memory sandbox ledger used ONLY when vault.steadfastSandboxMode == true
    private val sandboxStore = ConcurrentHashMap<String, BookedConsignment>()

    override val isSandboxMock: Boolean
        get() = vault.steadfastSandboxMode || !vault.hasLiveSteadfastKeys()

    override suspend fun createOrder(payload: SteadfastCreateOrderPayload): BookedConsignment {
        SteadfastValidator.validate(payload)
        if (vault.steadfastSandboxMode) {
            // MOCK SANDBOX MODE
            return sandboxStore.getOrPut(payload.invoice) {
                val suffix = (payload.invoice.hashCode().toLong() and 0xFFFFFL).toString().padStart(6, '0')
                BookedConsignment(
                    invoice = payload.invoice,
                    consignmentId = "SF-MOCK-$suffix",
                    trackingCode = "TRK$suffix",
                    deliveryStatus = "in_review",
                )
            }
        }
        requireLiveCredentials()

        val resp = executeSafely {
            http.post("$BASE_URL/create_order") {
                applyHeaders()
                setBody(payload)
            }
        }
        val body = resp.bodyAsText()
        ensureHttpOk(resp.status.value, body)

        val root = parseObj(body)
        val logicalStatus = root["status"]?.jsonPrimitive?.intOrNull ?: resp.status.value
        if (logicalStatus != 200) {
            throw CourierApiError.RejectedByRemote(logicalStatus, root["message"]?.jsonPrimitive?.contentOrNull ?: body)
        }
        val cons = (root["consignment"] as? JsonObject) ?: root
        val cid = cons["consignment_id"]?.jsonPrimitive?.contentOrNull
            ?: throw CourierApiError.TransientNetworkOrServer("Missing consignment_id in 200 response")
        val trk = cons["tracking_code"]?.jsonPrimitive?.contentOrNull.orEmpty()
        val delStatus = cons["status"]?.jsonPrimitive?.contentOrNull ?: "in_review"
        return BookedConsignment(payload.invoice, cid, trk, delStatus)
    }

    override suspend fun createBulkOrders(payloads: List<SteadfastCreateOrderPayload>): List<BookedConsignment> {
        if (payloads.isEmpty()) return emptyList()
        payloads.forEach(SteadfastValidator::validate)

        if (vault.steadfastSandboxMode) {
            // MOCK SANDBOX MODE
            return payloads.map { createOrder(it) }
        }
        requireLiveCredentials()

        val results = mutableListOf<BookedConsignment>()
        // Spec §6.2: Up to 500 orders per batch
        for (batch in payloads.chunked(MAX_BULK_BATCH)) {
            val resp = executeSafely {
                http.post("$BASE_URL/create_order/bulk-order") {
                    applyHeaders()
                    setBody(SteadfastBulkRequest(batch))
                }
            }
            val body = resp.bodyAsText()
            ensureHttpOk(resp.status.value, body)
            val element = json.parseToJsonElement(body)
            val arr: JsonArray = when (element) {
                is JsonArray -> element
                is JsonObject -> element["data"]?.jsonArray ?: JsonArray(emptyList())
                else -> JsonArray(emptyList())
            }
            arr.forEach { item ->
                val obj = item.jsonObject
                val inv = obj["invoice"]?.jsonPrimitive?.contentOrNull ?: return@forEach
                val cid = obj["consignment_id"]?.jsonPrimitive?.contentOrNull ?: return@forEach
                val trk = obj["tracking_code"]?.jsonPrimitive?.contentOrNull.orEmpty()
                val st = obj["status"]?.jsonPrimitive?.contentOrNull ?: "in_review"
                results += BookedConsignment(inv, cid, trk, st)
            }
        }
        return results
    }

    override suspend fun checkFraudScore(phone: String): FraudScoreSummary {
        val clean = Phones.normalize(phone)
        if (!Phones.isValidBdMobile(clean)) {
            throw CourierApiError.ValidationFailed("Valid 11-digit BD phone required for fraud check")
        }
        if (vault.steadfastSandboxMode) {
            // MOCK SANDBOX MODE: deterministic repeatable score from phone digits
            val seed = clean.takeLast(2).toIntOrNull() ?: 88
            val total = 12 + (seed % 15)
            val cancelled = if (seed % 7 == 0) (total / 2) else (seed % 2)
            val delivered = (total - cancelled).coerceAtLeast(0)
            val pct = ((delivered.toDouble() / total.toDouble()) * 100.0).roundToInt()
            return FraudScoreSummary(pct, total, delivered, cancelled, isSandboxMock = true)
        }
        requireLiveCredentials()

        // Spec §6.2: Strictly /fraud_check/score/{phone} (legacy /fraud_check/{phone} is deprecated)
        val resp = executeSafely {
            http.get("$BASE_URL/fraud_check/score/$clean") {
                applyHeaders()
            }
        }
        val body = resp.bodyAsText()
        ensureHttpOk(resp.status.value, body)
        val root = parseObj(body)
        val total = (root["total_parcels"] ?: root["total"])?.jsonPrimitive?.intOrNull ?: 0
        val delivered = (root["total_delivered"] ?: root["delivered"])?.jsonPrimitive?.intOrNull ?: 0
        val cancelled = (root["total_cancelled"] ?: root["cancelled"])?.jsonPrimitive?.intOrNull ?: 0
        val explicitRatio = (root["success_ratio"] ?: root["score"])?.jsonPrimitive?.doubleOrNull
        val safePct = when {
            explicitRatio != null -> explicitRatio.roundToInt().coerceIn(0, 100)
            total > 0 -> ((delivered.toDouble() / total.toDouble()) * 100.0).roundToInt().coerceIn(0, 100)
            else -> 100
        }
        return FraudScoreSummary(safePct, total, delivered, cancelled, isSandboxMock = false)
    }

    override suspend fun statusByInvoice(invoice: String): InvoiceLookupResult {
        if (vault.steadfastSandboxMode) {
            val hit = sandboxStore[invoice] ?: return InvoiceLookupResult.NotFound
            return InvoiceLookupResult.Found(hit.consignmentId, hit.trackingCode, hit.deliveryStatus)
        }
        requireLiveCredentials()
        return lookupStatus("$BASE_URL/status_by_invoice/$invoice")
    }

    override suspend fun statusByCid(consignmentId: String): InvoiceLookupResult {
        if (vault.steadfastSandboxMode) {
            val hit = sandboxStore.values.firstOrNull { it.consignmentId == consignmentId }
                ?: return InvoiceLookupResult.NotFound
            return InvoiceLookupResult.Found(hit.consignmentId, hit.trackingCode, hit.deliveryStatus)
        }
        requireLiveCredentials()
        return lookupStatus("$BASE_URL/status_by_cid/$consignmentId")
    }

    override suspend fun getBalanceTaka(): Long {
        if (vault.steadfastSandboxMode) return 18_500L // MOCK SANDBOX BALANCE
        requireLiveCredentials()
        val resp = executeSafely {
            http.get("$BASE_URL/get_balance") { applyHeaders() }
        }
        val body = resp.bodyAsText()
        ensureHttpOk(resp.status.value, body)
        val root = parseObj(body)
        return root["current_balance"]?.jsonPrimitive?.doubleOrNull?.roundToLong()
            ?: root["current_balance"]?.jsonPrimitive?.longOrNull
            ?: 0L
    }

    override suspend fun requestPickup(note: String): String {
        if (vault.steadfastSandboxMode) return "SANDBOX: Pickup request queued"
        requireLiveCredentials()
        val resp = executeSafely {
            http.post("$BASE_URL/create_pickup_request") {
                applyHeaders()
                setBody(SteadfastPickupPayload(note))
            }
        }
        val body = resp.bodyAsText()
        ensureHttpOk(resp.status.value, body)
        return parseObj(body)["message"]?.jsonPrimitive?.contentOrNull ?: "Pickup requested"
    }

    private suspend fun lookupStatus(url: String): InvoiceLookupResult {
        val resp = try {
            http.get(url) { applyHeaders() }
        } catch (e: IOException) {
            return InvoiceLookupResult.TransientFailure(e.message ?: "IO error")
        } catch (e: Exception) {
            return InvoiceLookupResult.TransientFailure(e.message ?: "Network timeout")
        }
        val code = resp.status.value
        val body = resp.bodyAsText()
        if (code == 404) return InvoiceLookupResult.NotFound
        if (code >= 500 || code == 408 || code == 429) {
            return InvoiceLookupResult.TransientFailure("HTTP $code")
        }
        val root = runCatching { parseObj(body) }.getOrElse {
            return InvoiceLookupResult.TransientFailure("Malformed JSON")
        }
        val logicalStatus = root["status"]?.jsonPrimitive?.intOrNull ?: code
        if (logicalStatus == 404 || logicalStatus == 400) return InvoiceLookupResult.NotFound
        if (logicalStatus != 200) return InvoiceLookupResult.TransientFailure("Status $logicalStatus")

        val cons = (root["consignment"] as? JsonObject) ?: root
        val delStatus = (root["delivery_status"] ?: cons["delivery_status"] ?: cons["status"])
            ?.jsonPrimitive?.contentOrNull ?: "in_review"
        val cid = cons["consignment_id"]?.jsonPrimitive?.contentOrNull
        val trk = cons["tracking_code"]?.jsonPrimitive?.contentOrNull
        return InvoiceLookupResult.Found(cid, trk, delStatus)
    }

    private fun requireLiveCredentials() {
        if (!vault.hasLiveSteadfastKeys()) throw CourierApiError.MissingCredentials()
    }

    private fun io.ktor.client.request.HttpRequestBuilder.applyHeaders() {
        header("Api-Key", vault.steadfastApiKey)
        header("Secret-Key", vault.steadfastSecretKey)
        contentType(ContentType.Application.Json)
    }

    private suspend inline fun executeSafely(block: () -> HttpResponse): HttpResponse = try {
        block()
    } catch (e: CourierApiError) {
        throw e
    } catch (e: Exception) {
        throw CourierApiError.TransientNetworkOrServer(e.message ?: "Network timeout")
    }

    private fun ensureHttpOk(httpCode: Int, body: String) {
        if (httpCode >= 500 || httpCode == 408 || httpCode == 429) {
            throw CourierApiError.TransientNetworkOrServer("HTTP $httpCode")
        }
        if (httpCode >= 400) {
            throw CourierApiError.RejectedByRemote(httpCode, body.take(180))
        }
    }

    private fun parseObj(body: String): JsonObject = json.parseToJsonElement(body).jsonObject

    companion object {
        const val BASE_URL = "https://portal.packzy.com/api/v1"
        const val MAX_BULK_BATCH = 500
    }
}
