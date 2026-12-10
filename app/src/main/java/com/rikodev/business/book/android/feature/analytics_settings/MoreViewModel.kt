package com.rikodev.business.book.android.feature.analytics_settings

import android.content.Intent
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.rikodev.business.book.android.core.common.Clock
import com.rikodev.business.book.android.core.common.Days
import com.rikodev.business.book.android.core.database.CatalogRepository
import com.rikodev.business.book.android.core.database.HisabDatabase
import com.rikodev.business.book.android.core.database.dao.DayAmount
import com.rikodev.business.book.android.core.database.entity.MemberRole
import com.rikodev.business.book.android.core.database.entity.PartyEntity
import com.rikodev.business.book.android.core.database.entity.PlanTier
import com.rikodev.business.book.android.core.database.entity.ProductEntity
import com.rikodev.business.book.android.core.database.entity.ShopEntity
import com.rikodev.business.book.android.core.database.entity.ShopMemberEntity
import com.rikodev.business.book.android.core.database.entity.SmsQueueEntity
import com.rikodev.business.book.android.core.hardware.backup.BackupAndExportManager
import com.rikodev.business.book.android.core.hardware.printer.PairedPrinterInfo
import com.rikodev.business.book.android.core.hardware.printer.ThermalPrinterDriver
import com.rikodev.business.book.android.core.hardware.sms.CutoffScheduleManager
import com.rikodev.business.book.android.core.hardware.sms.SmsDispatcher
import com.rikodev.business.book.android.core.network.supabase.SupabaseRestClient
import com.rikodev.business.book.android.core.security.DeviceIdentity
import com.rikodev.business.book.android.core.security.RoleGuard
import com.rikodev.business.book.android.core.security.SecretVault
import com.rikodev.business.book.android.core.security.SessionManager
import com.rikodev.business.book.android.core.subscription.EntitlementManager
import com.rikodev.business.book.android.core.subscription.ShopEntitlements
import com.rikodev.business.book.android.core.sync.DeltaSyncEngine
import com.rikodev.business.book.android.core.sync.SyncOutcome
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.util.Locale
import javax.inject.Inject

data class MoreUiState(
    val shop: ShopEntity? = null,
    val shopPrefix6: String = "",
    val activeUserId: String = "",
    val activeRole: MemberRole = MemberRole.OWNER,
    val canViewProfit: Boolean = true,
    val rangeDays: Int = 7,
    val salesSeries: List<Long> = emptyList(),
    val netProfitSeries: List<Long> = emptyList(),
    val rangeTotalSales: Long = 0,
    val rangeTotalNetProfit: Long = 0,
    val deadStock: List<ProductEntity> = emptyList(),
    val overdueParties: List<PartyEntity> = emptyList(),
    val smsQueue: List<SmsQueueEntity> = emptyList(),
    val entitlements: ShopEntitlements = ShopEntitlements.forTier(PlanTier.FREE),
    val pendingSyncCount: Int = 0,
    val members: List<ShopMemberEntity> = emptyList(),
    val signedInEmail: String = "",
    val pairedPrinters: List<PairedPrinterInfo> = emptyList(),
    val statusBanner: String? = null,
    val isErrorBanner: Boolean = false,
)

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class MoreViewModel @Inject constructor(
    private val db: HisabDatabase,
    private val catalogRepo: CatalogRepository,
    private val sessionManager: SessionManager,
    private val entitlementsMgr: EntitlementManager,
    private val deltaSyncEngine: DeltaSyncEngine,
    private val supabaseClient: SupabaseRestClient,
    private val backupManager: BackupAndExportManager,
    private val printerDriver: ThermalPrinterDriver,
    private val smsDispatcher: SmsDispatcher,
    private val cutoffScheduler: CutoffScheduleManager,
    private val vault: SecretVault,
    private val clock: Clock,
    identity: DeviceIdentity,
) : ViewModel() {

    val deviceCode: String = identity.code()

    private val _rangeDays = MutableStateFlow(7)
    private val _feedback = MutableStateFlow(FeedbackState())

    private val _savedTick = MutableStateFlow(0)
    val savedTick: StateFlow<Int> = _savedTick.asStateFlow()

    private data class FeedbackState(
        val signedInEmail: String = "",
        val printers: List<PairedPrinterInfo> = emptyList(),
        val message: String? = null,
        val isError: Boolean = false,
    )

    init {
        viewModelScope.launch {
            sessionManager.ensure()
            _feedback.update {
                it.copy(
                    signedInEmail = vault.supabaseUserEmail,
                    printers = printerDriver.listPairedPrinters(),
                )
            }
        }
    }

    val uiState: StateFlow<MoreUiState> = combine(
        sessionManager.session.filterNotNull(),
        _rangeDays,
    ) { session, days -> session to days }
        .flatMapLatest { (session, days) ->
            val zone = clock.zone()
            val today = Days.today(clock)
            val fromMs = Days.startOfDay(today.minusDays((days - 1).toLong()), zone)
            val toMs = Days.startOfDay(today.plusDays(1), zone)
            val tzOffset = Days.tzOffsetMs(zone, clock.now())
            val canSeeProfit = RoleGuard.canViewProfit(session)

            val chartFlow = combine(
                db.memoDao().observeDailySales(session.shopId, fromMs, toMs, tzOffset),
                db.memoDao().observeDailyItemProfit(session.shopId, fromMs, toMs, tzOffset),
                db.memoDao().observeDailyDiscount(session.shopId, fromMs, toMs, tzOffset),
                db.ledgerDao().observeDailyExpense(session.shopId, fromMs, toMs, tzOffset),
            ) { sales, itemProf, disc, exp ->
                val sMap = sales.associateBy(DayAmount::day, DayAmount::amount)
                val pMap = itemProf.associateBy(DayAmount::day, DayAmount::amount)
                val dMap = disc.associateBy(DayAmount::day, DayAmount::amount)
                val eMap = exp.associateBy(DayAmount::day, DayAmount::amount)
                val sList = ((days - 1) downTo 0).map { off -> sMap[Days.epochDay(today.minusDays(off.toLong()))] ?: 0L }
                val nList = if (canSeeProfit) {
                    ((days - 1) downTo 0).map { off ->
                        val d = Days.epochDay(today.minusDays(off.toLong()))
                        (pMap[d] ?: 0L) - (dMap[d] ?: 0L) - (eMap[d] ?: 0L)
                    }
                } else emptyList()
                sList to nList
            }

            val listsFlow = combine(
                db.productDao().observeDeadStock(session.shopId, fromMs),
                db.partyDao().observeAll(session.shopId),
                db.smsQueueDao().observeRecent(session.shopId, 30),
            ) { dead, parties, sms -> Triple(dead, parties.filter { it.cachedDueAmount > 0L }.take(15), sms) }

            val cloudFlow = combine(
                db.shopDao().observeShop(session.shopId),
                entitlementsMgr.observeEntitlements(session.shopId),
                db.syncAndBackupDao().observePendingSyncCount(session.shopId),
                db.syncAndBackupDao().observeMembers(session.shopId),
            ) { shop, ent, pending, members -> CloudBundle(shop, ent, pending, members) }

            combine(chartFlow, listsFlow, cloudFlow, _feedback) { (sSeries, pSeries), (dead, overdue, sms), cloud, fb ->
                val prefix6 = session.shopId.filter { it.isLetterOrDigit() }.uppercase(Locale.US).padEnd(6, '0').take(6)
                MoreUiState(
                    shop = cloud.shop,
                    shopPrefix6 = prefix6,
                    activeUserId = session.userId,
                    activeRole = session.role,
                    canViewProfit = canSeeProfit,
                    rangeDays = days,
                    salesSeries = sSeries,
                    netProfitSeries = pSeries,
                    rangeTotalSales = sSeries.sum(),
                    rangeTotalNetProfit = pSeries.sum(),
                    deadStock = dead,
                    overdueParties = overdue,
                    smsQueue = sms,
                    entitlements = cloud.ent,
                    pendingSyncCount = cloud.pending,
                    members = cloud.members,
                    signedInEmail = fb.signedInEmail,
                    pairedPrinters = fb.printers,
                    statusBanner = fb.message,
                    isErrorBanner = fb.isError,
                )
            }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), MoreUiState())

    private data class CloudBundle(
        val shop: ShopEntity?,
        val ent: ShopEntitlements,
        val pending: Int,
        val members: List<ShopMemberEntity>,
    )

    fun setRangeDays(days: Int) {
        _rangeDays.value = days
    }

    // --- Shop Settings ---
    fun saveShop(name: String, phone: String, address: String, cutoffHhmm: String) {
        viewModelScope.launch {
            val s = sessionManager.current()
            catalogRepo.updateShopProfile(s.shopId, name, phone, address, cutoffHhmm)
            db.shopDao().firstShop()?.let { shop ->
                cutoffScheduler.scheduleNextAlarm(shop.cutoffTimeHhmm, shop.cutoffLeadMins)
            }
            _savedTick.value += 1
        }
    }

    // --- Printer & SMS Settings ---
    fun currentPrinterConfig(): Pair<String, Int> = vault.preferredPrinterMac to vault.printerPaperWidthMm

    fun savePrinterConfig(mac: String, paperMm: Int) {
        vault.preferredPrinterMac = mac
        vault.printerPaperWidthMm = paperMm
        postFeedback("Printer saved ($paperMm mm)", isError = false)
    }

    fun scanPairedPrinters() {
        _feedback.update { it.copy(printers = printerDriver.listPairedPrinters()) }
    }

    fun currentBulkSmsConfig(): Pair<String, String> = vault.bulkSmsApiUrl to vault.bulkSmsApiKey

    fun saveBulkSmsConfig(url: String, key: String) {
        vault.bulkSmsApiUrl = url
        vault.bulkSmsApiKey = key
        postFeedback("Bulk SMS API saved", isError = false)
    }

    fun retrySms(id: String) {
        viewModelScope.launch {
            smsDispatcher.retryQueuedMessage(id)
        }
    }

    // --- Backup & CSV Export ---
    fun exportCsv(onIntentReady: (Intent) -> Unit) {
        viewModelScope.launch {
            val s = sessionManager.current()
            runCatching { backupManager.exportCsvShareIntent(s.shopId, RoleGuard.canViewBuyPrice(s)) }
                .onSuccess(onIntentReady)
                .onFailure { postFeedback(it.message ?: "CSV export failed", isError = true) }
        }
    }

    fun exportJsonBackup(onIntentReady: (Intent) -> Unit) {
        viewModelScope.launch {
            val s = sessionManager.current()
            runCatching { backupManager.exportJsonShareIntent(s.shopId) }
                .onSuccess(onIntentReady)
                .onFailure { postFeedback(it.message ?: "JSON export failed", isError = true) }
        }
    }

    fun restoreJsonBackup(rawJson: String, onMessage: (memoCount: Int, productCount: Int) -> String, errorMsg: String) {
        viewModelScope.launch {
            runCatching { backupManager.restoreJsonString(rawJson) }
                .onSuccess { bundle ->
                    sessionManager.refresh()
                    postFeedback(onMessage(bundle.memos.size, bundle.products.size), isError = false)
                }
                .onFailure {
                    postFeedback(errorMsg, isError = true)
                }
        }
    }

    // --- License & Entitlements ---
    fun activateLicense(rawKey: String, okFmt: (String) -> String, invalidMsg: String) {
        viewModelScope.launch {
            val s = sessionManager.current()
            entitlementsMgr.activateWithLicenseKey(s.shopId, rawKey)
                .onSuccess { tier ->
                    deltaSyncEngine.schedulePeriodicSync()
                    postFeedback(okFmt(tier.name), isError = false)
                }
                .onFailure { postFeedback(invalidMsg, isError = true) }
        }
    }

    // --- Supabase Config, Auth & Sync ---
    fun currentSupabaseConfig(): Pair<String, String> = vault.supabaseUrl to vault.supabaseAnonKey

    fun saveSupabaseConfig(url: String, anonKey: String) {
        vault.supabaseUrl = url
        vault.supabaseAnonKey = anonKey
        postFeedback("Supabase project settings saved", isError = false)
    }

    fun signInSupabase(email: String, password: String) {
        viewModelScope.launch {
            supabaseClient.signIn(email, password)
                .onSuccess { u ->
                    _feedback.update { it.copy(signedInEmail = u.email, message = "Signed in as ${u.email}", isError = false) }
                }
                .onFailure { postFeedback(it.message ?: "Sign in failed", isError = true) }
        }
    }

    fun signUpSupabase(email: String, password: String) {
        viewModelScope.launch {
            supabaseClient.signUp(email, password)
                .onSuccess { u ->
                    _feedback.update { it.copy(signedInEmail = u.email, message = "Account ready (${u.email})", isError = false) }
                }
                .onFailure { postFeedback(it.message ?: "Sign up failed", isError = true) }
        }
    }

    fun signOutSupabase() {
        supabaseClient.signOut()
        _feedback.update { it.copy(signedInEmail = "", message = "Signed out", isError = false) }
    }

    fun syncNow(resultFmt: (Int, Int) -> String) {
        viewModelScope.launch {
            when (val out = deltaSyncEngine.syncNow()) {
                is SyncOutcome.Success -> postFeedback(resultFmt(out.pushedRows, out.pulledRows), isError = false)
                SyncOutcome.SkippedFreeTier -> postFeedback("Free plan: 0 cloud calls", isError = false)
                SyncOutcome.SkippedNotConfigured -> postFeedback("Enter Supabase URL & Anon Key first", isError = true)
                is SyncOutcome.Failed -> postFeedback(out.reason, isError = true)
            }
        }
    }

    // --- Staff & Role Control ---
    fun addMember(name: String, emailOrId: String, role: MemberRole, lockMinsText: String) {
        if (name.isBlank()) return
        val lock = lockMinsText.trim().toIntOrNull() ?: 15
        viewModelScope.launch {
            runCatching { sessionManager.addShopMember(name, role, emailOrId, lock) }
                .onSuccess { postFeedback("Added ${it.displayName} (${it.role.name})", isError = false) }
                .onFailure { postFeedback(it.message ?: "Could not add member", isError = true) }
        }
    }

    fun switchOperatorProfile(userId: String) {
        viewModelScope.launch {
            val s = sessionManager.switchActiveMember(userId)
            postFeedback("Active profile: ${s.displayName} (${s.role.name})", isError = false)
        }
    }

    private fun postFeedback(msg: String, isError: Boolean) {
        _feedback.update { it.copy(message = msg, isError = isError) }
    }
}
