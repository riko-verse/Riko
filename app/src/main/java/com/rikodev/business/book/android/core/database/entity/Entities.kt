package com.rikodev.business.book.android.core.database.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

/*
 * Room mirror of the Supabase schema (spec §7.1).
 * Money columns are Long poisha (×100) — locked decision, deviates from the spec's Double.
 * Every synced row carries: id, shop_id, created_at, updated_at, deleted_at, version, sync_status.
 */

@Entity(tableName = "shops")
data class ShopEntity(
    @PrimaryKey val id: String,
    @ColumnInfo(name = "shop_id") val shopId: String,
    val name: String,
    val phone: String = "",
    val address: String = "",
    @ColumnInfo(name = "cutoff_time_hhmm") val cutoffTimeHhmm: String = "16:00",
    @ColumnInfo(name = "cutoff_lead_mins") val cutoffLeadMins: Int = 120,
    @ColumnInfo(name = "currency_symbol") val currencySymbol: String = "৳",
    @ColumnInfo(name = "owner_user_id") val ownerUserId: String,
    @ColumnInfo(name = "created_at") val createdAt: Long,
    @ColumnInfo(name = "updated_at") val updatedAt: Long,
    @ColumnInfo(name = "deleted_at") val deletedAt: Long? = null,
    val version: Int = 1,
    @ColumnInfo(name = "sync_status") val syncStatus: SyncStatus = SyncStatus.PENDING_PUSH,
)

@Entity(
    tableName = "shop_members",
    indices = [Index(value = ["shop_id", "user_id"], unique = true)],
)
data class ShopMemberEntity(
    @PrimaryKey val id: String,
    @ColumnInfo(name = "shop_id") val shopId: String,
    @ColumnInfo(name = "user_id") val userId: String,
    @ColumnInfo(name = "display_name") val displayName: String,
    val role: MemberRole,
    @ColumnInfo(name = "can_view_profit") val canViewProfit: Boolean,
    @ColumnInfo(name = "edit_lock_minutes") val editLockMinutes: Int = 15,
    @ColumnInfo(name = "is_active") val isActive: Boolean = true,
    @ColumnInfo(name = "created_at") val createdAt: Long,
    @ColumnInfo(name = "updated_at") val updatedAt: Long,
    @ColumnInfo(name = "deleted_at") val deletedAt: Long? = null,
    val version: Int = 1,
    @ColumnInfo(name = "sync_status") val syncStatus: SyncStatus = SyncStatus.PENDING_PUSH,
)

@Entity(tableName = "subscriptions", indices = [Index("shop_id")])
data class SubscriptionEntity(
    @PrimaryKey val id: String,
    @ColumnInfo(name = "shop_id") val shopId: String,
    val plan: PlanTier = PlanTier.FREE,
    val status: SubscriptionStatus = SubscriptionStatus.ACTIVE,
    @ColumnInfo(name = "expires_at") val expiresAt: Long? = null,
    @ColumnInfo(name = "offline_grace_until") val offlineGraceUntil: Long? = null,
    @ColumnInfo(name = "license_key_hash") val licenseKeyHash: String? = null,
    @ColumnInfo(name = "entitlements_json") val entitlementsJson: String = "{}",
    @ColumnInfo(name = "created_at") val createdAt: Long,
    @ColumnInfo(name = "updated_at") val updatedAt: Long,
    @ColumnInfo(name = "deleted_at") val deletedAt: Long? = null,
    val version: Int = 1,
    @ColumnInfo(name = "sync_status") val syncStatus: SyncStatus = SyncStatus.PENDING_PUSH,
)

@Entity(
    tableName = "parties",
    indices = [Index("shop_id"), Index("phone"), Index("name")],
)
data class PartyEntity(
    @PrimaryKey val id: String,
    @ColumnInfo(name = "shop_id") val shopId: String,
    val name: String,
    val phone: String = "",
    val address: String = "",
    @ColumnInfo(name = "party_type") val partyType: PartyType = PartyType.WALK_IN,
    /** Derived: Σ ledger_entries.due_delta for this party. Never edited directly. */
    @ColumnInfo(name = "cached_due_amount") val cachedDueAmount: Long = 0,
    @ColumnInfo(name = "fraud_score_json") val fraudScoreJson: String? = null,
    val notes: String = "",
    @ColumnInfo(name = "created_at") val createdAt: Long,
    @ColumnInfo(name = "updated_at") val updatedAt: Long,
    @ColumnInfo(name = "deleted_at") val deletedAt: Long? = null,
    val version: Int = 1,
    @ColumnInfo(name = "sync_status") val syncStatus: SyncStatus = SyncStatus.PENDING_PUSH,
)

@Entity(
    tableName = "products",
    indices = [Index("shop_id"), Index("category"), Index("name")],
)
data class ProductEntity(
    @PrimaryKey val id: String,
    @ColumnInfo(name = "shop_id") val shopId: String,
    val name: String,
    val sku: String = "",
    val category: String = "",
    val unit: String = "pcs",
    /** Hidden from STAFF in UI and (Phase 4) by Supabase RLS. */
    @ColumnInfo(name = "buy_price") val buyPrice: Long = 0,
    @ColumnInfo(name = "sell_price") val sellPrice: Long = 0,
    @ColumnInfo(name = "low_stock_threshold") val lowStockThreshold: Double = 0.0,
    /** Derived: Σ stock_movements.delta_qty for this product. Never edited directly. */
    @ColumnInfo(name = "cached_stock_qty") val cachedStockQty: Double = 0.0,
    @ColumnInfo(name = "created_at") val createdAt: Long,
    @ColumnInfo(name = "updated_at") val updatedAt: Long,
    @ColumnInfo(name = "deleted_at") val deletedAt: Long? = null,
    val version: Int = 1,
    @ColumnInfo(name = "sync_status") val syncStatus: SyncStatus = SyncStatus.PENDING_PUSH,
)

@Entity(
    tableName = "memos",
    indices = [
        Index("shop_id"),
        Index(value = ["memo_number"], unique = true),
        Index("party_id"),
        Index("created_at"),
    ],
)
data class MemoEntity(
    @PrimaryKey val id: String,
    @ColumnInfo(name = "shop_id") val shopId: String,
    @ColumnInfo(name = "memo_number") val memoNumber: String,
    @ColumnInfo(name = "memo_type") val memoType: MemoType = MemoType.SHORT_LOCAL,
    @ColumnInfo(name = "party_id") val partyId: String? = null,
    @ColumnInfo(name = "customer_name_snapshot") val customerNameSnapshot: String = "",
    @ColumnInfo(name = "customer_phone_snapshot") val customerPhoneSnapshot: String = "",
    val subtotal: Long,
    val discount: Long = 0,
    @ColumnInfo(name = "total_amount") val totalAmount: Long,
    @ColumnInfo(name = "paid_amount") val paidAmount: Long,
    @ColumnInfo(name = "due_amount") val dueAmount: Long,
    @ColumnInfo(name = "payment_mode") val paymentMode: PaymentMode,
    @ColumnInfo(name = "payment_channel") val paymentChannel: PaymentChannel = PaymentChannel.CASH,
    val status: MemoStatus = MemoStatus.ACTIVE,
    @ColumnInfo(name = "created_by_user_id") val createdByUserId: String,
    @ColumnInfo(name = "created_at") val createdAt: Long,
    @ColumnInfo(name = "updated_at") val updatedAt: Long,
    @ColumnInfo(name = "deleted_at") val deletedAt: Long? = null,
    val version: Int = 1,
    @ColumnInfo(name = "sync_status") val syncStatus: SyncStatus = SyncStatus.PENDING_PUSH,
)

@Entity(
    tableName = "memo_items",
    indices = [Index("memo_id"), Index("product_id"), Index("shop_id")],
)
data class MemoItemEntity(
    @PrimaryKey val id: String,
    @ColumnInfo(name = "shop_id") val shopId: String,
    @ColumnInfo(name = "memo_id") val memoId: String,
    /** null = Quick Custom Item (does not touch catalog stock). */
    @ColumnInfo(name = "product_id") val productId: String? = null,
    @ColumnInfo(name = "item_name_snapshot") val itemNameSnapshot: String,
    val qty: Double,
    /** Copied at sale time so later buy-price edits never distort historical profit. */
    @ColumnInfo(name = "unit_buy_price_snapshot") val unitBuyPriceSnapshot: Long = 0,
    @ColumnInfo(name = "unit_sell_price") val unitSellPrice: Long,
    @ColumnInfo(name = "line_total") val lineTotal: Long,
    @ColumnInfo(name = "created_at") val createdAt: Long,
    @ColumnInfo(name = "updated_at") val updatedAt: Long,
    @ColumnInfo(name = "deleted_at") val deletedAt: Long? = null,
    val version: Int = 1,
    @ColumnInfo(name = "sync_status") val syncStatus: SyncStatus = SyncStatus.PENDING_PUSH,
)

@Entity(
    tableName = "courier_orders",
    indices = [
        Index("shop_id"),
        Index(value = ["invoice_code"], unique = true),
        Index("memo_id"),
        Index("booking_status"),
    ],
)
data class CourierOrderEntity(
    @PrimaryKey val id: String,
    @ColumnInfo(name = "shop_id") val shopId: String,
    @ColumnInfo(name = "memo_id") val memoId: String? = null,
    val provider: CourierProviderType = CourierProviderType.STEADFAST,
    @ColumnInfo(name = "invoice_code") val invoiceCode: String,
    @ColumnInfo(name = "recipient_name") val recipientName: String,
    @ColumnInfo(name = "recipient_phone") val recipientPhone: String,
    @ColumnInfo(name = "recipient_address") val recipientAddress: String,
    @ColumnInfo(name = "cod_amount") val codAmount: Long,
    @ColumnInfo(name = "advance_amount") val advanceAmount: Long = 0,
    @ColumnInfo(name = "advance_status") val advanceStatus: AdvanceStatus = AdvanceStatus.PENDING,
    @ColumnInfo(name = "booking_status") val bookingStatus: BookingStatus = BookingStatus.DRAFT,
    @ColumnInfo(name = "delivery_status") val deliveryStatus: String? = null,
    @ColumnInfo(name = "consignment_id") val consignmentId: String? = null,
    @ColumnInfo(name = "tracking_code") val trackingCode: String? = null,
    @ColumnInfo(name = "fraud_score_snapshot") val fraudScoreSnapshot: String? = null,
    @ColumnInfo(name = "last_status_sync_at") val lastStatusSyncAt: Long? = null,
    @ColumnInfo(name = "created_at") val createdAt: Long,
    @ColumnInfo(name = "updated_at") val updatedAt: Long,
    @ColumnInfo(name = "deleted_at") val deletedAt: Long? = null,
    val version: Int = 1,
    @ColumnInfo(name = "sync_status") val syncStatus: SyncStatus = SyncStatus.PENDING_PUSH,
)

/**
 * Append-only money ledger. Rows are never updated or deleted.
 * amount_delta = cash movement (+in / -out).
 * due_delta = change in the party's receivable (+owes more / -owes less).
 * `due_delta` is an addition to the spec so party dues are recomputable purely from ledger sums.
 */
@Entity(
    tableName = "ledger_entries",
    indices = [Index("shop_id"), Index("party_id"), Index("memo_id"), Index("created_at"), Index("entry_type")],
)
data class LedgerEntryEntity(
    @PrimaryKey val id: String,
    @ColumnInfo(name = "shop_id") val shopId: String,
    @ColumnInfo(name = "party_id") val partyId: String? = null,
    @ColumnInfo(name = "memo_id") val memoId: String? = null,
    @ColumnInfo(name = "entry_type") val entryType: LedgerEntryType,
    @ColumnInfo(name = "amount_delta") val amountDelta: Long,
    @ColumnInfo(name = "due_delta") val dueDelta: Long = 0,
    @ColumnInfo(name = "payment_channel") val paymentChannel: PaymentChannel = PaymentChannel.CASH,
    val note: String = "",
    @ColumnInfo(name = "created_by_user_id") val createdByUserId: String,
    @ColumnInfo(name = "created_at") val createdAt: Long,
    @ColumnInfo(name = "updated_at") val updatedAt: Long,
    @ColumnInfo(name = "deleted_at") val deletedAt: Long? = null,
    val version: Int = 1,
    @ColumnInfo(name = "sync_status") val syncStatus: SyncStatus = SyncStatus.PENDING_PUSH,
)

/** Append-only stock ledger. Rows are never updated or deleted. */
@Entity(
    tableName = "stock_movements",
    indices = [Index("shop_id"), Index("product_id"), Index("memo_id"), Index("created_at")],
)
data class StockMovementEntity(
    @PrimaryKey val id: String,
    @ColumnInfo(name = "shop_id") val shopId: String,
    @ColumnInfo(name = "product_id") val productId: String,
    @ColumnInfo(name = "memo_id") val memoId: String? = null,
    @ColumnInfo(name = "delta_qty") val deltaQty: Double,
    val reason: StockReason,
    @ColumnInfo(name = "created_by_user_id") val createdByUserId: String,
    @ColumnInfo(name = "created_at") val createdAt: Long,
    @ColumnInfo(name = "updated_at") val updatedAt: Long,
    @ColumnInfo(name = "deleted_at") val deletedAt: Long? = null,
    val version: Int = 1,
    @ColumnInfo(name = "sync_status") val syncStatus: SyncStatus = SyncStatus.PENDING_PUSH,
)

@Entity(tableName = "sms_queue", indices = [Index("shop_id"), Index("status")])
data class SmsQueueEntity(
    @PrimaryKey val id: String,
    @ColumnInfo(name = "shop_id") val shopId: String,
    @ColumnInfo(name = "recipient_phone") val recipientPhone: String,
    @ColumnInfo(name = "message_body") val messageBody: String,
    @ColumnInfo(name = "sms_type") val smsType: String,
    @ColumnInfo(name = "sim_slot") val simSlot: Int = 0,
    val status: SmsStatus = SmsStatus.QUEUED,
    @ColumnInfo(name = "retry_count") val retryCount: Int = 0,
    @ColumnInfo(name = "scheduled_at") val scheduledAt: Long,
    @ColumnInfo(name = "created_at") val createdAt: Long,
    @ColumnInfo(name = "updated_at") val updatedAt: Long,
)

@Entity(tableName = "ai_auth_keys", indices = [Index("shop_id")])
data class AiAuthKeyEntity(
    @PrimaryKey val id: String,
    @ColumnInfo(name = "shop_id") val shopId: String,
    @ColumnInfo(name = "key_label") val keyLabel: String,
    @ColumnInfo(name = "key_hash") val keyHash: String,
    @ColumnInfo(name = "scopes_json") val scopesJson: String = "[]",
    @ColumnInfo(name = "expires_at") val expiresAt: Long? = null,
    @ColumnInfo(name = "revoked_at") val revokedAt: Long? = null,
    @ColumnInfo(name = "created_at") val createdAt: Long,
)

@Entity(tableName = "ai_pending_actions", indices = [Index("shop_id"), Index("status")])
data class AiPendingActionEntity(
    @PrimaryKey val id: String,
    @ColumnInfo(name = "shop_id") val shopId: String,
    val source: AiSource,
    @ColumnInfo(name = "action_type") val actionType: String,
    @ColumnInfo(name = "payload_json") val payloadJson: String,
    @ColumnInfo(name = "diff_preview_json") val diffPreviewJson: String,
    @ColumnInfo(name = "risk_tier") val riskTier: AiRiskTier,
    val status: AiActionStatus = AiActionStatus.PENDING,
    @ColumnInfo(name = "expires_at") val expiresAt: Long,
    @ColumnInfo(name = "created_at") val createdAt: Long,
)

@Entity(tableName = "ai_audit_logs", indices = [Index("shop_id"), Index("executed_at")])
data class AiAuditLogEntity(
    @PrimaryKey val id: String,
    @ColumnInfo(name = "shop_id") val shopId: String,
    @ColumnInfo(name = "action_id") val actionId: String?,
    val source: AiSource,
    @ColumnInfo(name = "key_label") val keyLabel: String?,
    @ColumnInfo(name = "action_type") val actionType: String,
    @ColumnInfo(name = "before_snapshot_json") val beforeSnapshotJson: String?,
    @ColumnInfo(name = "after_snapshot_json") val afterSnapshotJson: String?,
    val outcome: String,
    @ColumnInfo(name = "executed_at") val executedAt: Long,
)
