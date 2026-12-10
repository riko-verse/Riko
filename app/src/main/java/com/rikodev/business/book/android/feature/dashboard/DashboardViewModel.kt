package com.rikodev.business.book.android.feature.dashboard

import android.content.Intent
import androidx.annotation.StringRes
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.rikodev.business.book.android.R
import com.rikodev.business.book.android.core.common.Clock
import com.rikodev.business.book.android.core.common.Days
import com.rikodev.business.book.android.core.common.toErrorRes
import com.rikodev.business.book.android.core.database.HisabDatabase
import com.rikodev.business.book.android.core.database.dao.DayAmount
import com.rikodev.business.book.android.core.database.dao.MemoWithItems
import com.rikodev.business.book.android.core.database.entity.MemberRole
import com.rikodev.business.book.android.core.database.entity.MemoEntity
import com.rikodev.business.book.android.core.database.ledger.LedgerEngine
import com.rikodev.business.book.android.core.hardware.ReceiptActionHelper
import com.rikodev.business.book.android.core.hardware.sms.SmsDispatchOutcome
import com.rikodev.business.book.android.core.security.RoleGuard
import com.rikodev.business.book.android.core.security.SessionManager
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject
import kotlin.math.roundToInt

data class DashboardUiState(
    val shopName: String = "",
    val role: MemberRole = MemberRole.OWNER,
    val canViewProfit: Boolean = true,
    val cutoffHhmm: String = "16:00",
    val pendingNonVipAdvances: Int = 0,
    val todaySales: Long = 0,
    val yesterdaySales: Long = 0,
    val salesGrowthPct: Int? = null,
    val todayNetProfit: Long = 0,
    val profitSparkline: List<Long> = emptyList(),
    val cashBalance: Long = 0,
    val totalReceivable: Long = 0,
    val todayExpense: Long = 0,
    val tamperAlertCount: Int = 0,
    val recentMemos: List<MemoEntity> = emptyList(),
)

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class DashboardViewModel @Inject constructor(
    private val db: HisabDatabase,
    private val sessionManager: SessionManager,
    private val ledgerEngine: LedgerEngine,
    private val receiptActions: ReceiptActionHelper,
    private val clock: Clock,
) : ViewModel() {

    private val _selectedMemo = MutableStateFlow<MemoWithItems?>(null)
    val selectedMemo: StateFlow<MemoWithItems?> = _selectedMemo.asStateFlow()

    @StringRes
    private val _sheetErrorRes = MutableStateFlow<Int?>(null)
    val sheetErrorRes: StateFlow<Int?> = _sheetErrorRes.asStateFlow()

    @StringRes
    private val _sheetNoticeRes = MutableStateFlow<Int?>(null)
    val sheetNoticeRes: StateFlow<Int?> = _sheetNoticeRes.asStateFlow()

    init {
        viewModelScope.launch { sessionManager.ensure() }
    }

    val uiState: StateFlow<DashboardUiState> = sessionManager.session
        .filterNotNull()
        .flatMapLatest { session -> observeForSession(session) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), DashboardUiState())

    private fun observeForSession(session: com.rikodev.business.book.android.core.security.Session): Flow<DashboardUiState> {
        val zone = clock.zone()
        val today = Days.today(clock)
        val todayRange = Days.rangeOf(today, zone)
        val yesterdayRange = Days.rangeOf(today.minusDays(1), zone)
        val sevenDaysStart = Days.startOfDay(today.minusDays(6), zone)
        val todayEnd = todayRange.last + 1
        val tzOffset = Days.tzOffsetMs(zone, clock.now())
        val canSeeProfit = RoleGuard.canViewProfit(session)

        val shopAndCutoff = combine(
            db.shopDao().observeShop(session.shopId),
            db.courierOrderDao().observePendingNonVipAdvanceCount(session.shopId),
            db.syncAndBackupDao().observeTamperAlerts(session.shopId, 20),
        ) { shop, pending, alerts -> Triple(shop, pending, if (canSeeProfit) alerts.size else 0) }

        val salesFlow = combine(
            db.memoDao().observeSales(session.shopId, todayRange.first, todayEnd),
            db.memoDao().observeSales(session.shopId, yesterdayRange.first, yesterdayRange.last + 1),
            db.memoDao().observeRecent(session.shopId, 15),
        ) { todaySales, yestSales, recent -> Triple(todaySales, yestSales, recent) }

        val ledgerTotals = combine(
            db.ledgerDao().observeCashBalance(session.shopId),
            db.partyDao().observeTotalReceivable(session.shopId),
            db.ledgerDao().observeExpenseTotal(session.shopId, todayRange.first, todayEnd),
        ) { cash, due, expense -> Triple(cash, due, expense) }

        val profitFlow: Flow<Pair<Long, List<Long>>> = if (!canSeeProfit) {
            MutableStateFlow(0L to emptyList())
        } else {
            combine(
                db.memoDao().observeGrossProfit(session.shopId, todayRange.first, todayEnd),
                db.memoDao().observeDailyItemProfit(session.shopId, sevenDaysStart, todayEnd, tzOffset),
                db.memoDao().observeDailyDiscount(session.shopId, sevenDaysStart, todayEnd, tzOffset),
                db.ledgerDao().observeDailyExpense(session.shopId, sevenDaysStart, todayEnd, tzOffset),
            ) { todayGross, itemProfits, discounts, expenses ->
                val itemMap = itemProfits.associateBy(DayAmount::day, DayAmount::amount)
                val discMap = discounts.associateBy(DayAmount::day, DayAmount::amount)
                val expMap = expenses.associateBy(DayAmount::day, DayAmount::amount)
                val spark = (6 downTo 0).map { offset ->
                    val d = Days.epochDay(today.minusDays(offset.toLong()))
                    (itemMap[d] ?: 0L) - (discMap[d] ?: 0L) - (expMap[d] ?: 0L)
                }
                todayGross to spark
            }
        }

        return combine(shopAndCutoff, salesFlow, ledgerTotals, profitFlow) { (shop, pending, tamperCount), (todaySales, yestSales, recent), (cash, due, todayExp), (todayGross, spark) ->
            val growth = if (yestSales > 0L) {
                (((todaySales - yestSales).toDouble() / yestSales.toDouble()) * 100.0).roundToInt()
            } else null

            DashboardUiState(
                shopName = shop?.name.orEmpty(),
                role = session.role,
                canViewProfit = canSeeProfit,
                cutoffHhmm = shop?.cutoffTimeHhmm ?: "16:00",
                pendingNonVipAdvances = pending,
                todaySales = todaySales,
                yesterdaySales = yestSales,
                salesGrowthPct = growth,
                todayNetProfit = if (canSeeProfit) todayGross - todayExp else 0L,
                profitSparkline = spark,
                cashBalance = cash,
                totalReceivable = due,
                todayExpense = todayExp,
                tamperAlertCount = tamperCount,
                recentMemos = recent,
            )
        }
    }

    fun inspectMemo(memoId: String) {
        viewModelScope.launch {
            _sheetErrorRes.value = null
            _selectedMemo.value = db.memoDao().withItems(memoId)
        }
    }

    fun dismissMemoSheet() {
        _selectedMemo.value = null
        _sheetErrorRes.value = null
        _sheetNoticeRes.value = null
    }

    fun printSelectedMemo() {
        val detail = _selectedMemo.value ?: return
        viewModelScope.launch {
            receiptActions.printMemo(detail)
                .onSuccess { _sheetNoticeRes.value = R.string.print_done; _sheetErrorRes.value = null }
                .onFailure { _sheetErrorRes.value = R.string.print_failed }
        }
    }

    fun shareSelectedMemoPdf(onIntentReady: (Intent) -> Unit) {
        val detail = _selectedMemo.value ?: return
        viewModelScope.launch {
            runCatching { receiptActions.shareMemoPdfIntent(detail) }
                .onSuccess(onIntentReady)
                .onFailure { _sheetErrorRes.value = R.string.err_generic }
        }
    }

    fun sendSelectedMemoSms(onIntentReady: (Intent) -> Unit) {
        val detail = _selectedMemo.value ?: return
        viewModelScope.launch {
            when (val out = receiptActions.sendMemoReceiptSms(detail)) {
                is SmsDispatchOutcome.QueuedForSim, is SmsDispatchOutcome.SentViaBulkApi ->
                    _sheetNoticeRes.value = R.string.courier_sms_queued
                is SmsDispatchOutcome.LaunchIntent -> onIntentReady(out.intent)
                else -> _sheetErrorRes.value = R.string.err_generic
            }
        }
    }

    fun reverseSelectedMemo(note: String) {
        val target = _selectedMemo.value?.memo ?: return
        viewModelScope.launch {
            runCatching {
                val session = sessionManager.current()
                ledgerEngine.reverseMemo(session, target.id, note)
            }.onSuccess {
                _selectedMemo.value = db.memoDao().withItems(target.id)
                _sheetErrorRes.value = null
            }.onFailure { err ->
                _sheetErrorRes.value = err.toErrorRes()
            }
        }
    }
}
