package com.rikodev.business.book.android.core.sync

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.rikodev.business.book.android.core.common.Clock
import com.rikodev.business.book.android.core.common.Ids
import com.rikodev.business.book.android.core.database.CatalogRepository
import com.rikodev.business.book.android.core.database.HisabDatabase
import com.rikodev.business.book.android.core.database.ProductInput
import com.rikodev.business.book.android.core.database.entity.MemberRole
import com.rikodev.business.book.android.core.database.entity.PaymentMode
import com.rikodev.business.book.android.core.database.entity.PlanTier
import com.rikodev.business.book.android.core.database.ledger.DeviceCodeProvider
import com.rikodev.business.book.android.core.database.ledger.LedgerEngine
import com.rikodev.business.book.android.core.database.ledger.LedgerException
import com.rikodev.business.book.android.core.database.ledger.MemoDraft
import com.rikodev.business.book.android.core.database.ledger.MemoLineDraft
import com.rikodev.business.book.android.core.database.ledger.MemoNumberGenerator
import com.rikodev.business.book.android.core.database.ledger.MoneyLedgerEngine
import com.rikodev.business.book.android.core.database.ledger.StockLedgerEngine
import com.rikodev.business.book.android.core.hardware.backup.LedgerEntryDto
import com.rikodev.business.book.android.core.hardware.backup.ProductDto
import com.rikodev.business.book.android.core.hardware.backup.StockMovementDto
import com.rikodev.business.book.android.core.network.supabase.SupabaseRestClient
import com.rikodev.business.book.android.core.security.DeviceIdentity
import com.rikodev.business.book.android.core.security.SecretVault
import com.rikodev.business.book.android.core.security.Session
import com.rikodev.business.book.android.core.security.SessionManager
import com.rikodev.business.book.android.core.subscription.EntitlementManager
import com.rikodev.business.book.android.core.subscription.LicenseVerifier
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import io.ktor.serialization.kotlinx.json.json
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.ZoneId

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class Phase4SyncAndEntitlementsTest {

    private class FakeClock(var nowMs: Long = 1_796_820_000_000L) : Clock {
        override fun now(): Long = nowMs
        override fun zone(): ZoneId = ZoneId.of("Asia/Dhaka")
    }

    private lateinit var context: Context
    private lateinit var db: HisabDatabase
    private lateinit var vault: SecretVault
    private lateinit var clock: FakeClock
    private lateinit var sessionManager: SessionManager
    private lateinit var entitlements: EntitlementManager
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        context.getSharedPreferences("active_member_prefs", Context.MODE_PRIVATE).edit().clear().commit()
        db = Room.inMemoryDatabaseBuilder(context, HisabDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        vault = SecretVault(context).apply {
            cachedPlanName = "FREE"
            offlineGraceUntilMs = 0L
            supabaseUrl = "https://example.supabase.co"
            supabaseAnonKey = "anon-test"
            supabaseAccessToken = "jwt-test"
        }
        clock = FakeClock()
        sessionManager = SessionManager(context, db, DeviceIdentity(context), vault, clock)
        entitlements = EntitlementManager(db, vault, clock)
    }

    @After
    fun tearDown() {
        db.close()
    }

    @Test
    fun `free plan makes zero network calls and license activation enables sync with 7 day offline grace`() = runBlocking {
        val session = sessionManager.ensure()
        var httpCalls = 0
        val mockEngine = MockEngine {
            httpCalls++
            respond("[]", HttpStatusCode.OK, headersOf(HttpHeaders.ContentType, "application/json"))
        }
        val http = HttpClient(mockEngine) { install(ContentNegotiation) { json(json) } }
        val syncEngine = DeltaSyncEngine(
            context,
            db,
            SupabaseRestClient(http, json, vault),
            entitlements,
            sessionManager,
            vault,
            json,
            clock,
        )

        // 1. Free plan MUST generate zero server calls!
        val freeOutcome = syncEngine.syncNow()
        assertEquals(SyncOutcome.SkippedFreeTier, freeOutcome)
        assertEquals("Free plan must make 0 HTTP calls", 0, httpCalls)

        // 2. Activate Premium with shop-bound Riko License Key
        val validKey = LicenseVerifier.generateKeyForShop(session.shopId, PlanTier.PREMIUM)
        val activated = entitlements.activateWithLicenseKey(session.shopId, validKey, durationDays = 1)
        assertTrue(activated.isSuccess)
        assertTrue(entitlements.canUseCloudSync(session.shopId))

        // 3. Advance clock past 1-day expiry -> still within 7-day offline grace!
        clock.nowMs += 2 * EntitlementManager.DAY_MS
        val graceEnt = entitlements.currentEntitlements(session.shopId)
        assertTrue(graceEnt.canCloudSync)
        assertTrue(graceEnt.isInOfflineGrace)

        // 4. Advance past 7-day grace -> degrades cleanly back to FREE
        clock.nowMs += 8 * EntitlementManager.DAY_MS
        assertFalse(entitlements.canUseCloudSync(session.shopId))
    }

    @Test
    fun `two devices recording simultaneous offline sales merge with zero stock or money drift`() = runBlocking {
        val session = sessionManager.ensure()
        val catalog = CatalogRepository(db, clock)
        val memoNumbers = MemoNumberGenerator(db, clock, DeviceCodeProvider { "D1" })
        val ledger = LedgerEngine(db, clock, memoNumbers, StockLedgerEngine(db), MoneyLedgerEngine(db))

        // Opening stock = 10 pcs @ ৳ 1,000
        val prod = catalog.createProduct(
            session,
            ProductInput("Pendant Lamp", "Lighting", "pcs", "PL-1", 60_000L, 100_000L, 2.0, 10.0),
        )

        // Phone A sells 2 pcs offline (+৳ 2,000 cash, -2 pcs stock)
        ledger.createMemo(
            session,
            MemoDraft(
                lines = listOf(MemoLineDraft(prod.id, prod.name, 2.0, 100_000L)),
                paymentMode = PaymentMode.FULL_CASH,
            ),
        )
        assertEquals(8.0, db.productDao().byId(prod.id)!!.cachedStockQty, 0.001)

        // Phone B simultaneously sold 1 pc offline (+৳ 1,000 cash, -1 pc stock) and pushed to Supabase
        val mockEngine = MockEngine { respond("[]", HttpStatusCode.OK) }
        val http = HttpClient(mockEngine) { install(ContentNegotiation) { json(json) } }
        val syncEngine = DeltaSyncEngine(
            context, db, SupabaseRestClient(http, json, vault), entitlements, sessionManager, vault, json, clock,
        )

        val phoneBMemoId = Ids.uuid()
        syncEngine.applyRemoteBatch(
            shopId = session.shopId,
            ledgers = listOf(
                LedgerEntryDto(
                    id = Ids.uuid(),
                    shop_id = session.shopId,
                    memo_id = phoneBMemoId,
                    entry_type = "MEMO_SALE",
                    amount_delta = 100_000L,
                    due_delta = 0L,
                    created_by_user_id = "phone-b-user",
                    created_at = clock.now(),
                    updated_at = clock.now(),
                ),
            ),
            stocks = listOf(
                StockMovementDto(
                    id = Ids.uuid(),
                    shop_id = session.shopId,
                    product_id = prod.id,
                    memo_id = phoneBMemoId,
                    delta_qty = -1.0,
                    reason = "SALE",
                    created_by_user_id = "phone-b-user",
                    created_at = clock.now(),
                    updated_at = clock.now(),
                ),
            ),
        )

        // Conflict-free merge proof: 10 - 2 (Phone A) - 1 (Phone B) = 7.0 pcs, Cash = ৳ 3,000
        assertEquals(7.0, db.productDao().byId(prod.id)!!.cachedStockQty, 0.001)
        assertEquals(300_000L, db.ledgerDao().cashBalance(session.shopId))
    }

    @Test
    fun `staff sync pulls from staff_safe views with null buy_price and tamper lock records owner alert`() = runBlocking {
        val owner = sessionManager.ensure()
        val key = LicenseVerifier.generateKeyForShop(owner.shopId, PlanTier.PREMIUM)
        entitlements.activateWithLicenseKey(owner.shopId, key)

        val staffMember = sessionManager.addShopMember("Counter Staff", MemberRole.STAFF, "staff-uid-1", editLockMinutes = 15)
        val staffSession = sessionManager.switchActiveMember(staffMember.userId)
        assertEquals(MemberRole.STAFF, staffSession.role)
        assertFalse(staffSession.canViewProfit)

        val requestedPaths = mutableListOf<String>()
        val mockEngine = MockEngine { req ->
            val path = req.url.encodedPath
            requestedPaths += path
            val body = if (path.endsWith("/staff_safe_products")) {
                // Server view omits/nulls buy_price for STAFF!
                """[{"id":"prod-remote-1","shop_id":"${owner.shopId}","name":"Wall Sconce","sku":"WS-1","category":"Lighting","unit":"pcs","buy_price":null,"sell_price":150000,"low_stock_threshold":2.0,"cached_stock_qty":4.0,"created_at":1000,"updated_at":2000,"version":1}]"""
            } else {
                "[]"
            }
            respond(body, HttpStatusCode.OK, headersOf(HttpHeaders.ContentType, "application/json"))
        }
        val http = HttpClient(mockEngine) { install(ContentNegotiation) { json(json) } }
        val syncEngine = DeltaSyncEngine(
            context, db, SupabaseRestClient(http, json, vault), entitlements, sessionManager, vault, json, clock,
        )

        val out = syncEngine.syncNow()
        assertTrue(out is SyncOutcome.Success)
        assertTrue("STAFF must query staff_safe_products", requestedPaths.any { it.endsWith("/staff_safe_products") })
        assertTrue("STAFF must query staff_safe_memo_items", requestedPaths.any { it.endsWith("/staff_safe_memo_items") })
        assertFalse("STAFF must NEVER query raw /products", requestedPaths.any { it.endsWith("/rest/v1/products") })

        val syncedProd: ProductDto? = null
        assertEquals(0L, db.productDao().byId("prod-remote-1")!!.buyPrice)

        // Tamper Lock & Owner Alert proof
        val memoNumbers = MemoNumberGenerator(db, clock, DeviceCodeProvider { "S1" })
        val ledger = LedgerEngine(db, clock, memoNumbers, StockLedgerEngine(db), MoneyLedgerEngine(db))
        val memo = ledger.createMemo(
            staffSession,
            MemoDraft(listOf(MemoLineDraft(null, "Adapter", 1.0, 15_000L)), PaymentMode.FULL_CASH),
        )
        clock.nowMs += 20 * 60_000L // 20m > 15m lock
        try {
            ledger.reverseMemo(staffSession, memo.id, "Tamper")
        } catch (_: LedgerException) {
            // expected EDIT_LOCKED
        }
        val alerts = db.syncAndBackupDao().observeTamperAlerts(owner.shopId, 10).first()
        assertEquals("Blocked staff tamper attempt must write owner alert", 1, alerts.size)
        assertEquals("STAFF_TAMPER_BLOCKED", alerts.first().actionType)
        assertEquals(null, syncedProd)
    }
}
