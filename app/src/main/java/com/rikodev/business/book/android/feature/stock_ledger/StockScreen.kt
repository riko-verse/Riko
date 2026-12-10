package com.rikodev.business.book.android.feature.stock_ledger

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.rikodev.business.book.android.R
import com.rikodev.business.book.android.app.navigation.ScreenHeader
import com.rikodev.business.book.android.core.common.Money
import com.rikodev.business.book.android.core.common.Qty
import com.rikodev.business.book.android.core.common.TimeFmt
import com.rikodev.business.book.android.core.common.labelRes
import com.rikodev.business.book.android.core.database.entity.LedgerEntryEntity
import com.rikodev.business.book.android.core.database.entity.PartyEntity
import com.rikodev.business.book.android.core.database.entity.PartyType
import com.rikodev.business.book.android.core.database.entity.PaymentChannel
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

@Composable
fun StockScreen(viewModel: StockViewModel = hiltViewModel()) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val selectedParty by viewModel.selectedParty.collectAsStateWithLifecycle()
    val partyLedger by viewModel.selectedPartyLedger.collectAsStateWithLifecycle()
    val errorRes by viewModel.errorRes.collectAsStateWithLifecycle()

    var activeTab by rememberSaveable { mutableIntStateOf(0) }
    var editingProduct by remember { mutableStateOf<ProductEntity?>(null) }
    var showNewProductSheet by remember { mutableStateOf(false) }
    var showNewPartySheet by remember { mutableStateOf(false) }

    if (showNewProductSheet || editingProduct != null) {
        ProductEditorSheet(
            existing = editingProduct,
            canViewBuyPrice = state.canViewBuyPrice,
            errorMessage = errorRes?.let { stringResource(it) },
            onSave = { name, cat, unit, sku, buy, sell, low, qty ->
                viewModel.saveProduct(
                    existingId = editingProduct?.id,
                    name = name,
                    category = cat,
                    unit = unit,
                    sku = sku,
                    buyText = buy,
                    sellText = sell,
                    lowThresholdText = low,
                    openingOrDeltaText = qty,
                    onSuccess = {
                        showNewProductSheet = false
                        editingProduct = null
                    },
                )
            },
            onArchive = editingProduct?.let { prod ->
                {
                    viewModel.archiveProduct(prod.id) { editingProduct = null }
                }
            },
            onDismiss = {
                viewModel.clearError()
                showNewProductSheet = false
                editingProduct = null
            },
        )
    }

    if (showNewPartySheet) {
        NewPartySheet(
            errorMessage = errorRes?.let { stringResource(it) },
            onSave = { name, phone, address, type ->
                viewModel.saveParty(null, name, phone, address, type) {
                    showNewPartySheet = false
                }
            },
            onDismiss = {
                viewModel.clearError()
                showNewPartySheet = false
            },
        )
    }

    if (selectedParty != null) {
        PartyDetailSheet(
            party = selectedParty!!,
            ledger = partyLedger,
            errorMessage = errorRes?.let { stringResource(it) },
            onUpdate = { name, phone, address, type ->
                viewModel.saveParty(selectedParty!!.id, name, phone, address, type) {}
            },
            onCollectDue = { amount, ch, note, onCleared ->
                viewModel.collectPartyDue(selectedParty!!.id, amount, ch, note, onCleared)
            },
            onDismiss = viewModel::closeParty,
        )
    }

    Column(Modifier.fillMaxSize()) {
        ScreenHeader(
            title = stringResource(R.string.stock_title),
            trailing = {
                when (activeTab) {
                    0 -> PrimaryButton(
                        text = stringResource(R.string.stock_add_product),
                        onClick = { viewModel.clearError(); showNewProductSheet = true },
                    )
                    1 -> PrimaryButton(
                        text = stringResource(R.string.party_add),
                        onClick = { viewModel.clearError(); showNewPartySheet = true },
                    )
                }
            },
        )

        SegmentedPillBar(
            options = listOf(
                stringResource(R.string.stock_tab_products),
                stringResource(R.string.stock_tab_parties),
                stringResource(R.string.stock_tab_expenses),
            ),
            selectedIndex = activeTab,
            onSelect = { viewModel.clearError(); activeTab = it },
            modifier = Modifier.padding(horizontal = 16.dp),
        )

        Spacer(Modifier.height(8.dp))

        when (activeTab) {
            0 -> ProductsTab(
                state = state,
                onStepQty = viewModel::stepProductStock,
                onEditProduct = { viewModel.clearError(); editingProduct = it },
                modifier = Modifier.weight(1f),
            )
            1 -> PartiesTab(
                state = state,
                onOpenParty = viewModel::openParty,
                modifier = Modifier.weight(1f),
            )
            2 -> ExpensesTab(
                state = state,
                errorMessage = errorRes?.let { stringResource(it) },
                onAddExpense = viewModel::addExpense,
                modifier = Modifier.weight(1f),
            )
        }
    }
}

@Composable
private fun ProductsTab(
    state: StockUiState,
    onStepQty: (String, Double) -> Unit,
    onEditProduct: (ProductEntity) -> Unit,
    modifier: Modifier = Modifier,
) {
    var search by rememberSaveable { mutableStateOf("") }
    var selectedCat by rememberSaveable { mutableStateOf("") }

    val presetCats = listOf(
        "" to stringResource(R.string.stock_cat_all),
        stringResource(R.string.stock_cat_chandeliers) to stringResource(R.string.stock_cat_chandeliers),
        stringResource(R.string.stock_cat_lighting) to stringResource(R.string.stock_cat_lighting),
        stringResource(R.string.stock_cat_events) to stringResource(R.string.stock_cat_events),
    )
    val presetKeys = presetCats.map { it.first.lowercase() }.toSet()
    val dynamicCats = state.categories.filter { it.lowercase() !in presetKeys }.map { it to it }
    val allChips = presetCats + dynamicCats

    val filtered = remember(state.products, search, selectedCat) {
        val q = search.trim().lowercase()
        state.products.filter { p ->
            val catOk = selectedCat.isEmpty() || p.category.equals(selectedCat, ignoreCase = true)
            val qOk = q.isEmpty() ||
                p.name.lowercase().contains(q) ||
                p.sku.lowercase().contains(q) ||
                p.category.lowercase().contains(q)
            catOk && qOk
        }
    }

    Column(modifier.fillMaxSize()) {
        LazyColumn(
            modifier = Modifier.weight(1f),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            item(key = "search") {
                OutlinedTextField(
                    value = search,
                    onValueChange = { search = it },
                    placeholder = { Text(stringResource(R.string.stock_search_hint)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
            }

            item(key = "cats") {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(allChips, key = { "cat_" + it.first }) { (key, label) ->
                        FilterChip(
                            selected = selectedCat.equals(key, ignoreCase = true),
                            onClick = { selectedCat = key },
                            label = { Text(label) },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = HisabColors.SkySoftTint,
                                selectedLabelColor = HisabColors.PrimaryAction,
                            ),
                        )
                    }
                }
            }

            if (filtered.isEmpty()) {
                item(key = "empty") {
                    HairlineCard(Modifier.fillMaxWidth()) {
                        EmptyState(stringResource(R.string.stock_empty))
                    }
                }
            } else {
                items(filtered, key = { it.id }) { p ->
                    ProductRowCard(
                        product = p,
                        canViewBuyPrice = state.canViewBuyPrice,
                        onMinus = { onStepQty(p.id, -1.0) },
                        onPlus = { onStepQty(p.id, 1.0) },
                        onClick = { onEditProduct(p) },
                    )
                }
            }
        }

        // Sticky Total Inventory Value footer
        Row(
            Modifier
                .fillMaxWidth()
                .background(HisabColors.SurfaceCard)
                .border(1.dp, HisabColors.BorderHairline)
                .padding(horizontal = 16.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Column {
                Text(
                    stringResource(R.string.stock_total_sell_value),
                    style = MaterialTheme.typography.labelSmall,
                    color = HisabColors.TextSecondary,
                )
                Text(Money.format(state.totalSellValue), style = NumericStyles.Medium)
            }
            if (state.canViewBuyPrice) {
                Column {
                    Text(
                        stringResource(R.string.stock_total_cost_value),
                        style = MaterialTheme.typography.labelSmall,
                        color = HisabColors.TextSecondary,
                    )
                    Text(Money.format(state.totalCostValue), style = NumericStyles.Medium)
                }
            }
            StatusBadge(
                text = stringResource(R.string.stock_items_count, state.products.size, state.lowStockCount),
                tone = if (state.lowStockCount > 0) BadgeTone.Warning else BadgeTone.Success,
            )
        }
    }
}

@Composable
private fun ProductRowCard(
    product: ProductEntity,
    canViewBuyPrice: Boolean,
    onMinus: () -> Unit,
    onPlus: () -> Unit,
    onClick: () -> Unit,
) {
    val (statusRes, tone) = when {
        product.cachedStockQty <= 0.0 -> R.string.stock_out_of_stock to BadgeTone.Danger
        product.cachedStockQty <= product.lowStockThreshold -> R.string.stock_low_stock to BadgeTone.Warning
        else -> R.string.stock_in_stock to BadgeTone.Success
    }

    HairlineCard(onClick = onClick, modifier = Modifier.fillMaxWidth(), contentPadding = PaddingValues(12.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(product.name, style = MaterialTheme.typography.titleSmall)
                    Spacer(Modifier.width(8.dp))
                    StatusBadge(stringResource(statusRes), tone)
                }
                if (product.category.isNotBlank() || product.sku.isNotBlank()) {
                    Text(
                        listOfNotNull(
                            product.category.takeIf { it.isNotBlank() },
                            product.sku.takeIf { it.isNotBlank() },
                        ).joinToString(" • "),
                        style = MaterialTheme.typography.bodySmall,
                        color = HisabColors.TextSecondary,
                    )
                }
                Text(
                    if (canViewBuyPrice) {
                        stringResource(R.string.stock_buy_sell_line, Money.format(product.buyPrice), Money.format(product.sellPrice))
                    } else {
                        stringResource(R.string.stock_sell_only_line, Money.format(product.sellPrice))
                    },
                    style = NumericStyles.Small,
                    color = HisabColors.TextSecondary,
                )
            }
            Spacer(Modifier.width(8.dp))
            QtyStepper(
                valueText = Qty.format(product.cachedStockQty),
                onMinus = onMinus,
                onPlus = onPlus,
                minusEnabled = product.cachedStockQty > 0.0,
            )
        }
    }
}

@Composable
private fun PartiesTab(
    state: StockUiState,
    onOpenParty: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    var filter by rememberSaveable { mutableStateOf(PartyFilter.ALL) }
    val filtered = remember(state.parties, filter) {
        when (filter) {
            PartyFilter.ALL -> state.parties
            PartyFilter.HAS_DUE -> state.parties.filter { it.cachedDueAmount > 0 }
            PartyFilter.VIP_WHOLESALE -> state.parties.filter { it.partyType.isTrusted }
        }
    }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        item(key = "receivable_hero") {
            HairlineCard(Modifier.fillMaxWidth(), background = HisabColors.SkySoftTint) {
                Column {
                    Text(
                        stringResource(R.string.party_total_receivable),
                        style = MaterialTheme.typography.labelMedium,
                        color = HisabColors.PrimaryPressed,
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(Money.format(state.totalReceivable), style = NumericStyles.KpiLarge)
                }
            }
        }

        item(key = "filters") {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(
                    PartyFilter.ALL to R.string.party_filter_all,
                    PartyFilter.HAS_DUE to R.string.party_filter_due,
                    PartyFilter.VIP_WHOLESALE to R.string.party_filter_vip,
                ).forEach { (f, res) ->
                    FilterChip(
                        selected = filter == f,
                        onClick = { filter = f },
                        label = { Text(stringResource(res)) },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = HisabColors.SkySoftTint,
                            selectedLabelColor = HisabColors.PrimaryAction,
                        ),
                    )
                }
            }
        }

        if (filtered.isEmpty()) {
            item(key = "empty_parties") {
                HairlineCard(Modifier.fillMaxWidth()) {
                    EmptyState(stringResource(R.string.party_empty))
                }
            }
        } else {
            items(filtered, key = { it.id }) { party ->
                HairlineCard(onClick = { onOpenParty(party.id) }, modifier = Modifier.fillMaxWidth()) {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(party.name, style = MaterialTheme.typography.titleSmall)
                                Spacer(Modifier.width(8.dp))
                                StatusBadge(
                                    text = stringResource(party.partyType.labelRes()),
                                    tone = if (party.partyType.isTrusted) BadgeTone.Info else BadgeTone.Neutral,
                                )
                            }
                            if (party.phone.isNotBlank()) {
                                Text(party.phone, style = NumericStyles.Small, color = HisabColors.TextSecondary)
                            }
                        }
                        if (party.cachedDueAmount > 0) {
                            Column(horizontalAlignment = Alignment.End) {
                                Text(
                                    Money.format(party.cachedDueAmount),
                                    style = NumericStyles.Medium,
                                    color = HisabColors.DangerContent,
                                )
                                Text(
                                    stringResource(R.string.party_collect_due),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = HisabColors.PrimaryAction,
                                )
                            }
                        } else {
                            StatusBadge(stringResource(R.string.party_settled), BadgeTone.Success)
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ExpensesTab(
    state: StockUiState,
    errorMessage: String?,
    onAddExpense: (amount: String, channel: PaymentChannel, note: String, onSuccess: () -> Unit) -> Unit,
    modifier: Modifier = Modifier,
) {
    var amount by remember { mutableStateOf("") }
    var note by remember { mutableStateOf("") }
    var channel by remember { mutableStateOf(PaymentChannel.CASH) }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        item(key = "exp_total") {
            HairlineCard(Modifier.fillMaxWidth(), background = HisabColors.WarningBg) {
                Column {
                    Text(
                        stringResource(R.string.expense_today_total),
                        style = MaterialTheme.typography.labelMedium,
                        color = HisabColors.WarningContent,
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        Money.format(state.todayExpenseTotal),
                        style = NumericStyles.KpiLarge,
                        color = HisabColors.WarningContent,
                    )
                }
            }
        }

        item(key = "exp_form") {
            HairlineCard(Modifier.fillMaxWidth()) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = amount,
                        onValueChange = { amount = it },
                        label = { Text(stringResource(R.string.expense_amount)) },
                        singleLine = true,
                        textStyle = NumericStyles.Body,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        modifier = Modifier.fillMaxWidth(),
                    )
                    OutlinedTextField(
                        value = note,
                        onValueChange = { note = it },
                        label = { Text(stringResource(R.string.expense_reason_hint)) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        PaymentChannel.entries.forEach { ch ->
                            FilterChip(
                                selected = channel == ch,
                                onClick = { channel = ch },
                                label = { Text(stringResource(ch.labelRes())) },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = HisabColors.SkySoftTint,
                                    selectedLabelColor = HisabColors.PrimaryAction,
                                ),
                            )
                        }
                    }
                    if (errorMessage != null) {
                        Text(errorMessage, style = MaterialTheme.typography.bodySmall, color = HisabColors.DangerContent)
                    }
                    PrimaryButton(
                        text = stringResource(R.string.expense_add),
                        onClick = {
                            onAddExpense(amount, channel, note) {
                                amount = ""
                                note = ""
                            }
                        },
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
        }

        if (state.todayExpenses.isEmpty()) {
            item(key = "exp_empty") {
                HairlineCard(Modifier.fillMaxWidth()) {
                    EmptyState(stringResource(R.string.expense_empty))
                }
            }
        } else {
            items(state.todayExpenses, key = { it.id }) { exp ->
                HairlineCard(Modifier.fillMaxWidth(), contentPadding = PaddingValues(12.dp)) {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(
                                exp.note.ifBlank { stringResource(R.string.stock_tab_expenses) },
                                style = MaterialTheme.typography.titleSmall,
                            )
                            Text(
                                "${stringResource(exp.paymentChannel.labelRes())} • ${TimeFmt.dateTime(exp.createdAt)}",
                                style = MaterialTheme.typography.bodySmall,
                                color = HisabColors.TextSecondary,
                            )
                        }
                        Text(
                            Money.format(-exp.amountDelta),
                            style = NumericStyles.Medium,
                            color = HisabColors.DangerContent,
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ProductEditorSheet(
    existing: ProductEntity?,
    canViewBuyPrice: Boolean,
    errorMessage: String?,
    onSave: (name: String, category: String, unit: String, sku: String, buy: String, sell: String, low: String, qty: String) -> Unit,
    onArchive: (() -> Unit)?,
    onDismiss: () -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var name by remember(existing?.id) { mutableStateOf(existing?.name.orEmpty()) }
    var category by remember(existing?.id) { mutableStateOf(existing?.category.orEmpty()) }
    var unit by remember(existing?.id) { mutableStateOf(existing?.unit ?: "pcs") }
    var sku by remember(existing?.id) { mutableStateOf(existing?.sku.orEmpty()) }
    var buy by remember(existing?.id) { mutableStateOf(existing?.let { Money.toInput(it.buyPrice) }.orEmpty()) }
    var sell by remember(existing?.id) { mutableStateOf(existing?.let { Money.toInput(it.sellPrice) }.orEmpty()) }
    var low by remember(existing?.id) { mutableStateOf(existing?.let { Qty.format(it.lowStockThreshold) } ?: "2") }
    var qty by remember(existing?.id) { mutableStateOf("") }

    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheetState, containerColor = HisabColors.SurfaceCard) {
        Column(
            Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                stringResource(if (existing == null) R.string.stock_new_product else R.string.stock_edit_product),
                style = MaterialTheme.typography.titleLarge,
            )
            OutlinedTextField(
                value = name,
                onValueChange = { name = it },
                label = { Text(stringResource(R.string.stock_product_name)) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = category,
                    onValueChange = { category = it },
                    label = { Text(stringResource(R.string.stock_category)) },
                    singleLine = true,
                    modifier = Modifier.weight(1.4f),
                )
                OutlinedTextField(
                    value = unit,
                    onValueChange = { unit = it },
                    label = { Text(stringResource(R.string.stock_unit)) },
                    singleLine = true,
                    modifier = Modifier.weight(1f),
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (canViewBuyPrice) {
                    OutlinedTextField(
                        value = buy,
                        onValueChange = { buy = it },
                        label = { Text(stringResource(R.string.stock_buy_price)) },
                        singleLine = true,
                        textStyle = NumericStyles.Body,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        modifier = Modifier.weight(1f),
                    )
                }
                OutlinedTextField(
                    value = sell,
                    onValueChange = { sell = it },
                    label = { Text(stringResource(R.string.stock_sell_price)) },
                    singleLine = true,
                    textStyle = NumericStyles.Body,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    modifier = Modifier.weight(1f),
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = low,
                    onValueChange = { low = it },
                    label = { Text(stringResource(R.string.stock_low_threshold)) },
                    singleLine = true,
                    textStyle = NumericStyles.Body,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    modifier = Modifier.weight(1f),
                )
                OutlinedTextField(
                    value = qty,
                    onValueChange = { qty = it },
                    label = {
                        Text(
                            stringResource(
                                if (existing == null) R.string.stock_opening_qty else R.string.stock_restock_btn,
                            ),
                        )
                    },
                    placeholder = {
                        if (existing != null) Text(stringResource(R.string.stock_delta_hint))
                    },
                    singleLine = true,
                    textStyle = NumericStyles.Body,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    modifier = Modifier.weight(1f),
                )
            }
            OutlinedTextField(
                value = sku,
                onValueChange = { sku = it },
                label = { Text(stringResource(R.string.stock_sku)) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
            if (errorMessage != null) {
                Text(errorMessage, style = MaterialTheme.typography.bodySmall, color = HisabColors.DangerContent)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (onArchive != null) {
                    SecondaryButton(
                        text = stringResource(R.string.stock_archive),
                        onClick = onArchive,
                        danger = true,
                        modifier = Modifier.weight(1f),
                    )
                }
                PrimaryButton(
                    text = stringResource(R.string.stock_save),
                    onClick = { onSave(name, category, unit, sku, buy, sell, low, qty) },
                    modifier = Modifier.weight(1f),
                )
            }
            Spacer(Modifier.height(10.dp))
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
private fun NewPartySheet(
    errorMessage: String?,
    onSave: (name: String, phone: String, address: String, type: PartyType) -> Unit,
    onDismiss: () -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var name by remember { mutableStateOf("") }
    var phone by remember { mutableStateOf("") }
    var address by remember { mutableStateOf("") }
    var type by remember { mutableStateOf(PartyType.WALK_IN) }

    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheetState, containerColor = HisabColors.SurfaceCard) {
        Column(
            Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(stringResource(R.string.party_new), style = MaterialTheme.typography.titleLarge)
            OutlinedTextField(
                value = name,
                onValueChange = { name = it },
                label = { Text(stringResource(R.string.party_name)) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
            OutlinedTextField(
                value = phone,
                onValueChange = { phone = it },
                label = { Text(stringResource(R.string.party_phone)) },
                singleLine = true,
                textStyle = NumericStyles.Body,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                modifier = Modifier.fillMaxWidth(),
            )
            OutlinedTextField(
                value = address,
                onValueChange = { address = it },
                label = { Text(stringResource(R.string.party_address)) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
            Text(stringResource(R.string.party_type_label), style = MaterialTheme.typography.labelLarge)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                PartyType.entries.forEach { pt ->
                    FilterChip(
                        selected = type == pt,
                        onClick = { type = pt },
                        label = { Text(stringResource(pt.labelRes())) },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = HisabColors.SkySoftTint,
                            selectedLabelColor = HisabColors.PrimaryAction,
                        ),
                    )
                }
            }
            if (type.isTrusted) {
                Text(
                    stringResource(R.string.party_vip_guard_note),
                    style = MaterialTheme.typography.bodySmall,
                    color = HisabColors.PrimaryPressed,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(HisabShapes.Control)
                        .background(HisabColors.SkySoftTint)
                        .padding(10.dp),
                )
            }
            if (errorMessage != null) {
                Text(errorMessage, style = MaterialTheme.typography.bodySmall, color = HisabColors.DangerContent)
            }
            PrimaryButton(
                text = stringResource(R.string.stock_save),
                onClick = { onSave(name, phone, address, type) },
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(Modifier.height(10.dp))
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
private fun PartyDetailSheet(
    party: PartyEntity,
    ledger: List<LedgerEntryEntity>,
    errorMessage: String?,
    onUpdate: (name: String, phone: String, address: String, type: PartyType) -> Unit,
    onCollectDue: (amount: String, channel: PaymentChannel, note: String, onCleared: () -> Unit) -> Unit,
    onDismiss: () -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var name by remember(party.id) { mutableStateOf(party.name) }
    var phone by remember(party.id) { mutableStateOf(party.phone) }
    var address by remember(party.id) { mutableStateOf(party.address) }
    var type by remember(party.id) { mutableStateOf(party.partyType) }

    var collectAmount by remember(party.id) { mutableStateOf("") }
    var collectChannel by remember(party.id) { mutableStateOf(PaymentChannel.CASH) }
    var collectNote by remember(party.id) { mutableStateOf("") }

    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheetState, containerColor = HisabColors.SurfaceCard) {
        LazyColumn(
            modifier = Modifier.fillMaxWidth().navigationBarsPadding(),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            item {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text(stringResource(R.string.party_edit), style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
                    Text(
                        Money.format(party.cachedDueAmount),
                        style = NumericStyles.Large,
                        color = if (party.cachedDueAmount > 0) HisabColors.DangerContent else HisabColors.SuccessContent,
                    )
                }
            }

            // Collect Due card
            item {
                HairlineCard(Modifier.fillMaxWidth(), background = HisabColors.BgCanvas) {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(stringResource(R.string.party_collect_due), style = MaterialTheme.typography.titleSmall)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedTextField(
                                value = collectAmount,
                                onValueChange = { collectAmount = it },
                                label = { Text(stringResource(R.string.party_collect_amount)) },
                                singleLine = true,
                                textStyle = NumericStyles.Body,
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                modifier = Modifier.weight(1f),
                            )
                            OutlinedTextField(
                                value = collectNote,
                                onValueChange = { collectNote = it },
                                label = { Text(stringResource(R.string.party_note)) },
                                singleLine = true,
                                modifier = Modifier.weight(1f),
                            )
                        }
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            PaymentChannel.entries.forEach { ch ->
                                FilterChip(
                                    selected = collectChannel == ch,
                                    onClick = { collectChannel = ch },
                                    label = { Text(stringResource(ch.labelRes())) },
                                    colors = FilterChipDefaults.filterChipColors(
                                        selectedContainerColor = HisabColors.SkySoftTint,
                                        selectedLabelColor = HisabColors.PrimaryAction,
                                    ),
                                )
                            }
                        }
                        PrimaryButton(
                            text = stringResource(R.string.party_collect_due),
                            onClick = {
                                onCollectDue(collectAmount, collectChannel, collectNote) {
                                    collectAmount = ""
                                    collectNote = ""
                                }
                            },
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }
            }

            // Edit Party & VIP Classification
            item {
                HairlineCard(Modifier.fillMaxWidth()) {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(
                            value = name,
                            onValueChange = { name = it },
                            label = { Text(stringResource(R.string.party_name)) },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth(),
                        )
                        OutlinedTextField(
                            value = phone,
                            onValueChange = { phone = it },
                            label = { Text(stringResource(R.string.party_phone)) },
                            singleLine = true,
                            textStyle = NumericStyles.Body,
                            modifier = Modifier.fillMaxWidth(),
                        )
                        OutlinedTextField(
                            value = address,
                            onValueChange = { address = it },
                            label = { Text(stringResource(R.string.party_address)) },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth(),
                        )
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            PartyType.entries.forEach { pt ->
                                FilterChip(
                                    selected = type == pt,
                                    onClick = { type = pt },
                                    label = { Text(stringResource(pt.labelRes())) },
                                    colors = FilterChipDefaults.filterChipColors(
                                        selectedContainerColor = HisabColors.SkySoftTint,
                                        selectedLabelColor = HisabColors.PrimaryAction,
                                    ),
                                )
                            }
                        }
                        if (type.isTrusted) {
                            Text(
                                stringResource(R.string.party_vip_guard_note),
                                style = MaterialTheme.typography.bodySmall,
                                color = HisabColors.PrimaryPressed,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(HisabShapes.Control)
                                    .background(HisabColors.SkySoftTint)
                                    .padding(8.dp),
                            )
                        }
                        SecondaryButton(
                            text = stringResource(R.string.stock_save),
                            onClick = { onUpdate(name, phone, address, type) },
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }
            }

            if (errorMessage != null) {
                item {
                    Text(errorMessage, style = MaterialTheme.typography.bodySmall, color = HisabColors.DangerContent)
                }
            }

            if (ledger.isNotEmpty()) {
                item {
                    HairlineDivider()
                    SectionTitle(stringResource(R.string.party_ledger_history))
                }
                items(ledger, key = { it.id }) { entry ->
                    Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(
                                "${entry.entryType.name} ${entry.note.takeIf { it.isNotBlank() }?.let { "• $it" }.orEmpty()}",
                                style = MaterialTheme.typography.bodyMedium,
                            )
                            Text(TimeFmt.dateTime(entry.createdAt), style = NumericStyles.Small, color = HisabColors.TextSecondary)
                        }
                        Column(horizontalAlignment = Alignment.End) {
                            if (entry.amountDelta != 0L) {
                                Text(
                                    (if (entry.amountDelta > 0) "+" else "") + Money.format(entry.amountDelta),
                                    style = NumericStyles.Body,
                                    color = if (entry.amountDelta > 0) HisabColors.SuccessContent else HisabColors.TextSecondary,
                                )
                            }
                            if (entry.dueDelta != 0L) {
                                Text(
                                    "${stringResource(R.string.memo_due)} ${(if (entry.dueDelta > 0) "+" else "")}${Money.format(entry.dueDelta)}",
                                    style = NumericStyles.Small,
                                    color = if (entry.dueDelta > 0) HisabColors.DangerContent else HisabColors.SuccessContent,
                                )
                            }
                        }
                    }
                }
            }
            item { Spacer(Modifier.height(12.dp)) }
        }
    }
}
