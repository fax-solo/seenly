package com.seenly.app.ui.details

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.PlaylistAdd
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Replay
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.seenly.app.R
import com.seenly.app.domain.model.Episode
import com.seenly.app.domain.model.Media
import com.seenly.app.domain.model.ProgressSummary
import com.seenly.app.domain.model.Season
import com.seenly.app.domain.model.nextToWatch
import com.seenly.app.ui.components.ArtworkBackdrop
import com.seenly.app.ui.components.ArtworkIconButton
import com.seenly.app.ui.components.QuietButton
import com.seenly.app.ui.components.SeenButton
import com.seenly.app.ui.components.SeenMark
import com.seenly.app.ui.components.mediaTypeLabel
import com.seenly.app.ui.formatMedium
import com.seenly.app.ui.formatYear
import com.seenly.app.ui.theme.ArtworkShade
import com.seenly.app.ui.theme.Coral
import com.seenly.app.ui.theme.OnArtwork
import com.seenly.app.ui.theme.OnArtworkQuiet
import com.seenly.app.ui.theme.OnCoral
import java.time.LocalDate

@Composable
internal fun TitleHeader(media: Media) {
    Box(
        Modifier
            .fillMaxWidth()
            .padding(bottom = 18.dp),
    ) {
        ArtworkBackdrop(media.posterUrl ?: media.backdropUrl)
        Column(
            Modifier
                .fillMaxWidth()
                .statusBarsPadding()
                .padding(start = 20.dp, end = 20.dp, top = 210.dp, bottom = 14.dp),
        ) {
            Text(
                text = media.title,
                style = MaterialTheme.typography.displaySmall,
                color = OnArtwork,
                maxLines = 4,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.semantics { heading() },
            )
            media.originalTitle?.takeIf { it != media.title }?.let { original ->
                Text(
                    text = original,
                    style = MaterialTheme.typography.bodyMedium,
                    color = OnArtworkQuiet,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            val facts = buildList {
                add(mediaTypeLabel(media.type))
                media.releaseDate?.let { add(formatYear(it.year)) }
                media.totalSeasons?.takeIf { it > 1 }?.let { add(stringResource(R.string.seasons_count, it)) }
                media.runtimeMinutes?.let { add(stringResource(R.string.minutes_short, it)) }
            }
            Text(
                text = facts.joinToString(" · "),
                style = MaterialTheme.typography.bodyMedium,
                color = OnArtworkQuiet,
                modifier = Modifier.padding(top = 4.dp),
            )
        }
    }
}

/** Buttons over the artwork; once that has scrolled away, a plain bar with the title. */
@Composable
internal fun TitleBar(
    title: String?,
    favorite: Boolean,
    onBack: () -> Unit,
    onToggleFavorite: () -> Unit,
    onAddToList: () -> Unit,
    menu: @Composable (close: () -> Unit) -> Unit,
) {
    var open by remember { mutableStateOf(false) }
    val overArtwork = title == null
    val ink = if (overArtwork) OnArtwork else MaterialTheme.colorScheme.onBackground
    val container = if (overArtwork) ArtworkShade.copy(alpha = 0.7f) else Color.Transparent
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(if (title != null) MaterialTheme.colorScheme.background else Color.Transparent)
            .statusBarsPadding()
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        ArtworkIconButton(Icons.AutoMirrored.Rounded.ArrowBack, stringResource(R.string.back), onBack, tint = ink, container = container)
        Text(
            text = title.orEmpty(),
            style = MaterialTheme.typography.titleMedium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier
                .weight(1f)
                .padding(horizontal = 10.dp),
        )
        ArtworkIconButton(
            icon = if (favorite) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
            description = stringResource(R.string.list_favorites),
            onClick = onToggleFavorite,
            tint = if (favorite) Coral else ink,
            container = container,
        )
        Spacer(Modifier.width(6.dp))
        ArtworkIconButton(
            icon = Icons.AutoMirrored.Rounded.PlaylistAdd,
            description = stringResource(R.string.details_add_to_list),
            onClick = onAddToList,
            tint = ink,
            container = container,
        )
        Spacer(Modifier.width(6.dp))
        Box {
            ArtworkIconButton(
                icon = Icons.Rounded.MoreVert,
                description = stringResource(R.string.more),
                onClick = { open = true },
                tint = ink,
                container = container,
            )
            DropdownMenu(expanded = open, onDismissRequest = { open = false }) { menu { open = false } }
        }
    }
}

@Composable
internal fun MovieAction(watched: Boolean, onSeen: () -> Unit, onWatchAgain: () -> Unit) {
    if (!watched) {
        SeenButton(
            label = stringResource(R.string.mark_movie_seen),
            doneLabel = stringResource(R.string.seen_done),
            onSeen = onSeen,
            modifier = Modifier.fillMaxWidth(),
        )
        return
    }
    Row(verticalAlignment = Alignment.CenterVertically) {
        SeenMark(progress = { 1f }, modifier = Modifier.size(40.dp), color = Coral, check = OnCoral)
        Spacer(Modifier.width(10.dp))
        Text(
            text = stringResource(R.string.seen_done),
            style = MaterialTheme.typography.titleLarge,
            modifier = Modifier.weight(1f),
        )
        QuietButton(onClick = onWatchAgain) {
            Icon(Icons.Rounded.Replay, contentDescription = null, modifier = Modifier.size(20.dp))
            Spacer(Modifier.width(8.dp))
            Text(stringResource(R.string.details_watch_again))
        }
    }
}

/** What to watch next in this title, with the one main button. */
@Composable
internal fun NextEpisode(
    summary: ProgressSummary?,
    season: Season?,
    today: LocalDate,
    onSeen: () -> Unit,
) {
    val next = summary?.nextEpisode
    if (next == null) {
        if (summary != null && summary.episodesTotal > 0) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                SeenMark(progress = { 1f }, modifier = Modifier.size(40.dp), color = Coral, check = OnCoral)
                Spacer(Modifier.width(10.dp))
                Text(
                    text = stringResource(R.string.details_all_episodes_watched),
                    style = MaterialTheme.typography.titleLarge,
                )
            }
        }
        return
    }
    val place = when {
        next.number == null -> stringResource(R.string.next_episode)
        season?.number != null && season.number > 0 ->
            stringResource(R.string.season_and_episode, season.number, next.number)
        else -> stringResource(R.string.episode_number, next.number)
    }
    Text(
        text = place,
        style = MaterialTheme.typography.titleLarge,
        modifier = Modifier.semantics { heading() },
    )
    val aired = next.hasAired(today)
    val note = when {
        !aired -> next.airDate?.let { stringResource(R.string.home_airs, it.formatMedium()) }
        else -> next.title?.takeIf { it.isNotBlank() && episodeName(next) != stringResource(R.string.episode_number, next.number ?: 0) }
    }
    if (note != null) {
        Text(
            text = note,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
    }
    if (aired) {
        Spacer(Modifier.height(12.dp))
        SeenButton(
            label = stringResource(R.string.mark_seen),
            doneLabel = stringResource(R.string.seen_done),
            onSeen = onSeen,
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

@Composable
internal fun SeasonProgress(episodes: List<Episode>, today: LocalDate, onMarkSeason: (() -> Unit)?) {
    val watched = episodes.count { it.watched }
    Column(Modifier.padding(start = 20.dp, end = 8.dp, top = 6.dp, bottom = 6.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = stringResource(R.string.episodes_watched_of, watched, episodes.size),
                style = MaterialTheme.typography.titleSmall,
                modifier = Modifier.weight(1f),
            )
            if (onMarkSeason != null && episodes.any { !it.watched && it.hasAired(today) }) {
                TextButton(onClick = onMarkSeason) { Text(stringResource(R.string.details_mark_season)) }
            }
        }
        if (watched < episodes.size) {
            Text(
                text = stringResource(R.string.details_tap_hint),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
internal fun DateLine(label: String, date: LocalDate) {
    Row(Modifier.padding(vertical = 2.dp)) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.weight(1f),
        )
        Text(date.formatMedium(), style = MaterialTheme.typography.bodyMedium)
    }
}

private const val LONG_SEASON = 60

/** Long seasons open on the rows around the next episode instead of hundreds of cells. */
internal fun List<Episode>.aroundNext(columns: Int): List<Episode> {
    if (size <= LONG_SEASON) return this
    val next = nextToWatch(this, watched = { it.watched }, aired = { true })
    val start = ((indexOf(next) / columns) - 1).coerceAtLeast(0) * columns
    return drop(start).take(columns * 6)
}
