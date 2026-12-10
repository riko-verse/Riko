package com.rikodev.business.book.android.feature.dashboard

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.Inventory2
import androidx.compose.material.icons.outlined.LocalShipping
import androidx.compose.material.icons.outlined.ReceiptLong
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.rikodev.business.book.android.R
import com.rikodev.business.book.android.core.common.Money
import com.rikodev.business.book.android.core.common.TimeFmt
import com.rikodev.business.book.android.core.common.labelRes
import com.rikodev.business.book.android.core.database.entity.MemoEntity
import com.rikodev.business.book.android.core.database.entity.MemoStatus
import com.rikodev.business.book.android.core.design.HisabColors
import com.rikodev.business.book.android.core.design.HisabMotion
import com.rikodev.business.book.android.core.design.HisabShapes
import com.rikodev.business.book.android.core.design.LocalReduceMotion
import com.rikodev.business.book.android.core.design.NumericStyles
import com.rikodev.business.book.android.core.design.components.BadgeTone
import com.rikodev.business.book.android.core.design.components.EmptyState
import com.rikodev.business.book.android.core.design.components.HairlineCard
import com.rikodev.business.book.android.core.design.components.OdometerText
import com.rikodev.business.book.android.core.design.components.SectionTitle
import com.rikodev.business.book.android.core.design.components.Sparkline
import com.rikodev.business.book.android.core.design.components.StatusBadge
import com.rikodev.business.book.android.feature.memo.MemoReversalSheet
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@Composable
fun DashboardScreen(
    onNewMemo: () -> Unit,
    onCourier: () -> Unit,
    onStock: () -> Unit,
    onAi: () -> Unit,
    viewModel: DashboardViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val selectedMemo by viewModel.selectedMemo.collectAsStateWithLifecycle()
    val sheetErrorRes by viewModel.sheetErrorRes.collectAsStateWithLifecycle()
    val sheetNoticeRes by viewModel.sheetNoticeRes.collectAsStateWithLifecycle()
    val context = LocalContext.current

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

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        item(key = "header") {
            DashboardHeader(
                shopName = state.shopName.ifBlank { stringResource(R.string.app_name) },
                roleLabel = stringResource(state.role.labelRes()),
            )
        }

        if (state.tamperAlertCount > 0 && state.canViewProfit) {
            item(key = "tamper_alert") {
                Row(
                    Modifier
                        .fillMaxWidth()
                        .clip(HisabShapes.Control)
                        .background(HisabColors.DangerBg)
                        .border(1.dp, HisabColors.DangerContent.copy(alpha = 0.3f), HisabShapes.Control)
                        .padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        stringResource(R.string.dash_tamper_alert, state.tamperAlertCount),
                        style = MaterialTheme.typography.labelLarge,
                        color = HisabColors.DangerContent,
                    )
                }
            }
        }

        item(key = "bento") {
            BentoKpiRow(state)
        }

        item(key = "secondary_strip") {
            SecondaryLedgerStrip(state)
        }

        item(key = "cutoff_banner") {
            CutoffBanner(
                pendingCount = state.pendingNonVipAdvances,
                cutoffFormatted = TimeFmt.formatHhmm(state.cutoffHhmm),
                onClick = onCourier,
            )
        }

        item(key = "quick_actions") {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                SectionTitle(stringResource(R.string.dash_quick_actions))
                QuickActionsGrid(
                    onNewMemo = onNewMemo,
                    onCourier = onCourier,
                    onStock = onStock,
                    onAi = onAi,
                )
            }
        }

        item(key = "recent_header") {
            SectionTitle(stringResource(R.string.dash_recent_activity))
        }

        if (state.recentMemos.isEmpty()) {
            item(key = "empty") {
                HairlineCard(Modifier.fillMaxWidth()) {
                    EmptyState(stringResource(R.string.dash_no_activity))
                }
            }
        } else {
            items(state.recentMemos, key = { it.id }) { memo ->
                RecentMemoCard(memo = memo, onClick = { viewModel.inspectMemo(memo.id) })
            }
        }
    }
}

@Composable
private fun DashboardHeader(shopName: String, roleLabel: String) {
    val reduce = LocalReduceMotion.current
    val pulseAlpha = if (reduce) {
        1f
    } else {
        val transition = rememberInfiniteTransition(label = "syncPulse")
        val a by transition.animateFloat(
            initialValue = 1f,
            targetValue = 0.45f,
            animationSpec = infiniteRepeatable(tween(1400), RepeatMode.Reverse),
            label = "dotAlpha",
        )
        a
    }

    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(
                shopName,
                style = MaterialTheme.typography.headlineSmall,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                stringResource(R.string.app_name),
                style = MaterialTheme.typography.bodySmall,
                color = HisabColors.TextSecondary,
            )
        }

        Row(
            Modifier
                .clip(HisabShapes.Pill)
                .background(HisabColors.SuccessBg)
                .padding(horizontal = 10.dp, vertical = 5.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                Modifier
                    .size(7.dp)
                    .graphicsLayer { alpha = pulseAlpha }
                    .clip(CircleShape)
                    .background(HisabColors.SuccessContent),
            )
            Spacer(Modifier.width(6.dp))
            Text(
                stringResource(R.string.dash_local_ready),
                style = MaterialTheme.typography.labelMedium,
                color = HisabColors.SuccessContent,
            )
        }

        Spacer(Modifier.width(8.dp))

        Box(
            Modifier
                .clip(HisabShapes.Pill)
                .background(HisabColors.SkySoftTint)
                .border(1.dp, HisabColors.BorderHairline, HisabShapes.Pill)
                .padding(horizontal = 10.dp, vertical = 5.dp),
        ) {
            Text(roleLabel, style = MaterialTheme.typography.labelMedium, color = HisabColors.PrimaryPressed)
        }
    }
}

@Composable
private fun BentoKpiRow(state: DashboardUiState) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        HairlineCard(Modifier.weight(1f)) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        stringResource(R.string.dash_today_sales),
                        style = MaterialTheme.typography.labelMedium,
                        color = HisabColors.TextSecondary,
                        modifier = Modifier.weight(1f),
                    )
                    state.salesGrowthPct?.let { pct ->
                        val sign = if (pct >= 0) "+" else ""
                        StatusBadge(
                            text = "$sign$pct%",
                            tone = if (pct >= 0) BadgeTone.Success else BadgeTone.Danger,
                        )
                    }
                }
                OdometerText(
                    text = Money.format(state.todaySales),
                    style = NumericStyles.KpiLarge,
                )
            }
        }

        // Anti-Goal Guard (spec §1.4): Net Profit & Sparkline are strictly omitted for STAFF.
        if (state.canViewProfit) {
            HairlineCard(Modifier.weight(1f)) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        stringResource(R.string.dash_net_profit),
                        style = MaterialTheme.typography.labelMedium,
                        color = HisabColors.TextSecondary,
                    )
                    OdometerText(
                        text = Money.format(state.todayNetProfit),
                        style = NumericStyles.KpiLarge,
                        color = if (state.todayNetProfit >= 0) HisabColors.SuccessContent else HisabColors.DangerContent,
                    )
                    Sparkline(
                        values = state.profitSparkline,
                        modifier = Modifier.fillMaxWidth().height(26.dp),
                        color = if (state.todayNetProfit >= 0) HisabColors.SuccessContent else HisabColors.DangerContent,
                    )
                }
            }
        }
    }
}

@Composable
private fun SecondaryLedgerStrip(state: DashboardUiState) {
    HairlineCard(Modifier.fillMaxWidth(), contentPadding = PaddingValues(12.dp)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            MiniStat(
                label = stringResource(R.string.dash_cash_in_hand),
                value = Money.format(state.cashBalance),
                modifier = Modifier.weight(1f),
            )
            MiniStat(
                label = stringResource(R.string.dash_total_due),
                value = Money.format(state.totalReceivable),
                valueColor = if (state.totalReceivable > 0) HisabColors.WarningContent else HisabColors.TextPrimary,
                modifier = Modifier.weight(1f),
            )
            MiniStat(
                label = stringResource(R.string.dash_today_expense),
                value = Money.format(state.todayExpense),
                modifier = Modifier.weight(1f),
            )
        }
    }
}

@Composable
private fun MiniStat(
    label: String,
    value: String,
    modifier: Modifier = Modifier,
    valueColor: androidx.compose.ui.graphics.Color = HisabColors.TextPrimary,
) {
    Column(modifier.padding(horizontal = 4.dp)) {
        Text(label, style = MaterialTheme.typography.labelSmall, color = HisabColors.TextSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Spacer(Modifier.height(2.dp))
        Text(value, style = NumericStyles.Body, color = valueColor, maxLines = 1)
    }
}

@Composable
private fun CutoffBanner(pendingCount: Int, cutoffFormatted: String, onClick: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .clip(HisabShapes.Card)
            .background(HisabColors.WarningBg)
            .border(1.dp, HisabColors.WarningContent.copy(alpha = 0.25f), HisabShapes.Card)
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(Icons.Outlined.Schedule, null, tint = HisabColors.WarningContent, modifier = Modifier.size(20.dp))
        Spacer(Modifier.width(10.dp))
        Text(
            stringResource(R.string.dash_cutoff_banner, pendingCount, cutoffFormatted),
            style = MaterialTheme.typography.labelLarge,
            color = HisabColors.WarningContent,
            modifier = Modifier.weight(1f),
        )
    }
}

private data class QuickActionItem(
    val icon: ImageVector,
    val titleRes: Int,
    val subRes: Int,
    val onClick: () -> Unit,
)

@Composable
private fun QuickActionsGrid(
    onNewMemo: () -> Unit,
    onCourier: () -> Unit,
    onStock: () -> Unit,
    onAi: () -> Unit,
) {
    val actions = listOf(
        QuickActionItem(Icons.Outlined.ReceiptLong, R.string.dash_qa_new_memo, R.string.dash_qa_new_memo_sub, onNewMemo),
        QuickActionItem(Icons.Outlined.LocalShipping, R.string.dash_qa_courier, R.string.dash_qa_courier_sub, onCourier),
        QuickActionItem(Icons.Outlined.Inventory2, R.string.dash_qa_stock, R.string.dash_qa_stock_sub, onStock),
        QuickActionItem(Icons.Outlined.AutoAwesome, R.string.dash_qa_ai, R.string.dash_qa_ai_sub, onAi),
    )

    val reduce = LocalReduceMotion.current
    val slidePx = with(LocalDensity.current) { 16.dp.toPx() }
    val progresses = remember { List(4) { Animatable(if (reduce) 1f else 0f) } }

    LaunchedEffect(reduce) {
        if (!reduce) {
            progresses.forEachIndexed { i, anim ->
                launch {
                    delay(HisabMotion.staggerDelay(i).toLong())
                    anim.animateTo(1f, HisabMotion.enter(HisabMotion.StandardMs))
                }
            }
        }
    }

    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        actions.chunked(2).forEachIndexed { rowIdx, pair ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                pair.forEachIndexed { colIdx, item ->
                    val idx = rowIdx * 2 + colIdx
                    val p = progresses[idx].value
                    HairlineCard(
                        onClick = item.onClick,
                        modifier = Modifier
                            .weight(1f)
                            .graphicsLayer {
                                alpha = p
                                translationY = (1f - p) * slidePx
                            },
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Box(
                                Modifier
                                    .size(38.dp)
                                    .clip(HisabShapes.Control)
                                    .background(HisabColors.SkySoftTint),
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(item.icon, null, tint = HisabColors.PrimaryAction, modifier = Modifier.size(20.dp))
                            }
                            Spacer(Modifier.width(10.dp))
                            Column {
                                Text(stringResource(item.titleRes), style = MaterialTheme.typography.titleSmall, maxLines = 1)
                                Text(
                                    stringResource(item.subRes),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = HisabColors.TextSecondary,
                                    maxLines = 1,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun RecentMemoCard(memo: MemoEntity, onClick: () -> Unit) {
    val reversed = memo.status == MemoStatus.CANCELLED_REVERSED
    HairlineCard(onClick = onClick, modifier = Modifier.fillMaxWidth()) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(memo.memoNumber, style = NumericStyles.Medium)
                    Spacer(Modifier.width(8.dp))
                    StatusBadge(
                        text = stringResource(if (reversed) R.string.dash_reversed_badge else R.string.dash_active_badge),
                        tone = if (reversed) BadgeTone.Danger else BadgeTone.Success,
                    )
                }
                Spacer(Modifier.height(2.dp))
                Text(
                    memo.customerNameSnapshot.ifBlank { stringResource(R.string.dash_walk_in_customer) } +
                        " • " + TimeFmt.dateTime(memo.createdAt),
                    style = MaterialTheme.typography.bodySmall,
                    color = HisabColors.TextSecondary,
                )
            }
            Column(horizontalAlignment = Alignment.End) {
                Text(
                    Money.format(memo.totalAmount),
                    style = NumericStyles.Medium,
                    color = if (reversed) HisabColors.TextSecondary else HisabColors.TextPrimary,
                )
                if (!reversed && memo.dueAmount > 0) {
                    Text(
                        "${stringResource(R.string.memo_due)}: ${Money.format(memo.dueAmount)}",
                        style = NumericStyles.Small,
                        color = HisabColors.DangerContent,
                    )
                }
            }
        }
    }
}
