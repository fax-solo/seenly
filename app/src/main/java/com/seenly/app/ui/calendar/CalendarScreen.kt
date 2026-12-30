package com.seenly.app.ui.calendar

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.seenly.app.AppContainer
import com.seenly.app.R
import com.seenly.app.data.local.relation.ActivityRow
import com.seenly.app.domain.model.ActivityItem
import com.seenly.app.domain.model.CalendarData
import com.seenly.app.domain.model.LibraryEntry
import com.seenly.app.domain.model.UpcomingEpisode
import com.seenly.app.ui.appErrorText
import com.seenly.app.ui.appLocale
import com.seenly.app.ui.components.ErrorBanner
import com.seenly.app.ui.components.PageHeader
import com.seenly.app.ui.components.PosterImage
import com.seenly.app.ui.components.SectionHeader
import com.seenly.app.ui.components.eventTypeLabel
import com.seenly.app.ui.components.mediaTypeLabel
import com.seenly.app.ui.components.placeLabel
import com.seenly.app.ui.formatMedium
import com.seenly.app.ui.formatMonthYear
import com.seenly.app.ui.formatNumber
import com.seenly.app.ui.seenlyViewModel
import com.seenly.app.ui.theme.Coral
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.TextStyle
import java.time.temporal.WeekFields
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.take

@Composable
fun CalendarScreen(
    container: AppContainer,
    onBack: () -> Unit,
    onOpenMedia: (Long) -> Unit,
    viewModel: CalendarViewModel = seenlyViewModel { CalendarViewModel(container) },
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val errorText = appErrorText(state.error)

    if (state.loading) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            CircularProgressIndicator()
        }
        return
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(bottom = 24.dp),
    ) {
        item {
            PageHeader(title = stringResource(R.string.calendar_title), onBack = onBack) {
                TextButton(onClick = viewModel::goToToday) {
                    Text(stringResource(R.string.calendar_today), style = MaterialTheme.typography.labelLarge)
                }
            }
        }
        if (errorText != null) {
            item {
                ErrorBanner(message = errorText)
            }
        }
        item {
            MonthGrid(
                month = state.month,
                selected = state.selectedDate,
                today = state.today,
                data = state.data,
                onPrevious = viewModel::previousMonth,
                onNext = viewModel::nextMonth,
                onSelect = viewModel::selectDate,
            )
        }
        item {
            Text(
                text = state.selectedDate.formatMedium(),
                style = MaterialTheme.typography.titleLarge,
                modifier = Modifier.padding(start = 20.dp, end = 20.dp, top = 20.dp, bottom = 4.dp),
            )
        }
        val activities = state.data.activityByDate[state.selectedDate].orEmpty()
        val upcoming = state.data.upcomingEpisodesByDate[state.selectedDate].orEmpty()
        val releases = state.data.upcomingReleasesByDate[state.selectedDate].orEmpty()
        if (activities.isEmpty() && upcoming.isEmpty() && releases.isEmpty()) {
            item {
                Text(
                    text = stringResource(R.string.calendar_nothing),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 12.dp),
                )
            }
        }
        if (activities.isNotEmpty()) {
            item { SectionHeader(title = stringResource(R.string.calendar_activity)) }
            items(activities.size) { index ->
                val activity = activities[index]
                ActivityRow(activity = activity, onClick = { onOpenMedia(activity.mediaId) })
            }
        }
        if (upcoming.isNotEmpty()) {
            item { SectionHeader(title = stringResource(R.string.calendar_upcoming)) }
            items(upcoming.size) { index ->
                val episode = upcoming[index]
                UpcomingRow(episode = episode, onClick = { onOpenMedia(episode.mediaId) })
            }
        }
        if (releases.isNotEmpty()) {
            item { SectionHeader(title = stringResource(R.string.calendar_releases)) }
            items(releases.size) { index ->
                val entry = releases[index]
                ReleaseRow(entry = entry, onClick = { onOpenMedia(entry.media.id) })
            }
        }

        val future = state.data.upcomingEpisodesByDate
            .filterKeys { it.isAfter(state.today) }
            .toSortedMap()
            .entries
            .take(8)
        if (future.isNotEmpty()) {
            item {
                SectionHeader(
                    title = stringResource(R.string.calendar_next_days),
                    modifier = Modifier.padding(top = 8.dp),
                )
            }
            future.forEach { (date, episodes) ->
                item(key = "future_$date") {
                    Text(
                        text = date.formatMedium(),
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(start = 20.dp, top = 8.dp, bottom = 2.dp),
                    )
                }
                items(episodes.size, key = { index -> "future_${date}_${episodes[index].episodeId}" }) { index ->
                    val episode = episodes[index]
                    UpcomingRow(episode = episode, onClick = { onOpenMedia(episode.mediaId) })
                }
            }
        }
    }
}

@Composable
private fun MonthGrid(
    month: YearMonth,
    selected: LocalDate,
    today: LocalDate,
    data: CalendarData,
    onPrevious: () -> Unit,
    onNext: () -> Unit,
    onSelect: (LocalDate) -> Unit,
) {
    val locale = appLocale()
    val firstDay = WeekFields.of(locale).firstDayOfWeek
    val lead = (month.atDay(1).dayOfWeek.value - firstDay.value + 7) % 7
    val cells = List(lead) { null } + (1..month.lengthOfMonth()).map { month.atDay(it) }
    Column(Modifier.padding(horizontal = 12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onPrevious) {
                Icon(
                    Icons.AutoMirrored.Rounded.KeyboardArrowLeft,
                    contentDescription = stringResource(R.string.previous_month),
                )
            }
            Text(
                text = month.formatMonthYear(),
                style = MaterialTheme.typography.titleMedium,
                textAlign = TextAlign.Center,
                modifier = Modifier.weight(1f),
            )
            IconButton(onClick = onNext) {
                Icon(
                    Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                    contentDescription = stringResource(R.string.next_month),
                )
            }
        }
        Row(Modifier.clearAndSetSemantics {}) {
            repeat(7) { offset ->
                Text(
                    text = firstDay.plus(offset.toLong()).getDisplayName(TextStyle.NARROW, locale),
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
                    if (date == null) {
                        Spacer(Modifier.weight(1f))
                    } else {
                        DayCell(
                            date = date,
                            selected = date == selected,
                            today = date == today,
                            seen = data.activityByDate[date]?.size ?: 0,
                            coming = (data.upcomingEpisodesByDate[date]?.size ?: 0) +
                                (data.upcomingReleasesByDate[date]?.size ?: 0),
                            onClick = { onSelect(date) },
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
                repeat(7 - week.size) { Spacer(Modifier.weight(1f)) }
            }
        }
        Row(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(20.dp),
        ) {
            KeyEntry(stringResource(R.string.calendar_key_seen)) { SeenDot(Coral) }
            KeyEntry(stringResource(R.string.calendar_key_coming)) { ComingDot(MaterialTheme.colorScheme.tertiary) }
        }
    }
}

@Composable
private fun KeyEntry(label: String, dot: @Composable () -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        dot()
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

/** Filled for what was seen, a ring for what is still to come: told apart without colour. */
@Composable
private fun SeenDot(color: Color) = Box(Modifier.size(7.dp).background(color, CircleShape))

@Composable
private fun ComingDot(color: Color) = Box(Modifier.size(7.dp).border(1.5.dp, color, CircleShape))

@Composable
private fun DayCell(
    date: LocalDate,
    selected: Boolean,
    today: Boolean,
    seen: Int,
    coming: Int,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val scheme = MaterialTheme.colorScheme
    val shape = MaterialTheme.shapes.small
    val spoken = listOfNotNull(
        date.formatMedium(),
        stringResource(R.string.calendar_key_seen).takeIf { seen > 0 },
        stringResource(R.string.calendar_key_coming).takeIf { coming > 0 },
    ).joinToString()
    Column(
        modifier = modifier
            .heightIn(min = 48.dp)
            .padding(1.dp)
            .clip(shape)
            .background(if (selected) scheme.onBackground else Color.Transparent)
            .then(if (today && !selected) Modifier.border(2.dp, scheme.onSurfaceVariant, shape) else Modifier)
            .selectable(selected = selected, role = Role.Button, onClick = onClick)
            .clearAndSetSemantics { contentDescription = spoken }
            .padding(vertical = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(3.dp),
    ) {
        Text(
            text = formatNumber(date.dayOfMonth),
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = if (today) FontWeight.Bold else FontWeight.Normal,
            color = if (selected) scheme.background else scheme.onSurface,
        )
        Row(Modifier.height(7.dp), horizontalArrangement = Arrangement.spacedBy(3.dp)) {
            if (seen > 0) SeenDot(Coral)
            if (coming > 0) ComingDot(if (selected) scheme.background else scheme.tertiary)
        }
    }
}

@Composable
private fun ActivityRow(activity: ActivityItem, onClick: () -> Unit) = EventRow(
    title = activity.mediaTitle,
    note = listOf(
        placeLabel(activity.seasonNumber, activity.episodeNumber) ?: stringResource(R.string.movie_label),
        eventTypeLabel(activity.eventType),
    ).joinToString(" · "),
    posterUrl = activity.posterUrl,
    onClick = onClick,
)

@Composable
private fun UpcomingRow(episode: UpcomingEpisode, onClick: () -> Unit) = EventRow(
    title = episode.mediaTitle,
    note = placeLabel(episode.seasonNumber, episode.episodeNumber) ?: stringResource(R.string.next_episode),
    posterUrl = episode.posterUrl,
    onClick = onClick,
)

@Composable
private fun ReleaseRow(entry: LibraryEntry, onClick: () -> Unit) = EventRow(
    title = entry.media.title,
    note = mediaTypeLabel(entry.media.type),
    posterUrl = entry.media.posterUrl,
    onClick = onClick,
)

@Composable
private fun EventRow(title: String, note: String, posterUrl: String?, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 20.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        PosterImage(
            url = posterUrl,
            contentDescription = null,
            modifier = Modifier
                .size(width = 44.dp, height = 62.dp)
                .clip(MaterialTheme.shapes.small),
        )
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = note,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}
