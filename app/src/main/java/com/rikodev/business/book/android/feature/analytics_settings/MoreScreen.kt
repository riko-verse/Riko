package com.rikodev.business.book.android.feature.analytics_settings

import android.Manifest
import android.content.Intent
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.rikodev.business.book.android.BuildConfig
import com.rikodev.business.book.android.R
import com.rikodev.business.book.android.app.LanguageManager
import com.rikodev.business.book.android.core.common.Money
import com.rikodev.business.book.android.core.common.Qty
import com.rikodev.business.book.android.core.common.labelRes
import com.rikodev.business.book.android.core.database.entity.MemberRole
import com.rikodev.business.book.android.core.database.entity.PlanTier
import com.rikodev.business.book.android.core.database.entity.SmsStatus
import com.rikodev.business.book.android.core.design.HisabColors
import com.rikodev.business.book.android.core.design.HisabMotion
import com.rikodev.business.book.android.core.design.HisabShapes
import com.rikodev.business.book.android.core.design.LocalReduceMotion
import com.rikodev.business.book.android.core.design.NumericStyles
import com.rikodev.business.book.android.core.design.components.BadgeTone
import com.rikodev.business.book.android.core.design.components.HairlineCard
import com.rikodev.business.book.android.core.design.components.HairlineDivider
import com.rikodev.business.book.android.core.design.components.PrimaryButton
import com.rikodev.business.book.android.core.design.components.SecondaryButton
import com.rikodev.business.book.android.core.design.components.SectionTitle
import com.rikodev.business.book.android.core.design.components.SegmentedPillBar
import com.rikodev.business.book.android.core.design.components.StatusBadge

@Composable
fun MoreScreen(viewModel: MoreViewModel = hiltViewModel()) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val savedTick by viewModel.savedTick.collectAsStateWithLifecycle()
    val context = LocalContext.current

    var activeSection by rememberSaveable { mutableIntStateOf(0) }

    val restoreErrText = stringResource(R.string.more_restore_failed)
    val jsonPicker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) {
            val raw = runCatching {
                context.contentResolver.openInputStream(uri)?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }
            }.getOrNull()
            if (!raw.isNullOrBlank()) {
                viewModel.restoreJsonBackup(
                    rawJson = raw,
                    onMessage = { mCount, pCount -> context.getString(R.string.more_restore_success, mCount, pCount) },
                    errorMsg = restoreErrText,
                )
            }
        }
    }

    val btPermLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        viewModel.scanPairedPrinters()
    }

    Column(Modifier.fillMaxSize()) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(stringResource(R.string.more_title), style = MaterialTheme.typography.headlineSmall, modifier = Modifier.weight(1f))
            StatusBadge(state.entitlements.effectivePlan.name, if (state.entitlements.canCloudSync) BadgeTone.Success else BadgeTone.Neutral)
        }

        SegmentedPillBar(
            options = listOf(
                stringResource(R.string.more_tab_analytics),
                stringResource(R.string.more_tab_ops),
                stringResource(R.string.more_tab_cloud),
            ),
            selectedIndex = activeSection,
            onSelect = { activeSection = it },
            modifier = Modifier.padding(horizontal = 16.dp),
        )

        if (state.statusBanner != null) {
            Text(
                state.statusBanner!!,
                style = MaterialTheme.typography.bodySmall,
                color = if (state.isErrorBanner) HisabColors.DangerContent else HisabColors.PrimaryPressed,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 6.dp)
                    .clip(HisabShapes.Control)
                    .background(if (state.isErrorBanner) HisabColors.DangerBg else HisabColors.SkySoftTint)
                    .padding(10.dp),
            )
        }

        when (activeSection) {
            0 -> AnalyticsSection(
                state = state,
                onSelectDays = viewModel::setRangeDays,
                modifier = Modifier.weight(1f),
            )
            1 -> OpsAndBackupSection(
                state = state,
                viewModel = viewModel,
                onRequestBtScan = {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                        btPermLauncher.launch(Manifest.permission.BLUETOOTH_CONNECT)
                    } else {
                        viewModel.scanPairedPrinters()
                    }
                },
                onShareIntent = { intent ->
                    runCatching { context.startActivity(Intent.createChooser(intent, null)) }
                },
                onPickBackupFile = { jsonPicker.launch("*/*") },
                modifier = Modifier.weight(1f),
            )
            else -> CloudAndSettingsSection(
                state = state,
                savedTick = savedTick,
                viewModel = viewModel,
                modifier = Modifier.weight(1f),
            )
        }
    }
}

@Composable
private fun AnalyticsSection(
    state: MoreUiState,
    onSelectDays: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(
                    7 to R.string.more_range_7d,
                    30 to R.string.more_range_30d,
                    90 to R.string.more_range_90d,
                ).forEach { (days, res) ->
                    FilterChip(
                        selected = state.rangeDays == days,
                        onClick = { onSelectDays(days) },
                        label = { Text(stringResource(res)) },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = HisabColors.SkySoftTint,
                            selectedLabelColor = HisabColors.PrimaryAction,
                        ),
                    )
                }
            }
        }

        // Smooth Canvas Sales vs Net Profit Chart
        item {
            HairlineCard(Modifier.fillMaxWidth()) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Text(stringResource(R.string.more_chart_title), style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                        LegendDot(stringResource(R.string.more_chart_sales_legend), HisabColors.PrimaryAction)
                        if (state.canViewProfit) {
                            Spacer(Modifier.width(10.dp))
                            LegendDot(stringResource(R.string.more_chart_profit_legend), HisabColors.SuccessContent)
                        }
                    }

                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Column {
                            Text(stringResource(R.string.more_chart_sales_legend), style = MaterialTheme.typography.labelSmall, color = HisabColors.TextSecondary)
                            Text(Money.format(state.rangeTotalSales), style = NumericStyles.Large)
                        }
                        if (state.canViewProfit) {
                            Column(horizontalAlignment = Alignment.End) {
                                Text(stringResource(R.string.more_chart_profit_legend), style = MaterialTheme.typography.labelSmall, color = HisabColors.TextSecondary)
                                Text(
                                    Money.format(state.rangeTotalNetProfit),
                                    style = NumericStyles.Large,
                                    color = if (state.rangeTotalNetProfit >= 0) HisabColors.SuccessContent else HisabColors.DangerContent,
                                )
                            }
                        }
                    }

                    SalesVsProfitCanvas(
                        sales = state.salesSeries,
                        profit = if (state.canViewProfit) state.netProfitSeries else emptyList(),
                        modifier = Modifier.fillMaxWidth().height(150.dp),
                    )
                }
            }
        }

        // Dead-Stock Card
        item {
            HairlineCard(Modifier.fillMaxWidth()) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    SectionTitle(stringResource(R.string.more_dead_stock_title))
                    if (state.deadStock.isEmpty()) {
                        Text(stringResource(R.string.more_dead_stock_empty), style = MaterialTheme.typography.bodySmall, color = HisabColors.TextSecondary)
                    } else {
                        state.deadStock.take(10).forEach { prod ->
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                Text(prod.name, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                                Text("${Qty.format(prod.cachedStockQty)} ${prod.unit}", style = NumericStyles.Body, color = HisabColors.WarningContent)
                            }
                        }
                    }
                }
            }
        }

        // Overdue Parties Card
        item {
            HairlineCard(Modifier.fillMaxWidth()) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    SectionTitle(stringResource(R.string.more_overdue_title))
                    if (state.overdueParties.isEmpty()) {
                        Text(stringResource(R.string.more_overdue_empty), style = MaterialTheme.typography.bodySmall, color = HisabColors.TextSecondary)
                    } else {
                        state.overdueParties.forEach { party ->
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                Text(party.name, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                                Text(Money.format(party.cachedDueAmount), style = NumericStyles.Body, color = HisabColors.DangerContent)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun LegendDot(label: String, color: androidx.compose.ui.graphics.Color) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(8.dp).clip(CircleShape).background(color))
        Spacer(Modifier.width(4.dp))
        Text(label, style = MaterialTheme.typography.labelSmall, color = HisabColors.TextSecondary)
    }
}

@Composable
private fun SalesVsProfitCanvas(
    sales: List<Long>,
    profit: List<Long>,
    modifier: Modifier = Modifier,
) {
    val reduce = LocalReduceMotion.current
    val progress = remember(sales, profit) { Animatable(if (reduce) 1f else 0f) }
    LaunchedEffect(sales, profit) {
        if (!reduce) progress.animateTo(1f, tween(HisabMotion.SlowMs, easing = HisabMotion.StandardSnappy))
    }
    Canvas(modifier) {
        if (sales.size < 2) return@Canvas
        val all = sales + profit
        val maxV = (all.maxOrNull() ?: 1L).toFloat()
        val minV = (all.minOrNull() ?: 0L).coerceAtMost(0L).toFloat()
        val span = (maxV - minV).takeIf { it > 0f } ?: 1f
        val stepX = size.width / (sales.size - 1)

        // Subtle horizontal baseline
        val zeroY = size.height - ((0f - minV) / span) * size.height
        drawLine(
            color = HisabColors.BorderHairline,
            start = Offset(0f, zeroY),
            end = Offset(size.width, zeroY),
            strokeWidth = 1.dp.toPx(),
        )

        fun buildSeriesPath(series: List<Long>): Path {
            val p = Path()
            series.forEachIndexed { idx, v ->
                val x = idx * stepX
                val y = size.height - ((v.toFloat() - minV) / span) * (size.height - 8.dp.toPx()) - 4.dp.toPx()
                if (idx == 0) p.moveTo(x, y) else p.lineTo(x, y)
            }
            return p
        }

        clipRect(right = size.width * progress.value) {
            drawPath(
                path = buildSeriesPath(sales),
                color = HisabColors.PrimaryAction,
                style = Stroke(width = 2.5.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round),
            )
            if (profit.size == sales.size) {
                drawPath(
                    path = buildSeriesPath(profit),
                    color = HisabColors.SuccessContent,
                    style = Stroke(width = 2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round),
                )
            }
        }
    }
}

@Composable
private fun OpsAndBackupSection(
    state: MoreUiState,
    viewModel: MoreViewModel,
    onRequestBtScan: () -> Unit,
    onShareIntent: (Intent) -> Unit,
    onPickBackupFile: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val (initMac, initMm) = remember { viewModel.currentPrinterConfig() }
    var printerMac by remember { mutableStateOf(initMac) }
    var paperMm by remember { mutableIntStateOf(initMm) }

    val (initBulkUrl, initBulkKey) = remember { viewModel.currentBulkSmsConfig() }
    var bulkUrl by remember { mutableStateOf(initBulkUrl) }
    var bulkKey by remember { mutableStateOf(initBulkKey) }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        // Backup & Excel CSV Card
        item {
            HairlineCard(Modifier.fillMaxWidth()) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    SectionTitle(stringResource(R.string.more_backup_section))
                    PrimaryButton(
                        text = stringResource(R.string.more_export_csv),
                        onClick = { viewModel.exportCsv(onShareIntent) },
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        SecondaryButton(
                            text = stringResource(R.string.more_export_json),
                            onClick = { viewModel.exportJsonBackup(onShareIntent) },
                            modifier = Modifier.weight(1f),
                        )
                        SecondaryButton(
                            text = stringResource(R.string.more_import_json),
                            onClick = onPickBackupFile,
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
            }
        }

        // Bluetooth ESC/POS Thermal Printer Card
        item {
            HairlineCard(Modifier.fillMaxWidth()) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    SectionTitle(stringResource(R.string.more_printer_section))
                    SegmentedPillBar(
                        options = listOf(
                            stringResource(R.string.more_printer_58mm),
                            stringResource(R.string.more_printer_80mm),
                        ),
                        selectedIndex = if (paperMm == 80) 1 else 0,
                        onSelect = { paperMm = if (it == 1) 80 else 58 },
                    )
                    OutlinedTextField(
                        value = printerMac,
                        onValueChange = { printerMac = it },
                        label = { Text(stringResource(R.string.more_printer_mac)) },
                        singleLine = true,
                        textStyle = NumericStyles.Body,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    if (state.pairedPrinters.isNotEmpty()) {
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            state.pairedPrinters.forEach { dev ->
                                Row(
                                    Modifier
                                        .fillMaxWidth()
                                        .clip(HisabShapes.Control)
                                        .background(HisabColors.BgCanvas)
                                        .clickable { printerMac = dev.macAddress }
                                        .padding(horizontal = 10.dp, vertical = 8.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                ) {
                                    Text(dev.name, style = MaterialTheme.typography.bodyMedium)
                                    Text(dev.macAddress, style = NumericStyles.Small, color = HisabColors.PrimaryAction)
                                }
                            }
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        SecondaryButton(
                            text = stringResource(R.string.more_printer_scan),
                            onClick = onRequestBtScan,
                            modifier = Modifier.weight(1f),
                        )
                        PrimaryButton(
                            text = stringResource(R.string.more_printer_save),
                            onClick = { viewModel.savePrinterConfig(printerMac, paperMm) },
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
            }
        }

        // Live SIM SMS Queue Monitor Card
        item {
            HairlineCard(Modifier.fillMaxWidth()) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    SectionTitle(stringResource(R.string.more_sms_queue_section))
                    if (!BuildConfig.DIRECT_SIM_SMS) {
                        OutlinedTextField(
                            value = bulkUrl,
                            onValueChange = { bulkUrl = it },
                            label = { Text(stringResource(R.string.more_bulk_sms_url)) },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth(),
                        )
                        OutlinedTextField(
                            value = bulkKey,
                            onValueChange = { bulkKey = it },
                            label = { Text(stringResource(R.string.more_bulk_sms_key)) },
                            singleLine = true,
                            visualTransformation = PasswordVisualTransformation(),
                            modifier = Modifier.fillMaxWidth(),
                        )
                        SecondaryButton(
                            text = stringResource(R.string.stock_save),
                            onClick = { viewModel.saveBulkSmsConfig(bulkUrl, bulkKey) },
                            modifier = Modifier.fillMaxWidth(),
                        )
                        HairlineDivider()
                    }

                    if (state.smsQueue.isEmpty()) {
                        Text(stringResource(R.string.more_sms_empty), style = MaterialTheme.typography.bodySmall, color = HisabColors.TextSecondary)
                    } else {
                        state.smsQueue.forEach { sms ->
                            val tone = when (sms.status) {
                                SmsStatus.SENT -> BadgeTone.Success
                                SmsStatus.FAILED -> BadgeTone.Danger
                                SmsStatus.SENDING -> BadgeTone.Info
                                SmsStatus.QUEUED -> BadgeTone.Warning
                            }
                            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                Column(Modifier.weight(1f)) {
                                    Text(sms.recipientPhone, style = NumericStyles.Body)
                                    Text(sms.messageBody, style = MaterialTheme.typography.bodySmall, color = HisabColors.TextSecondary, maxLines = 1)
                                }
                                StatusBadge(sms.status.name, tone)
                                if (sms.status == SmsStatus.FAILED) {
                                    TextButton(onClick = { viewModel.retrySms(sms.id) }) {
                                        Text(stringResource(R.string.more_sms_retry))
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun CloudAndSettingsSection(
    state: MoreUiState,
    savedTick: Int,
    viewModel: MoreViewModel,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val shop = state.shop

    var shopName by remember(shop?.id) { mutableStateOf(shop?.name.orEmpty()) }
    var shopPhone by remember(shop?.id) { mutableStateOf(shop?.phone.orEmpty()) }
    var shopAddress by remember(shop?.id) { mutableStateOf(shop?.address.orEmpty()) }
    var cutoff by remember(shop?.id) { mutableStateOf(shop?.cutoffTimeHhmm ?: "16:00") }

    LaunchedEffect(shop) {
        shop?.let {
            shopName = it.name
            shopPhone = it.phone
            shopAddress = it.address
            cutoff = it.cutoffTimeHhmm
        }
    }

    var licenseKey by remember { mutableStateOf("") }
    val (initSbUrl, initSbAnon) = remember { viewModel.currentSupabaseConfig() }
    var sbUrl by remember { mutableStateOf(initSbUrl) }
    var sbAnon by remember { mutableStateOf(initSbAnon) }
    var sbEmail by remember { mutableStateOf("") }
    var sbPassword by remember { mutableStateOf("") }

    var staffName by remember { mutableStateOf("") }
    var staffEmail by remember { mutableStateOf("") }
    var staffLockMins by remember { mutableStateOf("15") }
    var staffRole by remember { mutableStateOf(MemberRole.STAFF) }

    val currentLang = LanguageManager.current()
    val langIdx = if (currentLang.startsWith("en")) 1 else 0
    val invalidLicenseMsg = stringResource(R.string.more_license_invalid)

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        // Subscription Plan & Riko License Key Card
        item {
            HairlineCard(Modifier.fillMaxWidth()) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Text(stringResource(R.string.more_plan_section), style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                        StatusBadge(
                            text = state.entitlements.effectivePlan.name,
                            tone = if (state.entitlements.effectivePlan == PlanTier.FREE) BadgeTone.Neutral else BadgeTone.Success,
                        )
                    }
                    if (state.entitlements.isInOfflineGrace) {
                        StatusBadge(stringResource(R.string.more_plan_grace_badge), BadgeTone.Info)
                    }
                    Text(
                        "Shop Code: ${state.shopPrefix6}",
                        style = NumericStyles.Small,
                        color = HisabColors.TextSecondary,
                    )
                    if (!state.entitlements.canCloudSync) {
                        Text(
                            stringResource(R.string.more_free_zero_cloud_note),
                            style = MaterialTheme.typography.bodySmall,
                            color = HisabColors.TextSecondary,
                        )
                    }
                    OutlinedTextField(
                        value = licenseKey,
                        onValueChange = { licenseKey = it },
                        label = { Text(stringResource(R.string.more_license_input)) },
                        singleLine = true,
                        textStyle = NumericStyles.Body,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    PrimaryButton(
                        text = stringResource(R.string.more_activate_btn),
                        onClick = {
                            viewModel.activateLicense(
                                rawKey = licenseKey,
                                okFmt = { tier -> context.getString(R.string.more_license_activated, tier) },
                                invalidMsg = invalidLicenseMsg,
                            )
                            licenseKey = ""
                        },
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
        }

        // Supabase Cloud Sync & Auth Card
        item {
            HairlineCard(Modifier.fillMaxWidth()) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    SectionTitle(stringResource(R.string.more_cloud_section))
                    OutlinedTextField(
                        value = sbUrl,
                        onValueChange = { sbUrl = it },
                        label = { Text(stringResource(R.string.more_sb_url)) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    OutlinedTextField(
                        value = sbAnon,
                        onValueChange = { sbAnon = it },
                        label = { Text(stringResource(R.string.more_sb_anon)) },
                        singleLine = true,
                        visualTransformation = PasswordVisualTransformation(),
                        modifier = Modifier.fillMaxWidth(),
                    )
                    SecondaryButton(
                        text = stringResource(R.string.stock_save),
                        onClick = { viewModel.saveSupabaseConfig(sbUrl, sbAnon) },
                        modifier = Modifier.fillMaxWidth(),
                    )
                    HairlineDivider()
                    if (state.signedInEmail.isNotBlank()) {
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            Text(state.signedInEmail, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                            TextButton(onClick = viewModel::signOutSupabase) {
                                Text(stringResource(R.string.more_sb_signout))
                            }
                        }
                    } else {
                        OutlinedTextField(
                            value = sbEmail,
                            onValueChange = { sbEmail = it },
                            label = { Text(stringResource(R.string.more_sb_email)) },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email),
                            modifier = Modifier.fillMaxWidth(),
                        )
                        OutlinedTextField(
                            value = sbPassword,
                            onValueChange = { sbPassword = it },
                            label = { Text(stringResource(R.string.more_sb_password)) },
                            singleLine = true,
                            visualTransformation = PasswordVisualTransformation(),
                            modifier = Modifier.fillMaxWidth(),
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            SecondaryButton(
                                text = stringResource(R.string.more_sb_signin),
                                onClick = { viewModel.signInSupabase(sbEmail, sbPassword) },
                                modifier = Modifier.weight(1f),
                            )
                            SecondaryButton(
                                text = stringResource(R.string.more_sb_signup),
                                onClick = { viewModel.signUpSupabase(sbEmail, sbPassword) },
                                modifier = Modifier.weight(1f),
                            )
                        }
                    }
                    PrimaryButton(
                        text = stringResource(R.string.more_sync_now, state.pendingSyncCount),
                        onClick = {
                            viewModel.syncNow { pushed, pulled ->
                                context.getString(R.string.more_sync_result, pushed, pulled)
                            }
                        },
                        enabled = state.entitlements.canCloudSync,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
        }

        // Staff & Anti-Theft Control Card
        item {
            HairlineCard(Modifier.fillMaxWidth()) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    SectionTitle(stringResource(R.string.more_staff_section))
                    state.members.forEach { m ->
                        val isCurrent = m.userId == state.activeUserId
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .clip(HisabShapes.Control)
                                .background(if (isCurrent) HisabColors.SkySoftTint else HisabColors.BgCanvas)
                                .padding(horizontal = 10.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(Modifier.weight(1f)) {
                                Text(m.displayName, style = MaterialTheme.typography.titleSmall)
                                Text(
                                    "${stringResource(m.role.labelRes())} • Lock ${m.editLockMinutes}m",
                                    style = NumericStyles.Small,
                                    color = HisabColors.TextSecondary,
                                )
                            }
                            if (isCurrent) {
                                StatusBadge(stringResource(R.string.more_staff_active_now), BadgeTone.Success)
                            } else {
                                TextButton(onClick = { viewModel.switchOperatorProfile(m.userId) }) {
                                    Text(stringResource(R.string.more_staff_switch))
                                }
                            }
                        }
                    }

                    if (state.activeRole != MemberRole.STAFF) {
                        HairlineDivider()
                        OutlinedTextField(
                            value = staffName,
                            onValueChange = { staffName = it },
                            label = { Text(stringResource(R.string.more_staff_name)) },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth(),
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedTextField(
                                value = staffEmail,
                                onValueChange = { staffEmail = it },
                                label = { Text(stringResource(R.string.more_staff_email)) },
                                singleLine = true,
                                modifier = Modifier.weight(1.4f),
                            )
                            OutlinedTextField(
                                value = staffLockMins,
                                onValueChange = { staffLockMins = it },
                                label = { Text(stringResource(R.string.more_staff_lock_mins)) },
                                singleLine = true,
                                textStyle = NumericStyles.Body,
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                modifier = Modifier.weight(1f),
                            )
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            listOf(MemberRole.STAFF, MemberRole.ADMIN).forEach { r ->
                                FilterChip(
                                    selected = staffRole == r,
                                    onClick = { staffRole = r },
                                    label = { Text(stringResource(r.labelRes())) },
                                    colors = FilterChipDefaults.filterChipColors(
                                        selectedContainerColor = HisabColors.SkySoftTint,
                                        selectedLabelColor = HisabColors.PrimaryAction,
                                    ),
                                )
                            }
                        }
                        SecondaryButton(
                            text = stringResource(R.string.more_staff_add),
                            onClick = {
                                viewModel.addMember(staffName, staffEmail, staffRole, staffLockMins)
                                staffName = ""
                                staffEmail = ""
                            },
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }
            }
        }

        // Language toggle (Bangla default / English)
        item {
            HairlineCard(Modifier.fillMaxWidth()) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    SectionTitle(stringResource(R.string.more_language_section))
                    SegmentedPillBar(
                        options = listOf(
                            stringResource(R.string.more_lang_bn),
                            stringResource(R.string.more_lang_en),
                        ),
                        selectedIndex = langIdx,
                        onSelect = { idx ->
                            val target = if (idx == 1) LanguageManager.ENGLISH else LanguageManager.BANGLA
                            LanguageManager.set(target)
                        },
                    )
                }
            }
        }

        // Shop Profile & Cutoff Editor
        item {
            HairlineCard(Modifier.fillMaxWidth()) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            stringResource(R.string.more_shop_section),
                            style = MaterialTheme.typography.titleMedium,
                            modifier = Modifier.weight(1f),
                        )
                        if (savedTick > 0) {
                            StatusBadge(stringResource(R.string.more_shop_saved), BadgeTone.Success)
                        }
                    }
                    OutlinedTextField(
                        value = shopName,
                        onValueChange = { shopName = it },
                        label = { Text(stringResource(R.string.more_shop_name)) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    OutlinedTextField(
                        value = shopPhone,
                        onValueChange = { shopPhone = it },
                        label = { Text(stringResource(R.string.more_shop_phone)) },
                        singleLine = true,
                        textStyle = NumericStyles.Body,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    OutlinedTextField(
                        value = shopAddress,
                        onValueChange = { shopAddress = it },
                        label = { Text(stringResource(R.string.more_shop_address)) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    OutlinedTextField(
                        value = cutoff,
                        onValueChange = { cutoff = it },
                        label = { Text(stringResource(R.string.more_cutoff_time)) },
                        singleLine = true,
                        textStyle = NumericStyles.Body,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    PrimaryButton(
                        text = stringResource(R.string.more_save_shop),
                        onClick = { viewModel.saveShop(shopName, shopPhone, shopAddress, cutoff) },
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
        }

        // Build Info
        item {
            HairlineCard(Modifier.fillMaxWidth()) {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            stringResource(R.string.more_build_info),
                            style = MaterialTheme.typography.titleMedium,
                            modifier = Modifier.weight(1f),
                        )
                        StatusBadge(BuildConfig.FLAVOR, BadgeTone.Info)
                    }
                    Text(
                        "v${BuildConfig.VERSION_NAME} • Device #${viewModel.deviceCode} • Direct SIM SMS: ${BuildConfig.DIRECT_SIM_SMS}",
                        style = NumericStyles.Small,
                        color = HisabColors.TextSecondary,
                    )
                }
            }
        }
    }
}
