package com.seenly.app.ui.you

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.seenly.app.R
import com.seenly.app.domain.statistics.DayTitle
import com.seenly.app.ui.formatHours
import com.seenly.app.ui.formatNumber
import com.seenly.app.ui.formatShort
import com.seenly.app.ui.tapes.tapeColors
import com.seenly.app.ui.theme.Ink
import com.seenly.app.ui.theme.snug
import com.seenly.app.ui.weekdayNameShort
import java.time.LocalDate

private const val SHOWN_A_DAY = 4

/** A lone tape shorter than this part of the width has its name beside it. */
private const val NAME_BESIDE = 0.5f

/** One day: what was watched, longest first, and how much of the week's busiest day it takes. */
internal data class DiaryDay(val date: LocalDate, val titles: List<DayTitle>, val length: Float) {
    val minutes: Int get() = titles.sumOf { it.minutes }
}

/** The seven days up to [last], the oldest first. */
internal fun diaryWeek(watched: Map<LocalDate, List<DayTitle>>, last: LocalDate): List<DiaryDay> {
    val days = (6 downTo 0).map { last.minusDays(it.toLong()) }
    val longest = days.maxOf { date -> watched[date].orEmpty().sumOf { it.minutes } }.coerceAtLeast(1)
    return days.map { date ->
        val titles = watched[date].orEmpty().sortedByDescending { it.minutes }
        // Several tapes on one day stay wide enough to be touched.
        val least = 0.24f * titles.size.coerceAtMost(SHOWN_A_DAY)
        val length = if (titles.isEmpty()) 0f else (titles.sumOf { it.minutes } / longest.toFloat()).coerceIn(if (titles.size == 1) 0.04f else least.coerceAtMost(1f), 1f)
        DiaryDay(date, titles, length)
    }
}

@Composable
internal fun WeekTitle(days: List<DiaryDay>, current: Boolean, onEarlier: (() -> Unit)?, onLater: (() -> Unit)?) {
    Row(Modifier.fillMaxWidth().padding(top = 20.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        val style = MaterialTheme.typography.headlineSmall
        Text(
            text = if (current) stringResource(R.string.diary_last_days) else "${days.first().date.formatShort()} – ${days.last().date.formatShort()}",
            style = style,
            modifier = Modifier.weight(1f).snug(style).semantics { heading() },
        )
        Arrow(Icons.AutoMirrored.Rounded.KeyboardArrowLeft, R.string.diary_earlier, onEarlier)
        Arrow(Icons.AutoMirrored.Rounded.KeyboardArrowRight, R.string.diary_later, onLater)
    }
}

@Composable
internal fun Arrow(icon: ImageVector, description: Int, onClick: (() -> Unit)?) {
    IconButton(onClick = { onClick?.invoke() }, enabled = onClick != null, modifier = Modifier.size(48.dp)) {
        Icon(icon, contentDescription = stringResource(description))
    }
}

/** A day with its titles as tapes, cut to the time they took. */
@Composable
internal fun DayTapes(day: DiaryDay, onOpen: (Long) -> Unit, modifier: Modifier = Modifier) {
    val scheme = MaterialTheme.colorScheme
    val typography = MaterialTheme.typography
    Row(modifier.fillMaxWidth().heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
        // Arabic has no short day names; dropping the article keeps them narrow.
        Text(day.date.weekdayNameShort().removePrefix("ال"), style = typography.bodyMedium, color = scheme.onSurfaceVariant, maxLines = 1, modifier = Modifier.widthIn(min = 46.dp).padding(end = 6.dp))
        Box(Modifier.weight(1f)) {
            val only = day.titles.singleOrNull()
            if (only != null && day.length < NAME_BESIDE) {
                CutTape(only, Modifier.fillMaxWidth(), length = day.length) { onOpen(only.mediaId) }
            } else if (day.titles.isNotEmpty()) Row(Modifier.fillMaxWidth(day.length), horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                val shown = day.titles.take(SHOWN_A_DAY)
                val least = day.minutes.coerceAtLeast(1) * 0.2f
                shown.forEach { title -> CutTape(title, Modifier.weight(title.minutes.toFloat().coerceAtLeast(least))) { onOpen(title.mediaId) } }
                val more = day.titles.size - shown.size
                if (more > 0) Text("+${formatNumber(more)}", style = typography.labelMedium, color = scheme.onSurfaceVariant, modifier = Modifier.align(Alignment.CenterVertically).padding(horizontal = 4.dp))
            }
        }
        if (day.titles.isNotEmpty()) {
            Text(
                text = if (day.minutes > 0) stringResource(R.string.you_hours_value, formatHours(day.minutes)) else "?",
                style = typography.bodyMedium,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.padding(start = 8.dp),
            )
        }
    }
}

/** Below 1, [length] is how much of the width the tape takes; its name then stands beside it. */
@Composable
private fun CutTape(title: DayTitle, modifier: Modifier, length: Float = 1f, onOpen: () -> Unit) {
    val time = if (title.minutes > 0) stringResource(R.string.you_hours_value, formatHours(title.minutes)) else stringResource(R.string.you_day_unknown)
    val times = if (title.episodes > 0) pluralStringResource(R.plurals.episodes_count, title.episodes, title.episodes) else stringResource(R.string.movie_label)
    val beside = length < 1f
    val name = @Composable { color: Color ->
        Text(title.title, style = MaterialTheme.typography.titleSmall, color = color, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(horizontal = 8.dp))
    }
    Row(
        modifier = modifier
            .clip(MaterialTheme.shapes.extraSmall)
            .clickable(onClick = onOpen)
            .clearAndSetSemantics {
                contentDescription = "${title.title}, $times, $time"
                role = Role.Button
                onClick { onOpen(); true }
            },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier.fillMaxWidth(length).background(tapeColors(title.title).strong, MaterialTheme.shapes.extraSmall).heightIn(min = 44.dp),
            contentAlignment = Alignment.CenterStart,
        ) { if (!beside) name(Ink) }
        if (beside) name(MaterialTheme.colorScheme.onSurface)
    }
}

internal class DiaryPage(val name: String, val fact: String, val open: () -> Unit)

/** The way to a page of the Diary, with one fact from it. */
@Composable
internal fun PageBox(page: DiaryPage, modifier: Modifier) = Surface(
    onClick = page.open,
    modifier = modifier,
    color = MaterialTheme.colorScheme.surfaceContainer,
    shape = MaterialTheme.shapes.medium,
) {
    Column(Modifier.heightIn(min = 76.dp).padding(horizontal = 14.dp, vertical = 12.dp), verticalArrangement = Arrangement.Center) {
        Text(page.name, style = MaterialTheme.typography.titleMedium, modifier = Modifier.snug(MaterialTheme.typography.titleMedium))
        Text(page.fact, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
