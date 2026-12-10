package com.rikodev.business.book.android.core.common

import java.util.UUID

object Ids {
    fun uuid(): String = UUID.randomUUID().toString()
}

object Phones {
    private val BD_MOBILE = Regex("^01[3-9]\\d{8}$")

    /** Normalize "+880 1711-223344" / "০১৭১১২২৩৩৪৪" → "01711223344". Returns trimmed input if not BD. */
    fun normalize(raw: String): String {
        val digits = Digits.toLatin(raw).filter { it.isDigit() || it == '+' }
        val noPlus = digits.removePrefix("+")
        val local = when {
            noPlus.startsWith("880") && noPlus.length == 13 -> noPlus.drop(2)
            noPlus.startsWith("88") && noPlus.length == 13 -> noPlus.drop(2)
            else -> noPlus
        }
        return local
    }

    fun isValidBdMobile(phone: String): Boolean = BD_MOBILE.matches(phone)
}
