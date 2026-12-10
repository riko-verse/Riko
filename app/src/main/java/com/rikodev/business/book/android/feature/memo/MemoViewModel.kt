package com.rikodev.business.book.android.feature.memo

import android.content.Intent
import androidx.annotation.StringRes
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.rikodev.business.book.android.R
import com.rikodev.business.book.android.core.common.Digits
import com.rikodev.business.book.android.core.common.Ids
import com.rikodev.business.book.android.core.common.Money
import com.rikodev.business.book.android.core.common.Phones
import com.rikodev.business.book.android.core.common.Qty
import com.rikodev.business.book.android.core.common.SmartBanglaChatParser
import com.rikodev.business.book.android.core.common.toErrorRes
import com.rikodev.business.book.android.core.database.HisabDatabase
import com.rikodev.business.book.android.core.database.dao.MemoWithItems
import com.rikodev.business.book.android.core.database.entity.MemoEntity
import com.rikodev.business.book.android.core.database.entity.MemoType
import com.rikodev.business.book.android.core.database.entity.PartyEntity
import com.rikodev.business.book.android.core.database.entity.PaymentChannel
import com.rikodev.business.book.android.core.database.entity.PaymentMode
import com.rikodev.business.book.android.core.database.entity.ProductEntity
import com.rikodev.business.book.android.core.database.ledger.LedgerEngine
import com.rikodev.business.book.android.core.database.ledger.MemoCalculator
import com.rikodev.business.book.android.core.database.ledger.MemoDraft
import com.rikodev.business.book.android.core.database.ledger.MemoLineDraft
import com.rikodev.business.book.android.core.database.ledger.MemoNumberGenerator
import com.rikodev.business.book.android.core.database.ledger.MemoTotals
import com.rikodev.business.book.android.core.hardware.ReceiptActionHelper
import com.rikodev.business.book.android.core.hardware.sms.SmsDispatchOutcome
import com.rikodev.business.book.android.core.security.RoleGuard
import com.rikodev.business.book.android.core.security.SessionManager
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

data class UiMemoLine(
    val localId: String = Ids.uuid(),
    val productId: String?,
    val name: String,
    val qty: Double,
    val unitSellInput: String,
    val unitSellPoisha: Long,
    val unitBuyPoisha: Long = 0,
) {
    fun toDraft(): MemoLineDraft = MemoLineDraft(
        productId = productId,
        name = name,
        qty = qty,
        unitSellPrice = unitSellPoisha,
        unitBuyPrice = unitBuyPoisha,
    )
}

data class MemoFormState(
    val previewMemoNumber: String = "SM-…",
    val canEditBuyPrice: Boolean = true,
    val customerName: String = "",
    val customerPhone: String = "",
    val selectedParty: PartyEntity? = null,
    val partySuggestions: List<PartyEntity> = emptyList(),
    val lines: List<UiMemoLine> = emptyList(),
    val discountInput: String = "",
    val paymentMode: PaymentMode = PaymentMode.FULL_CASH,
    val paidInput: String = "",
    val channel: PaymentChannel = PaymentChannel.CASH,
    val totals: MemoTotals = MemoTotals(0, 0, 0, 0, 0),
    val lastSavedNumber: String? = null,
    @StringRes val errorRes: Int? = null,
    val pasteFlashTick: Int = 0,
)

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class MemoViewModel @Inject constructor(
    private val db: HisabDatabase,
    private val sessionManager: SessionManager,
    private val ledgerEngine: LedgerEngine,
    private val memoNumbers: MemoNumberGenerator,
    private val receiptActions: ReceiptActionHelper,
) : ViewModel() {

    private val _form = MutableStateFlow(MemoFormState())
    val form: StateFlow<MemoFormState> = _form.asStateFlow()

    private val _selectedMemo = MutableStateFlow<MemoWithItems?>(null)
    val selectedMemo: StateFlow<MemoWithItems?> = _selectedMemo.asStateFlow()

    @StringRes
    private val _sheetErrorRes = MutableStateFlow<Int?>(null)
    val sheetErrorRes: StateFlow<Int?> = _sheetErrorRes.asStateFlow()

    @StringRes
    private val _sheetNoticeRes = MutableStateFlow<Int?>(null)
    val sheetNoticeRes: StateFlow<Int?> = _sheetNoticeRes.asStateFlow()

    private var searchJob: Job? = null

    val catalogProducts: StateFlow<List<ProductEntity>> = sessionManager.session
        .filterNotNull()
        .flatMapLatest { s -> db.productDao().observeAll(s.shopId) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val recentMemos: StateFlow<List<MemoEntity>> = sessionManager.session
        .filterNotNull()
        .flatMapLatest { s -> db.memoDao().observeRecent(s.shopId, 10) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    init {
        viewModelScope.launch {
            val s = sessionManager.ensure()
            val nextNo = memoNumbers.previewNext(MemoType.SHORT_LOCAL)
            _form.update {
                it.copy(
                    previewMemoNumber = nextNo,
                    canEditBuyPrice = RoleGuard.canEditBuyPrice(s),
                )
            }
        }
    }

    fun onCustomerNameChange(value: String) {
        _form.update { it.copy(customerName = value, selectedParty = null, errorRes = null) }
        triggerPartySearch(value)
    }

    fun onCustomerPhoneChange(value: String) {
        _form.update { it.copy(customerPhone = value, selectedParty = null, errorRes = null) }
        triggerPartySearch(value)
    }

    private fun triggerPartySearch(query: String) {
        searchJob?.cancel()
        val q = Digits.toLatin(query).trim()
        if (q.length < 2) {
            _form.update { it.copy(partySuggestions = emptyList()) }
            return
        }
        searchJob = viewModelScope.launch {
            delay(120)
            val s = sessionManager.current()
            val hits = db.partyDao().search(s.shopId, q, 6)
            _form.update { it.copy(partySuggestions = hits) }
        }
    }

    fun selectParty(party: PartyEntity) {
        _form.update {
            it.copy(
                selectedParty = party,
                customerName = party.name,
                customerPhone = party.phone,
                partySuggestions = emptyList(),
                errorRes = null,
            )
        }
    }

    fun clearSelectedParty() {
        _form.update { it.copy(selectedParty = null, customerName = "", customerPhone = "", partySuggestions = emptyList()) }
    }

    /**
     * Deterministic on-device Bangla/Banglish clipboard parser (spec §5.3).
     * Never auto-saves; populates fields for instant visual verification.
     */
    fun applySmartPaste(rawClipboard: String) {
        val text = rawClipboard.trim()
        if (text.isEmpty()) {
            _form.update { it.copy(errorRes = R.string.memo_smart_paste_empty) }
            return
        }
        val parsed = SmartBanglaChatParser.parse(text)
        viewModelScope.launch {
            val s = sessionManager.current()
            val matchedParty = if (parsed.recipientPhone.isNotEmpty()) {
                db.partyDao().findByPhone(s.shopId, parsed.recipientPhone)
            } else null

            _form.update { cur ->
                val newLines = if (parsed.itemDescription.isNotBlank() && parsed.codAmountPoisha != null && cur.lines.isEmpty()) {
                    val total = parsed.codAmountPoisha + (parsed.advanceAmountPoisha ?: 0L)
                    listOf(
                        UiMemoLine(
                            productId = null,
                            name = parsed.itemDescription,
                            qty = 1.0,
                            unitSellInput = Money.toInput(total),
                            unitSellPoisha = total,
                        ),
                    )
                } else cur.lines

                val nextMode = when {
                    parsed.advanceAmountPoisha != null && parsed.advanceAmountPoisha > 0L && (parsed.codAmountPoisha ?: 0L) > 0L -> PaymentMode.PARTIAL
                    else -> cur.paymentMode
                }

                recalc(
                    cur.copy(
                        selectedParty = matchedParty ?: cur.selectedParty,
                        customerName = matchedParty?.name ?: parsed.recipientName.ifEmpty { cur.customerName },
                        customerPhone = matchedParty?.phone ?: parsed.recipientPhone.ifEmpty { cur.customerPhone },
                        lines = newLines,
                        paymentMode = nextMode,
                        paidInput = parsed.advanceAmountPoisha?.takeIf { it > 0L }?.let { Money.toInput(it) } ?: cur.paidInput,
                        partySuggestions = emptyList(),
                        errorRes = null,
                        pasteFlashTick = cur.pasteFlashTick + 1,
                    ),
                )
            }
        }
    }

    fun addCatalogProduct(product: ProductEntity) {
        _form.update { cur ->
            val idx = cur.lines.indexOfFirst { it.productId == product.id }
            val updated = if (idx >= 0) {
                cur.lines.mapIndexed { i, line -> if (i == idx) line.copy(qty = line.qty + 1.0) else line }
            } else {
                cur.lines + UiMemoLine(
                    productId = product.id,
                    name = product.name,
                    qty = 1.0,
                    unitSellInput = Money.toInput(product.sellPrice),
                    unitSellPoisha = product.sellPrice,
                    unitBuyPoisha = product.buyPrice,
                )
            }
            recalc(cur.copy(lines = updated, errorRes = null, lastSavedNumber = null))
        }
    }

    fun addCustomItem(name: String, qtyText: String, sellText: String, buyText: String): Boolean {
        val cleanName = name.trim()
        val qty = Qty.parse(qtyText) ?: 0.0
        val sell = Money.parse(sellText) ?: -1L
        val buy = if (buyText.isBlank()) 0L else (Money.parse(buyText) ?: 0L)
        if (cleanName.isEmpty() || qty <= 0.0 || sell < 0L) {
            _form.update { it.copy(errorRes = R.string.err_invalid_line) }
            return false
        }
        _form.update { cur ->
            val line = UiMemoLine(
                productId = null,
                name = cleanName,
                qty = qty,
                unitSellInput = Money.toInput(sell),
                unitSellPoisha = sell,
                unitBuyPoisha = if (cur.canEditBuyPrice) buy.coerceAtLeast(0L) else 0L,
            )
            recalc(cur.copy(lines = cur.lines + line, errorRes = null, lastSavedNumber = null))
        }
        return true
    }

    fun changeLineQty(localId: String, delta: Double) {
        _form.update { cur ->
            val updated = cur.lines.mapNotNull { line ->
                if (line.localId != localId) line
                else {
                    val next = line.qty + delta
                    if (next <= 0.0) null else line.copy(qty = next)
                }
            }
            recalc(cur.copy(lines = updated, errorRes = null))
        }
    }

    fun overrideLinePrice(localId: String, priceText: String) {
        val parsed = Money.parse(priceText)?.coerceAtLeast(0L) ?: 0L
        _form.update { cur ->
            val updated = cur.lines.map { line ->
                if (line.localId == localId) line.copy(unitSellInput = priceText, unitSellPoisha = parsed) else line
            }
            recalc(cur.copy(lines = updated, errorRes = null))
        }
    }

    fun removeLine(localId: String) {
        _form.update { cur -> recalc(cur.copy(lines = cur.lines.filterNot { it.localId == localId })) }
    }

    fun onDiscountChange(value: String) {
        _form.update { cur -> recalc(cur.copy(discountInput = value, errorRes = null)) }
    }

    fun onPaymentModeChange(mode: PaymentMode) {
        _form.update { cur -> recalc(cur.copy(paymentMode = mode, errorRes = null)) }
    }

    fun onPaidInputChange(value: String) {
        _form.update { cur -> recalc(cur.copy(paidInput = value, errorRes = null)) }
    }

    fun onChannelChange(channel: PaymentChannel) {
        _form.update { it.copy(channel = channel) }
    }

    private fun recalc(state: MemoFormState): MemoFormState {
        val draft = toDraft(state)
        return state.copy(totals = MemoCalculator.preview(draft))
    }

    private fun toDraft(state: MemoFormState): MemoDraft = MemoDraft(
        lines = state.lines.map { it.toDraft() },
        paymentMode = state.paymentMode,
        discount = Money.parse(state.discountInput) ?: 0L,
        paidInput = Money.parse(state.paidInput) ?: 0L,
        partyId = state.selectedParty?.id,
        customerName = state.customerName,
        customerPhone = Phones.normalize(state.customerPhone),
        channel = state.channel,
        memoType = MemoType.SHORT_LOCAL,
    )

    fun saveMemo() {
        val snapshot = _form.value
        viewModelScope.launch {
            runCatching {
                val session = sessionManager.current()
                ledgerEngine.createMemo(session, toDraft(snapshot))
            }.onSuccess { saved ->
                val nextPreview = memoNumbers.previewNext(MemoType.SHORT_LOCAL)
                _form.update { cur ->
                    MemoFormState(
                        previewMemoNumber = nextPreview,
                        canEditBuyPrice = cur.canEditBuyPrice,
                        lastSavedNumber = saved.memoNumber,
                    )
                }
            }.onFailure { err ->
                _form.update { it.copy(errorRes = err.toErrorRes()) }
            }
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
