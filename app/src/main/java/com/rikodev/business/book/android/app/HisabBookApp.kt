package com.rikodev.business.book.android.app

import android.app.Application
import com.rikodev.business.book.android.core.database.HisabDatabase
import com.rikodev.business.book.android.core.hardware.sms.CutoffScheduleManager
import com.rikodev.business.book.android.core.security.SessionManager
import com.rikodev.business.book.android.core.subscription.EntitlementManager
import com.rikodev.business.book.android.core.sync.DeltaSyncEngine
import dagger.hilt.android.HiltAndroidApp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltAndroidApp
class HisabBookApp : Application() {
    @Inject lateinit var sessionManager: SessionManager
    @Inject lateinit var db: HisabDatabase
    @Inject lateinit var cutoffScheduler: CutoffScheduleManager
    @Inject lateinit var entitlements: EntitlementManager
    @Inject lateinit var deltaSyncEngine: DeltaSyncEngine

    val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    override fun onCreate() {
        super.onCreate()
        appScope.launch {
            val session = sessionManager.ensure()
            db.shopDao().firstShop()?.let { shop ->
                cutoffScheduler.scheduleNextAlarm(shop.cutoffTimeHhmm, shop.cutoffLeadMins)
            }
            // Margin guardrail: only schedule background cloud sync for paid plans
            if (entitlements.canUseCloudSync(session.shopId)) {
                deltaSyncEngine.schedulePeriodicSync()
            }
        }
    }
}
