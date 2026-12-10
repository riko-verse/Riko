package com.rikodev.business.book.android.core.database.dao

import androidx.room.Dao
import androidx.room.Embedded
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Relation
import androidx.room.Transaction
import androidx.room.Update
import com.rikodev.business.book.android.core.database.entity.CourierOrderEntity
import com.rikodev.business.book.android.core.database.entity.LedgerEntryEntity
import com.rikodev.business.book.android.core.database.entity.MemoEntity
import com.rikodev.business.book.android.core.database.entity.MemoItemEntity
import com.rikodev.business.book.android.core.database.entity.MemoStatus
import com.rikodev.business.book.android.core.database.entity.StockMovementEntity
import kotlinx.coroutines.flow.Flow

data class MemoWithItems(
    @Embedded val memo: MemoEntity,
    @Relation(parentColumn = "id", entityColumn = "memo_id")
    val items: List<MemoItemEntity>,
)

/** Per-day aggregate row; `day` = local epoch-day. */
data class DayAmount(val day: Long, val amount: Long)

@Dao
interface MemoDao {
    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertMemo(memo: MemoEntity)

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertItems(items: List<MemoItemEntity>)

    @Query("SELECT * FROM memos WHERE id = :id")
    suspend fun byId(id: String): MemoEntity?

    @Transaction
    @Query("SELECT * FROM memos WHERE id = :id")
    suspend fun withItems(id: String): MemoWithItems?

    @Transaction
    @Query("SELECT * FROM memos WHERE id = :id")
    fun observeWithItems(id: String): Flow<MemoWithItems?>

    @Query("SELECT * FROM memos WHERE shop_id = :shopId AND deleted_at IS NULL ORDER BY created_at DESC LIMIT :limit")
    fun observeRecent(shopId: String, limit: Int): Flow<List<MemoEntity>>

    @Query("SELECT COUNT(*) FROM memos WHERE memo_number LIKE :prefix || '%'")
    suspend fun countWithPrefix(prefix: String): Int

    @Query("SELECT EXISTS(SELECT 1 FROM memos WHERE memo_number = :number)")
    suspend fun numberExists(number: String): Boolean

    @Query(
        """UPDATE memos SET status = :status, updated_at = :now, version = version + 1, sync_status = 'PENDING_PUSH'
           WHERE id = :id""",
    )
    suspend fun updateStatus(id: String, status: MemoStatus, now: Long)

    @Query(
        """SELECT COALESCE(SUM(total_amount), 0) FROM memos
           WHERE shop_id = :shopId AND status = 'ACTIVE' AND deleted_at IS NULL
             AND created_at >= :from AND created_at < :to""",
    )
    fun observeSales(shopId: String, from: Long, to: Long): Flow<Long>

    /**
     * Gross profit = Σ(line_total − qty × unit_buy_snapshot) − Σ discount, active memos only.
     * Never exposed to STAFF (UI guard now, RLS in Phase 4).
     */
    @Query(
        """SELECT
             COALESCE((SELECT SUM(mi.line_total - CAST(ROUND(mi.qty * mi.unit_buy_price_snapshot) AS INTEGER))
                       FROM memo_items mi JOIN memos m ON m.id = mi.memo_id
                       WHERE m.shop_id = :shopId AND m.status = 'ACTIVE' AND m.deleted_at IS NULL
                         AND m.created_at >= :from AND m.created_at < :to), 0)
           - COALESCE((SELECT SUM(m2.discount) FROM memos m2
                       WHERE m2.shop_id = :shopId AND m2.status = 'ACTIVE' AND m2.deleted_at IS NULL
                         AND m2.created_at >= :from AND m2.created_at < :to), 0)""",
    )
    fun observeGrossProfit(shopId: String, from: Long, to: Long): Flow<Long>

    @Query(
        """SELECT (created_at + :tzOffsetMs) / 86400000 AS day, COALESCE(SUM(total_amount), 0) AS amount
           FROM memos WHERE shop_id = :shopId AND status = 'ACTIVE' AND deleted_at IS NULL
             AND created_at >= :from AND created_at < :to
           GROUP BY day ORDER BY day""",
    )
    fun observeDailySales(shopId: String, from: Long, to: Long, tzOffsetMs: Long): Flow<List<DayAmount>>

    @Query(
        """SELECT (m.created_at + :tzOffsetMs) / 86400000 AS day,
                  COALESCE(SUM(mi.line_total - CAST(ROUND(mi.qty * mi.unit_buy_price_snapshot) AS INTEGER)), 0) AS amount
           FROM memo_items mi JOIN memos m ON m.id = mi.memo_id
           WHERE m.shop_id = :shopId AND m.status = 'ACTIVE' AND m.deleted_at IS NULL
             AND m.created_at >= :from AND m.created_at < :to
           GROUP BY day ORDER BY day""",
    )
    fun observeDailyItemProfit(shopId: String, from: Long, to: Long, tzOffsetMs: Long): Flow<List<DayAmount>>

    @Query(
        """SELECT (created_at + :tzOffsetMs) / 86400000 AS day, COALESCE(SUM(discount), 0) AS amount
           FROM memos WHERE shop_id = :shopId AND status = 'ACTIVE' AND deleted_at IS NULL
             AND created_at >= :from AND created_at < :to
           GROUP BY day ORDER BY day""",
    )
    fun observeDailyDiscount(shopId: String, from: Long, to: Long, tzOffsetMs: Long): Flow<List<DayAmount>>
}

@Dao
interface LedgerDao {
    /** Append-only: there is intentionally no @Update or @Delete on this DAO. */
    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insert(entry: LedgerEntryEntity)

    @Query("SELECT * FROM ledger_entries WHERE shop_id = :shopId ORDER BY created_at DESC LIMIT :limit")
    fun observeRecent(shopId: String, limit: Int): Flow<List<LedgerEntryEntity>>

    @Query("SELECT * FROM ledger_entries WHERE party_id = :partyId ORDER BY created_at DESC")
    fun observeForParty(partyId: String): Flow<List<LedgerEntryEntity>>

    @Query(
        """SELECT * FROM ledger_entries WHERE shop_id = :shopId AND entry_type = 'EXPENSE'
             AND created_at >= :from AND created_at < :to ORDER BY created_at DESC""",
    )
    fun observeExpenses(shopId: String, from: Long, to: Long): Flow<List<LedgerEntryEntity>>

    /** Expenses as a positive number for the range. */
    @Query(
        """SELECT COALESCE(-SUM(amount_delta), 0) FROM ledger_entries
           WHERE shop_id = :shopId AND entry_type = 'EXPENSE' AND created_at >= :from AND created_at < :to""",
    )
    fun observeExpenseTotal(shopId: String, from: Long, to: Long): Flow<Long>

    @Query(
        """SELECT (created_at + :tzOffsetMs) / 86400000 AS day, COALESCE(-SUM(amount_delta), 0) AS amount
           FROM ledger_entries WHERE shop_id = :shopId AND entry_type = 'EXPENSE'
             AND created_at >= :from AND created_at < :to
           GROUP BY day ORDER BY day""",
    )
    fun observeDailyExpense(shopId: String, from: Long, to: Long, tzOffsetMs: Long): Flow<List<DayAmount>>

    /** Cash in hand = Σ amount_delta across the whole ledger. */
    @Query("SELECT COALESCE(SUM(amount_delta), 0) FROM ledger_entries WHERE shop_id = :shopId")
    fun observeCashBalance(shopId: String): Flow<Long>

    @Query("SELECT COALESCE(SUM(amount_delta), 0) FROM ledger_entries WHERE shop_id = :shopId")
    suspend fun cashBalance(shopId: String): Long

    @Query("SELECT COALESCE(SUM(due_delta), 0) FROM ledger_entries WHERE party_id = :partyId")
    suspend fun dueForParty(partyId: String): Long

    @Query("SELECT * FROM ledger_entries WHERE memo_id = :memoId ORDER BY created_at")
    suspend fun forMemo(memoId: String): List<LedgerEntryEntity>
}

@Dao
interface StockMovementDao {
    /** Append-only: there is intentionally no @Update or @Delete on this DAO. */
    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insert(movement: StockMovementEntity)

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertAll(movements: List<StockMovementEntity>)

    @Query("SELECT COALESCE(SUM(delta_qty), 0) FROM stock_movements WHERE product_id = :productId")
    suspend fun qtyForProduct(productId: String): Double

    @Query("SELECT * FROM stock_movements WHERE memo_id = :memoId")
    suspend fun forMemo(memoId: String): List<StockMovementEntity>
}

@Dao
interface CourierOrderDao {
    @Query("SELECT * FROM courier_orders WHERE shop_id = :shopId AND deleted_at IS NULL ORDER BY created_at DESC")
    fun observeAll(shopId: String): Flow<List<CourierOrderEntity>>

    @Query("SELECT * FROM courier_orders WHERE id = :id")
    suspend fun byId(id: String): CourierOrderEntity?

    @Query("SELECT * FROM courier_orders WHERE invoice_code = :invoiceCode LIMIT 1")
    suspend fun byInvoice(invoiceCode: String): CourierOrderEntity?

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insert(order: CourierOrderEntity)

    @Update
    suspend fun update(order: CourierOrderEntity)

    /**
     * Count of courier orders waiting for advance before daily truck cutoff,
     * strictly excluding DECORATION_VIP and WHOLESALE parties (VIP Trust Guard, spec §5.2).
     */
    @Query(
        """SELECT COUNT(*) FROM courier_orders co
           LEFT JOIN memos m ON m.id = co.memo_id
           LEFT JOIN parties p ON p.id = m.party_id
           WHERE co.shop_id = :shopId AND co.deleted_at IS NULL
             AND co.advance_status = 'PENDING'
             AND co.booking_status NOT IN ('BOOKED', 'CANCELLED')
             AND (p.party_type IS NULL OR p.party_type NOT IN ('DECORATION_VIP', 'WHOLESALE'))""",
    )
    fun observePendingNonVipAdvanceCount(shopId: String): Flow<Int>

    /**
     * Actual list of pending non-VIP courier orders for CutoffGuardianWorker (spec §5.4).
     */
    @Query(
        """SELECT co.* FROM courier_orders co
           LEFT JOIN memos m ON m.id = co.memo_id
           LEFT JOIN parties p ON p.id = m.party_id
           WHERE co.shop_id = :shopId AND co.deleted_at IS NULL
             AND co.advance_status = 'PENDING'
             AND co.booking_status NOT IN ('BOOKED', 'CANCELLED')
             AND (p.party_type IS NULL OR p.party_type NOT IN ('DECORATION_VIP', 'WHOLESALE'))
           ORDER BY co.created_at ASC""",
    )
    suspend fun pendingNonVipOrders(shopId: String): List<CourierOrderEntity>
}
