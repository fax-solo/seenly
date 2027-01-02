package com.seenly.app.ui.now

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.BiasAlignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.seenly.app.R
import com.seenly.app.domain.model.ContinueWatchingItem
import com.seenly.app.ui.components.CheckMark
import com.seenly.app.ui.components.PosterImage
import com.seenly.app.ui.components.rememberSeenTap
import com.seenly.app.ui.formatNumber
import com.seenly.app.ui.tapes.filled
import com.seenly.app.ui.tapes.tapeColors
import com.seenly.app.ui.theme.Ink
import com.seenly.app.ui.theme.snug
import com.seenly.app.ui.weekdayNameShort

/** A show as a tape: the strong part of the season has been watched. The black button marks the next episode. */
@Composable
internal fun ReadyTape(
    item: ContinueWatchingItem,
    open: Boolean,
    onTap: () -> Unit,
    onSeen: () -> Unit,
    modifier: Modifier = Modifier,
    /** Its poster in front, for a list of search results. */
    poster: Boolean = false,
    onDrop: (() -> Unit)? = null,
) {
    val media = item.entry.media
    val colors = tapeColors(media.title)
    val part by animateFloatAsState(if (item.seasonTotal > 0) item.seasonWatched / item.seasonTotal.toFloat() else 0f, label = "watched")
    val typography = MaterialTheme.typography
    Column(modifier.fillMaxWidth().clip(MaterialTheme.shapes.medium).background(colors.pale)) {
        val picture = listOf(item.nextEpisode?.stillUrl, media.backdropUrl, media.posterUrl).filterNot { it.isNullOrBlank() }
        AnimatedVisibility(open && picture.isNotEmpty(), enter = expandVertically(), exit = shrinkVertically()) {
            PosterImage(
                url = picture.firstOrNull(),
                otherwise = picture.drop(1),
                contentDescription = null,
                large = true,
                // Posters keep their subject in the upper part.
                alignment = BiasAlignment(0f, -0.3f),
                modifier = Modifier.fillMaxWidth().height(196.dp).clickable(onClickLabel = stringResource(R.string.open_details), onClick = onTap),
            )
        }
        Row(
            modifier = Modifier.fillMaxWidth().filled({ part }, colors.strong).heightIn(min = if (open) 80.dp else 60.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (poster) PosterImage(url = media.posterUrl, contentDescription = null, modifier = Modifier.width(60.dp).height(84.dp))
            Column(
                modifier = Modifier
                    .weight(1f)
                    .clickable(onClickLabel = stringResource(if (open || poster) R.string.open_details else R.string.now_show_picture), onClick = onTap)
                    .heightIn(min = 60.dp)
                    .padding(start = 14.dp, end = 4.dp, top = 6.dp, bottom = 6.dp),
                verticalArrangement = Arrangement.Center,
            ) {
                val style = if (open) typography.headlineMedium else if (poster) typography.titleMedium else typography.titleLarge
                Text(
                    text = media.title,
                    style = style,
                    modifier = Modifier.snug(style),
                    color = Ink,
                    maxLines = if (open) 3 else if (poster) 2 else 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(text = whatIsLeft(item), style = typography.bodySmall, fontWeight = FontWeight.Medium, color = Ink)
            }
            NextButton(item, colors.strong, open, onSeen)
        }
        AnimatedVisibility(open && onDrop != null, enter = expandVertically(), exit = shrinkVertically()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(colors.strong.copy(alpha = 0.25f))
                    .padding(horizontal = 8.dp),
                horizontalArrangement = Arrangement.End,
            ) {
                TextButton(onClick = { onDrop?.invoke() }) {
                    Text(stringResource(R.string.now_drop), color = Ink, fontWeight = FontWeight.SemiBold)
                }
            }
        }
    }
}

@Composable
private fun whatIsLeft(item: ContinueWatchingItem): String {
    if (item.nextEpisode == null) return stringResource(R.string.movie_label)
    val left = pluralStringResource(R.plurals.now_left, item.left, item.left)
    val season = item.seasonNumber?.takeIf { it > 0 } ?: return left
    return stringResource(R.string.now_season_and_left, season, left)
}

@Composable
private fun NextButton(item: ContinueWatchingItem, ink: Color, large: Boolean, onSeen: () -> Unit) {
    val title = item.entry.media.title
    val number = item.nextEpisode?.number
    val spoken = when {
        number != null -> stringResource(R.string.now_mark_episode, number, title)
        else -> "${stringResource(R.string.mark_seen)}: $title"
    }
    val seen = rememberSeenTap(onSeen)
    Row(
        modifier = Modifier
            .padding(8.dp)
            .clip(MaterialTheme.shapes.small)
            .background(Ink)
            .clickable(onClick = seen.tap)
            .clearAndSetSemantics {
                contentDescription = spoken
                role = Role.Button
                onClick { seen.tap(); true }
            }
            .widthIn(min = if (large) 92.dp else 84.dp)
            .heightIn(min = if (large) 56.dp else 48.dp)
            .padding(horizontal = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        CheckMark(color = ink)
        val label = when {
            item.nextEpisode == null -> stringResource(R.string.calendar_key_seen)
            number != null -> stringResource(R.string.now_episode_short, number)
            else -> null
        }
        if (label != null) Text(label, style = MaterialTheme.typography.titleLarge, color = ink, maxLines = 1)
    }
}

/** Something to look forward to: a title that only shows an edge of its tape. */
@Composable
internal fun QuietTape(title: String, note: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val scheme = MaterialTheme.colorScheme
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(MaterialTheme.shapes.medium)
            .background(scheme.surfaceContainer)
            .clickable(onClick = onClick)
            .height(IntrinsicSize.Min)
            .heightIn(min = 52.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.width(14.dp).fillMaxHeight().background(tapeColors(title).strong))
        Text(
            text = title,
            style = MaterialTheme.typography.titleMedium,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f).padding(horizontal = 12.dp, vertical = 8.dp),
        )
        Text(note, style = MaterialTheme.typography.bodyMedium, color = scheme.onSurfaceVariant, modifier = Modifier.padding(end = 14.dp))
    }
}

/** A day of the week view: the date in front, its shows beside it. */
@Composable
internal fun DayRow(day: WeekDay, isToday: Boolean, onOpenMedia: (Long) -> Unit, modifier: Modifier = Modifier) {
    val scheme = MaterialTheme.colorScheme
    val typography = MaterialTheme.typography
    Row(modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        val ink = if (isToday) scheme.background else scheme.onBackground
        Column(
            modifier = Modifier
                .widthIn(min = 58.dp)
                .clip(MaterialTheme.shapes.medium)
                .background(if (isToday) scheme.onBackground else scheme.surfaceContainer)
                .heightIn(min = 64.dp)
                .padding(horizontal = 4.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            // Arabic has no short day names; dropping the article keeps them narrow.
            Text(day.date.weekdayNameShort().removePrefix("ال"), style = typography.labelMedium, color = ink, maxLines = 1)
            Text(formatNumber(day.date.dayOfMonth), style = typography.headlineMedium, color = ink, modifier = Modifier.snug(typography.headlineMedium))
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            if (day.entries.isEmpty()) {
                Box(Modifier.heightIn(min = 64.dp).padding(horizontal = 10.dp), contentAlignment = Alignment.CenterStart) {
                    Text(stringResource(R.string.now_nothing_today), style = typography.bodyMedium, color = scheme.onSurfaceVariant)
                }
            }
            day.entries.forEach { WeekTape(it, onClick = { onOpenMedia(it.mediaId) }) }
        }
    }
}

@Composable
private fun WeekTape(entry: WeekEntry, onClick: () -> Unit) {
    val colors = tapeColors(entry.title)
    val typography = MaterialTheme.typography
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(MaterialTheme.shapes.medium)
            .background(if (entry.state == WeekState.SEEN) colors.pale else colors.strong)
            .clickable(onClick = onClick)
            .heightIn(min = 64.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        PosterImage(url = entry.picture, contentDescription = null, alignment = BiasAlignment(0f, -0.5f), modifier = Modifier.size(64.dp))
        Column(Modifier.weight(1f).padding(horizontal = 10.dp, vertical = 4.dp)) {
            Text(entry.title, style = typography.titleMedium, color = Ink, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.snug(typography.titleMedium))
            val what = when {
                entry.episode == null -> stringResource(R.string.movie_label)
                entry.count > 1 -> pluralStringResource(R.plurals.episodes_count, entry.count, entry.count)
                entry.season != null && entry.season > 0 -> stringResource(R.string.now_place_short, entry.season, entry.episode)
                else -> stringResource(R.string.now_episode_short, entry.episode)
            }
            Text(what, style = typography.bodySmall, fontWeight = FontWeight.Medium, color = Ink)
        }
        val note = when (entry.state) {
            WeekState.SEEN -> R.string.calendar_key_seen
            WeekState.OUT -> R.string.now_out
            WeekState.COMING -> null
        }
        if (note != null) Text(stringResource(note), style = typography.labelMedium, color = Ink, modifier = Modifier.padding(end = 12.dp))
        else Spacer(Modifier.width(4.dp))
    }
}
