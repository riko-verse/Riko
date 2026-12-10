package com.rikodev.business.book.android.core.sync

import android.content.Context
import androidx.room.withTransaction
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.rikodev.business.book.android.core.common.Clock
import com.rikodev.business.book.android.core.database.HisabDatabase
import com.rikodev.business.book.android.core.database.entity.MemberRole
import com.rikodev.business.book.android.core.database.entity.SyncStatus
import com.rikodev.business.book.android.core.hardware.backup.CourierOrderDto
import com.rikodev.business.book.android.core.hardware.backup.DtoMappers
import com.rikodev.business.book.android.core.hardware.backup.LedgerEntryDto
import com.rikodev.business.book.android.core.hardware.backup.MemoDto
import com.rikodev.business.book.android.core.hardware.backup.MemoItemDto
import com.rikodev.business.book.android.core.hardware.backup.PartyDto
import com.rikodev.business.book.android.core.hardware.backup.ProductDto
import com.rikodev.business.book.android.core.hardware.backup.ShopDto
import com.rikodev.business.book.android.core.hardware.backup.ShopMemberDto
import com.rikodev.business.book.android.core.hardware.backup.StockMovementDto
import com.rikodev.business.book.android.core.hardware.backup.SubscriptionDto
import com.rikodev.business.book.android.core.network.supabase.SupabaseRestClient
import com.rikodev.business.book.android.core.security.SecretVault
import com.rikodev.business.book.android.core.security.Session
import com.rikodev.business.book.android.core.security.SessionManager
import com.rikodev.business.book.android.core.subscription.EntitlementManager
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton

sealed class SyncOutcome {
    /** Hard margin guardrail (spec §8 #1): Free users make zero server calls. */
    data object SkippedFreeTier : SyncOutcome()
    data object SkippedNotConfigured : SyncOutcome()
    data class Success(val pushedRows: Int, val pulledRows: Int, val newCursorMs: Long) : SyncOutcome()
    data class Failed(val reason: String) : SyncOutcome()
}

/**
 * Offline-first incremental Push/Pull Delta Sync Engine (spec §7.2, §7.3, §8).
 *
 * Key guarantees:
 * 1. Free plan accounts make ZERO network calls (`SkippedFreeTier`).
 * 2. STAFF devices never push `products` and pull only from `staff_safe_products` &
 *    `staff_safe_memo_items` where `buy_price` and `unit_buy_price_snapshot` are NULL.
 * 3. Append-only UUID rows (`ledger_entries` & `stock_movements`) merge without conflict via
 *    `INSERT OR IGNORE`, followed by deterministic `recomputeAllProductStocks` & `recomputeAllPartyDues`.
 */
@Singleton
class DeltaSyncEngine @Inject constructor(
    @ApplicationContext private val context: Context,
    private val db: HisabDatabase,
    private val remote: SupabaseRestClient,
    private val entitlements: EntitlementManager,
    private val sessionManager: SessionManager,
    private val vault: SecretVault,
    private val json: Json,
    private val clock: Clock,
) {
    private val dao get() = db.syncAndBackupDao()
    private val syncMutex = Mutex()

    suspend fun syncNow(): SyncOutcome = syncMutex.withLock {
        val session = sessionManager.current()

        // Margin Protection Guardrail #1: Free users run 100% locally — ZERO rows touch Supabase!
        if (!entitlements.canUseCloudSync(session.shopId)) {
            return@withLock SyncOutcome.SkippedFreeTier
        }
        if (!vault.hasSupabaseConfig()) {
            return@withLock SyncOutcome.SkippedNotConfigured
        }

        return@withLock runCatching {
            val pushed = pushPending(session)
            val (pulled, nextCursor) = pullIncremental(session, vault.lastSyncCursorMs)
            vault.lastSyncCursorMs = nextCursor
            SyncOutcome.Success(pushed, pulled, nextCursor)
        }.getOrElse { err ->
            SyncOutcome.Failed(err.message ?: "Sync failed")
        }
    }

    private suspend fun pushPending(session: Session): Int = with(DtoMappers) {
        val shopId = session.shopId
        val isOwnerOrAdmin = session.role != MemberRole.STAFF
        val pushStamp = clock.now()
        var count = 0

        if (isOwnerOrAdmin) {
            val shops = dao.pendingShops(shopId)
            if (shops.isNotEmpty()) {
                remote.upsertRows("shops", json.encodeToString(shops.map { it.toDto() }))
                dao.markShopsSynced(shops.map { it.id }, pushStamp)
                count += shops.size
            }

            val members = dao.pendingMembers(shopId)
            if (members.isNotEmpty()) {
                remote.upsertRows("shop_members", json.encodeToString(members.map { it.toDto() }))
                dao.markMembersSynced(members.map { it.id }, pushStamp)
                count += members.size
            }

            val subs = dao.pendingSubscriptions(shopId)
            if (subs.isNotEmpty()) {
                remote.upsertRows("subscriptions", json.encodeToString(subs.map { it.toDto() }))
                dao.markSubscriptionsSynced(subs.map { it.id }, pushStamp)
                count += subs.size
            }

            val products = dao.pendingProducts(shopId)
            if (products.isNotEmpty()) {
                remote.upsertRows("products", json.encodeToString(products.map { it.toDto() }))
                dao.markProductsSynced(products.map { it.id }, pushStamp)
                count += products.size
            }
        }

        val parties = dao.pendingParties(shopId)
        if (parties.isNotEmpty()) {
            remote.upsertRows("parties", json.encodeToString(parties.map { it.toDto() }))
            dao.markPartiesSynced(parties.map { it.id }, pushStamp)
            count += parties.size
        }

        val memos = dao.pendingMemos(shopId)
        if (memos.isNotEmpty()) {
            remote.upsertRows("memos", json.encodeToString(memos.map { it.toDto() }))
            dao.markMemosSynced(memos.map { it.id }, pushStamp)
            count += memos.size
        }

        val items = dao.pendingMemoItems(shopId)
        if (items.isNotEmpty()) {
            remote.upsertRows("memo_items", json.encodeToString(items.map { it.toDto() }))
            dao.markMemoItemsSynced(items.map { it.id }, pushStamp)
            count += items.size
        }

        val couriers = dao.pendingCourierOrders(shopId)
        if (couriers.isNotEmpty()) {
            remote.upsertRows("courier_orders", json.encodeToString(couriers.map { it.toDto() }))
            dao.markCourierOrdersSynced(couriers.map { it.id }, pushStamp)
            count += couriers.size
        }

        val ledgers = dao.pendingLedgerEntries(shopId)
        if (ledgers.isNotEmpty()) {
            remote.upsertRows("ledger_entries", json.encodeToString(ledgers.map { it.toDto() }))
            dao.markLedgerSynced(ledgers.map { it.id })
            count += ledgers.size
        }

        val stocks = dao.pendingStockMovements(shopId)
        if (stocks.isNotEmpty()) {
            remote.upsertRows("stock_movements", json.encodeToString(stocks.map { it.toDto() }))
            dao.markStockSynced(stocks.map { it.id })
            count += stocks.size
        }

        count
    }

    private suspend fun pullIncremental(session: Session, cursorMs: Long): Pair<Int, Long> {
        val shopId = session.shopId
        val isStaff = session.role == MemberRole.STAFF

        val shopsRaw = json.decodeFromString<List<ShopDto>>(
            remote.pullDeltaJson("shops", shopId, cursorMs, shopColumn = "id"),
        )
        val membersRaw = json.decodeFromString<List<ShopMemberDto>>(
            remote.pullDeltaJson("shop_members", shopId, cursorMs),
        )
        val subsRaw = json.decodeFromString<List<SubscriptionDto>>(
            remote.pullDeltaJson("subscriptions", shopId, cursorMs),
        )
        val partiesRaw = json.decodeFromString<List<PartyDto>>(
            remote.pullDeltaJson("parties", shopId, cursorMs),
        )
        // Staff Anti-Theft: STAFF pulls exclusively from staff_safe_products & staff_safe_memo_items!
        val productSource = if (isStaff) "staff_safe_products" else "products"
        val productsRaw = json.decodeFromString<List<ProductDto>>(
            remote.pullDeltaJson(productSource, shopId, cursorMs),
        )
        val memosRaw = json.decodeFromString<List<MemoDto>>(
            remote.pullDeltaJson("memos", shopId, cursorMs),
        )
        val itemSource = if (isStaff) "staff_safe_memo_items" else "memo_items"
        val itemsRaw = json.decodeFromString<List<MemoItemDto>>(
            remote.pullDeltaJson(itemSource, shopId, cursorMs),
        )
        val couriersRaw = json.decodeFromString<List<CourierOrderDto>>(
            remote.pullDeltaJson("courier_orders", shopId, cursorMs),
        )
        val ledgersRaw = json.decodeFromString<List<LedgerEntryDto>>(
            remote.pullDeltaJson("ledger_entries", shopId, cursorMs),
        )
        val stocksRaw = json.decodeFromString<List<StockMovementDto>>(
            remote.pullDeltaJson("stock_movements", shopId, cursorMs),
        )

        var maxSeen = cursorMs
        fun trackMax(ts: Long) {
            if (ts > maxSeen) maxSeen = ts
        }

        val pulledCount = applyRemoteBatch(
            shopId = shopId,
            shops = shopsRaw.onEach { trackMax(it.updated_at) },
            members = membersRaw.onEach { trackMax(it.updated_at) },
            subs = subsRaw.onEach { trackMax(it.updated_at) },
            parties = partiesRaw.onEach { trackMax(it.updated_at) },
            products = productsRaw.onEach { trackMax(it.updated_at) },
            memos = memosRaw.onEach { trackMax(it.updated_at) },
            items = itemsRaw.onEach { trackMax(it.updated_at) },
            couriers = couriersRaw.onEach { trackMax(it.updated_at) },
            ledgers = ledgersRaw.onEach { trackMax(it.updated_at) },
            stocks = stocksRaw.onEach { trackMax(it.updated_at) },
        )
        return pulledCount to maxSeen
    }

    /**
     * Merges a pulled batch into Room atomically and deterministically recomputes all
     * `cached_stock_qty` and `cached_due_amount` sums from the append-only ledgers.
     * Publicly callable for multi-device conflict-free merge unit tests!
     */
    suspend fun applyRemoteBatch(
        shopId: String,
        shops: List<ShopDto> = emptyList(),
        members: List<ShopMemberDto> = emptyList(),
        subs: List<SubscriptionDto> = emptyList(),
        parties: List<PartyDto> = emptyList(),
        products: List<ProductDto> = emptyList(),
        memos: List<MemoDto> = emptyList(),
        items: List<MemoItemDto> = emptyList(),
        couriers: List<CourierOrderDto> = emptyList(),
        ledgers: List<LedgerEntryDto> = emptyList(),
        stocks: List<StockMovementDto> = emptyList(),
    ): Int = db.withTransaction {
        var total = 0
        with(DtoMappers) {
            val s = SyncStatus.SYNCED
            if (shops.isNotEmpty()) {
                dao.upsertShops(shops.map { it.toEntity(s) })
                total += shops.size
            }
            if (members.isNotEmpty()) {
                dao.upsertMembers(members.map { it.toEntity(s) })
                total += members.size
            }
            if (subs.isNotEmpty()) {
                val subEntities = subs.map { it.toEntity(s) }
                dao.upsertSubscriptions(subEntities)
                subEntities.forEach { entitlements.refreshOfflineGraceIfActive(it) }
                total += subs.size
            }
            if (parties.isNotEmpty()) {
                val localById = dao.allParties(shopId).associateBy { it.id }
                val winners = parties.filter { r ->
                    val loc = localById[r.id]
                    loc == null || r.updated_at >= loc.updatedAt
                }.map { it.toEntity(s) }
                if (winners.isNotEmpty()) dao.upsertParties(winners)
                total += winners.size
            }
            if (products.isNotEmpty()) {
                val localById = dao.allProducts(shopId).associateBy { it.id }
                val winners = products.filter { r ->
                    val loc = localById[r.id]
                    loc == null || r.updated_at >= loc.updatedAt
                }.map { it.toEntity(s) }
                if (winners.isNotEmpty()) dao.upsertProducts(winners)
                total += winners.size
            }
            if (memos.isNotEmpty()) {
                val localById = dao.allMemos(shopId).associateBy { it.id }
                val winners = memos.filter { r ->
                    val loc = localById[r.id]
                    loc == null || r.updated_at >= loc.updatedAt
                }.map { it.toEntity(s) }
                if (winners.isNotEmpty()) dao.upsertMemos(winners)
                total += winners.size
            }
            if (items.isNotEmpty()) {
                dao.upsertMemoItems(items.map { it.toEntity(s) })
                total += items.size
            }
            if (couriers.isNotEmpty()) {
                val localById = dao.allCourierOrders(shopId).associateBy { it.id }
                val winners = couriers.filter { r ->
                    val loc = localById[r.id]
                    loc == null || r.updated_at >= loc.updatedAt
                }.map { it.toEntity(s) }
                if (winners.isNotEmpty()) dao.upsertCourierOrders(winners)
                total += winners.size
            }
            // Conflict-free append-only union on UUID primary keys!
            if (ledgers.isNotEmpty()) {
                dao.insertLedgerIgnore(ledgers.map { it.toEntity(s) })
                total += ledgers.size
            }
            if (stocks.isNotEmpty()) {
                dao.insertStockIgnore(stocks.map { it.toEntity(s) })
                total += stocks.size
            }
        }
        // Deterministically recompute derived caches from append-only sums!
        dao.recomputeAllProductStocks(shopId)
        dao.recomputeAllPartyDues(shopId)
        total
    }

    fun schedulePeriodicSync() {
        runCatching {
            val constraints = Constraints.Builder()
                .setRequiredNetworkType(NetworkType.CONNECTED)
                .build()
            val periodic = PeriodicWorkRequestBuilder<SyncWorker>(15, TimeUnit.MINUTES)
                .setConstraints(constraints)
                .build()
            WorkManager.getInstance(context)
                .enqueueUniquePeriodicWork(PERIODIC_SYNC_WORK, ExistingPeriodicWorkPolicy.KEEP, periodic)
        }
    }

    fun enqueueDebouncedPush() {
        runCatching {
            val constraints = Constraints.Builder()
                .setRequiredNetworkType(NetworkType.CONNECTED)
                .build()
            val req = OneTimeWorkRequestBuilder<SyncWorker>()
                .setConstraints(constraints)
                .setInitialDelay(4, TimeUnit.SECONDS)
                .build()
            WorkManager.getInstance(context)
                .enqueueUniqueWork(DEBOUNCED_SYNC_WORK, ExistingWorkPolicy.REPLACE, req)
        }
    }

    companion object {
        private const val PERIODIC_SYNC_WORK = "hisab_periodic_delta_sync"
        private const val DEBOUNCED_SYNC_WORK = "hisab_debounced_delta_sync"
    }
}

@EntryPoint
@InstallIn(SingletonComponent::class)
interface SyncWorkerEntryPoint {
    fun deltaSyncEngine(): DeltaSyncEngine
}

class SyncWorker(
    appContext: Context,
    params: WorkerParameters,
) : CoroutineWorker(appContext, params) {
    override suspend fun doWork(): Result {
        val ep = EntryPointAccessors.fromApplication(applicationContext, SyncWorkerEntryPoint::class.java)
        return when (ep.deltaSyncEngine().syncNow()) {
            is SyncOutcome.Failed -> Result.retry()
            else -> Result.success()
        }
    }
}
