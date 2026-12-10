package com.rikodev.business.book.android.feature.memo

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.rikodev.business.book.android.R
import com.rikodev.business.book.android.core.common.Money
import com.rikodev.business.book.android.core.common.Qty
import com.rikodev.business.book.android.core.common.TimeFmt
import com.rikodev.business.book.android.core.common.labelRes
import com.rikodev.business.book.android.core.database.dao.MemoWithItems
import com.rikodev.business.book.android.core.database.entity.MemoStatus
import com.rikodev.business.book.android.core.design.HisabColors
import com.rikodev.business.book.android.core.design.HisabShapes
import com.rikodev.business.book.android.core.design.NumericStyles
import com.rikodev.business.book.android.core.design.components.BadgeTone
import com.rikodev.business.book.android.core.design.components.HairlineCard
import com.rikodev.business.book.android.core.design.components.HairlineDivider
import com.rikodev.business.book.android.core.design.components.PrimaryButton
import com.rikodev.business.book.android.core.design.components.SecondaryButton
import com.rikodev.business.book.android.core.design.components.StatusBadge

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MemoReversalSheet(
    detail: MemoWithItems,
    errorMessage: String?,
    statusNotice: String? = null,
    onThermalPrint: (() -> Unit)? = null,
    onSharePdf: (() -> Unit)? = null,
    onSendSms: (() -> Unit)? = null,
    onReverse: (note: String) -> Unit,
    onDismiss: () -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var confirming by remember(detail.memo.id) { mutableStateOf(false) }
    var reason by remember(detail.memo.id) { mutableStateOf("") }
    val memo = detail.memo
    val isReversed = memo.status == MemoStatus.CANCELLED_REVERSED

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
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(memo.memoNumber, style = NumericStyles.Large)
                    Text(
                        TimeFmt.dateTime(memo.createdAt),
                        style = NumericStyles.Small,
                        color = HisabColors.TextSecondary,
                    )
                }
                StatusBadge(
                    text = stringResource(if (isReversed) R.string.dash_reversed_badge else R.string.dash_active_badge),
                    tone = if (isReversed) BadgeTone.Danger else BadgeTone.Success,
                )
            }

            if (memo.customerNameSnapshot.isNotBlank() || memo.customerPhoneSnapshot.isNotBlank()) {
                HairlineCard(background = HisabColors.BgCanvas) {
                    Column {
                        if (memo.customerNameSnapshot.isNotBlank()) {
                            Text(memo.customerNameSnapshot, style = MaterialTheme.typography.titleSmall)
                        }
                        if (memo.customerPhoneSnapshot.isNotBlank()) {
                            Text(memo.customerPhoneSnapshot, style = NumericStyles.Body, color = HisabColors.TextSecondary)
                        }
                    }
                }
            }

            HairlineCard {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    detail.items.forEach { item ->
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text(item.itemNameSnapshot, style = MaterialTheme.typography.bodyMedium)
                                    if (item.productId == null) {
                                        Spacer(Modifier.width(6.dp))
                                        StatusBadge(stringResource(R.string.memo_custom_tag), BadgeTone.Info)
                                    }
                                }
                                Text(
                                    "${Qty.format(item.qty)} × ${Money.format(item.unitSellPrice)}",
                                    style = NumericStyles.Small,
                                    color = HisabColors.TextSecondary,
                                )
                            }
                            Text(Money.format(item.lineTotal), style = NumericStyles.Medium)
                        }
                    }
                    HairlineDivider()
                    SummaryRow(stringResource(R.string.memo_subtotal), Money.format(memo.subtotal))
                    if (memo.discount > 0) {
                        SummaryRow(stringResource(R.string.memo_discount), "-${Money.format(memo.discount)}")
                    }
                    SummaryRow(stringResource(R.string.memo_total), Money.format(memo.totalAmount), bold = true)
                    SummaryRow(
                        "${stringResource(R.string.memo_paid)} (${stringResource(memo.paymentChannel.labelRes())})",
                        Money.format(memo.paidAmount),
                    )
                    if (memo.dueAmount > 0) {
                        SummaryRow(
                            stringResource(R.string.memo_due),
                            Money.format(memo.dueAmount),
                            danger = true,
                        )
                    }
                }
            }

            // Print / PDF / SMS Receipt actions (Phase 3)
            if (onThermalPrint != null || onSharePdf != null || onSendSms != null) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (onThermalPrint != null) {
                        PrimaryButton(
                            text = stringResource(R.string.print_thermal_btn),
                            onClick = onThermalPrint,
                            modifier = Modifier.weight(1f),
                        )
                    }
                    if (onSharePdf != null) {
                        SecondaryButton(
                            text = stringResource(R.string.print_pdf_btn),
                            onClick = onSharePdf,
                            modifier = Modifier.weight(1f),
                        )
                    }
                    if (onSendSms != null && memo.customerPhoneSnapshot.isNotBlank()) {
                        SecondaryButton(
                            text = stringResource(R.string.print_sms_btn),
                            onClick = onSendSms,
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
            }

            if (statusNotice != null) {
                Text(
                    statusNotice,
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
                Text(
                    errorMessage,
                    style = MaterialTheme.typography.bodySmall,
                    color = HisabColors.DangerContent,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(HisabShapes.Control)
                        .background(HisabColors.DangerBg)
                        .padding(10.dp),
                )
            }

            if (!isReversed) {
                if (!confirming) {
                    SecondaryButton(
                        text = stringResource(R.string.memo_reverse_cta),
                        onClick = { confirming = true },
                        modifier = Modifier.fillMaxWidth(),
                        danger = true,
                    )
                } else {
                    HairlineCard(background = HisabColors.DangerBg) {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(
                                stringResource(R.string.memo_reverse_confirm_title),
                                style = MaterialTheme.typography.titleSmall,
                                color = HisabColors.DangerContent,
                            )
                            Text(
                                stringResource(R.string.memo_reverse_confirm_body),
                                style = MaterialTheme.typography.bodySmall,
                                color = HisabColors.DangerContent,
                            )
                            OutlinedTextField(
                                value = reason,
                                onValueChange = { reason = it },
                                label = { Text(stringResource(R.string.memo_reverse_reason)) },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth(),
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                SecondaryButton(
                                    text = stringResource(R.string.memo_cancel),
                                    onClick = { confirming = false },
                                    modifier = Modifier.weight(1f),
                                )
                                SecondaryButton(
                                    text = stringResource(R.string.memo_reverse_confirm_btn),
                                    onClick = { onReverse(reason) },
                                    modifier = Modifier.weight(1f),
                                    danger = true,
                                )
                            }
                        }
                    }
                }
            }
            Spacer(Modifier.height(12.dp))
        }
    }
}

@Composable
private fun SummaryRow(label: String, value: String, bold: Boolean = false, danger: Boolean = false) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(
            label,
            style = if (bold) MaterialTheme.typography.titleSmall else MaterialTheme.typography.bodyMedium,
            color = if (danger) HisabColors.DangerContent else HisabColors.TextSecondary,
        )
        Text(
            value,
            style = if (bold) NumericStyles.Medium else NumericStyles.Body,
            color = if (danger) HisabColors.DangerContent else HisabColors.TextPrimary,
        )
    }
}
