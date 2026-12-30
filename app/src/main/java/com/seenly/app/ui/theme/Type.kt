package com.seenly.app.ui.theme

import androidx.compose.material3.Typography
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import com.seenly.app.R

@OptIn(ExperimentalTextApi::class)
private fun readex(weight: FontWeight) = Font(
    resId = R.font.readex_pro,
    weight = weight,
    variationSettings = FontVariation.Settings(FontVariation.weight(weight.weight)),
)

/** One family for Arabic and Latin, bundled so it works offline. SIL Open Font License 1.1. */
val ReadexPro = FontFamily(
    readex(FontWeight.Normal),
    readex(FontWeight.Medium),
    readex(FontWeight.SemiBold),
    readex(FontWeight.Bold),
)

// No letter spacing anywhere: it breaks the joins between Arabic letters.
private fun style(weight: FontWeight, size: Int, line: Int) = TextStyle(
    fontFamily = ReadexPro,
    fontWeight = weight,
    fontSize = size.sp,
    lineHeight = line.sp,
)

val SeenlyTypography = Typography(
    displayLarge = style(FontWeight.SemiBold, 56, 64),
    displayMedium = style(FontWeight.SemiBold, 44, 52),
    displaySmall = style(FontWeight.SemiBold, 34, 42),
    headlineLarge = style(FontWeight.SemiBold, 32, 40),
    headlineMedium = style(FontWeight.SemiBold, 28, 36),
    headlineSmall = style(FontWeight.SemiBold, 22, 30),
    titleLarge = style(FontWeight.SemiBold, 20, 28),
    titleMedium = style(FontWeight.Medium, 16, 24),
    titleSmall = style(FontWeight.Medium, 14, 20),
    bodyLarge = style(FontWeight.Normal, 16, 25),
    bodyMedium = style(FontWeight.Normal, 14, 22),
    bodySmall = style(FontWeight.Normal, 13, 19),
    labelLarge = style(FontWeight.Medium, 15, 21),
    labelMedium = style(FontWeight.Medium, 13, 18),
    labelSmall = style(FontWeight.Normal, 12, 17),
)
