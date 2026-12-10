package com.rikodev.business.book.android.feature.courier

import android.content.Intent
import androidx.annotation.StringRes
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.rikodev.business.book.android.R
import com.rikodev.business.book.android.core.common.Money
import com.rikodev.business.book.android.core.common.SmartBanglaChatParser
import com.rikodev.business.book.android.core.database.HisabDatabase
import com.rikodev.business.book.android.core.database.entity.BookingStatus
import com.rikodev.business.book.android.core.database.entity.CourierOrderEntity
import com.rikodev.business.book.android.core.hardware.ReceiptActionHelper
import com.rikodev.business.book.android.core.hardware.sms.SmsDispatchOutcome
import com.rikodev.business.book.android.core.hardware.sms.SmsDispatcher
import com.rikodev.business.book.android.core.network.steadfast.CourierProvider
import com.rikodev.business.book.android.core.network.steadfast.FraudScoreSummary
import com.rikodev.business.book.android.core.network.steadfast.NewCourierOrderInput
import com.rikodev.business.book.android.core.network.steadfast.SteadfastBookingCoordinator
import com.rikodev.business.book.android.core.security.SecretVault
import com.rikodev.business.book.android.core.security.SessionManager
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
import kotlinx.serialization.json.Json
import javax.inject.Inject

data class CourierUiState(
    val cutoffHhmm: String = "16:00",
    val pendingNonVipCount: Int = 0,
    val isSandboxMock: Boolean = true,
    val balanceTaka: Long? = null,
    val pendingOrders: List<CourierOrderEntity> = emptyList(),
    val readyOrders: List<CourierOrderEntity> = emptyList(),
    val bookedOrders: List<CourierOrderEntity> = emptyList(),
    val inFlightIds: Set<String> = emptySet(),
    val errorShakeTickById: Map<String, Int> = emptyMap(),
    val bulkMode: Boolean = false,
    val selectedBulkIds: Set<String> = emptySet(),
    val bannerText: String? = null,
    @StringRes val bannerRes: Int? = null,
    val isBannerError: Boolean = false,
)

data class ParcelDraftState(
    val name: String = "",
    val phone: String = "",
    val address: String = "",
    val itemDesc: String = "",
    val codInput: String = "",
    val advanceInput: String = "",
    val advancePaidNow: Boolean = false,
    val pasteFlashTick: Int = 0,
)

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class CourierViewModel @Inject constructor(
    private val db: HisabDatabase,
    private val coordinator: SteadfastBookingCoordinator,
    private val provider: CourierProvider,
    private val smsDispatcher: SmsDispatcher,
    private val receiptActions: ReceiptActionHelper,
    private val sessionManager: SessionManager,
    private val vault: SecretVault,
    private val json: Json,
) : ViewModel() {

    private val _transient = MutableStateFlow(CourierTransient())
    private val _draft = MutableStateFlow(ParcelDraftState())
    val draft: StateFlow<ParcelDraftState> = _draft.asStateFlow()

    private data class CourierTransient(
        val sandboxFlag: Boolean = true,
        val balanceTaka: Long? = null,
        val inFlight: Set<String> = emptySet(),
        val shakes: Map<String, Int> = emptyMap(),
        val bulkMode: Boolean = false,
        val bulkSelected: Set<String> = emptySet(),
        val bannerText: String? = null,
        @StringRes val bannerRes: Int? = null,
        val isError: Boolean = false,
    )

    init {
        viewModelScope.launch {
            sessionManager.ensure()
            _transient.update { it.copy(sandboxFlag = provider.isSandboxMock) }
        }
    }

    val uiState: StateFlow<CourierUiState> = sessionManager.session
        .filterNotNull()
        .flatMapLatest { s ->
            combine(
                db.shopDao().observeShop(s.shopId),
                db.courierOrderDao().observePendingNonVipAdvanceCount(s.shopId),
                db.courierOrderDao().observeAll(s.shopId),
                _transient,
            ) { shop, pendingAlerts, orders, tr ->
                val pending = orders.filter { it.bookingStatus == BookingStatus.DRAFT }
                val ready = orders.filter {
                    it.bookingStatus == BookingStatus.READY ||
                        it.bookingStatus == BookingStatus.VERIFY_REQUIRED ||
                        it.bookingStatus == BookingStatus.BOOKING_IN_FLIGHT
                }
                val booked = orders.filter { it.bookingStatus == BookingStatus.BOOKED }
                CourierUiState(
                    cutoffHhmm = shop?.cutoffTimeHhmm ?: "16:00",
                    pendingNonVipCount = pendingAlerts,
                    isSandboxMock = tr.sandboxFlag,
                    balanceTaka = tr.balanceTaka,
                    pendingOrders = pending,
                    readyOrders = ready,
                    bookedOrders = booked,
                    inFlightIds = tr.inFlight,
                    errorShakeTickById = tr.shakes,
                    bulkMode = tr.bulkMode,
                    selectedBulkIds = tr.bulkSelected,
                    bannerText = tr.bannerText,
                    bannerRes = tr.bannerRes,
                    isBannerError = tr.isError,
                )
            }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), CourierUiState())

    fun parseFraudSnapshot(snapshot: String?): FraudScoreSummary? =
        snapshot?.takeIf { it.isNotBlank() }?.let {
            runCatching { json.decodeFromString<FraudScoreSummary>(it) }.getOrNull()
        }

    // --- Draft & Smart Paste ---
    fun updateDraft(transform: (ParcelDraftState) -> ParcelDraftState) {
        _draft.update(transform)
    }

    fun resetDraft() {
        _draft.value = ParcelDraftState()
    }

    fun smartPasteIntoDraft(rawText: String) {
        val parsed = SmartBanglaChatParser.parse(rawText)
        if (!parsed.hasAnyField) {
            postBannerRes(R.string.memo_smart_paste_empty, isError = true)
            return
        }
        _draft.update { cur ->
            cur.copy(
                name = parsed.recipientName.ifEmpty { cur.name },
                phone = parsed.recipientPhone.ifEmpty { cur.phone },
                address = parsed.recipientAddress.ifEmpty { cur.address },
                itemDesc = parsed.itemDescription.ifEmpty { cur.itemDesc },
                codInput = parsed.codAmountPoisha?.let { Money.toInput(it) } ?: cur.codInput,
                advanceInput = parsed.advanceAmountPoisha?.let { Money.toInput(it) } ?: cur.advanceInput,
                pasteFlashTick = cur.pasteFlashTick + 1,
            )
        }
    }

    fun createOrder(onSaved: () -> Unit) {
        val d = _draft.value
        val cod = if (d.codInput.isBlank()) 0L else (Money.parse(d.codInput) ?: -1L)
        val adv = if (d.advanceInput.isBlank()) 0L else (Money.parse(d.advanceInput) ?: -1L)
        if (d.name.isBlank() || d.phone.isBlank() || d.address.isBlank() || cod < 0L || adv < 0L) {
            postBannerRes(R.string.err_invalid_line, isError = true)
            return
        }
        viewModelScope.launch {
            runCatching {
                val s = sessionManager.current()
                coordinator.createCourierOrder(
                    s,
                    NewCourierOrderInput(
                        recipientName = d.name,
                        recipientPhone = d.phone,
                        recipientAddress = d.address,
                        itemDescription = d.itemDesc,
                        codAmountPoisha = cod,
                        advanceAmountPoisha = adv,
                        advancePaidNow = d.advancePaidNow,
                    ),
                )
            }.onSuccess {
                resetDraft()
                clearBanner()
                onSaved()
            }.onFailure { err ->
                postBannerText(err.message ?: "Error", isError = true)
            }
        }
    }

    // --- Actions on Orders ---
    fun markAdvancePaid(orderId: String) {
        viewModelScope.launch {
            coordinator.markAdvancePaid(orderId)
        }
    }

    fun checkFraud(orderId: String) {
        viewModelScope.launch {
            runCatching { coordinator.fetchAndCacheFraudScore(orderId) }
                .onFailure { postBannerText(it.message ?: "Fraud check failed", isError = true) }
        }
    }

    fun dispatchSingle(order: CourierOrderEntity) {
        if (order.id in _transient.value.inFlight) return
        viewModelScope.launch {
            _transient.update { it.copy(inFlight = it.inFlight + order.id, bannerText = null, bannerRes = null) }
            runCatching {
                coordinator.dispatchOrder(
                    orderId = order.id,
                    itemDescription = order.deliveryStatus.orEmpty(),
                )
            }.onSuccess {
                _transient.update { it.copy(inFlight = it.inFlight - order.id) }
            }.onFailure { err ->
                _transient.update { cur ->
                    val prevTick = cur.shakes[order.id] ?: 0
                    cur.copy(
                        inFlight = cur.inFlight - order.id,
                        shakes = cur.shakes + (order.id to (prevTick + 1)),
                        bannerText = err.message,
                        isError = true,
                    )
                }
            }
        }
    }

    fun toggleBulkMode() {
        _transient.update { it.copy(bulkMode = !it.bulkMode, bulkSelected = emptySet()) }
    }

    fun toggleBulkSelection(orderId: String) {
        _transient.update { cur ->
            val next = if (orderId in cur.bulkSelected) cur.bulkSelected - orderId else cur.bulkSelected + orderId
            cur.copy(bulkSelected = next)
        }
    }

    fun dispatchSelectedBulk() {
        val ids = _transient.value.bulkSelected.toList()
        if (ids.isEmpty()) return
        viewModelScope.launch {
            _transient.update { it.copy(inFlight = it.inFlight + ids) }
            runCatching { coordinator.dispatchBulk(ids) }
                .onSuccess {
                    _transient.update { it.copy(inFlight = it.inFlight - ids.toSet(), bulkMode = false, bulkSelected = emptySet()) }
                }
                .onFailure { err ->
                    _transient.update {
                        it.copy(inFlight = it.inFlight - ids.toSet(), bannerText = err.message, isError = true)
                    }
                }
        }
    }

    fun refreshBookedStatus(orderId: String) {
        viewModelScope.launch {
            val hitNetwork = runCatching { coordinator.refreshDeliveryStatus(orderId) }.getOrDefault(false)
            if (!hitNetwork) {
                postBannerRes(R.string.courier_cooldown_notice, isError = false)
            }
        }
    }

    fun sendAdvanceReminder(order: CourierOrderEntity, onIntentReady: (Intent) -> Unit) {
        viewModelScope.launch {
            val shopName = db.shopDao().firstShop()?.name ?: "Hisab Book"
            val reqAmount = if (order.advanceAmount > 0) Money.format(order.advanceAmount) else Money.format(order.codAmount)
            val msg = "$shopName: আপনার পার্সেল (#${order.invoiceCode}) কুরিয়ারে পাঠাতে $reqAmount অ্যাডভান্স কনফার্ম করুন।"
            when (
                val out = smsDispatcher.dispatch(
                    shopId = order.shopId,
                    rawPhone = order.recipientPhone,
                    messageBody = msg,
                    smsType = SmsDispatcher.TYPE_CUTOFF_REMINDER,
                    isAutomatedCutoffWarning = true,
                )
            ) {
                SmsDispatchOutcome.SkippedVipTrustGuard ->
                    postBannerRes(R.string.courier_vip_sms_blocked, isError = false)
                is SmsDispatchOutcome.QueuedForSim, is SmsDispatchOutcome.SentViaBulkApi ->
                    postBannerRes(R.string.courier_sms_queued, isError = false)
                is SmsDispatchOutcome.LaunchIntent -> onIntentReady(out.intent)
                is SmsDispatchOutcome.Error -> postBannerText(out.reason, isError = true)
            }
        }
    }

    fun printPackingSlip(order: CourierOrderEntity) {
        viewModelScope.launch {
            receiptActions.printCourierSlip(order)
                .onSuccess { postBannerRes(R.string.print_done, isError = false) }
                .onFailure { postBannerRes(R.string.print_failed, isError = true) }
        }
    }

    fun sharePackingSlipPdf(order: CourierOrderEntity, onIntentReady: (Intent) -> Unit) {
        viewModelScope.launch {
            runCatching { receiptActions.shareCourierPdfIntent(order) }
                .onSuccess(onIntentReady)
                .onFailure { postBannerRes(R.string.err_generic, isError = true) }
        }
    }

    // --- Steadfast Credentials & Balance ---
    fun currentApiSetup(): Triple<String, String, Boolean> =
        Triple(vault.steadfastApiKey, vault.steadfastSecretKey, vault.steadfastSandboxMode)

    fun saveApiSetup(apiKey: String, secretKey: String, sandbox: Boolean) {
        vault.steadfastApiKey = apiKey
        vault.steadfastSecretKey = secretKey
        vault.steadfastSandboxMode = sandbox
        _transient.update { it.copy(sandboxFlag = provider.isSandboxMock, bannerText = null, bannerRes = null) }
    }

    fun checkBalance() {
        viewModelScope.launch {
            runCatching { provider.getBalanceTaka() }
                .onSuccess { bal -> _transient.update { it.copy(balanceTaka = bal, isError = false) } }
                .onFailure { postBannerText(it.message ?: "Balance check failed", isError = true) }
        }
    }

    fun requestPickup() {
        viewModelScope.launch {
            runCatching { provider.requestPickup("Shop daily pickup") }
                .onSuccess { msg -> postBannerText(msg, isError = false) }
                .onFailure { postBannerText(it.message ?: "Pickup request failed", isError = true) }
        }
    }

    private fun postBannerRes(@StringRes res: Int, isError: Boolean) {
        _transient.update { it.copy(bannerRes = res, bannerText = null, isError = isError) }
    }

    private fun postBannerText(text: String, isError: Boolean) {
        _transient.update { it.copy(bannerText = text, bannerRes = null, isError = isError) }
    }

    private fun clearBanner() {
        _transient.update { it.copy(bannerText = null, bannerRes = null, isError = false) }
    }
}
