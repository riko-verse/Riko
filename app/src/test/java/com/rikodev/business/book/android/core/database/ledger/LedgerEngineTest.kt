package com.rikodev.business.book.android.core.database.ledger

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.rikodev.business.book.android.core.common.Clock
import com.rikodev.business.book.android.core.common.Ids
import com.rikodev.business.book.android.core.database.CatalogRepository
import com.rikodev.business.book.android.core.database.HisabDatabase
import com.rikodev.business.book.android.core.database.PartyInput
import com.rikodev.business.book.android.core.database.ProductInput
import com.rikodev.business.book.android.core.database.entity.AdvanceStatus
import com.rikodev.business.book.android.core.database.entity.BookingStatus
import com.rikodev.business.book.android.core.database.entity.CourierOrderEntity
import com.rikodev.business.book.android.core.database.entity.MemberRole
import com.rikodev.business.book.android.core.database.entity.MemoStatus
import com.rikodev.business.book.android.core.database.entity.PartyType
import com.rikodev.business.book.android.core.database.entity.PaymentChannel
import com.rikodev.business.book.android.core.database.entity.PaymentMode
import com.rikodev.business.book.android.core.security.RoleGuard
import com.rikodev.business.book.android.core.security.Session
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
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
import java.time.ZoneId

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class LedgerEngineTest {

    private class FakeClock(var currentMs: Long) : Clock {
        override fun now(): Long = currentMs
        override fun zone(): ZoneId = ZoneId.of("Asia/Dhaka")
    }

    private lateinit var db: HisabDatabase
    private lateinit var clock: FakeClock
    private lateinit var catalog: CatalogRepository
    private lateinit var engine: LedgerEngine

    private val ownerSession = Session(
        shopId = "shop-1",
        userId = "owner-1",
        displayName = "Owner",
        role = MemberRole.OWNER,
        canViewProfit = true,
        editLockMinutes = 15,
    )

    private val staffSession = Session(
        shopId = "shop-1",
        userId = "staff-1",
        displayName = "Staff",
        role = MemberRole.STAFF,
        canViewProfit = true, // Even if misconfigured true, RoleGuard must block STAFF.
        editLockMinutes = 15,
    )

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        db = Room.inMemoryDatabaseBuilder(context, HisabDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        // 2026-12-09 12:00:00+06:00
        clock = FakeClock(1_796_796_000_000L)
        catalog = CatalogRepository(db, clock)
        val memoNumbers = MemoNumberGenerator(db, clock, DeviceCodeProvider { "A3" })
        engine = LedgerEngine(
            db = db,
            clock = clock,
            memoNumbers = memoNumbers,
            stockLedger = StockLedgerEngine(db),
            moneyLedger = MoneyLedgerEngine(db),
        )
    }

    @After
    fun tearDown() {
        db.close()
    }

    @Test
    fun `full cash sale updates stock cash and locks historical buy price snapshot`() = runBlocking {
        val chandelier = catalog.createProduct(
            ownerSession,
            ProductInput(
                name = "Crown Chandelier",
                category = "Chandeliers",
                unit = "pcs",
                sku = "CH-01",
                buyPrice = 400_000L, // ৳ 4,000
                sellPrice = 650_000L, // ৳ 6,500
                lowStockThreshold = 2.0,
                openingStock = 10.0,
            ),
        )

        val memo = engine.createMemo(
            ownerSession,
            MemoDraft(
                lines = listOf(
                    MemoLineDraft(
                        productId = chandelier.id,
                        name = chandelier.name,
                        qty = 2.0,
                        unitSellPrice = 620_000L, // bargained to ৳ 6,200
                    ),
                ),
                paymentMode = PaymentMode.FULL_CASH,
                discount = 40_000L, // ৳ 400 discount -> Total ৳ 12,000
            ),
        )

        assertTrue(memo.memoNumber.endsWith("-A3-01"))
        assertEquals(8.0, db.productDao().byId(chandelier.id)!!.cachedStockQty, 0.001)
        assertEquals(8.0, db.stockMovementDao().qtyForProduct(chandelier.id), 0.001)
        assertEquals(1_200_000L, db.ledgerDao().cashBalance(ownerSession.shopId))

        // Gross profit = (2 * 6,200 - 2 * 4,000) - 400 = 4,000 ৳ (400,000 poisha)
        val grossBefore = db.memoDao().observeGrossProfit(ownerSession.shopId, 0L, Long.MAX_VALUE).first()
        assertEquals(400_000L, grossBefore)

        // Later purchase cost rises to ৳ 5,500 — historical profit MUST NOT drift!
        catalog.updateProduct(
            ownerSession,
            chandelier.id,
            ProductInput("Crown Chandelier", "Chandeliers", "pcs", "CH-01", 550_000L, 650_000L, 2.0),
        )
        val grossAfter = db.memoDao().observeGrossProfit(ownerSession.shopId, 0L, Long.MAX_VALUE).first()
        assertEquals(400_000L, grossAfter)
    }

    @Test
    fun `full due requires party and due collection reconciles ledger and cache`() = runBlocking {
        val bulb = catalog.createProduct(
            ownerSession,
            ProductInput("LED Tube", "Lighting", "pcs", "", 20_000L, 35_000L, 5.0, 20.0),
        )

        // Anonymous FULL_DUE must fail
        try {
            engine.createMemo(
                ownerSession,
                MemoDraft(
                    lines = listOf(MemoLineDraft(bulb.id, bulb.name, 2.0, 35_000L)),
                    paymentMode = PaymentMode.FULL_DUE,
                ),
            )
            fail("Expected PARTY_REQUIRED")
        } catch (e: LedgerException) {
            assertEquals(LedgerError.PARTY_REQUIRED, e.error)
        }

        // Named customer creates party & records full due
        val memo = engine.createMemo(
            ownerSession,
            MemoDraft(
                lines = listOf(MemoLineDraft(bulb.id, bulb.name, 2.0, 35_000L)),
                paymentMode = PaymentMode.FULL_DUE,
                customerName = "Rahim Events",
                customerPhone = "+880 1711-998877",
            ),
        )

        val partyId = memo.partyId!!
        assertEquals(0L, db.ledgerDao().cashBalance(ownerSession.shopId))
        assertEquals(70_000L, db.partyDao().byId(partyId)!!.cachedDueAmount)

        // Collect ৳ 300 via bKash
        engine.collectDue(ownerSession, partyId, 30_000L, PaymentChannel.BKASH, "Partial baki")
        assertEquals(30_000L, db.ledgerDao().cashBalance(ownerSession.shopId))
        assertEquals(40_000L, db.partyDao().byId(partyId)!!.cachedDueAmount)
        assertEquals(40_000L, db.ledgerDao().dueForParty(partyId))
    }

    @Test
    fun `partial memo with quick custom item and safe reversal leaves zero drift and zero hard deletes`() = runBlocking {
        val light = catalog.createProduct(
            ownerSession,
            ProductInput("Fairy String", "Events", "pcs", "", 15_000L, 30_000L, 3.0, 5.0),
        )
        val party = catalog.createParty(
            ownerSession,
            PartyInput("Karim Decorator", "01812345678", "Sadar", PartyType.DECORATION_VIP),
        )

        // 2 catalog items (৳ 600) + 1 quick custom item (৳ 400) = ৳ 1,000; paid ৳ 350, due ৳ 650
        val memo = engine.createMemo(
            ownerSession,
            MemoDraft(
                lines = listOf(
                    MemoLineDraft(productId = light.id, name = light.name, qty = 2.0, unitSellPrice = 30_000L),
                    MemoLineDraft(productId = null, name = "Custom Wire Setup", qty = 1.0, unitSellPrice = 40_000L),
                ),
                paymentMode = PaymentMode.PARTIAL,
                paidInput = 35_000L,
                partyId = party.id,
            ),
        )

        assertEquals(3.0, db.productDao().byId(light.id)!!.cachedStockQty, 0.001)
        assertEquals(1, db.stockMovementDao().forMemo(memo.id).size) // Custom item did not touch stock
        assertEquals(35_000L, db.ledgerDao().cashBalance(ownerSession.shopId))
        assertEquals(65_000L, db.partyDao().byId(party.id)!!.cachedDueAmount)

        // Safe Reversal
        val reversed = engine.reverseMemo(ownerSession, memo.id, "Customer changed order")
        assertEquals(MemoStatus.CANCELLED_REVERSED, reversed.status)

        // Append-only proof: 2 stock rows for memo (SALE + REVERSAL), 2 ledger rows for memo (MEMO_SALE + REVERSAL)
        assertEquals(2, db.stockMovementDao().forMemo(memo.id).size)
        assertEquals(2, db.ledgerDao().forMemo(memo.id).size)

        // Zero drift: stock back to 5.0, cash back to 0, party due back to 0, sales back to 0
        assertEquals(5.0, db.productDao().byId(light.id)!!.cachedStockQty, 0.001)
        assertEquals(0L, db.ledgerDao().cashBalance(ownerSession.shopId))
        assertEquals(0L, db.partyDao().byId(party.id)!!.cachedDueAmount)
        assertEquals(0L, db.memoDao().observeSales(ownerSession.shopId, 0L, Long.MAX_VALUE).first())

        // Double reversal is rejected
        try {
            engine.reverseMemo(ownerSession, memo.id, "Again")
            fail("Expected ALREADY_REVERSED")
        } catch (e: LedgerException) {
            assertEquals(LedgerError.ALREADY_REVERSED, e.error)
        }
    }

    @Test
    fun `expense reduces cash and staff 15 minute tamper lock plus vip exclusion work`() = runBlocking {
        // 1. Staff profit leak guard
        assertFalse(RoleGuard.canViewProfit(staffSession))
        assertFalse(RoleGuard.canViewBuyPrice(staffSession))
        assertTrue(RoleGuard.canViewProfit(ownerSession))

        // 2. Expense recording
        engine.addExpense(ownerSession, 12_000L, PaymentChannel.CASH, "Tea & transport")
        assertEquals(-12_000L, db.ledgerDao().cashBalance(ownerSession.shopId))
        assertEquals(12_000L, db.ledgerDao().observeExpenseTotal(ownerSession.shopId, 0L, Long.MAX_VALUE).first())

        // 3. Staff 15-minute reversal lock
        val memo = engine.createMemo(
            staffSession,
            MemoDraft(
                lines = listOf(MemoLineDraft(null, "Quick Bulb", 1.0, 20_000L)),
                paymentMode = PaymentMode.FULL_CASH,
            ),
        )
        // Advance clock by 16 minutes -> STAFF blocked, OWNER allowed
        clock.currentMs += 16 * 60_000L
        try {
            engine.reverseMemo(staffSession, memo.id, "Late staff attempt")
            fail("Expected EDIT_LOCKED")
        } catch (e: LedgerException) {
            assertEquals(LedgerError.EDIT_LOCKED, e.error)
        }
        val ownerReversed = engine.reverseMemo(ownerSession, memo.id, "Owner override")
        assertEquals(MemoStatus.CANCELLED_REVERSED, ownerReversed.status)

        // 4. VIP Trust Guard on pending advance query
        val vipParty = catalog.createParty(
            ownerSession,
            PartyInput("Royal Stage VIP", "01700000001", "Dhaka", PartyType.DECORATION_VIP),
        )
        val onlineParty = catalog.createParty(
            ownerSession,
            PartyInput("Online Buyer", "01700000002", "Sylhet", PartyType.ONLINE),
        )
        val vipMemo = engine.createMemo(
            ownerSession,
            MemoDraft(listOf(MemoLineDraft(null, "Stage Light", 1.0, 100_000L)), PaymentMode.FULL_DUE, partyId = vipParty.id),
        )
        val onlineMemo = engine.createMemo(
            ownerSession,
            MemoDraft(listOf(MemoLineDraft(null, "Pendant", 1.0, 80_000L)), PaymentMode.FULL_DUE, partyId = onlineParty.id),
        )
        val now = clock.now()
        // Insert two pending courier orders: 1 VIP, 1 Online
        db.openHelper.writableDatabase.execSQL(
            """INSERT INTO courier_orders (id, shop_id, memo_id, provider, invoice_code, recipient_name, recipient_phone,
               recipient_address, cod_amount, advance_amount, advance_status, booking_status, created_at, updated_at, version, sync_status)
               VALUES (?, ?, ?, 'STEADFAST', 'INV-VIP', 'VIP', '01700000001', 'Dhaka', 100000, 0, ?, ?, ?, ?, 1, 'PENDING_PUSH')""",
            arrayOf(Ids.uuid(), ownerSession.shopId, vipMemo.id, AdvanceStatus.PENDING.name, BookingStatus.DRAFT.name, now, now),
        )
        db.openHelper.writableDatabase.execSQL(
            """INSERT INTO courier_orders (id, shop_id, memo_id, provider, invoice_code, recipient_name, recipient_phone,
               recipient_address, cod_amount, advance_amount, advance_status, booking_status, created_at, updated_at, version, sync_status)
               VALUES (?, ?, ?, 'STEADFAST', 'INV-ONL', 'Online', '01700000002', 'Sylhet', 80000, 10000, ?, ?, ?, ?, 1, 'PENDING_PUSH')""",
            arrayOf(Ids.uuid(), ownerSession.shopId, onlineMemo.id, AdvanceStatus.PENDING.name, BookingStatus.DRAFT.name, now, now),
        )

        val pendingCount = db.courierOrderDao().observePendingNonVipAdvanceCount(ownerSession.shopId).first()
        assertEquals("VIP party must be excluded from pending advance warning count", 1, pendingCount)
    }
}
