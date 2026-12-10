package com.rikodev.business.book.android.feature.memo

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.ContentPaste
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.rikodev.business.book.android.R
import com.rikodev.business.book.android.core.common.Money
import com.rikodev.business.book.android.core.common.Qty
import com.rikodev.business.book.android.core.common.labelRes
import com.rikodev.business.book.android.core.database.entity.PartyEntity
import com.rikodev.business.book.android.core.database.entity.PaymentChannel
import com.rikodev.business.book.android.core.database.entity.PaymentMode
import com.rikodev.business.book.android.core.database.entity.ProductEntity
import com.rikodev.business.book.android.core.design.HisabColors
import com.rikodev.business.book.android.core.design.HisabShapes
import com.rikodev.business.book.android.core.design.NumericStyles
import com.rikodev.business.book.android.core.design.components.BadgeTone
import com.rikodev.business.book.android.core.design.components.EmptyState
import com.rikodev.business.book.android.core.design.components.HairlineCard
import com.rikodev.business.book.android.core.design.components.HairlineDivider
import com.rikodev.business.book.android.core.design.components.PrimaryButton
import com.rikodev.business.book.android.core.design.components.QtyStepper
import com.rikodev.business.book.android.core.design.components.SecondaryButton
import com.rikodev.business.book.android.core.design.components.SectionTitle
import com.rikodev.business.book.android.core.design.components.SegmentedPillBar
import com.rikodev.business.book.android.core.design.components.StatusBadge
import com.rikodev.business.book.android.feature.dashboard.RecentMemoCard
import kotlinx.coroutines.delay

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun MemoScreen(viewModel: MemoViewModel = hiltViewModel()) {
    val form by viewModel.form.collectAsStateWithLifecycle()
    val catalog by viewModel.catalogProducts.collectAsStateWithLifecycle()
    val recentMemos by viewModel.recentMemos.collectAsStateWithLifecycle()
    val selectedMemo by viewModel.selectedMemo.collectAsStateWithLifecycle()
    val sheetErrorRes by viewModel.sheetErrorRes.collectAsStateWithLifecycle()
    val sheetNoticeRes by viewModel.sheetNoticeRes.collectAsStateWithLifecycle()

    val clipboard = LocalClipboardManager.current
    val context = LocalContext.current
    var showCatalogSheet by remember { mutableStateOf(false) }
    var showCustomDialog by remember { mutableStateOf(false) }

    // Smart Paste #E0F2FE field highlight flash (220ms, spec §4.3 #2).
    var flashActive by remember { mutableStateOf(false) }
    LaunchedEffect(form.pasteFlashTick) {
        if (form.pasteFlashTick > 0) {
            flashActive = true
            delay(220)
            flashActive = false
        }
    }
    val customerCardBg by animateColorAsState(
        targetValue = if (flashActive) HisabColors.SkySoftTint else HisabColors.SurfaceCard,
        animationSpec = tween(220),
        label = "pasteFlash",
    )

    if (showCatalogSheet) {
        CatalogPickerSheet(
            products = catalog,
            onPick = { product ->
                viewModel.addCatalogProduct(product)
                showCatalogSheet = false
            },
            onDismiss = { showCatalogSheet = false },
        )
    }

    if (showCustomDialog) {
        QuickCustomItemDialog(
            canEditBuyPrice = form.canEditBuyPrice,
            onAdd = { name, qty, sell, buy ->
                if (viewModel.addCustomItem(name, qty, sell, buy)) {
                    showCustomDialog = false
                }
            },
            onDismiss = { showCustomDialog = false },
        )
    }

    if (selectedMemo != null) {
        MemoReversalSheet(
            detail = selectedMemo!!,
            errorMessage = sheetErrorRes?.let { stringResource(it) },
            statusNotice = sheetNoticeRes?.let { stringResource(it) },
            onThermalPrint = viewModel::printSelectedMemo,
            onSharePdf = {
                viewModel.shareSelectedMemoPdf { intent ->
                    runCatching { context.startActivity(android.content.Intent.createChooser(intent, null)) }
                }
            },
            onSendSms = {
                viewModel.sendSelectedMemoSms { intent ->
                    runCatching { context.startActivity(intent) }
                }
            },
            onReverse = viewModel::reverseSelectedMemo,
            onDismiss = viewModel::dismissMemoSheet,
        )
    }

    Column(Modifier.fillMaxSize()) {
        LazyColumn(
            modifier = Modifier.weight(1f),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item(key = "header") {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(stringResource(R.string.memo_title), style = MaterialTheme.typography.headlineSmall)
                        Text("#${form.previewMemoNumber}", style = NumericStyles.Body, color = HisabColors.PrimaryAction)
                    }
                    Row(
                        Modifier
                            .clip(HisabShapes.Pill)
                            .background(HisabColors.SkySoftTint)
                            .border(1.dp, HisabColors.PrimaryAction.copy(alpha = 0.35f), HisabShapes.Pill)
                            .clickable {
                                val raw = clipboard.getText()?.text.orEmpty()
                                viewModel.applySmartPaste(raw)
                            }
                            .padding(horizontal = 12.dp, vertical = 7.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(Icons.Outlined.ContentPaste, null, tint = HisabColors.PrimaryAction, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(
                            stringResource(R.string.memo_smart_paste),
                            style = MaterialTheme.typography.labelLarge,
                            color = HisabColors.PrimaryAction,
                        )
                    }
                }
            }

            if (form.lastSavedNumber != null) {
                item(key = "saved_banner") {
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .clip(HisabShapes.Control)
                            .background(HisabColors.SuccessBg)
                            .padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(Icons.Outlined.CheckCircle, null, tint = HisabColors.SuccessContent, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(
                            stringResource(R.string.memo_saved_banner, "#${form.lastSavedNumber}"),
                            style = MaterialTheme.typography.labelLarge,
                            color = HisabColors.SuccessContent,
                        )
                    }
                }
            }

            if (form.errorRes != null) {
                item(key = "error_banner") {
                    Text(
                        stringResource(form.errorRes!!),
                        style = MaterialTheme.typography.bodySmall,
                        color = HisabColors.DangerContent,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(HisabShapes.Control)
                            .background(HisabColors.DangerBg)
                            .padding(10.dp),
                    )
                }
            }

            // Customer & Party Card
            item(key = "customer") {
                HairlineCard(Modifier.fillMaxWidth(), background = customerCardBg) {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (form.selectedParty != null) {
                            SelectedPartyChip(
                                party = form.selectedParty!!,
                                onClear = viewModel::clearSelectedParty,
                            )
                        }
                        OutlinedTextField(
                            value = form.customerName,
                            onValueChange = viewModel::onCustomerNameChange,
                            label = { Text(stringResource(R.string.memo_customer_name)) },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth(),
                        )
                        OutlinedTextField(
                            value = form.customerPhone,
                            onValueChange = viewModel::onCustomerPhoneChange,
                            label = { Text(stringResource(R.string.memo_customer_phone)) },
                            singleLine = true,
                            textStyle = NumericStyles.Body,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                            modifier = Modifier.fillMaxWidth(),
                        )
                        if (form.partySuggestions.isNotEmpty()) {
                            Column(
                                Modifier
                                    .fillMaxWidth()
                                    .clip(HisabShapes.Control)
                                    .background(HisabColors.BgCanvas)
                                    .border(1.dp, HisabColors.BorderHairline, HisabShapes.Control),
                            ) {
                                form.partySuggestions.forEach { party ->
                                    Row(
                                        Modifier
                                            .fillMaxWidth()
                                            .clickable { viewModel.selectParty(party) }
                                            .padding(horizontal = 12.dp, vertical = 9.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Column(Modifier.weight(1f)) {
                                            Text(party.name, style = MaterialTheme.typography.titleSmall)
                                            if (party.phone.isNotBlank()) {
                                                Text(party.phone, style = NumericStyles.Small, color = HisabColors.TextSecondary)
                                            }
                                        }
                                        StatusBadge(
                                            text = stringResource(party.partyType.labelRes()),
                                            tone = if (party.partyType.isTrusted) BadgeTone.Info else BadgeTone.Neutral,
                                        )
                                        if (party.cachedDueAmount > 0) {
                                            Spacer(Modifier.width(6.dp))
                                            Text(
                                                Money.format(party.cachedDueAmount),
                                                style = NumericStyles.Small,
                                                color = HisabColors.DangerContent,
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // Item actions
            item(key = "item_buttons") {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    PrimaryButton(
                        text = stringResource(R.string.memo_add_catalog_item),
                        onClick = { showCatalogSheet = true },
                        modifier = Modifier.weight(1f),
                    )
                    SecondaryButton(
                        text = stringResource(R.string.memo_add_custom_item),
                        onClick = { showCustomDialog = true },
                        modifier = Modifier.weight(1f),
                    )
                }
            }

            if (form.lines.isEmpty()) {
                item(key = "empty_lines") {
                    HairlineCard(Modifier.fillMaxWidth()) {
                        EmptyState(stringResource(R.string.memo_items_empty_hint))
                    }
                }
            } else {
                items(form.lines, key = { it.localId }) { line ->
                    MemoLineCard(
                        line = line,
                        onMinus = { viewModel.changeLineQty(line.localId, -1.0) },
                        onPlus = { viewModel.changeLineQty(line.localId, 1.0) },
                        onPriceChange = { viewModel.overrideLinePrice(line.localId, it) },
                        onRemove = { viewModel.removeLine(line.localId) },
                    )
                }
            }

            // Payment mode, channel, discount, totals
            item(key = "payment_and_totals") {
                HairlineCard(Modifier.fillMaxWidth()) {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        val modes = listOf(PaymentMode.FULL_CASH, PaymentMode.FULL_DUE, PaymentMode.PARTIAL)
                        SegmentedPillBar(
                            options = listOf(
                                stringResource(R.string.memo_pay_cash),
                                stringResource(R.string.memo_pay_due),
                                stringResource(R.string.memo_pay_partial),
                            ),
                            selectedIndex = modes.indexOf(form.paymentMode),
                            onSelect = { viewModel.onPaymentModeChange(modes[it]) },
                        )

                        if (form.paymentMode == PaymentMode.PARTIAL) {
                            OutlinedTextField(
                                value = form.paidInput,
                                onValueChange = viewModel::onPaidInputChange,
                                label = { Text(stringResource(R.string.memo_paid_now)) },
                                singleLine = true,
                                textStyle = NumericStyles.Body,
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }

                        if (form.paymentMode != PaymentMode.FULL_DUE) {
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                PaymentChannel.entries.forEach { ch ->
                                    FilterChip(
                                        selected = form.channel == ch,
                                        onClick = { viewModel.onChannelChange(ch) },
                                        label = { Text(stringResource(ch.labelRes())) },
                                        colors = FilterChipDefaults.filterChipColors(
                                            selectedContainerColor = HisabColors.SkySoftTint,
                                            selectedLabelColor = HisabColors.PrimaryAction,
                                        ),
                                    )
                                }
                            }
                        }

                        OutlinedTextField(
                            value = form.discountInput,
                            onValueChange = viewModel::onDiscountChange,
                            label = { Text(stringResource(R.string.memo_discount)) },
                            singleLine = true,
                            textStyle = NumericStyles.Body,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            modifier = Modifier.fillMaxWidth(),
                        )

                        HairlineDivider()

                        TotalLine(stringResource(R.string.memo_subtotal), Money.format(form.totals.subtotal))
                        if (form.totals.discount > 0) {
                            TotalLine(stringResource(R.string.memo_discount), "-${Money.format(form.totals.discount)}")
                        }
                        TotalLine(stringResource(R.string.memo_total), Money.format(form.totals.total), emphasize = true)
                        TotalLine(stringResource(R.string.memo_paid), Money.format(form.totals.paid))
                        if (form.totals.due > 0) {
                            TotalLine(stringResource(R.string.memo_due), Money.format(form.totals.due), danger = true)
                        }
                    }
                }
            }

            if (recentMemos.isNotEmpty()) {
                item(key = "recent_title") {
                    SectionTitle(stringResource(R.string.memo_recent_memos))
                }
                items(recentMemos, key = { "rec_" + it.id }) { memo ->
                    RecentMemoCard(memo = memo, onClick = { viewModel.inspectMemo(memo.id) })
                }
            }
        }

        // Sticky bottom Save CTA
        Column(
            Modifier
                .fillMaxWidth()
                .background(HisabColors.SurfaceCard)
                .border(1.dp, HisabColors.BorderHairline)
                .padding(horizontal = 16.dp, vertical = 10.dp),
        ) {
            PrimaryButton(
                text = "${stringResource(R.string.memo_save_cta)} • ${Money.format(form.totals.total)}",
                onClick = viewModel::saveMemo,
                enabled = form.lines.isNotEmpty(),
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

@Composable
private fun SelectedPartyChip(party: PartyEntity, onClear: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .clip(HisabShapes.Control)
            .background(HisabColors.SkySoftTint)
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(party.name, style = MaterialTheme.typography.titleSmall, color = HisabColors.PrimaryPressed)
                Spacer(Modifier.width(6.dp))
                StatusBadge(stringResource(party.partyType.labelRes()), BadgeTone.Info)
            }
            Text(
                stringResource(R.string.memo_party_due_chip, Money.format(party.cachedDueAmount)),
                style = NumericStyles.Small,
                color = HisabColors.TextSecondary,
            )
        }
        TextButton(onClick = onClear) {
            Text(stringResource(R.string.memo_clear_party))
        }
    }
}

@Composable
private fun MemoLineCard(
    line: UiMemoLine,
    onMinus: () -> Unit,
    onPlus: () -> Unit,
    onPriceChange: (String) -> Unit,
    onRemove: () -> Unit,
) {
    HairlineCard(Modifier.fillMaxWidth(), contentPadding = PaddingValues(12.dp)) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) {
                    Text(line.name, style = MaterialTheme.typography.titleSmall)
                    if (line.productId == null) {
                        Spacer(Modifier.width(6.dp))
                        StatusBadge(stringResource(R.string.memo_custom_tag), BadgeTone.Info)
                    }
                }
                Text(Money.format(Qty.lineTotal(line.qty, line.unitSellPoisha)), style = NumericStyles.Medium)
                IconButton(onClick = onRemove, modifier = Modifier.size(32.dp)) {
                    Icon(Icons.Outlined.DeleteOutline, null, tint = HisabColors.DangerContent, modifier = Modifier.size(18.dp))
                }
            }
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                QtyStepper(
                    valueText = Qty.format(line.qty),
                    onMinus = onMinus,
                    onPlus = onPlus,
                )
                OutlinedTextField(
                    value = line.unitSellInput,
                    onValueChange = onPriceChange,
                    label = { Text(stringResource(R.string.memo_sell_price)) },
                    singleLine = true,
                    textStyle = NumericStyles.Body,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}

@Composable
private fun TotalLine(label: String, value: String, emphasize: Boolean = false, danger: Boolean = false) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(
            label,
            style = if (emphasize) MaterialTheme.typography.titleMedium else MaterialTheme.typography.bodyMedium,
            color = if (danger) HisabColors.DangerContent else HisabColors.TextSecondary,
        )
        Text(
            value,
            style = if (emphasize) NumericStyles.Large else NumericStyles.Medium,
            color = when {
                danger -> HisabColors.DangerContent
                emphasize -> HisabColors.PrimaryAction
                else -> HisabColors.TextPrimary
            },
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun CatalogPickerSheet(
    products: List<ProductEntity>,
    onPick: (ProductEntity) -> Unit,
    onDismiss: () -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var query by remember { mutableStateOf("") }
    val filtered = remember(products, query) {
        val q = query.trim().lowercase()
        if (q.isEmpty()) products
        else products.filter {
            it.name.lowercase().contains(q) ||
                it.sku.lowercase().contains(q) ||
                it.category.lowercase().contains(q)
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = HisabColors.SurfaceCard,
    ) {
        Column(
            Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(stringResource(R.string.memo_pick_product), style = MaterialTheme.typography.titleLarge)
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                placeholder = { Text(stringResource(R.string.memo_search_products)) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
            if (filtered.isEmpty()) {
                EmptyState(stringResource(R.string.memo_no_products_yet))
            } else {
                LazyColumn(
                    modifier = Modifier.fillMaxWidth().height(340.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    items(filtered, key = { it.id }) { p ->
                        val tone = when {
                            p.cachedStockQty <= 0.0 -> BadgeTone.Danger
                            p.cachedStockQty <= p.lowStockThreshold -> BadgeTone.Warning
                            else -> BadgeTone.Success
                        }
                        HairlineCard(onClick = { onPick(p) }, modifier = Modifier.fillMaxWidth(), contentPadding = PaddingValues(12.dp)) {
                            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                Column(Modifier.weight(1f)) {
                                    Text(p.name, style = MaterialTheme.typography.titleSmall)
                                    Text(
                                        Money.format(p.sellPrice) + " / " + p.unit,
                                        style = NumericStyles.Small,
                                        color = HisabColors.TextSecondary,
                                    )
                                }
                                StatusBadge("${Qty.format(p.cachedStockQty)} ${p.unit}", tone)
                            }
                        }
                    }
                }
            }
            Spacer(Modifier.height(8.dp))
        }
    }
}

@Composable
private fun QuickCustomItemDialog(
    canEditBuyPrice: Boolean,
    onAdd: (name: String, qty: String, sell: String, buy: String) -> Unit,
    onDismiss: () -> Unit,
) {
    var name by remember { mutableStateOf("") }
    var qty by remember { mutableStateOf("1") }
    var sell by remember { mutableStateOf("") }
    var buy by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = HisabColors.SurfaceCard,
        title = { Text(stringResource(R.string.memo_custom_item_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text(stringResource(R.string.memo_item_name)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = qty,
                        onValueChange = { qty = it },
                        label = { Text(stringResource(R.string.memo_qty)) },
                        singleLine = true,
                        textStyle = NumericStyles.Body,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        modifier = Modifier.weight(1f),
                    )
                    OutlinedTextField(
                        value = sell,
                        onValueChange = { sell = it },
                        label = { Text(stringResource(R.string.memo_sell_price)) },
                        singleLine = true,
                        textStyle = NumericStyles.Body,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        modifier = Modifier.weight(1f),
                    )
                }
                if (canEditBuyPrice) {
                    OutlinedTextField(
                        value = buy,
                        onValueChange = { buy = it },
                        label = { Text(stringResource(R.string.memo_buy_price_opt)) },
                        singleLine = true,
                        textStyle = NumericStyles.Body,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { onAdd(name, qty, sell, buy) }) {
                Text(stringResource(R.string.memo_add))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.memo_cancel))
            }
        },
    )
}
