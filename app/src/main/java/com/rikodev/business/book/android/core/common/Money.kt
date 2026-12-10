package com.rikodev.business.book.android.core.common

import java.text.DecimalFormat
import java.text.DecimalFormatSymbols
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToLong

/**
 * Money is stored as Long poisha (1 ৳ = 100 poisha) to avoid floating-point drift.
 * Formatting uses the South-Asian lakh grouping (1,00,000) shopkeepers expect.
 */
object Money {
    const val CURRENCY = "৳"

    fun fromTaka(taka: Double): Long = (taka * 100).roundToLong()

    fun toTaka(poisha: Long): Double = poisha / 100.0

    /** "৳ 48,500" or "৳ 1,250.50"; negatives as "-৳ 300". */
    fun format(poisha: Long, symbol: String = CURRENCY): String {
        val sign = if (poisha < 0) "-" else ""
        return "$sign$symbol ${plain(abs(poisha))}"
    }

    /** Number only, no symbol: "48,500" / "1,250.50". */
    fun plain(poisha: Long): String {
        val absValue = abs(poisha)
        val taka = absValue / 100
        val paisa = absValue % 100
        val grouped = groupIndian(taka)
        val body = if (paisa == 0L) grouped else "$grouped.${paisa.toString().padStart(2, '0')}"
        return if (poisha < 0) "-$body" else body
    }

    /** Parse user input ("1,250.5", "১২৫০") to poisha. Returns null when not a number. */
    fun parse(input: String): Long? {
        val cleaned = Digits.toLatin(input).replace(",", "").replace(CURRENCY, "").trim()
        if (cleaned.isEmpty()) return null
        val value = cleaned.toBigDecimalOrNull() ?: return null
        return value.movePointRight(2).setScale(0, java.math.RoundingMode.HALF_UP).toLong()
    }

    /** Editable text for a text field: "1250" or "1250.5". */
    fun toInput(poisha: Long): String {
        if (poisha % 100 == 0L) return (poisha / 100).toString()
        return DecimalFormat("0.##", DecimalFormatSymbols(Locale.US)).format(poisha / 100.0)
    }

    private fun groupIndian(n: Long): String {
        val s = n.toString()
        if (s.length <= 3) return s
        val last3 = s.takeLast(3)
        val rest = s.dropLast(3)
        val sb = StringBuilder()
        rest.reversed().chunked(2).forEachIndexed { i, chunk ->
            if (i > 0) sb.append(',')
            sb.append(chunk)
        }
        return sb.reverse().toString() + "," + last3
    }
}

object Digits {
    private const val BENGALI_ZERO = '০'

    fun toLatin(input: String): String = buildString(input.length) {
        for (c in input) {
            append(if (c in '০'..'৯') '0' + (c - BENGALI_ZERO) else c)
        }
    }
}

object Qty {
    /** "2" for whole numbers, "1.5" otherwise. */
    fun format(qty: Double): String =
        if (qty == qty.toLong().toDouble()) qty.toLong().toString()
        else DecimalFormat("0.###", DecimalFormatSymbols(Locale.US)).format(qty)

    fun parse(input: String): Double? = Digits.toLatin(input).replace(",", "").trim().toDoubleOrNull()

    /** line total in poisha = qty × unit price, rounded half-up. */
    fun lineTotal(qty: Double, unitPoisha: Long): Long = (qty * unitPoisha).roundToLong()
}
