package com.rikodev.business.book.android.core.network.steadfast

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.rikodev.business.book.android.core.common.Clock
import com.rikodev.business.book.android.core.database.CatalogRepository
import com.rikodev.business.book.android.core.database.HisabDatabase
import com.rikodev.business.book.android.core.database.PartyInput
import com.rikodev.business.book.android.core.database.entity.AdvanceStatus
import com.rikodev.business.book.android.core.database.entity.BookingStatus
import com.rikodev.business.book.android.core.database.entity.MemberRole
import com.rikodev.business.book.android.core.database.entity.PartyType
import com.rikodev.business.book.android.core.database.ledger.DeviceCodeProvider
import com.rikodev.business.book.android.core.database.ledger.LedgerEngine
import com.rikodev.business.book.android.core.database.ledger.MemoNumberGenerator
import com.rikodev.business.book.android.core.database.ledger.MoneyLedgerEngine
import com.rikodev.business.book.android.core.database.ledger.StockLedgerEngine
import com.rikodev.business.book.android.core.security.SecretVault
import com.rikodev.business.book.android.core.security.Session
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import io.ktor.serialization.kotlinx.json.json
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.IOException
import java.time.ZoneId

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class SteadfastZeroDuplicateTest {

    private class FakeClock(var nowMs: Long) : Clock {
        override fun now(): Long = nowMs
        override fun zone(): ZoneId = ZoneId.of("Asia/Dhaka")
    }

    private lateinit var db: HisabDatabase
    private lateinit var vault: SecretVault
    private lateinit var clock: FakeClock
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    private val ownerSession = Session(
        shopId = "shop-sf",
        userId = "owner-1",
        displayName = "Owner",
        role = MemberRole.OWNER,
        canViewProfit = true,
        editLockMinutes = 15,
    )

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        db = Room.inMemoryDatabaseBuilder(context, HisabDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        vault = SecretVault(context).apply {
            steadfastSandboxMode = false
            steadfastApiKey = "test-api-key"
            steadfastSecretKey = "test-secret-key"
        }
        clock = FakeClock(1_796_800_000_000L)
    }

    @After
    fun tearDown() {
        db.close()
    }

    @Test
    fun `timeout on create_order marks VERIFY_REQUIRED and retry recovers via status_by_invoice with zero duplicate POST`() = runBlocking {
        var createOrderCalls = 0
        var statusByInvoiceCalls = 0
        var statusByCidCalls = 0

        val mockEngine = MockEngine { request ->
            val path = request.url.encodedPath
            when {
                path.endsWith("/create_order") -> {
                    createOrderCalls++
                    // Simulate client read timeout AFTER server already saved the consignment!
                    throw IOException("Simulated socket read timeout")
                }
                path.contains("/status_by_invoice/") -> {
                    statusByInvoiceCalls++
                    respond(
                        content = """{"status":200,"delivery_status":"in_review","consignment":{"consignment_id":1424107,"tracking_code":"15BAEB8A","status":"in_review"}}""",
                        status = HttpStatusCode.OK,
                        headers = headersOf(HttpHeaders.ContentType, "application/json"),
                    )
                }
                path.contains("/status_by_cid/") -> {
                    statusByCidCalls++
                    respond(
                        content = """{"status":200,"delivery_status":"delivered","consignment_id":1424107,"tracking_code":"15BAEB8A"}""",
                        status = HttpStatusCode.OK,
                        headers = headersOf(HttpHeaders.ContentType, "application/json"),
                    )
                }
                else -> error("Unexpected path: $path")
            }
        }

        val coordinator = buildCoordinator(mockEngine)
        val order = coordinator.createCourierOrder(
            ownerSession,
            NewCourierOrderInput(
                recipientName = "Md. Tanvir Hossain",
                recipientPhone = "01911223344",
                recipientAddress = "House 24, Road 2, Thakurgaon Sadar",
                itemDescription = "Pineapple Chandelier (1 pc)",
                codAmountPoisha = 680_000L,
            ),
        )

        // Attempt 1: network timeout -> MUST transition to VERIFY_REQUIRED
        try {
            coordinator.dispatchOrder(order.id)
            fail("Expected TransientNetworkOrServer on timeout")
        } catch (_: CourierApiError.TransientNetworkOrServer) {
            // expected
        }
        assertEquals(1, createOrderCalls)
        assertEquals(BookingStatus.VERIFY_REQUIRED, db.courierOrderDao().byId(order.id)!!.bookingStatus)

        // Attempt 2 (Retry): MUST query GET /status_by_invoice FIRST and NOT call POST /create_order again!
        val recovered = coordinator.dispatchOrder(order.id)
        assertEquals(1, statusByInvoiceCalls)
        assertEquals("POST /create_order must NOT be called a second time", 1, createOrderCalls)
        assertEquals(BookingStatus.BOOKED, recovered.bookingStatus)
        assertEquals("1424107", recovered.consignmentId)
        assertEquals("15BAEB8A", recovered.trackingCode)

        // 60-second cooldown guard on status refresh
        clock.nowMs += 30_000L
        assertFalse(coordinator.refreshDeliveryStatus(order.id))
        assertEquals(0, statusByCidCalls)

        clock.nowMs += 31_000L // 61s total elapsed
        assertTrue(coordinator.refreshDeliveryStatus(order.id))
        assertEquals(1, statusByCidCalls)
        assertEquals("delivered", db.courierOrderDao().byId(order.id)!!.deliveryStatus)
    }

    @Test
    fun `vip party parcel automatically defaults to WAIVED_VIP and READY`() = runBlocking {
        val catalog = CatalogRepository(db, clock)
        catalog.createParty(
            ownerSession,
            PartyInput("Royal Stage VIP", "01711009988", "Dhaka", PartyType.DECORATION_VIP),
        )
        val mockEngine = MockEngine { error("No network call expected during local parcel creation") }
        val coordinator = buildCoordinator(mockEngine)

        val order = coordinator.createCourierOrder(
            ownerSession,
            NewCourierOrderInput(
                recipientName = "Royal Stage VIP",
                recipientPhone = "01711009988",
                recipientAddress = "Dhaka",
                itemDescription = "Event Chandelier",
                codAmountPoisha = 1_500_000L,
                advanceAmountPoisha = 200_000L,
                advancePaidNow = false,
            ),
        )

        assertEquals(AdvanceStatus.WAIVED_VIP, order.advanceStatus)
        assertEquals(BookingStatus.READY, order.bookingStatus)
    }

    private fun buildCoordinator(mockEngine: MockEngine): SteadfastBookingCoordinator {
        val http = HttpClient(mockEngine) {
            install(ContentNegotiation) { json(json) }
        }
        val apiClient = SteadfastApiClient(http, json, vault)
        val memoNumbers = MemoNumberGenerator(db, clock, DeviceCodeProvider { "B2" })
        val ledgerEngine = LedgerEngine(db, clock, memoNumbers, StockLedgerEngine(db), MoneyLedgerEngine(db))
        return SteadfastBookingCoordinator(db, apiClient, ledgerEngine, memoNumbers, clock, json)
    }
}
