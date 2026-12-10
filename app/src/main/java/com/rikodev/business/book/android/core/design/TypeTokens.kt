package com.rikodev.business.book.android.core.design

import androidx.compose.material3.Typography
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import com.rikodev.business.book.android.R

/** Hind Siliguri covers Bangla + Latin body text. */
val HindSiliguri = FontFamily(
    Font(R.font.hind_siliguri_regular, FontWeight.Normal),
    Font(R.font.hind_siliguri_medium, FontWeight.Medium),
    Font(R.font.hind_siliguri_semibold, FontWeight.SemiBold),
    Font(R.font.hind_siliguri_bold, FontWeight.Bold),
)

/** Inter carries the `tnum` feature, so it is used for every number (spec §4.2). */
val InterNumeric = FontFamily(
    Font(R.font.inter_regular, FontWeight.Normal),
    Font(R.font.inter_medium, FontWeight.Medium),
    Font(R.font.inter_semibold, FontWeight.SemiBold),
    Font(R.font.inter_bold, FontWeight.Bold),
)

private const val TNUM = "tnum"

private fun text(size: Int, weight: FontWeight, line: Int) = TextStyle(
    fontFamily = HindSiliguri,
    fontWeight = weight,
    fontSize = size.sp,
    lineHeight = line.sp,
    color = HisabColors.TextPrimary,
)

/** Number styles: currency, stock counts, phones, KPIs. Always tabular. */
object NumericStyles {
    private fun num(size: Int, weight: FontWeight) = TextStyle(
        fontFamily = InterNumeric,
        fontWeight = weight,
        fontSize = size.sp,
        fontFeatureSettings = TNUM,
        color = HisabColors.TextPrimary,
    )

    val KpiLarge = num(28, FontWeight.Bold)
    val Large = num(20, FontWeight.SemiBold)
    val Medium = num(16, FontWeight.SemiBold)
    val Body = num(14, FontWeight.Medium)
    val Small = num(12, FontWeight.Medium)
}

val HisabTypography = Typography(
    headlineLarge = text(28, FontWeight.Bold, 36),
    headlineMedium = text(24, FontWeight.Bold, 32),
    headlineSmall = text(20, FontWeight.SemiBold, 28),
    titleLarge = text(20, FontWeight.SemiBold, 28),
    titleMedium = text(16, FontWeight.SemiBold, 24),
    titleSmall = text(14, FontWeight.SemiBold, 20),
    bodyLarge = text(16, FontWeight.Normal, 24),
    bodyMedium = text(14, FontWeight.Normal, 20),
    bodySmall = text(12, FontWeight.Normal, 16).copy(color = HisabColors.TextSecondary),
    labelLarge = text(14, FontWeight.SemiBold, 20),
    labelMedium = text(12, FontWeight.Medium, 16),
    labelSmall = text(11, FontWeight.Medium, 16),
)
