package com.rikodev.business.book.android.core.database.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.rikodev.business.book.android.core.database.entity.AiAuditLogEntity
import com.rikodev.business.book.android.core.database.entity.CourierOrderEntity
import com.rikodev.business.book.android.core.database.entity.LedgerEntryEntity
import com.rikodev.business.book.android.core.database.entity.MemoEntity
import com.rikodev.business.book.android.core.database.entity.MemoItemEntity
import com.rikodev.business.book.android.core.database.entity.PartyEntity
import com.rikodev.business.book.android.core.database.entity.ProductEntity
import com.rikodev.business.book.android.core.database.entity.ShopEntity
import com.rikodev.business.book.android.core.database.entity.ShopMemberEntity
import com.rikodev.business.book.android.core.database.entity.SmsQueueEntity
import com.rikodev.business.book.android.core.database.entity.SmsStatus
import com.rikodev.business.book.android.core.database.entity.StockMovementEntity
import com.rikodev.business.book.android.core.database.entity.SubscriptionEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface SmsQueueDao {
    @Query("SELECT * FROM sms_queue WHERE shop_id = :shopId ORDER BY created_at DESC LIMIT :limit")
    fun observeRecent(shopId: String, limit: Int = 50): Flow<List<SmsQueueEntity>>

    @Query(
        """SELECT * FROM sms_queue
           WHERE status IN ('QUEUED', 'FAILED') AND retry_count < 3 AND scheduled_at <= :now
           ORDER BY scheduled_at ASC LIMIT :limit""",
    )
    suspend fun readyToSend(now: Long, limit: Int = 25): List<SmsQueueEntity>

    @Query("SELECT * FROM sms_queue WHERE id = :id")
    suspend fun byId(id: String): SmsQueueEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(item: SmsQueueEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(items: List<SmsQueueEntity>)

    @Query("UPDATE sms_queue SET status = :status, retry_count = :retryCount, updated_at = :now WHERE id = :id")
    suspend fun updateStatus(id: String, status: SmsStatus, retryCount: Int, now: Long)

    @Query("UPDATE sms_queue SET status = 'QUEUED', retry_count = 0, scheduled_at = :now, updated_at = :now WHERE id = :id")
    suspend fun resetForRetry(id: String, now: Long)
}

/**
 * Bulk export/restore, staff management, tamper alerts, and DeltaSyncEngine queries.
 * Separation keeps day-to-day UI DAOs clean and prevents accidental hard-delete exposure.
 */
@Dao
interface SyncAndBackupDao {
    // --- Shop members & subscriptions ---
    @Query("SELECT * FROM shop_members WHERE shop_id = :shopId AND deleted_at IS NULL ORDER BY created_at ASC")
    fun observeMembers(shopId: String): Flow<List<ShopMemberEntity>>

    @Query("SELECT * FROM shop_members WHERE shop_id = :shopId")
    suspend fun allMembers(shopId: String): List<ShopMemberEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertMembers(members: List<ShopMemberEntity>)

    @Query("SELECT * FROM subscriptions WHERE shop_id = :shopId LIMIT 1")
    suspend fun subscriptionForShop(shopId: String): SubscriptionEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertSubscriptions(subs: List<SubscriptionEntity>)

    // --- Security / Tamper Audit Alerts ---
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertAuditLog(log: AiAuditLogEntity)

    @Query("SELECT * FROM ai_audit_logs WHERE shop_id = :shopId AND action_type = 'STAFF_TAMPER_BLOCKED' ORDER BY executed_at DESC LIMIT :limit")
    fun observeTamperAlerts(shopId: String, limit: Int = 20): Flow<List<AiAuditLogEntity>>

    // --- Full Snapshot Read (Backup & CSV) ---
    @Query("SELECT * FROM shops WHERE id = :shopId")
    suspend fun allShops(shopId: String): List<ShopEntity>

    @Query("SELECT * FROM parties WHERE shop_id = :shopId")
    suspend fun allParties(shopId: String): List<PartyEntity>

    @Query("SELECT * FROM products WHERE shop_id = :shopId")
    suspend fun allProducts(shopId: String): List<ProductEntity>

    @Query("SELECT * FROM memos WHERE shop_id = :shopId ORDER BY created_at ASC")
    suspend fun allMemos(shopId: String): List<MemoEntity>

    @Query("SELECT * FROM memo_items WHERE shop_id = :shopId")
    suspend fun allMemoItems(shopId: String): List<MemoItemEntity>

    @Query("SELECT * FROM courier_orders WHERE shop_id = :shopId ORDER BY created_at ASC")
    suspend fun allCourierOrders(shopId: String): List<CourierOrderEntity>

    @Query("SELECT * FROM ledger_entries WHERE shop_id = :shopId ORDER BY created_at ASC")
    suspend fun allLedgerEntries(shopId: String): List<LedgerEntryEntity>

    @Query("SELECT * FROM stock_movements WHERE shop_id = :shopId ORDER BY created_at ASC")
    suspend fun allStockMovements(shopId: String): List<StockMovementEntity>

    // --- Pending Push queries (DeltaSyncEngine) ---
    @Query("SELECT * FROM shops WHERE id = :shopId AND sync_status = 'PENDING_PUSH'")
    suspend fun pendingShops(shopId: String): List<ShopEntity>

    @Query("SELECT * FROM shop_members WHERE shop_id = :shopId AND sync_status = 'PENDING_PUSH'")
    suspend fun pendingMembers(shopId: String): List<ShopMemberEntity>

    @Query("SELECT * FROM subscriptions WHERE shop_id = :shopId AND sync_status = 'PENDING_PUSH'")
    suspend fun pendingSubscriptions(shopId: String): List<SubscriptionEntity>

    @Query("SELECT * FROM parties WHERE shop_id = :shopId AND sync_status = 'PENDING_PUSH'")
    suspend fun pendingParties(shopId: String): List<PartyEntity>

    @Query("SELECT * FROM products WHERE shop_id = :shopId AND sync_status = 'PENDING_PUSH'")
    suspend fun pendingProducts(shopId: String): List<ProductEntity>

    @Query("SELECT * FROM memos WHERE shop_id = :shopId AND sync_status = 'PENDING_PUSH'")
    suspend fun pendingMemos(shopId: String): List<MemoEntity>

    @Query("SELECT * FROM memo_items WHERE shop_id = :shopId AND sync_status = 'PENDING_PUSH'")
    suspend fun pendingMemoItems(shopId: String): List<MemoItemEntity>

    @Query("SELECT * FROM courier_orders WHERE shop_id = :shopId AND sync_status = 'PENDING_PUSH'")
    suspend fun pendingCourierOrders(shopId: String): List<CourierOrderEntity>

    @Query("SELECT * FROM ledger_entries WHERE shop_id = :shopId AND sync_status = 'PENDING_PUSH'")
    suspend fun pendingLedgerEntries(shopId: String): List<LedgerEntryEntity>

    @Query("SELECT * FROM stock_movements WHERE shop_id = :shopId AND sync_status = 'PENDING_PUSH'")
    suspend fun pendingStockMovements(shopId: String): List<StockMovementEntity>

    @Query(
        """SELECT
             (SELECT COUNT(*) FROM parties WHERE shop_id = :shopId AND sync_status = 'PENDING_PUSH') +
             (SELECT COUNT(*) FROM products WHERE shop_id = :shopId AND sync_status = 'PENDING_PUSH') +
             (SELECT COUNT(*) FROM memos WHERE shop_id = :shopId AND sync_status = 'PENDING_PUSH') +
             (SELECT COUNT(*) FROM courier_orders WHERE shop_id = :shopId AND sync_status = 'PENDING_PUSH') +
             (SELECT COUNT(*) FROM ledger_entries WHERE shop_id = :shopId AND sync_status = 'PENDING_PUSH') +
             (SELECT COUNT(*) FROM stock_movements WHERE shop_id = :shopId AND sync_status = 'PENDING_PUSH')""",
    )
    fun observePendingSyncCount(shopId: String): Flow<Int>

    // --- Mark SYNCED (guarded by updated_at <= pushedAt so concurrent local edits stay PENDING_PUSH) ---
    @Query("UPDATE shops SET sync_status = 'SYNCED' WHERE id IN (:ids) AND updated_at <= :pushedAt")
    suspend fun markShopsSynced(ids: List<String>, pushedAt: Long)

    @Query("UPDATE shop_members SET sync_status = 'SYNCED' WHERE id IN (:ids) AND updated_at <= :pushedAt")
    suspend fun markMembersSynced(ids: List<String>, pushedAt: Long)

    @Query("UPDATE subscriptions SET sync_status = 'SYNCED' WHERE id IN (:ids) AND updated_at <= :pushedAt")
    suspend fun markSubscriptionsSynced(ids: List<String>, pushedAt: Long)

    @Query("UPDATE parties SET sync_status = 'SYNCED' WHERE id IN (:ids) AND updated_at <= :pushedAt")
    suspend fun markPartiesSynced(ids: List<String>, pushedAt: Long)

    @Query("UPDATE products SET sync_status = 'SYNCED' WHERE id IN (:ids) AND updated_at <= :pushedAt")
    suspend fun markProductsSynced(ids: List<String>, pushedAt: Long)

    @Query("UPDATE memos SET sync_status = 'SYNCED' WHERE id IN (:ids) AND updated_at <= :pushedAt")
    suspend fun markMemosSynced(ids: List<String>, pushedAt: Long)

    @Query("UPDATE memo_items SET sync_status = 'SYNCED' WHERE id IN (:ids) AND updated_at <= :pushedAt")
    suspend fun markMemoItemsSynced(ids: List<String>, pushedAt: Long)

    @Query("UPDATE courier_orders SET sync_status = 'SYNCED' WHERE id IN (:ids) AND updated_at <= :pushedAt")
    suspend fun markCourierOrdersSynced(ids: List<String>, pushedAt: Long)

    @Query("UPDATE ledger_entries SET sync_status = 'SYNCED' WHERE id IN (:ids)")
    suspend fun markLedgerSynced(ids: List<String>)

    @Query("UPDATE stock_movements SET sync_status = 'SYNCED' WHERE id IN (:ids)")
    suspend fun markStockSynced(ids: List<String>)

    // --- Remote Pull & Restore Upserts ---
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertShops(items: List<ShopEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertParties(items: List<PartyEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertProducts(items: List<ProductEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertMemos(items: List<MemoEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertMemoItems(items: List<MemoItemEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertCourierOrders(items: List<CourierOrderEntity>)

    /** Append-only tables use IGNORE on UUID PK so immutable history rows are never overwritten. */
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertLedgerIgnore(items: List<LedgerEntryEntity>)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertStockIgnore(items: List<StockMovementEntity>)

    // --- Deterministic Full Shop Cache Recompute (after sync pull or JSON restore) ---
    @Query(
        """UPDATE products SET
             cached_stock_qty = COALESCE((SELECT SUM(sm.delta_qty) FROM stock_movements sm WHERE sm.product_id = products.id), 0)
           WHERE shop_id = :shopId""",
    )
    suspend fun recomputeAllProductStocks(shopId: String)

    @Query(
        """UPDATE parties SET
             cached_due_amount = COALESCE((SELECT SUM(le.due_delta) FROM ledger_entries le WHERE le.party_id = parties.id), 0)
           WHERE shop_id = :shopId""",
    )
    suspend fun recomputeAllPartyDues(shopId: String)

    // --- Wipe shop rows ONLY inside atomic Full JSON Backup Restore ---
    @Query("DELETE FROM stock_movements WHERE shop_id = :shopId")
    suspend fun wipeStockMovements(shopId: String)

    @Query("DELETE FROM ledger_entries WHERE shop_id = :shopId")
    suspend fun wipeLedgerEntries(shopId: String)

    @Query("DELETE FROM courier_orders WHERE shop_id = :shopId")
    suspend fun wipeCourierOrders(shopId: String)

    @Query("DELETE FROM memo_items WHERE shop_id = :shopId")
    suspend fun wipeMemoItems(shopId: String)

    @Query("DELETE FROM memos WHERE shop_id = :shopId")
    suspend fun wipeMemos(shopId: String)

    @Query("DELETE FROM products WHERE shop_id = :shopId")
    suspend fun wipeProducts(shopId: String)

    @Query("DELETE FROM parties WHERE shop_id = :shopId")
    suspend fun wipeParties(shopId: String)

    @Query("DELETE FROM subscriptions WHERE shop_id = :shopId")
    suspend fun wipeSubscriptions(shopId: String)

    @Query("DELETE FROM shop_members WHERE shop_id = :shopId")
    suspend fun wipeMembers(shopId: String)

    @Query("DELETE FROM shops WHERE id = :shopId")
    suspend fun wipeShop(shopId: String)
}
