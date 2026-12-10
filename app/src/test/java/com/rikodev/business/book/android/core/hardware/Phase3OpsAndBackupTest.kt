package com.rikodev.business.book.android.core.hardware

import android.content.Context
import android.content.Intent
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.rikodev.business.book.android.core.common.Clock
import com.rikodev.business.book.android.core.database.CatalogRepository
import com.rikodev.business.book.android.core.database.HisabDatabase
import com.rikodev.business.book.android.core.database.PartyInput
import com.rikodev.business.book.android.core.database.ProductInput
import com.rikodev.business.book.android.core.database.entity.MemberRole
import com.rikodev.business.book.android.core.database.entity.PartyType
import com.rikodev.business.book.android.core.database.entity.PaymentChannel
import com.rikodev.business.book.android.core.database.entity.PaymentMode
import com.rikodev.business.book.android.core.database.entity.ShopEntity
import com.rikodev.business.book.android.core.database.ledger.DeviceCodeProvider
import com.rikodev.business.book.android.core.database.ledger.LedgerEngine
import com.rikodev.business.book.android.core.database.ledger.MemoDraft
import com.rikodev.business.book.android.core.database.ledger.MemoLineDraft
import com.rikodev.business.book.android.core.database.ledger.MemoNumberGenerator
import com.rikodev.business.book.android.core.database.ledger.MoneyLedgerEngine
import com.rikodev.business.book.android.core.database.ledger.StockLedgerEngine
import com.rikodev.business.book.android.core.hardware.backup.BackupAndExportManager
import com.rikodev.business.book.android.core.hardware.printer.EscPosRasterEncoder
import com.rikodev.business.book.android.core.hardware.printer.ReceiptBitmapRenderer
import com.rikodev.business.book.android.core.hardware.printer.ReceiptDocument
import com.rikodev.business.book.android.core.hardware.printer.ReceiptLineItem
import com.rikodev.business.book.android.core.hardware.sms.FlavorSmsTransport
import com.rikodev.business.book.android.core.hardware.sms.SmsDispatchOutcome
import com.rikodev.business.book.android.core.hardware.sms.SmsDispatcher
import com.rikodev.business.book.android.core.security.SecretVault
import com.rikodev.business.book.android.core.security.Session
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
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
class Phase3OpsAndBackupTest {

    private class FakeClock(var nowMs: Long = 1_796_810_000_000L) : Clock {
        override fun now(): Long = nowMs
        override fun zone(): ZoneId = ZoneId.of("Asia/Dhaka")
    }

    private lateinit var context: Context
    private lateinit var db: HisabDatabase
    private lateinit var clock: FakeClock
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    private val ownerSession = Session(
        shopId = "shop-p3",
        userId = "owner-1",
        displayName = "Owner",
        role = MemberRole.OWNER,
        canViewProfit = true,
        editLockMinutes = 15,
    )

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        db = Room.inMemoryDatabaseBuilder(context, HisabDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        clock = FakeClock()
    }

    @After
    fun tearDown() {
        db.close()
    }

    @Test
    fun `sms dispatcher enforces VIP trust guard and drains direct sim queue`() = runBlocking {
        val catalog = CatalogRepository(db, clock)
        catalog.createParty(ownerSession, PartyInput("VIP Event House", "01711112222", "Dhaka", PartyType.DECORATION_VIP))
        catalog.createParty(ownerSession, PartyInput("Regular Online", "01811112222", "Chattogram", PartyType.ONLINE))

        val sentMessages = mutableListOf<Pair<String, String>>()
        val fakeSimTransport = object : FlavorSmsTransport {
            override val supportsDirectSimQueue: Boolean = true
            override suspend fun sendDirectSim(phone: String, body: String, simSlot: Int) {
                sentMessages += phone to body
            }
            override fun buildInteractiveIntent(phone: String, body: String, preferWhatsApp: Boolean): Intent = Intent()
        }

        val dispatcher = SmsDispatcher(
            context = context,
            db = db,
            transport = fakeSimTransport,
            vault = SecretVault(context),
            http = HttpClient(MockEngine { error("unused") }),
            clock = clock,
        )

        // VIP party MUST be skipped on cutoff reminders
        val vipOut = dispatcher.dispatch(
            shopId = ownerSession.shopId,
            rawPhone = "01711112222",
            messageBody = "Cutoff warning",
            smsType = SmsDispatcher.TYPE_CUTOFF_REMINDER,
            isAutomatedCutoffWarning = true,
        )
        assertEquals(SmsDispatchOutcome.SkippedVipTrustGuard, vipOut)

        // Regular online party is queued and sent with zero delay override in test
        val regOut = dispatcher.dispatch(
            shopId = ownerSession.shopId,
            rawPhone = "01811112222",
            messageBody = "Please confirm advance",
            smsType = SmsDispatcher.TYPE_CUTOFF_REMINDER,
            isAutomatedCutoffWarning = true,
        )
        assertTrue(regOut is SmsDispatchOutcome.QueuedForSim)

        val drained = dispatcher.drainSimQueue(throttleDelayProvider = { 0L })
        assertEquals(1, drained)
        assertEquals(1, sentMessages.size)
        assertEquals("01811112222", sentMessages.first().first)
    }

    @Test
    fun `thermal bitmap renderer and GS v 0 encoder produce valid 58mm escpos raster payload`() {
        val renderer = ReceiptBitmapRenderer(context)
        val doc = ReceiptDocument(
            shopName = "আল-মদিনা লাইটিং",
            shopPhone = "01700000000",
            shopAddress = "নবাবপুর রোড, ঢাকা",
            documentNumber = "SM-20261209-A3-01",
            createdAtMs = clock.now(),
            customerName = "রহিম ডেকোরেটর",
            customerPhone = "01812345678",
            items = listOf(
                ReceiptLineItem("মুকুট ঝাড়বাতি", 2.0, 650_000L, 1_300_000L),
            ),
            subtotalPoisha = 1_300_000L,
            totalPoisha = 1_300_000L,
            paidPoisha = 500_000L,
            dueOrCodPoisha = 800_000L,
            consignmentOrQrPayload = "1424107",
        )
        val bitmap = renderer.render(doc, paperMm = 58)
        assertEquals(EscPosRasterEncoder.WIDTH_58MM_PX, bitmap.width)
        assertTrue(bitmap.height > 150)

        val raster = EscPosRasterEncoder.encodeBitmapToGsV0(bitmap)
        // Starts with ESC @ (0x1B 0x40)
        assertEquals(0x1B.toByte(), raster[0])
        assertEquals(0x40.toByte(), raster[1])
        // Contains GS v 0 (0x1D 0x76 0x30 0x00) at offset 5 (after ESC @ and ESC a 1)
        assertEquals(0x1D.toByte(), raster[5])
        assertEquals(0x76.toByte(), raster[6])
        assertEquals(0x30.toByte(), raster[7])
    }

    @Test
    fun `json backup export wipe and restore preserves 100 percent of records and balances`() = runBlocking {
        db.shopDao().insertShop(
            ShopEntity(
                id = ownerSession.shopId,
                shopId = ownerSession.shopId,
                name = "Riko Lighting",
                ownerUserId = ownerSession.userId,
                createdAt = clock.now(),
                updatedAt = clock.now(),
            ),
        )
        val catalog = CatalogRepository(db, clock)
        val memoNumbers = MemoNumberGenerator(db, clock, DeviceCodeProvider { "C7" })
        val ledger = LedgerEngine(db, clock, memoNumbers, StockLedgerEngine(db), MoneyLedgerEngine(db))

        val prod = catalog.createProduct(
            ownerSession,
            ProductInput("Crystal Lamp", "Lighting", "pcs", "CL-9", 300_000L, 500_000L, 2.0, 12.0),
        )
        val party = catalog.createParty(
            ownerSession,
            PartyInput("jamuna Wholesale", "01999888777", "Bogura", PartyType.WHOLESALE),
        )
        ledger.createMemo(
            ownerSession,
            MemoDraft(
                lines = listOf(MemoLineDraft(prod.id, prod.name, 3.0, 500_000L)),
                paymentMode = PaymentMode.PARTIAL,
                paidInput = 600_000L,
                partyId = party.id,
            ),
        )
        ledger.addExpense(ownerSession, 25_000L, PaymentChannel.CASH, "Packing box")

        val backupMgr = BackupAndExportManager(context, db, json, clock)

        // Verify UTF-8 BOM CSV export & Staff cost exclusion
        val ownerCsv = backupMgr.buildMemosCsvString(ownerSession.shopId, includeCostColumns = true)
        assertTrue(ownerCsv.startsWith(BackupAndExportManager.UTF8_BOM))
        assertTrue(ownerCsv.contains("Buy_BDT"))

        val staffCsv = backupMgr.buildMemosCsvString(ownerSession.shopId, includeCostColumns = false)
        assertFalse(staffCsv.contains("Buy_BDT"))

        // Export full JSON -> wipe everything -> restore -> assert exact match
        val backupJson = backupMgr.exportJsonString(ownerSession.shopId)
        db.clearAllTables()
        assertEquals(0, db.syncAndBackupDao().allMemos(ownerSession.shopId).size)

        backupMgr.restoreJsonString(backupJson)

        assertEquals(1, db.syncAndBackupDao().allMemos(ownerSession.shopId).size)
        assertEquals(9.0, db.productDao().byId(prod.id)!!.cachedStockQty, 0.001)
        assertEquals(900_000L, db.partyDao().byId(party.id)!!.cachedDueAmount) // 1,500,000 - 600,000 = 900,000
        assertEquals(575_000L, db.ledgerDao().cashBalance(ownerSession.shopId)) // 600,000 - 25,000 = 575,000
    }
}
