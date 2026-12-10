package com.rikodev.business.book.android.core.database.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import com.rikodev.business.book.android.core.database.entity.PartyEntity
import com.rikodev.business.book.android.core.database.entity.ProductEntity
import com.rikodev.business.book.android.core.database.entity.ShopEntity
import com.rikodev.business.book.android.core.database.entity.ShopMemberEntity
import com.rikodev.business.book.android.core.database.entity.SubscriptionEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface ShopDao {
    @Query("SELECT * FROM shops WHERE deleted_at IS NULL LIMIT 1")
    suspend fun firstShop(): ShopEntity?

    @Query("SELECT * FROM shops WHERE id = :id")
    fun observeShop(id: String): Flow<ShopEntity?>

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertShop(shop: ShopEntity)

    @Update
    suspend fun updateShop(shop: ShopEntity)

    @Query("SELECT * FROM shop_members WHERE shop_id = :shopId AND user_id = :userId LIMIT 1")
    suspend fun member(shopId: String, userId: String): ShopMemberEntity?

    @Query("SELECT * FROM shop_members WHERE shop_id = :shopId AND user_id = :userId LIMIT 1")
    fun observeMember(shopId: String, userId: String): Flow<ShopMemberEntity?>

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertMember(member: ShopMemberEntity)

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertSubscription(subscription: SubscriptionEntity)

    @Query("SELECT * FROM subscriptions WHERE shop_id = :shopId AND deleted_at IS NULL LIMIT 1")
    fun observeSubscription(shopId: String): Flow<SubscriptionEntity?>
}

@Dao
interface PartyDao {
    @Query("SELECT * FROM parties WHERE shop_id = :shopId AND deleted_at IS NULL ORDER BY cached_due_amount DESC, name COLLATE NOCASE")
    fun observeAll(shopId: String): Flow<List<PartyEntity>>

    @Query(
        """SELECT * FROM parties WHERE shop_id = :shopId AND deleted_at IS NULL
           AND (name LIKE '%' || :q || '%' OR phone LIKE '%' || :q || '%')
           ORDER BY name COLLATE NOCASE LIMIT :limit""",
    )
    suspend fun search(shopId: String, q: String, limit: Int = 8): List<PartyEntity>

    @Query("SELECT * FROM parties WHERE shop_id = :shopId AND phone = :phone AND deleted_at IS NULL LIMIT 1")
    suspend fun findByPhone(shopId: String, phone: String): PartyEntity?

    @Query("SELECT * FROM parties WHERE id = :id")
    suspend fun byId(id: String): PartyEntity?

    @Query("SELECT * FROM parties WHERE id = :id")
    fun observeById(id: String): Flow<PartyEntity?>

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insert(party: PartyEntity)

    @Update
    suspend fun update(party: PartyEntity)

    /** Deterministic cache rebuild from the append-only ledger. */
    @Query(
        """UPDATE parties SET
             cached_due_amount = (SELECT COALESCE(SUM(due_delta), 0) FROM ledger_entries WHERE party_id = :partyId),
             updated_at = :now, version = version + 1, sync_status = 'PENDING_PUSH'
           WHERE id = :partyId""",
    )
    suspend fun recomputeDue(partyId: String, now: Long)

    @Query("SELECT COALESCE(SUM(cached_due_amount), 0) FROM parties WHERE shop_id = :shopId AND deleted_at IS NULL AND cached_due_amount > 0")
    fun observeTotalReceivable(shopId: String): Flow<Long>
}

@Dao
interface ProductDao {
    @Query("SELECT * FROM products WHERE shop_id = :shopId AND deleted_at IS NULL ORDER BY name COLLATE NOCASE")
    fun observeAll(shopId: String): Flow<List<ProductEntity>>

    @Query("SELECT * FROM products WHERE id = :id")
    suspend fun byId(id: String): ProductEntity?

    @Query("SELECT DISTINCT category FROM products WHERE shop_id = :shopId AND deleted_at IS NULL AND category != '' ORDER BY category")
    fun observeCategories(shopId: String): Flow<List<String>>

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insert(product: ProductEntity)

    @Update
    suspend fun update(product: ProductEntity)

    /** Deterministic cache rebuild from the append-only stock ledger. */
    @Query(
        """UPDATE products SET
             cached_stock_qty = (SELECT COALESCE(SUM(delta_qty), 0) FROM stock_movements WHERE product_id = :productId),
             updated_at = :now, version = version + 1, sync_status = 'PENDING_PUSH'
           WHERE id = :productId""",
    )
    suspend fun recomputeStock(productId: String, now: Long)

    /** Dead-stock analytics: stocked products with zero SALE movement since [sinceMs]. */
    @Query(
        """SELECT * FROM products p
           WHERE p.shop_id = :shopId AND p.deleted_at IS NULL AND p.cached_stock_qty > 0
             AND NOT EXISTS (
               SELECT 1 FROM stock_movements sm
               WHERE sm.product_id = p.id AND sm.reason = 'SALE' AND sm.created_at >= :sinceMs
             )
           ORDER BY p.cached_stock_qty DESC""",
    )
    fun observeDeadStock(shopId: String, sinceMs: Long): Flow<List<ProductEntity>>
}
