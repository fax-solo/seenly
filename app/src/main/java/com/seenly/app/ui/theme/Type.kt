package com.seenly.app.ui.theme

import androidx.compose.material3.Typography
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.layout
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import com.seenly.app.R
import kotlin.math.roundToInt

// Both have Arabic and Latin letters and are bundled, so they work offline. SIL Open Font License 1.1.

@OptIn(ExperimentalTextApi::class)
private fun changa(weight: FontWeight) = Font(
    resId = R.font.changa,
    weight = weight,
    variationSettings = FontVariation.Settings(FontVariation.weight(weight.weight)),
)

/** Titles, numbers and buttons. */
val Changa = FontFamily(changa(FontWeight.SemiBold), changa(FontWeight.Bold))

/** Everything that is read. */
val Plex = FontFamily(
    Font(R.font.plex_arabic_regular, FontWeight.Normal),
    Font(R.font.plex_arabic_medium, FontWeight.Medium),
    Font(R.font.plex_arabic_semibold, FontWeight.SemiBold),
)

/** The height of a line of Changa for each unit of its size, with room for tall Arabic marks. */
private const val CHANGA_HEIGHT = 1.840f

/**
 * Takes the room above and below a text in Changa back to its line height, so that a second line of
 * text can stand close to it. Compose always keeps the full height for the first and the last line.
 */
fun Modifier.snug(style: TextStyle): Modifier = layout { measurable, constraints ->
    val text = measurable.measure(constraints.copy(minHeight = 0))
    val extra = (style.fontSize.toPx() * CHANGA_HEIGHT - style.lineHeight.toPx()).roundToInt().coerceIn(0, text.height / 2)
    layout(text.width, text.height - extra) { text.place(0, -extra / 2) }
}

// No letter spacing anywhere: it breaks the joins between Arabic letters.
private fun style(family: FontFamily, weight: FontWeight, size: Int, line: Int) = TextStyle(
    fontFamily = family,
    fontWeight = weight,
    fontSize = size.sp,
    lineHeight = line.sp,
)

val SeenlyTypography = Typography(
    displayLarge = style(Changa, FontWeight.Bold, 56, 62),
    displayMedium = style(Changa, FontWeight.Bold, 44, 50),
    displaySmall = style(Changa, FontWeight.Bold, 34, 40),
    headlineLarge = style(Changa, FontWeight.Bold, 32, 38),
    headlineMedium = style(Changa, FontWeight.Bold, 29, 34),
    headlineSmall = style(Changa, FontWeight.Bold, 25, 31),
    titleLarge = style(Changa, FontWeight.Bold, 22, 28),
    titleMedium = style(Changa, FontWeight.SemiBold, 19, 25),
    titleSmall = style(Changa, FontWeight.SemiBold, 17, 22),
    bodyLarge = style(Plex, FontWeight.Normal, 16, 24),
    bodyMedium = style(Plex, FontWeight.Normal, 15, 22),
    bodySmall = style(Plex, FontWeight.Normal, 14, 20),
    labelLarge = style(Changa, FontWeight.Bold, 17, 22),
    labelMedium = style(Plex, FontWeight.SemiBold, 14, 19),
    labelSmall = style(Plex, FontWeight.Medium, 13, 17),
)
