package com.rikodev.business.book.android.core.database

import androidx.room.withTransaction
import com.rikodev.business.book.android.core.common.Clock
import com.rikodev.business.book.android.core.common.Ids
import com.rikodev.business.book.android.core.common.Phones
import com.rikodev.business.book.android.core.database.entity.PartyEntity
import com.rikodev.business.book.android.core.database.entity.PartyType
import com.rikodev.business.book.android.core.database.entity.ProductEntity
import com.rikodev.business.book.android.core.database.entity.ShopEntity
import com.rikodev.business.book.android.core.database.entity.StockMovementEntity
import com.rikodev.business.book.android.core.database.entity.StockReason
import com.rikodev.business.book.android.core.database.entity.SyncStatus
import com.rikodev.business.book.android.core.database.ledger.LedgerError
import com.rikodev.business.book.android.core.database.ledger.LedgerException
import com.rikodev.business.book.android.core.security.RoleGuard
import com.rikodev.business.book.android.core.security.Session
import javax.inject.Inject
import javax.inject.Singleton

data class ProductInput(
    val name: String,
    val category: String,
    val unit: String,
    val sku: String,
    val buyPrice: Long,
    val sellPrice: Long,
    val lowStockThreshold: Double,
    val openingStock: Double = 0.0,
)

data class PartyInput(
    val name: String,
    val phone: String,
    val address: String,
    val type: PartyType,
    val notes: String = "",
)

/** Master-data writes (products, parties, shop profile). Ledgers stay in LedgerEngine. */
@Singleton
class CatalogRepository @Inject constructor(
    private val db: HisabDatabase,
    private val clock: Clock,
) {
    suspend fun createProduct(session: Session, input: ProductInput): ProductEntity {
        if (input.name.isBlank()) throw LedgerException(LedgerError.NAME_REQUIRED)
        return db.withTransaction {
            val now = clock.now()
            val product = ProductEntity(
                id = Ids.uuid(),
                shopId = session.shopId,
                name = input.name.trim(),
                sku = input.sku.trim(),
                category = input.category.trim(),
                unit = input.unit.trim().ifEmpty { "pcs" },
                buyPrice = if (RoleGuard.canEditBuyPrice(session)) input.buyPrice else 0,
                sellPrice = input.sellPrice,
                lowStockThreshold = input.lowStockThreshold,
                createdAt = now,
                updatedAt = now,
            )
            db.productDao().insert(product)
            if (input.openingStock != 0.0) {
                db.stockMovementDao().insert(
                    StockMovementEntity(
                        id = Ids.uuid(),
                        shopId = session.shopId,
                        productId = product.id,
                        deltaQty = input.openingStock,
                        reason = StockReason.RESTOCK,
                        createdByUserId = session.userId,
                        createdAt = now,
                        updatedAt = now,
                    ),
                )
                db.productDao().recomputeStock(product.id, now)
            }
            product
        }
    }

    /** Edits master fields only; stock quantity changes go through the stock ledger. */
    suspend fun updateProduct(session: Session, id: String, input: ProductInput) {
        if (input.name.isBlank()) throw LedgerException(LedgerError.NAME_REQUIRED)
        val existing = db.productDao().byId(id) ?: throw LedgerException(LedgerError.PRODUCT_NOT_FOUND)
        db.productDao().update(
            existing.copy(
                name = input.name.trim(),
                sku = input.sku.trim(),
                category = input.category.trim(),
                unit = input.unit.trim().ifEmpty { "pcs" },
                buyPrice = if (RoleGuard.canEditBuyPrice(session)) input.buyPrice else existing.buyPrice,
                sellPrice = input.sellPrice,
                lowStockThreshold = input.lowStockThreshold,
                updatedAt = clock.now(),
                version = existing.version + 1,
                syncStatus = SyncStatus.PENDING_PUSH,
            ),
        )
    }

    /** Soft delete (archive). History rows keep their snapshots. */
    suspend fun archiveProduct(id: String) {
        val existing = db.productDao().byId(id) ?: return
        val now = clock.now()
        db.productDao().update(existing.copy(deletedAt = now, updatedAt = now, version = existing.version + 1, syncStatus = SyncStatus.PENDING_PUSH))
    }

    suspend fun createParty(session: Session, input: PartyInput): PartyEntity {
        if (input.name.isBlank()) throw LedgerException(LedgerError.NAME_REQUIRED)
        val now = clock.now()
        val party = PartyEntity(
            id = Ids.uuid(),
            shopId = session.shopId,
            name = input.name.trim(),
            phone = Phones.normalize(input.phone),
            address = input.address.trim(),
            partyType = input.type,
            notes = input.notes.trim(),
            createdAt = now,
            updatedAt = now,
        )
        db.partyDao().insert(party)
        return party
    }

    suspend fun updateParty(id: String, input: PartyInput) {
        if (input.name.isBlank()) throw LedgerException(LedgerError.NAME_REQUIRED)
        val existing = db.partyDao().byId(id) ?: throw LedgerException(LedgerError.PARTY_REQUIRED)
        db.partyDao().update(
            existing.copy(
                name = input.name.trim(),
                phone = Phones.normalize(input.phone),
                address = input.address.trim(),
                partyType = input.type,
                notes = input.notes.trim(),
                updatedAt = clock.now(),
                version = existing.version + 1,
                syncStatus = SyncStatus.PENDING_PUSH,
            ),
        )
    }

    suspend fun updateShopProfile(shopId: String, name: String, phone: String, address: String, cutoffHhmm: String = "") {
        val shop: ShopEntity = db.shopDao().firstShop()?.takeIf { it.id == shopId } ?: return
        val cleanCutoff = cutoffHhmm.trim().takeIf { Regex("^([01]?\\d|2[0-3]):[0-5]\\d$").matches(it) } ?: shop.cutoffTimeHhmm
        db.shopDao().updateShop(
            shop.copy(
                name = name.trim().ifEmpty { shop.name },
                phone = Phones.normalize(phone),
                address = address.trim(),
                cutoffTimeHhmm = cleanCutoff,
                updatedAt = clock.now(),
                version = shop.version + 1,
                syncStatus = SyncStatus.PENDING_PUSH,
            ),
        )
    }
}
