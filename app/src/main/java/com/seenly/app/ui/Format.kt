package com.seenly.app.ui

import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalConfiguration
import java.text.NumberFormat
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.time.format.DecimalStyle
import java.time.format.FormatStyle
import java.time.format.TextStyle
import java.util.Locale

/**
 * Formatting follows the app's *configuration* locale, not the process-wide
 * default. AppCompat per-app locales change resources without necessarily
 * changing `Locale.getDefault()`, which would otherwise leave dates and numbers
 * in the system language after an in-app language switch.
 */
@Composable
fun appLocale(): Locale = LocalConfiguration.current.locales[0]

@Composable
fun LocalDate.formatMedium(): String =
    format(dateFormat(FormatStyle.MEDIUM, appLocale()))

@Composable
fun LocalDate.formatShort(): String =
    format(dateFormat(FormatStyle.SHORT, appLocale()))

// Digits follow the language too, as they do in every other number on screen.
private fun dateFormat(style: FormatStyle, locale: Locale): DateTimeFormatter =
    DateTimeFormatter.ofLocalizedDate(style).withLocale(locale).withDecimalStyle(DecimalStyle.of(locale))

/** A year in the app's digits, without a thousands separator. */
@Composable
fun formatYear(year: Int): String = String.format(appLocale(), "%d", year)

@Composable
fun YearMonth.formatMonthYear(): String {
    val monthName = month.getDisplayName(TextStyle.FULL, appLocale())
    return "$monthName ${formatYear(year)}"
}

@Composable
fun formatRating(value: Double?): String? {
    if (value == null) return null
    return if (value % 1.0 == 0.0) {
        value.toInt().toString()
    } else {
        String.format(appLocale(), "%.1f", value)
    }
}

@Composable
fun formatHours(minutes: Long): String =
    String.format(appLocale(), "%.1f", minutes / 60.0)

@Composable
fun formatHours(minutes: Int): String = formatHours(minutes.toLong())

/** Whole hours once there are ten of them; a decimal before that. */
@Composable
fun formatHoursShort(minutes: Long): String =
    if (minutes >= 600 || minutes == 0L) formatNumber((minutes + 30) / 60) else formatHours(minutes)

@Composable
fun formatNumber(value: Int): String =
    NumberFormat.getIntegerInstance(appLocale()).format(value)

@Composable
fun formatNumber(value: Long): String =
    NumberFormat.getIntegerInstance(appLocale()).format(value)

@Composable
fun LocalDate.weekdayNameShort(): String =
    dayOfWeek.getDisplayName(TextStyle.SHORT, appLocale())
