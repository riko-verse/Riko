package com.rikodev.business.book.android.feature.stock_ledger

import androidx.annotation.StringRes
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.rikodev.business.book.android.core.common.Clock
import com.rikodev.business.book.android.core.common.Days
import com.rikodev.business.book.android.core.common.Money
import com.rikodev.business.book.android.core.common.Qty
import com.rikodev.business.book.android.core.common.toErrorRes
import com.rikodev.business.book.android.core.database.CatalogRepository
import com.rikodev.business.book.android.core.database.HisabDatabase
import com.rikodev.business.book.android.core.database.PartyInput
import com.rikodev.business.book.android.core.database.ProductInput
import com.rikodev.business.book.android.core.database.entity.LedgerEntryEntity
import com.rikodev.business.book.android.core.database.entity.PartyEntity
import com.rikodev.business.book.android.core.database.entity.PartyType
import com.rikodev.business.book.android.core.database.entity.PaymentChannel
import com.rikodev.business.book.android.core.database.entity.ProductEntity
import com.rikodev.business.book.android.core.database.entity.StockReason
import com.rikodev.business.book.android.core.database.ledger.LedgerEngine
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
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject
import kotlin.math.roundToLong

enum class PartyFilter { ALL, HAS_DUE, VIP_WHOLESALE }

data class StockUiState(
    val canViewBuyPrice: Boolean = true,
    val products: List<ProductEntity> = emptyList(),
    val categories: List<String> = emptyList(),
    val totalSellValue: Long = 0,
    val totalCostValue: Long = 0,
    val lowStockCount: Int = 0,
    val parties: List<PartyEntity> = emptyList(),
    val totalReceivable: Long = 0,
    val todayExpenses: List<LedgerEntryEntity> = emptyList(),
    val todayExpenseTotal: Long = 0,
)

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class StockViewModel @Inject constructor(
    private val db: HisabDatabase,
    private val catalogRepo: CatalogRepository,
    private val ledgerEngine: LedgerEngine,
    private val sessionManager: SessionManager,
    private val clock: Clock,
) : ViewModel() {

    private val _selectedPartyId = MutableStateFlow<String?>(null)

    @StringRes
    private val _errorRes = MutableStateFlow<Int?>(null)
    val errorRes: StateFlow<Int?> = _errorRes.asStateFlow()

    init {
        viewModelScope.launch { sessionManager.ensure() }
    }

    val uiState: StateFlow<StockUiState> = sessionManager.session
        .filterNotNull()
        .flatMapLatest { s ->
            val canBuy = RoleGuard.canViewBuyPrice(s)
            val todayRange = Days.rangeOf(Days.today(clock), clock.zone())
            val from = todayRange.first
            val to = todayRange.last + 1

            val prodAndCat = combine(
                db.productDao().observeAll(s.shopId),
                db.productDao().observeCategories(s.shopId),
            ) { prods, cats -> prods to cats }

            val partyAndRec = combine(
                db.partyDao().observeAll(s.shopId),
                db.partyDao().observeTotalReceivable(s.shopId),
            ) { parties, rec -> parties to rec }

            val expPair = combine(
                db.ledgerDao().observeExpenses(s.shopId, from, to),
                db.ledgerDao().observeExpenseTotal(s.shopId, from, to),
            ) { exps, total -> exps to total }

            combine(prodAndCat, partyAndRec, expPair) { (prods, cats), (parties, rec), (exps, expTot) ->
                val totalSell = prods.sumOf { (it.cachedStockQty.coerceAtLeast(0.0) * it.sellPrice).roundToLong() }
                val totalCost = if (canBuy) {
                    prods.sumOf { (it.cachedStockQty.coerceAtLeast(0.0) * it.buyPrice).roundToLong() }
                } else 0L
                val lowCount = prods.count { it.cachedStockQty <= it.lowStockThreshold }
                StockUiState(
                    canViewBuyPrice = canBuy,
                    products = prods,
                    categories = cats,
                    totalSellValue = totalSell,
                    totalCostValue = totalCost,
                    lowStockCount = lowCount,
                    parties = parties,
                    totalReceivable = rec,
                    todayExpenses = exps,
                    todayExpenseTotal = expTot,
                )
            }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), StockUiState())

    val selectedParty: StateFlow<PartyEntity?> = _selectedPartyId
        .flatMapLatest { id -> if (id == null) flowOf(null) else db.partyDao().observeById(id) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    val selectedPartyLedger: StateFlow<List<LedgerEntryEntity>> = _selectedPartyId
        .flatMapLatest { id ->
            val flow: Flow<List<LedgerEntryEntity>> = if (id == null) flowOf(emptyList()) else db.ledgerDao().observeForParty(id)
            flow
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    fun clearError() {
        _errorRes.value = null
    }

    fun stepProductStock(productId: String, delta: Double) {
        viewModelScope.launch {
            runCatching {
                val s = sessionManager.current()
                val reason = if (delta > 0) StockReason.RESTOCK else StockReason.ADJUSTMENT
                ledgerEngine.adjustStock(s, productId, delta, reason)
            }.onFailure { _errorRes.value = it.toErrorRes() }
        }
    }

    fun saveProduct(
        existingId: String?,
        name: String,
        category: String,
        unit: String,
        sku: String,
        buyText: String,
        sellText: String,
        lowThresholdText: String,
        openingOrDeltaText: String,
        onSuccess: () -> Unit,
    ) {
        val buy = if (buyText.isBlank()) 0L else (Money.parse(buyText) ?: -1L)
        val sell = Money.parse(sellText) ?: -1L
        val low = if (lowThresholdText.isBlank()) 0.0 else (Qty.parse(lowThresholdText) ?: -1.0)
        val qtyVal = if (openingOrDeltaText.isBlank()) 0.0 else (Qty.parse(openingOrDeltaText) ?: Double.NaN)

        if (name.isBlank() || buy < 0L || sell < 0L || low < 0.0 || qtyVal.isNaN()) {
            _errorRes.value = com.rikodev.business.book.android.R.string.err_invalid_line
            return
        }

        viewModelScope.launch {
            runCatching {
                val s = sessionManager.current()
                val input = ProductInput(
                    name = name,
                    category = category,
                    unit = unit,
                    sku = sku,
                    buyPrice = buy,
                    sellPrice = sell,
                    lowStockThreshold = low,
                    openingStock = if (existingId == null) qtyVal else 0.0,
                )
                if (existingId == null) {
                    catalogRepo.createProduct(s, input)
                } else {
                    catalogRepo.updateProduct(s, existingId, input)
                    if (qtyVal != 0.0) {
                        val reason = if (qtyVal > 0) StockReason.RESTOCK else StockReason.ADJUSTMENT
                        ledgerEngine.adjustStock(s, existingId, qtyVal, reason)
                    }
                }
            }.onSuccess {
                _errorRes.value = null
                onSuccess()
            }.onFailure {
                _errorRes.value = it.toErrorRes()
            }
        }
    }

    fun archiveProduct(productId: String, onSuccess: () -> Unit) {
        viewModelScope.launch {
            catalogRepo.archiveProduct(productId)
            onSuccess()
        }
    }

    fun openParty(partyId: String) {
        _errorRes.value = null
        _selectedPartyId.value = partyId
    }

    fun closeParty() {
        _selectedPartyId.value = null
        _errorRes.value = null
    }

    fun saveParty(
        existingId: String?,
        name: String,
        phone: String,
        address: String,
        type: PartyType,
        onSuccess: () -> Unit,
    ) {
        viewModelScope.launch {
            runCatching {
                val s = sessionManager.current()
                val input = PartyInput(name = name, phone = phone, address = address, type = type)
                if (existingId == null) catalogRepo.createParty(s, input) else catalogRepo.updateParty(existingId, input)
            }.onSuccess {
                _errorRes.value = null
                onSuccess()
            }.onFailure {
                _errorRes.value = it.toErrorRes()
            }
        }
    }

    fun collectPartyDue(partyId: String, amountText: String, channel: PaymentChannel, note: String, onSuccess: () -> Unit) {
        val amount = Money.parse(amountText) ?: 0L
        viewModelScope.launch {
            runCatching {
                val s = sessionManager.current()
                ledgerEngine.collectDue(s, partyId, amount, channel, note)
            }.onSuccess {
                _errorRes.value = null
                onSuccess()
            }.onFailure {
                _errorRes.value = it.toErrorRes()
            }
        }
    }

    fun addExpense(amountText: String, channel: PaymentChannel, note: String, onSuccess: () -> Unit) {
        val amount = Money.parse(amountText) ?: 0L
        viewModelScope.launch {
            runCatching {
                val s = sessionManager.current()
                ledgerEngine.addExpense(s, amount, channel, note)
            }.onSuccess {
                _errorRes.value = null
                onSuccess()
            }.onFailure {
                _errorRes.value = it.toErrorRes()
            }
        }
    }
}
