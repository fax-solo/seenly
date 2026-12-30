package com.seenly.app.ui.you

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.seenly.app.R
import com.seenly.app.domain.statistics.MonthSummary
import com.seenly.app.ui.appLocale
import com.seenly.app.ui.components.categoryColor
import com.seenly.app.ui.components.categoryLabel
import com.seenly.app.ui.formatHours
import com.seenly.app.ui.formatHoursShort
import com.seenly.app.ui.formatMedium
import com.seenly.app.ui.formatMonthYear
import com.seenly.app.ui.formatNumber
import com.seenly.app.ui.theme.Coral
import com.seenly.app.ui.theme.OnCoral
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.TextStyle
import java.time.temporal.WeekFields
import kotlin.math.sqrt
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

private const val SMALLEST = 26f
private const val LARGEST = 44f

/** The headline: how much was watched in one month, and which month. */
@Composable
fun MonthHero(
    summary: MonthSummary,
    current: Boolean,
    onPrevious: (() -> Unit)?,
    onNext: (() -> Unit)?,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 20.dp, end = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(
            Modifier
                .weight(1f)
                .semantics(mergeDescendants = true) {},
        ) {
            Text(
                text = formatHoursShort(summary.minutes.toLong()),
                style = MaterialTheme.typography.displayLarge,
            )
            val month = summary.month.month.getDisplayName(TextStyle.FULL_STANDALONE, appLocale())
            Text(
                text = when {
                    current -> stringResource(R.string.you_hours_so_far, month)
                    summary.month.year == YearMonth.now().year -> stringResource(R.string.you_hours_in, month)
                    else -> stringResource(R.string.you_hours_in, summary.month.formatMonthYear())
                },
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        MonthArrow(Icons.AutoMirrored.Rounded.KeyboardArrowLeft, R.string.you_previous_month, onPrevious)
        MonthArrow(Icons.AutoMirrored.Rounded.KeyboardArrowRight, R.string.you_next_month, onNext)
    }
}

@Composable
private fun MonthArrow(icon: ImageVector, description: Int, onClick: (() -> Unit)?) {
    IconButton(onClick = { onClick?.invoke() }, enabled = onClick != null, modifier = Modifier.size(48.dp)) {
        Icon(icon, contentDescription = stringResource(description))
    }
}

/** The month as circles: the longer that day's viewing, the bigger the circle. */
@Composable
fun MonthCircles(summary: MonthSummary, today: LocalDate) {
    val locale = appLocale()
    val firstDay = WeekFields.of(locale).firstDayOfWeek
    val weekdays = (0..6L).map { firstDay.plus(it) }
    val lead = (summary.month.atDay(1).dayOfWeek.value - firstDay.value + 7) % 7
    val cells = List(lead) { null } + (1..summary.month.lengthOfMonth()).map { summary.month.atDay(it) }
    val longest = summary.days.values.maxOrNull() ?: 0

    Column(
        modifier = Modifier.padding(horizontal = 20.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        Row(Modifier.clearAndSetSemantics {}) {
            weekdays.forEach { day ->
                Text(
                    text = day.getDisplayName(TextStyle.NARROW, locale),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.weight(1f),
                )
            }
        }
        cells.chunked(7).forEach { week ->
            Row {
                week.forEach { date ->
                    DayCircle(date, date?.let { summary.days[it] }, longest, today, Modifier.weight(1f))
                }
                repeat(7 - week.size) { Spacer(Modifier.weight(1f)) }
            }
        }
        Text(
            text = stringResource(if (summary.days.isEmpty()) R.string.you_month_empty else R.string.you_month_key),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 6.dp),
        )
    }
}

@Composable
private fun DayCircle(date: LocalDate?, minutes: Int?, longest: Int, today: LocalDate, modifier: Modifier) {
    val scheme = MaterialTheme.colorScheme
    val spoken = date?.let {
        val time = when {
            minutes == null -> stringResource(R.string.you_day_nothing)
            minutes == 0 -> stringResource(R.string.you_day_unknown)
            else -> stringResource(R.string.you_hours_value, formatHours(minutes))
        }
        "${it.formatMedium()}, $time"
    }
    Box(
        modifier = modifier
            .height(48.dp)
            .clearAndSetSemantics { if (spoken != null) contentDescription = spoken },
        contentAlignment = Alignment.Center,
    ) {
        if (date == null) return@Box
        if (minutes != null) {
            // Area, not width, carries the time; that is how circles are read.
            val share = if (longest > 0) sqrt(minutes.toFloat() / longest) else 0f
            Box(Modifier.size((SMALLEST + (LARGEST - SMALLEST) * share).dp).background(Coral, CircleShape))
        } else if (date == today) {
            Box(Modifier.size(SMALLEST.dp + 8.dp).border(2.dp, scheme.onSurfaceVariant, CircleShape))
        }
        Text(
            text = formatNumber(date.dayOfMonth),
            style = MaterialTheme.typography.labelMedium,
            // The circle has a fixed size, so its number has one too.
            fontSize = with(LocalDensity.current) { 13.dp.toSp() },
            fontWeight = if (date == today) FontWeight.Bold else null,
            color = if (minutes != null) OnCoral else scheme.onSurfaceVariant,
        )
    }
}

/** Where the month's hours went, by kind of title. */
@Composable
fun MonthSplit(summary: MonthSummary) {
    val parts = summary.categories
    if (parts.isEmpty()) return
    Column(Modifier.padding(horizontal = 20.dp)) {
        val top = categoryLabel(parts.first().category)
        Text(
            text = if (parts.size > 1) stringResource(R.string.you_mostly, top) else top,
            style = MaterialTheme.typography.titleLarge,
            modifier = Modifier
                .padding(bottom = 10.dp)
                .semantics { heading() },
        )
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(22.dp)
                .clip(CircleShape)
                .clearAndSetSemantics {},
            horizontalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            parts.forEach { part ->
                Box(
                    Modifier
                        .weight(part.minutes.toFloat())
                        .fillMaxHeight()
                        .background(categoryColor(part.category)),
                )
            }
        }
        FlowRow(
            modifier = Modifier.padding(top = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(20.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            parts.forEach { part ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(12.dp).background(categoryColor(part.category), CircleShape))
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = categoryLabel(part.category),
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = stringResource(R.string.you_hours_value, formatHours(part.minutes)),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}
