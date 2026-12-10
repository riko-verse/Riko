package com.rikodev.business.book.android.core.database

import androidx.room.Database
import androidx.room.RoomDatabase
import com.rikodev.business.book.android.core.database.dao.CourierOrderDao
import com.rikodev.business.book.android.core.database.dao.LedgerDao
import com.rikodev.business.book.android.core.database.dao.MemoDao
import com.rikodev.business.book.android.core.database.dao.PartyDao
import com.rikodev.business.book.android.core.database.dao.ProductDao
import com.rikodev.business.book.android.core.database.dao.ShopDao
import com.rikodev.business.book.android.core.database.dao.SmsQueueDao
import com.rikodev.business.book.android.core.database.dao.StockMovementDao
import com.rikodev.business.book.android.core.database.dao.SyncAndBackupDao
import com.rikodev.business.book.android.core.database.entity.AiAuditLogEntity
import com.rikodev.business.book.android.core.database.entity.AiAuthKeyEntity
import com.rikodev.business.book.android.core.database.entity.AiPendingActionEntity
import com.rikodev.business.book.android.core.database.entity.CourierOrderEntity
import com.rikodev.business.book.android.core.database.entity.LedgerEntryEntity
import com.rikodev.business.book.android.core.database.entity.MemoEntity
import com.rikodev.business.book.android.core.database.entity.MemoItemEntity
import com.rikodev.business.book.android.core.database.entity.PartyEntity
import com.rikodev.business.book.android.core.database.entity.ProductEntity
import com.rikodev.business.book.android.core.database.entity.ShopEntity
import com.rikodev.business.book.android.core.database.entity.ShopMemberEntity
import com.rikodev.business.book.android.core.database.entity.SmsQueueEntity
import com.rikodev.business.book.android.core.database.entity.StockMovementEntity
import com.rikodev.business.book.android.core.database.entity.SubscriptionEntity

@Database(
    entities = [
        ShopEntity::class,
        ShopMemberEntity::class,
        SubscriptionEntity::class,
        PartyEntity::class,
        ProductEntity::class,
        MemoEntity::class,
        MemoItemEntity::class,
        CourierOrderEntity::class,
        LedgerEntryEntity::class,
        StockMovementEntity::class,
        SmsQueueEntity::class,
        AiAuthKeyEntity::class,
        AiPendingActionEntity::class,
        AiAuditLogEntity::class,
    ],
    version = 1,
    exportSchema = true,
)
abstract class HisabDatabase : RoomDatabase() {
    abstract fun shopDao(): ShopDao
    abstract fun partyDao(): PartyDao
    abstract fun productDao(): ProductDao
    abstract fun memoDao(): MemoDao
    abstract fun ledgerDao(): LedgerDao
    abstract fun stockMovementDao(): StockMovementDao
    abstract fun courierOrderDao(): CourierOrderDao
    abstract fun smsQueueDao(): SmsQueueDao
    abstract fun syncAndBackupDao(): SyncAndBackupDao

    companion object {
        const val NAME = "hisab_book.db"
    }
}
