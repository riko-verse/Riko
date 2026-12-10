package com.rikodev.business.book.android.core.common

import androidx.annotation.StringRes
import com.rikodev.business.book.android.R
import com.rikodev.business.book.android.core.database.entity.MemberRole
import com.rikodev.business.book.android.core.database.entity.PartyType
import com.rikodev.business.book.android.core.database.entity.PaymentChannel
import com.rikodev.business.book.android.core.database.ledger.LedgerError
import com.rikodev.business.book.android.core.database.ledger.LedgerException
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

@StringRes
fun Throwable.toErrorRes(): Int = when ((this as? LedgerException)?.error) {
    LedgerError.EMPTY_ITEMS -> R.string.err_empty_items
    LedgerError.INVALID_LINE -> R.string.err_invalid_line
    LedgerError.DISCOUNT_TOO_LARGE -> R.string.err_discount_too_large
    LedgerError.PARTIAL_AMOUNT_INVALID -> R.string.err_partial_invalid
    LedgerError.PARTY_REQUIRED -> R.string.err_party_required
    LedgerError.ALREADY_REVERSED -> R.string.err_already_reversed
    LedgerError.EDIT_LOCKED -> R.string.err_edit_locked
    LedgerError.AMOUNT_INVALID -> R.string.err_amount_invalid
    LedgerError.NAME_REQUIRED -> R.string.err_name_required
    else -> R.string.err_generic
}

@StringRes
fun PaymentChannel.labelRes(): Int = when (this) {
    PaymentChannel.CASH -> R.string.memo_channel_cash
    PaymentChannel.BKASH -> R.string.memo_channel_bkash
    PaymentChannel.NAGAD -> R.string.memo_channel_nagad
    PaymentChannel.BANK -> R.string.memo_channel_bank
}

@StringRes
fun PartyType.labelRes(): Int = when (this) {
    PartyType.WALK_IN -> R.string.party_type_walk_in
    PartyType.ONLINE -> R.string.party_type_online
    PartyType.DECORATION_VIP -> R.string.party_type_vip
    PartyType.WHOLESALE -> R.string.party_type_wholesale
}

@StringRes
fun MemberRole.labelRes(): Int = when (this) {
    MemberRole.OWNER -> R.string.role_owner
    MemberRole.ADMIN -> R.string.role_admin
    MemberRole.STAFF -> R.string.role_staff
}

object TimeFmt {
    private val shortFmt = DateTimeFormatter.ofPattern("dd MMM, hh:mm a")
    private val hhmm12 = DateTimeFormatter.ofPattern("h:mm a")

    fun dateTime(epochMs: Long, zone: ZoneId = ZoneId.systemDefault()): String =
        Instant.ofEpochMilli(epochMs).atZone(zone).format(shortFmt)

    /** "16:00" -> "4:00 PM" */
    fun formatHhmm(hhmm: String): String = runCatching {
        val parts = hhmm.split(":")
        val lt = java.time.LocalTime.of(parts[0].trim().toInt(), parts[1].trim().toInt())
        lt.format(hhmm12)
    }.getOrDefault(hhmm)
}
