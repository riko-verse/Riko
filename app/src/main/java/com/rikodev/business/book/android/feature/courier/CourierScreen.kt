package com.rikodev.business.book.android.feature.courier

import android.content.Intent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.keyframes
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.ContentPaste
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.rikodev.business.book.android.R
import com.rikodev.business.book.android.core.common.Money
import com.rikodev.business.book.android.core.common.TimeFmt
import com.rikodev.business.book.android.core.database.entity.AdvanceStatus
import com.rikodev.business.book.android.core.database.entity.BookingStatus
import com.rikodev.business.book.android.core.database.entity.CourierOrderEntity
import com.rikodev.business.book.android.core.design.HisabColors
import com.rikodev.business.book.android.core.design.HisabShapes
import com.rikodev.business.book.android.core.design.LocalReduceMotion
import com.rikodev.business.book.android.core.design.NumericStyles
import com.rikodev.business.book.android.core.design.components.BadgeTone
import com.rikodev.business.book.android.core.design.components.EmptyState
import com.rikodev.business.book.android.core.design.components.HairlineCard
import com.rikodev.business.book.android.core.design.components.PrimaryButton
import com.rikodev.business.book.android.core.design.components.SecondaryButton
import com.rikodev.business.book.android.core.design.components.SegmentedPillBar
import com.rikodev.business.book.android.core.design.components.StatusBadge
import com.rikodev.business.book.android.core.network.steadfast.FraudScoreSummary
import kotlinx.coroutines.delay

@Composable
fun CourierScreen(viewModel: CourierViewModel = hiltViewModel()) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val draft by viewModel.draft.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current

    var activeTab by rememberSaveable { mutableIntStateOf(0) }
    var showNewParcelSheet by remember { mutableStateOf(false) }
    var showSetupSheet by remember { mutableStateOf(false) }

    if (showNewParcelSheet) {
        NewParcelSheet(
            draft = draft,
            onUpdate = viewModel::updateDraft,
            onSmartPaste = { viewModel.smartPasteIntoDraft(clipboard.getText()?.text.orEmpty()) },
            onSave = { viewModel.createOrder { showNewParcelSheet = false } },
            onDismiss = { showNewParcelSheet = false },
        )
    }

    if (showSetupSheet) {
        val (initApi, initSecret, initSandbox) = remember { viewModel.currentApiSetup() }
        SteadfastSetupSheet(
            initialApiKey = initApi,
            initialSecretKey = initSecret,
            initialSandbox = initSandbox,
            balanceTaka = state.balanceTaka,
            onSave = { api, sec, sb ->
                viewModel.saveApiSetup(api, sec, sb)
                showSetupSheet = false
            },
            onCheckBalance = viewModel::checkBalance,
            onRequestPickup = viewModel::requestPickup,
            onDismiss = { showSetupSheet = false },
        )
    }

    val currentOrders = when (activeTab) {
        0 -> state.pendingOrders
        1 -> state.readyOrders
        else -> state.bookedOrders
    }

    Column(Modifier.fillMaxSize()) {
        // Header
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text(stringResource(R.string.courier_title), style = MaterialTheme.typography.headlineSmall)
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    StatusBadge(
                        text = stringResource(if (state.isSandboxMock) R.string.courier_mode_sandbox else R.string.courier_mode_live),
                        tone = if (state.isSandboxMock) BadgeTone.Info else BadgeTone.Success,
                    )
                    state.balanceTaka?.let { bal ->
                        Text(
                            stringResource(R.string.courier_balance_value, bal),
                            style = NumericStyles.Small,
                            color = HisabColors.TextSecondary,
                        )
                    }
                }
            }
            IconButton(onClick = { showSetupSheet = true }) {
                Icon(Icons.Outlined.Settings, stringResource(R.string.courier_api_setup), tint = HisabColors.TextSecondary)
            }
            PrimaryButton(
                text = stringResource(R.string.courier_new_parcel),
                onClick = { showNewParcelSheet = true },
            )
        }

        // Cutoff banner
        Row(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
                .clip(HisabShapes.Control)
                .background(HisabColors.WarningBg)
                .padding(horizontal = 12.dp, vertical = 9.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(Icons.Outlined.Schedule, null, tint = HisabColors.WarningContent, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(8.dp))
            Text(
                stringResource(R.string.dash_cutoff_banner, state.pendingNonVipCount, TimeFmt.formatHhmm(state.cutoffHhmm)),
                style = MaterialTheme.typography.labelLarge,
                color = HisabColors.WarningContent,
                modifier = Modifier.weight(1f),
            )
            if (activeTab == 1 && state.readyOrders.isNotEmpty()) {
                TextButton(onClick = viewModel::toggleBulkMode) {
                    Text(stringResource(R.string.courier_bulk_toggle))
                }
            }
        }

        Spacer(Modifier.height(10.dp))

        // Segmented Tabs: Pending / Ready / Booked
        SegmentedPillBar(
            options = listOf(
                stringResource(R.string.courier_tab_pending, state.pendingOrders.size),
                stringResource(R.string.courier_tab_ready, state.readyOrders.size),
                stringResource(R.string.courier_tab_booked, state.bookedOrders.size),
            ),
            selectedIndex = activeTab,
            onSelect = { activeTab = it },
            modifier = Modifier.padding(horizontal = 16.dp),
        )

        val bannerMsg = state.bannerText ?: state.bannerRes?.let { stringResource(it) }
        if (bannerMsg != null) {
            Text(
                bannerMsg,
                style = MaterialTheme.typography.bodySmall,
                color = if (state.isBannerError) HisabColors.DangerContent else HisabColors.PrimaryPressed,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 6.dp)
                    .clip(HisabShapes.Control)
                    .background(if (state.isBannerError) HisabColors.DangerBg else HisabColors.SkySoftTint)
                    .padding(10.dp),
            )
        }

        LazyColumn(
            modifier = Modifier.weight(1f),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (currentOrders.isEmpty()) {
                item(key = "empty") {
                    HairlineCard(Modifier.fillMaxWidth()) {
                        EmptyState(stringResource(R.string.courier_empty_tab))
                    }
                }
            } else {
                items(currentOrders, key = { it.id }) { order ->
                    CourierOrderCard(
                        order = order,
                        fraud = viewModel.parseFraudSnapshot(order.fraudScoreSnapshot),
                        isInFlight = order.id in state.inFlightIds,
                        shakeTick = state.errorShakeTickById[order.id] ?: 0,
                        bulkMode = activeTab == 1 && state.bulkMode,
                        bulkChecked = order.id in state.selectedBulkIds,
                        onToggleBulk = { viewModel.toggleBulkSelection(order.id) },
                        onMarkPaid = { viewModel.markAdvancePaid(order.id) },
                        onRemindSms = {
                            viewModel.sendAdvanceReminder(order) { intent ->
                                runCatching { context.startActivity(intent) }
                            }
                        },
                        onCheckFraud = { viewModel.checkFraud(order.id) },
                        onDispatch = { viewModel.dispatchSingle(order) },
                        onRefreshStatus = { viewModel.refreshBookedStatus(order.id) },
                        onPrintSlip = { viewModel.printPackingSlip(order) },
                        onSharePdf = {
                            viewModel.sharePackingSlipPdf(order) { intent ->
                                runCatching { context.startActivity(Intent.createChooser(intent, null)) }
                            }
                        },
                    )
                }
            }
        }

        if (activeTab == 1 && state.bulkMode && state.selectedBulkIds.isNotEmpty()) {
            Box(
                Modifier
                    .fillMaxWidth()
                    .background(HisabColors.SurfaceCard)
                    .border(1.dp, HisabColors.BorderHairline)
                    .padding(16.dp),
            ) {
                PrimaryButton(
                    text = stringResource(R.string.courier_bulk_send, state.selectedBulkIds.size),
                    onClick = viewModel::dispatchSelectedBulk,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
    }
}

@Composable
private fun CourierOrderCard(
    order: CourierOrderEntity,
    fraud: FraudScoreSummary?,
    isInFlight: Boolean,
    shakeTick: Int,
    bulkMode: Boolean,
    bulkChecked: Boolean,
    onToggleBulk: () -> Unit,
    onMarkPaid: () -> Unit,
    onRemindSms: () -> Unit,
    onCheckFraud: () -> Unit,
    onDispatch: () -> Unit,
    onRefreshStatus: () -> Unit,
    onPrintSlip: () -> Unit,
    onSharePdf: () -> Unit,
) {
    val reduce = LocalReduceMotion.current
    val density = LocalDensity.current
    val swipeThresholdPx = with(density) { 88.dp.toPx() }
    val shakeMaxPx = with(density) { 10.dp.toPx() }
    var dragOffsetPx by remember { mutableFloatStateOf(0f) }

    // Signature error shake: ±10dp 2-cycle horizontal shake, 320ms, zero overshoot (spec §4.3 #3)
    val shakeAnim = remember { Animatable(0f) }
    LaunchedEffect(shakeTick) {
        if (shakeTick > 0 && !reduce) {
            shakeAnim.animateTo(
                targetValue = 0f,
                animationSpec = keyframes {
                    durationMillis = 320
                    -shakeMaxPx at 50
                    shakeMaxPx at 120
                    -(shakeMaxPx * 0.7f) at 200
                    (shakeMaxPx * 0.7f) at 265
                    0f at 320
                },
            )
        }
    }

    HairlineCard(
        modifier = Modifier
            .fillMaxWidth()
            .graphicsLayer { translationX = dragOffsetPx + shakeAnim.value }
            .pointerInput(order.id, order.bookingStatus) {
                if (order.bookingStatus != BookingStatus.BOOKED) {
                    detectHorizontalDragGestures(
                        onDragEnd = {
                            if (dragOffsetPx > swipeThresholdPx) onMarkPaid()
                            else if (dragOffsetPx < -swipeThresholdPx) onRemindSms()
                            dragOffsetPx = 0f
                        },
                        onDragCancel = { dragOffsetPx = 0f },
                        onHorizontalDrag = { _, dragAmount ->
                            dragOffsetPx = (dragOffsetPx + dragAmount).coerceIn(-swipeThresholdPx * 1.3f, swipeThresholdPx * 1.3f)
                        },
                    )
                }
            },
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                if (bulkMode) {
                    Checkbox(checked = bulkChecked, onCheckedChange = { onToggleBulk() })
                }
                Column(Modifier.weight(1f)) {
                    Text(order.recipientName, style = MaterialTheme.typography.titleMedium)
                    Text(
                        "${order.recipientPhone} • #${order.invoiceCode}",
                        style = NumericStyles.Small,
                        color = HisabColors.TextSecondary,
                    )
                }
                AdvanceBadge(order.advanceStatus)
            }

            Text(order.recipientAddress, style = MaterialTheme.typography.bodySmall, color = HisabColors.TextSecondary)

            // Amounts & Fraud Score row
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                Column {
                    Text(
                        "COD ${Money.format(order.codAmount)}" +
                            if (order.advanceAmount > 0) " • Adv ${Money.format(order.advanceAmount)}" else "",
                        style = NumericStyles.Medium,
                    )
                }
                if (fraud != null) {
                    val (tone, fmtRes) = when {
                        fraud.safePercent >= 80 -> BadgeTone.Success to R.string.courier_fraud_safe
                        fraud.safePercent >= 55 -> BadgeTone.Warning to R.string.courier_fraud_caution
                        else -> BadgeTone.Danger to R.string.courier_fraud_risk
                    }
                    StatusBadge(
                        text = stringResource(fmtRes, fraud.safePercent, fraud.delivered, fraud.totalParcels),
                        tone = tone,
                    )
                } else {
                    Text(
                        stringResource(R.string.courier_fraud_check),
                        style = MaterialTheme.typography.labelMedium,
                        color = HisabColors.PrimaryAction,
                        modifier = Modifier
                            .clip(HisabShapes.Pill)
                            .background(HisabColors.SkySoftTint)
                            .clickable(onClick = onCheckFraud)
                            .padding(horizontal = 10.dp, vertical = 5.dp),
                    )
                }
            }

            // 3-Step Progress Tracker: Advance -> Steadfast -> Delivered
            ThreeStepTracker(order)

            // Quick Actions + Morphing Send Button
            if (order.bookingStatus != BookingStatus.BOOKED) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (order.advanceStatus == AdvanceStatus.PENDING) {
                        SecondaryButton(
                            text = stringResource(R.string.courier_mark_paid),
                            onClick = onMarkPaid,
                            modifier = Modifier.weight(1f),
                        )
                    }
                    SecondaryButton(
                        text = stringResource(R.string.courier_remind_sms),
                        onClick = onRemindSms,
                        modifier = Modifier.weight(1f),
                    )
                }
            }

            MorphingDispatchButton(
                order = order,
                isInFlight = isInFlight,
                onClick = {
                    if (order.bookingStatus == BookingStatus.BOOKED) onRefreshStatus() else onDispatch()
                },
            )

            // Print / PDF Packing Slip row
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                SecondaryButton(
                    text = stringResource(R.string.print_thermal_btn),
                    onClick = onPrintSlip,
                    modifier = Modifier.weight(1f),
                )
                SecondaryButton(
                    text = stringResource(R.string.print_pdf_btn),
                    onClick = onSharePdf,
                    modifier = Modifier.weight(1f),
                )
                if (order.bookingStatus == BookingStatus.BOOKED) {
                    SecondaryButton(
                        text = stringResource(R.string.courier_refresh_status),
                        onClick = onRefreshStatus,
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }
    }
}

@Composable
private fun AdvanceBadge(status: AdvanceStatus) {
    val (res, tone) = when (status) {
        AdvanceStatus.PAID -> R.string.courier_adv_paid to BadgeTone.Success
        AdvanceStatus.WAIVED_VIP -> R.string.courier_adv_vip to BadgeTone.Info
        AdvanceStatus.PENDING -> R.string.courier_adv_pending to BadgeTone.Warning
    }
    StatusBadge(stringResource(res), tone)
}

@Composable
private fun ThreeStepTracker(order: CourierOrderEntity) {
    val step1Done = order.advanceStatus != AdvanceStatus.PENDING
    val step2Done = order.bookingStatus == BookingStatus.BOOKED
    val step3Done = order.deliveryStatus?.equals("delivered", ignoreCase = true) == true

    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        StepNode(stringResource(R.string.courier_step_advance), step1Done)
        Box(
            Modifier
                .weight(1f)
                .height(2.dp)
                .background(if (step2Done) HisabColors.SuccessContent else HisabColors.BorderHairline),
        )
        StepNode(stringResource(R.string.courier_step_steadfast), step2Done)
        Box(
            Modifier
                .weight(1f)
                .height(2.dp)
                .background(if (step3Done) HisabColors.SuccessContent else HisabColors.BorderHairline),
        )
        StepNode(stringResource(R.string.courier_step_delivered), step3Done)
    }
}

@Composable
private fun StepNode(label: String, done: Boolean) {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(horizontal = 4.dp)) {
        Box(
            Modifier
                .size(16.dp)
                .clip(CircleShape)
                .background(if (done) HisabColors.SuccessContent else HisabColors.BorderHairline),
            contentAlignment = Alignment.Center,
        ) {
            if (done) {
                Icon(Icons.Outlined.Check, null, tint = HisabColors.SurfaceCard, modifier = Modifier.size(11.dp))
            }
        }
        Spacer(Modifier.width(4.dp))
        Text(
            label,
            style = MaterialTheme.typography.labelSmall,
            color = if (done) HisabColors.SuccessContent else HisabColors.TextSecondary,
        )
    }
}

/**
 * Morphing Send to Steadfast CTA (spec §4.3 #3):
 * `#0284C7` idle -> compact spinner in-flight -> `#15803D` green booked state (`400ms`).
 */
@Composable
private fun MorphingDispatchButton(
    order: CourierOrderEntity,
    isInFlight: Boolean,
    onClick: () -> Unit,
) {
    val isBooked = order.bookingStatus == BookingStatus.BOOKED
    val isVerify = order.bookingStatus == BookingStatus.VERIFY_REQUIRED
    val targetBg = when {
        isBooked -> HisabColors.SuccessContent
        isVerify -> HisabColors.WarningContent
        else -> HisabColors.PrimaryAction
    }
    val bg by animateColorAsState(targetBg, tween(400), label = "dispatchBg")

    Button(
        onClick = onClick,
        enabled = !isInFlight,
        modifier = Modifier.fillMaxWidth().height(46.dp),
        shape = HisabShapes.Control,
        colors = ButtonDefaults.buttonColors(
            containerColor = bg,
            contentColor = HisabColors.SurfaceCard,
            disabledContainerColor = HisabColors.PrimaryAction.copy(alpha = 0.7f),
            disabledContentColor = HisabColors.SurfaceCard,
        ),
        elevation = ButtonDefaults.buttonElevation(0.dp, 0.dp, 0.dp),
    ) {
        when {
            isInFlight -> {
                CircularProgressIndicator(
                    modifier = Modifier.size(20.dp),
                    color = HisabColors.SurfaceCard,
                    strokeWidth = 2.dp,
                )
            }
            isBooked -> {
                Icon(Icons.Outlined.Check, null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text(
                    stringResource(R.string.courier_booked_btn, order.consignmentId ?: order.invoiceCode),
                    style = NumericStyles.Body.copy(color = HisabColors.SurfaceCard),
                )
            }
            isVerify -> {
                Text(stringResource(R.string.courier_verify_retry_btn), style = MaterialTheme.typography.labelLarge)
            }
            else -> {
                Text(stringResource(R.string.courier_send_btn), style = MaterialTheme.typography.labelLarge)
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun NewParcelSheet(
    draft: ParcelDraftState,
    onUpdate: ((ParcelDraftState) -> ParcelDraftState) -> Unit,
    onSmartPaste: () -> Unit,
    onSave: () -> Unit,
    onDismiss: () -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var flash by remember { mutableStateOf(false) }
    LaunchedEffect(draft.pasteFlashTick) {
        if (draft.pasteFlashTick > 0) {
            flash = true
            delay(220)
            flash = false
        }
    }
    val cardBg by animateColorAsState(
        targetValue = if (flash) HisabColors.SkySoftTint else HisabColors.SurfaceCard,
        animationSpec = tween(220),
        label = "parcelPasteFlash",
    )

    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheetState, containerColor = cardBg) {
        Column(
            Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(R.string.courier_new_parcel), style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
                Row(
                    Modifier
                        .clip(HisabShapes.Pill)
                        .background(HisabColors.SkySoftTint)
                        .clickable(onClick = onSmartPaste)
                        .padding(horizontal = 12.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(Icons.Outlined.ContentPaste, null, tint = HisabColors.PrimaryAction, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(stringResource(R.string.memo_smart_paste), style = MaterialTheme.typography.labelLarge, color = HisabColors.PrimaryAction)
                }
            }
            OutlinedTextField(
                value = draft.name,
                onValueChange = { v -> onUpdate { it.copy(name = v) } },
                label = { Text(stringResource(R.string.courier_recipient_name)) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
            OutlinedTextField(
                value = draft.phone,
                onValueChange = { v -> onUpdate { it.copy(phone = v) } },
                label = { Text(stringResource(R.string.courier_recipient_phone)) },
                singleLine = true,
                textStyle = NumericStyles.Body,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                modifier = Modifier.fillMaxWidth(),
            )
            OutlinedTextField(
                value = draft.address,
                onValueChange = { v -> onUpdate { it.copy(address = v) } },
                label = { Text(stringResource(R.string.courier_recipient_address)) },
                maxLines = 2,
                modifier = Modifier.fillMaxWidth(),
            )
            OutlinedTextField(
                value = draft.itemDesc,
                onValueChange = { v -> onUpdate { it.copy(itemDesc = v) } },
                label = { Text(stringResource(R.string.courier_item_desc)) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = draft.codInput,
                    onValueChange = { v -> onUpdate { it.copy(codInput = v) } },
                    label = { Text(stringResource(R.string.courier_cod_amount)) },
                    singleLine = true,
                    textStyle = NumericStyles.Body,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    modifier = Modifier.weight(1f),
                )
                OutlinedTextField(
                    value = draft.advanceInput,
                    onValueChange = { v -> onUpdate { it.copy(advanceInput = v) } },
                    label = { Text(stringResource(R.string.courier_advance_amount)) },
                    singleLine = true,
                    textStyle = NumericStyles.Body,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    modifier = Modifier.weight(1f),
                )
            }
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(R.string.courier_advance_paid_now), style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                Switch(checked = draft.advancePaidNow, onCheckedChange = { c -> onUpdate { it.copy(advancePaidNow = c) } })
            }
            PrimaryButton(
                text = stringResource(R.string.courier_save_parcel),
                onClick = onSave,
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(Modifier.height(10.dp))
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SteadfastSetupSheet(
    initialApiKey: String,
    initialSecretKey: String,
    initialSandbox: Boolean,
    balanceTaka: Long?,
    onSave: (apiKey: String, secretKey: String, sandbox: Boolean) -> Unit,
    onCheckBalance: () -> Unit,
    onRequestPickup: () -> Unit,
    onDismiss: () -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var apiKey by remember { mutableStateOf(initialApiKey) }
    var secretKey by remember { mutableStateOf(initialSecretKey) }
    var sandbox by remember { mutableStateOf(initialSandbox) }

    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheetState, containerColor = HisabColors.SurfaceCard) {
        Column(
            Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(stringResource(R.string.courier_setup_title), style = MaterialTheme.typography.titleLarge)
            OutlinedTextField(
                value = apiKey,
                onValueChange = { apiKey = it },
                label = { Text(stringResource(R.string.courier_api_key)) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
            OutlinedTextField(
                value = secretKey,
                onValueChange = { secretKey = it },
                label = { Text(stringResource(R.string.courier_secret_key)) },
                singleLine = true,
                visualTransformation = PasswordVisualTransformation(),
                modifier = Modifier.fillMaxWidth(),
            )
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(R.string.courier_sandbox_switch), style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                Switch(checked = sandbox, onCheckedChange = { sandbox = it })
            }
            if (balanceTaka != null) {
                Text(
                    stringResource(R.string.courier_balance_value, balanceTaka),
                    style = NumericStyles.Medium,
                    color = HisabColors.SuccessContent,
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                SecondaryButton(
                    text = stringResource(R.string.courier_check_balance),
                    onClick = onCheckBalance,
                    modifier = Modifier.weight(1f),
                )
                SecondaryButton(
                    text = stringResource(R.string.courier_pickup_btn),
                    onClick = onRequestPickup,
                    modifier = Modifier.weight(1f),
                )
            }
            PrimaryButton(
                text = stringResource(R.string.stock_save),
                onClick = { onSave(apiKey, secretKey, sandbox) },
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(Modifier.height(10.dp))
        }
    }
}
