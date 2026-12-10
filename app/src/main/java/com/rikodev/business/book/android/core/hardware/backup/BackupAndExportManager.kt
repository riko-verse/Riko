package com.rikodev.business.book.android.core.hardware.backup

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.core.content.FileProvider
import androidx.room.withTransaction
import com.rikodev.business.book.android.core.common.Clock
import com.rikodev.business.book.android.core.common.Money
import com.rikodev.business.book.android.core.common.Qty
import com.rikodev.business.book.android.core.common.TimeFmt
import com.rikodev.business.book.android.core.database.HisabDatabase
import com.rikodev.business.book.android.core.database.entity.CourierOrderEntity
import com.rikodev.business.book.android.core.database.entity.LedgerEntryEntity
import com.rikodev.business.book.android.core.database.entity.LedgerEntryType
import com.rikodev.business.book.android.core.database.entity.MemberRole
import com.rikodev.business.book.android.core.database.entity.MemoEntity
import com.rikodev.business.book.android.core.database.entity.MemoItemEntity
import com.rikodev.business.book.android.core.database.entity.MemoStatus
import com.rikodev.business.book.android.core.database.entity.MemoType
import com.rikodev.business.book.android.core.database.entity.PartyEntity
import com.rikodev.business.book.android.core.database.entity.PartyType
import com.rikodev.business.book.android.core.database.entity.PaymentChannel
import com.rikodev.business.book.android.core.database.entity.PaymentMode
import com.rikodev.business.book.android.core.database.entity.PlanTier
import com.rikodev.business.book.android.core.database.entity.ProductEntity
import com.rikodev.business.book.android.core.database.entity.ShopEntity
import com.rikodev.business.book.android.core.database.entity.ShopMemberEntity
import com.rikodev.business.book.android.core.database.entity.StockMovementEntity
import com.rikodev.business.book.android.core.database.entity.StockReason
import com.rikodev.business.book.android.core.database.entity.SubscriptionEntity
import com.rikodev.business.book.android.core.database.entity.SubscriptionStatus
import com.rikodev.business.book.android.core.database.entity.SyncStatus
import com.rikodev.business.book.android.core.database.entity.AdvanceStatus
import com.rikodev.business.book.android.core.database.entity.BookingStatus
import com.rikodev.business.book.android.core.database.entity.CourierProviderType
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton

/*
 * Serializable wire DTOs used for BOTH Full JSON Backup/Restore (Phase 3)
 * and Supabase PostgREST Delta Sync (Phase 4) with snake_case field names matching PostgreSQL!
 */

@Serializable
data class ShopDto(
    val id: String,
    val shop_id: String,
    val name: String,
    val phone: String = "",
    val address: String = "",
    val cutoff_time_hhmm: String = "16:00",
    val cutoff_lead_mins: Int = 120,
    val currency_symbol: String = "৳",
    val owner_user_id: String,
    val created_at: Long,
    val updated_at: Long,
    val deleted_at: Long? = null,
    val version: Int = 1,
)

@Serializable
data class ShopMemberDto(
    val id: String,
    val shop_id: String,
    val user_id: String,
    val display_name: String,
    val role: String,
    val can_view_profit: Boolean,
    val edit_lock_minutes: Int = 15,
    val is_active: Boolean = true,
    val created_at: Long,
    val updated_at: Long,
    val deleted_at: Long? = null,
    val version: Int = 1,
)

@Serializable
data class SubscriptionDto(
    val id: String,
    val shop_id: String,
    val plan: String = "FREE",
    val status: String = "ACTIVE",
    val expires_at: Long? = null,
    val offline_grace_until: Long? = null,
    val license_key_hash: String? = null,
    val entitlements_json: String = "{}",
    val created_at: Long,
    val updated_at: Long,
    val deleted_at: Long? = null,
    val version: Int = 1,
)

@Serializable
data class PartyDto(
    val id: String,
    val shop_id: String,
    val name: String,
    val phone: String = "",
    val address: String = "",
    val party_type: String = "WALK_IN",
    val cached_due_amount: Long = 0,
    val fraud_score_json: String? = null,
    val notes: String = "",
    val created_at: Long,
    val updated_at: Long,
    val deleted_at: Long? = null,
    val version: Int = 1,
)

@Serializable
data class ProductDto(
    val id: String,
    val shop_id: String,
    val name: String,
    val sku: String = "",
    val category: String = "",
    val unit: String = "pcs",
    /** Nullable so Supabase STAFF safe view returning NULL buy_price maps cleanly to 0L! */
    val buy_price: Long? = 0,
    val sell_price: Long = 0,
    val low_stock_threshold: Double = 0.0,
    val cached_stock_qty: Double = 0.0,
    val created_at: Long,
    val updated_at: Long,
    val deleted_at: Long? = null,
    val version: Int = 1,
)

@Serializable
data class MemoDto(
    val id: String,
    val shop_id: String,
    val memo_number: String,
    val memo_type: String = "SHORT_LOCAL",
    val party_id: String? = null,
    val customer_name_snapshot: String = "",
    val customer_phone_snapshot: String = "",
    val subtotal: Long,
    val discount: Long = 0,
    val total_amount: Long,
    val paid_amount: Long,
    val due_amount: Long,
    val payment_mode: String,
    val payment_channel: String = "CASH",
    val status: String = "ACTIVE",
    val created_by_user_id: String,
    val created_at: Long,
    val updated_at: Long,
    val deleted_at: Long? = null,
    val version: Int = 1,
)

@Serializable
data class MemoItemDto(
    val id: String,
    val shop_id: String,
    val memo_id: String,
    val product_id: String? = null,
    val item_name_snapshot: String,
    val qty: Double,
    /** Nullable so Supabase STAFF safe view returning NULL buy_price maps cleanly to 0L! */
    val unit_buy_price_snapshot: Long? = 0,
    val unit_sell_price: Long,
    val line_total: Long,
    val created_at: Long,
    val updated_at: Long,
    val deleted_at: Long? = null,
    val version: Int = 1,
)

@Serializable
data class CourierOrderDto(
    val id: String,
    val shop_id: String,
    val memo_id: String? = null,
    val provider: String = "STEADFAST",
    val invoice_code: String,
    val recipient_name: String,
    val recipient_phone: String,
    val recipient_address: String,
    val cod_amount: Long,
    val advance_amount: Long = 0,
    val advance_status: String = "PENDING",
    val booking_status: String = "DRAFT",
    val delivery_status: String? = null,
    val consignment_id: String? = null,
    val tracking_code: String? = null,
    val fraud_score_snapshot: String? = null,
    val last_status_sync_at: Long? = null,
    val created_at: Long,
    val updated_at: Long,
    val deleted_at: Long? = null,
    val version: Int = 1,
)

@Serializable
data class LedgerEntryDto(
    val id: String,
    val shop_id: String,
    val party_id: String? = null,
    val memo_id: String? = null,
    val entry_type: String,
    val amount_delta: Long,
    val due_delta: Long = 0,
    val payment_channel: String = "CASH",
    val note: String = "",
    val created_by_user_id: String,
    val created_at: Long,
    val updated_at: Long,
    val deleted_at: Long? = null,
    val version: Int = 1,
)

@Serializable
data class StockMovementDto(
    val id: String,
    val shop_id: String,
    val product_id: String,
    val memo_id: String? = null,
    val delta_qty: Double,
    val reason: String,
    val created_by_user_id: String,
    val created_at: Long,
    val updated_at: Long,
    val deleted_at: Long? = null,
    val version: Int = 1,
)

@Serializable
data class FullShopBackupBundle(
    val schemaVersion: Int = 1,
    val exportedAtMs: Long,
    val shopId: String,
    val shops: List<ShopDto>,
    val members: List<ShopMemberDto>,
    val subscriptions: List<SubscriptionDto>,
    val parties: List<PartyDto>,
    val products: List<ProductDto>,
    val memos: List<MemoDto>,
    val memoItems: List<MemoItemDto>,
    val courierOrders: List<CourierOrderDto>,
    val ledgerEntries: List<LedgerEntryDto>,
    val stockMovements: List<StockMovementDto>,
)

object DtoMappers {
    fun ShopEntity.toDto() = ShopDto(id, shopId, name, phone, address, cutoffTimeHhmm, cutoffLeadMins, currencySymbol, ownerUserId, createdAt, updatedAt, deletedAt, version)
    fun ShopDto.toEntity(sync: SyncStatus) = ShopEntity(id, shop_id, name, phone, address, cutoff_time_hhmm, cutoff_lead_mins, currency_symbol, owner_user_id, created_at, updated_at, deleted_at, version, sync)

    fun ShopMemberEntity.toDto() = ShopMemberDto(id, shopId, userId, displayName, role.name, canViewProfit, editLockMinutes, isActive, createdAt, updatedAt, deletedAt, version)
    fun ShopMemberDto.toEntity(sync: SyncStatus) = ShopMemberEntity(id, shop_id, user_id, display_name, enumSafe(role, MemberRole.STAFF), can_view_profit, edit_lock_minutes, is_active, created_at, updated_at, deleted_at, version, sync)

    fun SubscriptionEntity.toDto() = SubscriptionDto(id, shopId, plan.name, status.name, expiresAt, offlineGraceUntil, licenseKeyHash, entitlementsJson, createdAt, updatedAt, deletedAt, version)
    fun SubscriptionDto.toEntity(sync: SyncStatus) = SubscriptionEntity(id, shop_id, enumSafe(plan, PlanTier.FREE), enumSafe(status, SubscriptionStatus.ACTIVE), expires_at, offline_grace_until, license_key_hash, entitlements_json, created_at, updated_at, deleted_at, version, sync)

    fun PartyEntity.toDto() = PartyDto(id, shopId, name, phone, address, partyType.name, cachedDueAmount, fraudScoreJson, notes, createdAt, updatedAt, deletedAt, version)
    fun PartyDto.toEntity(sync: SyncStatus) = PartyEntity(id, shop_id, name, phone, address, enumSafe(party_type, PartyType.WALK_IN), cached_due_amount, fraud_score_json, notes, created_at, updated_at, deleted_at, version, sync)

    fun ProductEntity.toDto() = ProductDto(id, shopId, name, sku, category, unit, buyPrice, sellPrice, lowStockThreshold, cachedStockQty, createdAt, updatedAt, deletedAt, version)
    fun ProductDto.toEntity(sync: SyncStatus) = ProductEntity(id, shop_id, name, sku, category, unit, buy_price ?: 0L, sell_price, low_stock_threshold, cached_stock_qty, created_at, updated_at, deleted_at, version, sync)

    fun MemoEntity.toDto() = MemoDto(id, shopId, memoNumber, memoType.name, partyId, customerNameSnapshot, customerPhoneSnapshot, subtotal, discount, totalAmount, paidAmount, dueAmount, paymentMode.name, paymentChannel.name, status.name, createdByUserId, createdAt, updatedAt, deletedAt, version)
    fun MemoDto.toEntity(sync: SyncStatus) = MemoEntity(id, shop_id, memo_number, enumSafe(memo_type, MemoType.SHORT_LOCAL), party_id, customer_name_snapshot, customer_phone_snapshot, subtotal, discount, total_amount, paid_amount, due_amount, enumSafe(payment_mode, PaymentMode.FULL_CASH), enumSafe(payment_channel, PaymentChannel.CASH), enumSafe(status, MemoStatus.ACTIVE), created_by_user_id, created_at, updated_at, deleted_at, version, sync)

    fun MemoItemEntity.toDto() = MemoItemDto(id, shopId, memoId, productId, itemNameSnapshot, qty, unitBuyPriceSnapshot, unitSellPrice, lineTotal, createdAt, updatedAt, deletedAt, version)
    fun MemoItemDto.toEntity(sync: SyncStatus) = MemoItemEntity(id, shop_id, memo_id, product_id, item_name_snapshot, qty, unit_buy_price_snapshot ?: 0L, unit_sell_price, line_total, created_at, updated_at, deleted_at, version, sync)

    fun CourierOrderEntity.toDto() = CourierOrderDto(id, shopId, memoId, provider.name, invoiceCode, recipientName, recipientPhone, recipientAddress, codAmount, advanceAmount, advanceStatus.name, bookingStatus.name, deliveryStatus, consignmentId, trackingCode, fraudScoreSnapshot, lastStatusSyncAt, createdAt, updatedAt, deletedAt, version)
    fun CourierOrderDto.toEntity(sync: SyncStatus) = CourierOrderEntity(id, shop_id, memo_id, enumSafe(provider, CourierProviderType.STEADFAST), invoice_code, recipient_name, recipient_phone, recipient_address, cod_amount, advance_amount, enumSafe(advance_status, AdvanceStatus.PENDING), enumSafe(booking_status, BookingStatus.DRAFT), delivery_status, consignment_id, tracking_code, fraud_score_snapshot, last_status_sync_at, created_at, updated_at, deleted_at, version, sync)

    fun LedgerEntryEntity.toDto() = LedgerEntryDto(id, shopId, partyId, memoId, entryType.name, amountDelta, dueDelta, paymentChannel.name, note, createdByUserId, createdAt, updatedAt, deletedAt, version)
    fun LedgerEntryDto.toEntity(sync: SyncStatus) = LedgerEntryEntity(id, shop_id, party_id, memo_id, enumSafe(entry_type, LedgerEntryType.MEMO_SALE), amount_delta, due_delta, enumSafe(payment_channel, PaymentChannel.CASH), note, created_by_user_id, created_at, updated_at, deleted_at, version, sync)

    fun StockMovementEntity.toDto() = StockMovementDto(id, shopId, productId, memoId, deltaQty, reason.name, createdByUserId, createdAt, updatedAt, deletedAt, version)
    fun StockMovementDto.toEntity(sync: SyncStatus) = StockMovementEntity(id, shop_id, product_id, memo_id, delta_qty, enumSafe(reason, StockReason.ADJUSTMENT), created_by_user_id, created_at, updated_at, deleted_at, version, sync)

    private inline fun <reified T : Enum<T>> enumSafe(raw: String, fallback: T): T =
        runCatching { enumValueOf<T>(raw) }.getOrDefault(fallback)
}

/**
 * Full JSON Backup/Restore + Excel-safe UTF-8 BOM CSV Exporter (spec §3.2, §10 Phase 3 Task 4).
 */
@Singleton
class BackupAndExportManager @Inject constructor(
    @ApplicationContext private val context: Context,
    private val db: HisabDatabase,
    private val json: Json,
    private val clock: Clock,
) {
    private val dao get() = db.syncAndBackupDao()

    suspend fun exportJsonString(shopId: String): String = withContext(Dispatchers.IO) {
        val bundle = with(DtoMappers) {
            FullShopBackupBundle(
                exportedAtMs = clock.now(),
                shopId = shopId,
                shops = dao.allShops(shopId).map { it.toDto() },
                members = dao.allMembers(shopId).map { it.toDto() },
                subscriptions = listOfNotNull(dao.subscriptionForShop(shopId)?.toDto()),
                parties = dao.allParties(shopId).map { it.toDto() },
                products = dao.allProducts(shopId).map { it.toDto() },
                memos = dao.allMemos(shopId).map { it.toDto() },
                memoItems = dao.allMemoItems(shopId).map { it.toDto() },
                courierOrders = dao.allCourierOrders(shopId).map { it.toDto() },
                ledgerEntries = dao.allLedgerEntries(shopId).map { it.toDto() },
                stockMovements = dao.allStockMovements(shopId).map { it.toDto() },
            )
        }
        json.encodeToString(bundle)
    }

    /**
     * Atomically restores a JSON backup bundle and recomputes every product stock & party due
     * deterministically from the append-only ledgers (Phase 3 Done Criteria: 100% round-trip fidelity).
     */
    suspend fun restoreJsonString(rawJson: String): FullShopBackupBundle = withContext(Dispatchers.IO) {
        val bundle = json.decodeFromString<FullShopBackupBundle>(rawJson)
        require(bundle.shopId.isNotBlank()) { "Backup shopId is empty" }

        db.withTransaction {
            val targetShopId = bundle.shopId
            dao.wipeStockMovements(targetShopId)
            dao.wipeLedgerEntries(targetShopId)
            dao.wipeCourierOrders(targetShopId)
            dao.wipeMemoItems(targetShopId)
            dao.wipeMemos(targetShopId)
            dao.wipeProducts(targetShopId)
            dao.wipeParties(targetShopId)
            dao.wipeSubscriptions(targetShopId)
            dao.wipeMembers(targetShopId)
            dao.wipeShop(targetShopId)

            with(DtoMappers) {
                val st = SyncStatus.PENDING_PUSH
                if (bundle.shops.isNotEmpty()) dao.upsertShops(bundle.shops.map { it.toEntity(st) })
                if (bundle.members.isNotEmpty()) dao.upsertMembers(bundle.members.map { it.toEntity(st) })
                if (bundle.subscriptions.isNotEmpty()) dao.upsertSubscriptions(bundle.subscriptions.map { it.toEntity(st) })
                if (bundle.parties.isNotEmpty()) dao.upsertParties(bundle.parties.map { it.toEntity(st) })
                if (bundle.products.isNotEmpty()) dao.upsertProducts(bundle.products.map { it.toEntity(st) })
                if (bundle.memos.isNotEmpty()) dao.upsertMemos(bundle.memos.map { it.toEntity(st) })
                if (bundle.memoItems.isNotEmpty()) dao.upsertMemoItems(bundle.memoItems.map { it.toEntity(st) })
                if (bundle.courierOrders.isNotEmpty()) dao.upsertCourierOrders(bundle.courierOrders.map { it.toEntity(st) })
                if (bundle.ledgerEntries.isNotEmpty()) dao.insertLedgerIgnore(bundle.ledgerEntries.map { it.toEntity(st) })
                if (bundle.stockMovements.isNotEmpty()) dao.insertStockIgnore(bundle.stockMovements.map { it.toEntity(st) })
            }

            dao.recomputeAllProductStocks(targetShopId)
            dao.recomputeAllPartyDues(targetShopId)
        }
        bundle
    }

    /**
     * UTF-8 BOM CSV export (locked decision A10) so Microsoft Excel renders Bangla cleanly.
     */
    suspend fun buildMemosCsvString(shopId: String, includeCostColumns: Boolean): String =
        withContext(Dispatchers.IO) {
            val memos = dao.allMemos(shopId)
            val sb = StringBuilder()
            sb.append(UTF8_BOM)
            val headers = buildList {
                add("Memo_Number")
                add("Date_Time")
                add("Type")
                add("Status")
                add("Customer_Name")
                add("Customer_Phone")
                add("Subtotal_BDT")
                add("Discount_BDT")
                add("Total_BDT")
                add("Paid_BDT")
                add("Due_BDT")
                add("Payment_Mode")
                add("Channel")
            }
            sb.appendLine(headers.joinToString(",") { csvCell(it) })
            for (m in memos) {
                val row = listOf(
                    m.memoNumber,
                    TimeFmt.dateTime(m.createdAt),
                    m.memoType.name,
                    m.status.name,
                    m.customerNameSnapshot,
                    m.customerPhoneSnapshot,
                    Money.toInput(m.subtotal),
                    Money.toInput(m.discount),
                    Money.toInput(m.totalAmount),
                    Money.toInput(m.paidAmount),
                    Money.toInput(m.dueAmount),
                    m.paymentMode.name,
                    m.paymentChannel.name,
                )
                sb.appendLine(row.joinToString(",") { csvCell(it) })
            }

            if (includeCostColumns) {
                // Append product stock summary sheet section below a blank separator
                val products = dao.allProducts(shopId).filter { it.deletedAt == null }
                sb.appendLine()
                sb.appendLine("Product_Name,Category,SKU,Unit,Buy_BDT,Sell_BDT,Stock_Qty")
                for (p in products) {
                    val pRow = listOf(
                        p.name,
                        p.category,
                        p.sku,
                        p.unit,
                        Money.toInput(p.buyPrice),
                        Money.toInput(p.sellPrice),
                        Qty.format(p.cachedStockQty),
                    )
                    sb.appendLine(pRow.joinToString(",") { csvCell(it) })
                }
            }
            sb.toString()
        }

    suspend fun exportJsonShareIntent(shopId: String): Intent = withContext(Dispatchers.IO) {
        val content = exportJsonString(shopId)
        val file = writeExportFile("HisabBook_Backup_${clock.now()}.json", content)
        shareFileIntent(file, "application/json", "Hisab Book Full JSON Backup")
    }

    suspend fun exportCsvShareIntent(shopId: String, includeCostColumns: Boolean): Intent =
        withContext(Dispatchers.IO) {
            val content = buildMemosCsvString(shopId, includeCostColumns)
            val file = writeExportFile("HisabBook_Export_${clock.now()}.csv", content)
            shareFileIntent(file, "text/csv", "Hisab Book Excel CSV Export")
        }

    private fun writeExportFile(fileName: String, content: String): File {
        val dir = File(context.cacheDir, "exports").apply { mkdirs() }
        val file = File(dir, fileName)
        file.writeText(content, Charsets.UTF_8)
        return file
    }

    private fun shareFileIntent(file: File, mimeType: String, subject: String): Intent {
        val uri: Uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        return Intent(Intent.ACTION_SEND).apply {
            type = mimeType
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_SUBJECT, subject)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        }
    }

    companion object {
        const val UTF8_BOM = "\uFEFF"

        fun csvCell(raw: String): String {
            val needsQuotes = raw.contains(',') || raw.contains('"') || raw.contains('\n') || raw.contains('\r')
            if (!needsQuotes) return raw
            return "\"" + raw.replace("\"", "\"\"") + "\""
        }
    }
}
