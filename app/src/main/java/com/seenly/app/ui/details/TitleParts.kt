package com.seenly.app.ui.details

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.PlaylistAdd
import androidx.compose.material.icons.automirrored.rounded.ViewList
import androidx.compose.material.icons.rounded.BookmarkBorder
import androidx.compose.material.icons.rounded.CheckCircleOutline
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.GridView
import androidx.compose.material.icons.rounded.HighlightOff
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.PauseCircleOutline
import androidx.compose.material.icons.rounded.PlayCircleOutline
import androidx.compose.material.icons.rounded.Replay
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.StarBorder
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import com.seenly.app.R
import com.seenly.app.domain.model.Episode
import com.seenly.app.domain.model.Media
import com.seenly.app.domain.model.ProgressSummary
import com.seenly.app.domain.model.Season
import com.seenly.app.domain.model.WatchStatus
import com.seenly.app.domain.model.nextToWatch
import com.seenly.app.ui.components.ArtworkBackdrop
import com.seenly.app.ui.components.ArtworkIconButton
import com.seenly.app.ui.components.PosterImage
import com.seenly.app.ui.components.ProgressLine
import com.seenly.app.ui.components.QuietButton
import com.seenly.app.ui.components.SeenButton
import com.seenly.app.ui.components.SeenMark
import com.seenly.app.ui.components.SurfaceCard
import com.seenly.app.ui.components.mediaTypeLabel
import com.seenly.app.ui.components.watchStatusLabel
import com.seenly.app.ui.formatMedium
import com.seenly.app.ui.formatNumber
import com.seenly.app.ui.formatRating
import com.seenly.app.ui.formatYear
import com.seenly.app.ui.theme.ArtworkShade
import com.seenly.app.ui.theme.Coral
import com.seenly.app.ui.theme.OnArtwork
import com.seenly.app.ui.theme.OnArtworkQuiet
import com.seenly.app.ui.theme.OnCoral
import java.time.LocalDate

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun TitleHeader(media: Media) {
    Box(
        Modifier
            .fillMaxWidth()
            .padding(bottom = 16.dp),
    ) {
        ArtworkBackdrop(
            url = media.backdropUrl ?: media.posterUrl,
            otherwise = listOf(media.posterUrl),
            blurred = media.backdropUrl == null,
            // Large letters reach above the poster.
            textFrom = if (LocalDensity.current.fontScale > 1.3f) 0.3f else 0.5f,
        )
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .statusBarsPadding()
                .padding(start = 20.dp, end = 20.dp, top = 100.dp, bottom = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(16.dp),
            verticalAlignment = Alignment.Bottom,
        ) {
            PosterImage(
                url = media.posterUrl,
                otherwise = listOf(media.backdropUrl),
                contentDescription = null,
                modifier = Modifier
                    .size(width = 112.dp, height = 168.dp)
                    .clip(MaterialTheme.shapes.medium)
                    .border(1.dp, OnArtwork.copy(alpha = 0.16f), MaterialTheme.shapes.medium),
            )
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = media.title,
                    style = if (media.title.length > 22) MaterialTheme.typography.titleLarge else MaterialTheme.typography.headlineMedium,
                    color = OnArtwork,
                    maxLines = 4,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.semantics { heading() },
                )
                media.originalTitle?.takeIf { it != media.title }?.let { original ->
                    Text(
                        text = original,
                        style = MaterialTheme.typography.bodySmall,
                        color = OnArtworkQuiet,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                val facts = buildList {
                    add(mediaTypeLabel(media.type))
                    media.releaseDate?.let { add(formatYear(it.year)) }
                    media.totalSeasons?.takeIf { it > 1 }?.let { add(pluralStringResource(R.plurals.seasons_count, it, it)) }
                }
                val length = media.runtimeMinutes?.let { stringResource(R.string.minutes_short, it) }
                for (line in listOf(facts, listOfNotNull(length) + media.genres.take(3))) {
                    if (line.isEmpty()) continue
                    Text(
                        text = line.joinToString(" · "),
                        style = MaterialTheme.typography.bodySmall,
                        color = OnArtworkQuiet,
                    )
                }
                val ratings = externalRatings(media)
                if (ratings.isNotEmpty()) {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        ratings.forEach { (source, score) ->
                            Text(
                                text = buildAnnotatedString {
                                    withStyle(SpanStyle(color = OnArtwork, fontWeight = FontWeight.SemiBold)) { append(score) }
                                    append(" $source")
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = OnArtworkQuiet,
                            )
                        }
                    }
                }
            }
        }
    }
}

/** What others think of it: the source and its score. */
@Composable
private fun externalRatings(media: Media): List<Pair<String, String>> = buildList {
    formatRating(media.imdbRating)?.let { add(stringResource(R.string.rating_imdb) to it) }
    val critics = media.rottenTomatoesRating
    val audience = media.rottenTomatoesAudience
    if (critics != null) {
        add(stringResource(R.string.rating_rotten_tomatoes) to "${formatNumber(critics)}%")
    } else if (audience != null) {
        add(stringResource(R.string.rating_rotten_tomatoes_audience) to "${formatNumber(audience)}%")
    }
    formatRating(media.malRating)?.let { add(stringResource(R.string.rating_myanimelist) to it) }
}

/** Status, rating, favourite and lists, each named under its icon. */
@Composable
internal fun TitleActions(
    status: WatchStatus,
    rating: Double?,
    favorite: Boolean,
    onStatus: (WatchStatus) -> Unit,
    onRate: () -> Unit,
    onFavorite: () -> Unit,
    onLists: () -> Unit,
) {
    var choosing by remember { mutableStateOf(false) }
    val actions = listOf<@Composable (Modifier) -> Unit>(
        { modifier ->
            Box(modifier) {
                ActionTile(
                    icon = statusIcon(status),
                    label = watchStatusLabel(status),
                    onClick = { choosing = true },
                    lit = true,
                    description = stringResource(R.string.status_change),
                )
                DropdownMenu(expanded = choosing, onDismissRequest = { choosing = false }) {
                    WatchStatus.entries.forEach { option ->
                        DropdownMenuItem(
                            text = { Text(watchStatusLabel(option)) },
                            leadingIcon = { Icon(statusIcon(option), contentDescription = null) },
                            onClick = {
                                choosing = false
                                onStatus(option)
                            },
                        )
                    }
                }
            }
        },
        { modifier ->
            ActionTile(
                icon = if (rating != null) Icons.Rounded.Star else Icons.Rounded.StarBorder,
                label = formatRating(rating) ?: stringResource(R.string.details_rate),
                onClick = onRate,
                modifier = modifier,
                lit = rating != null,
                description = stringResource(R.string.details_rating).takeIf { rating != null },
            )
        },
        { modifier ->
            ActionTile(
                icon = if (favorite) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
                label = stringResource(R.string.details_favorite),
                onClick = onFavorite,
                modifier = modifier.semantics { selected = favorite },
                lit = favorite,
            )
        },
        { modifier ->
            ActionTile(Icons.AutoMirrored.Rounded.PlaylistAdd, stringResource(R.string.lists_title), onLists, modifier)
        },
    )
    // Four beside each other, unless the text is too large for that.
    val rows = actions.chunked(if (LocalDensity.current.fontScale > 1.3f) 2 else 4)
    Column(Modifier.padding(horizontal = 20.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        rows.forEach { row ->
            Row(Modifier.height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                row.forEach { action ->
                    action(
                        Modifier
                            // The status has the longest names.
                            .weight(if (row.size == 4 && action === actions.first()) 1.3f else 1f)
                            .fillMaxHeight(),
                    )
                }
            }
        }
    }
}

@Composable
private fun ActionTile(
    icon: ImageVector,
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    lit: Boolean = false,
    description: String? = null,
) {
    Surface(
        onClick = onClick,
        modifier = modifier.fillMaxWidth(),
        color = MaterialTheme.colorScheme.surfaceContainer,
        shape = MaterialTheme.shapes.medium,
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 4.dp, vertical = 10.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            Icon(
                icon,
                contentDescription = description,
                tint = if (lit) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(24.dp),
            )
            Spacer(Modifier.height(5.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

private fun statusIcon(status: WatchStatus): ImageVector = when (status) {
    WatchStatus.PLAN_TO_WATCH -> Icons.Rounded.BookmarkBorder
    WatchStatus.WATCHING -> Icons.Rounded.PlayCircleOutline
    WatchStatus.ON_HOLD -> Icons.Rounded.PauseCircleOutline
    WatchStatus.DROPPED -> Icons.Rounded.HighlightOff
    WatchStatus.COMPLETED -> Icons.Rounded.CheckCircleOutline
}

/** The parts of the page under the main button. A film has no episodes. */
internal enum class TitleTab(val label: Int) {
    EPISODES(R.string.details_tab_episodes),
    ABOUT(R.string.details_tab_about),
    ACTIVITY(R.string.details_tab_activity),
}

@Composable
internal fun TitleTabs(tabs: List<TitleTab>, selected: TitleTab, onSelect: (TitleTab) -> Unit) {
    val scheme = MaterialTheme.colorScheme
    Box(Modifier.padding(top = 12.dp, bottom = 12.dp)) {
        HorizontalDivider(Modifier.align(Alignment.BottomCenter), color = scheme.outlineVariant)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .selectableGroup(),
        ) {
            tabs.forEach { tab ->
                val open = tab == selected
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .selectable(selected = open, role = Role.Tab) { onSelect(tab) }
                        .heightIn(min = 52.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = stringResource(tab.label),
                        style = MaterialTheme.typography.titleMedium,
                        color = if (open) scheme.onBackground else scheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (open) {
                        Box(
                            Modifier
                                .align(Alignment.BottomCenter)
                                .fillMaxWidth()
                                .height(3.dp)
                                .background(Coral, CircleShape),
                        )
                    }
                }
            }
        }
    }
}

/** Buttons over the artwork; once that has scrolled away, a plain bar with the title. */
@Composable
internal fun TitleBar(
    title: String?,
    onBack: () -> Unit,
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
    AllSeen(stringResource(R.string.seen_done)) {
        QuietButton(onClick = onWatchAgain) {
            Icon(Icons.Rounded.Replay, contentDescription = null, modifier = Modifier.size(20.dp))
            Spacer(Modifier.width(8.dp))
            Text(stringResource(R.string.details_watch_again))
        }
    }
}

@Composable
private fun AllSeen(text: String, action: @Composable () -> Unit = {}) = SurfaceCard {
    TextBesideButton(
        text = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                SeenMark(progress = { 1f }, modifier = Modifier.size(36.dp), color = Coral, check = OnCoral)
                Spacer(Modifier.width(12.dp))
                Text(text, style = MaterialTheme.typography.titleMedium)
            }
        },
        button = action,
    )
}

/** What to watch next in this title, with the one main button. */
@Composable
internal fun NextEpisode(
    summary: ProgressSummary?,
    season: Season?,
    today: LocalDate,
    /** Stands in for an episode without a picture. */
    backdrop: String?,
    onSeen: () -> Unit,
) {
    val next = summary?.nextEpisode
    if (next == null) {
        if (summary != null && summary.episodesTotal > 0) AllSeen(stringResource(R.string.details_all_episodes_watched))
        return
    }
    val place = when {
        next.number == null -> stringResource(R.string.next_episode)
        season?.number != null && season.number > 0 ->
            stringResource(R.string.season_and_episode, season.number, next.number)
        else -> stringResource(R.string.episode_number, next.number)
    }
    val aired = next.hasAired(today)
    val note = when {
        !aired -> next.airDate?.let { stringResource(R.string.home_airs, it.formatMedium()) }
        else -> next.ownTitle
    }
    SurfaceCard {
        Row(
            horizontalArrangement = Arrangement.spacedBy(14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (next.stillUrl != null || backdrop != null) {
                PosterImage(
                    url = next.stillUrl,
                    otherwise = listOf(backdrop),
                    contentDescription = null,
                    modifier = Modifier
                        .size(width = 124.dp, height = 70.dp)
                        .clip(MaterialTheme.shapes.small),
                )
            }
            Column(Modifier.weight(1f)) {
                Text(
                    text = place,
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.semantics { heading() },
                )
                if (note != null) {
                    Text(
                        text = note,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
        if (aired) {
            Spacer(Modifier.height(14.dp))
            SeenButton(
                label = stringResource(R.string.mark_seen),
                doneLabel = stringResource(R.string.seen_done),
                onSeen = onSeen,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

@Composable
internal fun SeasonProgress(
    episodes: List<Episode>,
    today: LocalDate,
    onMarkSeason: (() -> Unit)?,
    squares: Boolean,
    onSquares: (Boolean) -> Unit,
) {
    val watched = episodes.count { it.watched }
    Column(Modifier.padding(start = 20.dp, end = 8.dp, top = 6.dp, bottom = 6.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            TextBesideButton(
                modifier = Modifier.weight(1f),
                text = {
                    Text(
                        text = stringResource(R.string.episodes_watched_of, watched, episodes.size),
                        style = MaterialTheme.typography.titleSmall,
                    )
                },
                button = {
                    if (onMarkSeason != null && episodes.any { !it.watched && it.hasAired(today) }) {
                        TextButton(onClick = onMarkSeason) { Text(stringResource(R.string.details_mark_season)) }
                    }
                },
            )
            IconButton(onClick = { onSquares(!squares) }) {
                Icon(
                    if (squares) Icons.AutoMirrored.Rounded.ViewList else Icons.Rounded.GridView,
                    contentDescription = stringResource(if (squares) R.string.episodes_as_list else R.string.episodes_as_squares),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        ProgressLine(watched / episodes.size.toFloat(), Modifier.padding(end = 12.dp, top = 2.dp, bottom = 6.dp))
        // Said until it was done once in this season.
        if (watched == 0) {
            Text(
                text = stringResource(if (squares) R.string.details_tap_hint else R.string.details_list_hint),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(end = 12.dp),
            )
        }
    }
}

/** A text with its button at the end; below it when large letters need the width. */
@Composable
internal fun TextBesideButton(modifier: Modifier = Modifier, text: @Composable () -> Unit, button: @Composable () -> Unit) {
    if (LocalDensity.current.fontScale > 1.25f) {
        Column(modifier, verticalArrangement = Arrangement.spacedBy(8.dp)) {
            text()
            button()
        }
    } else {
        Row(modifier, verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.weight(1f)) { text() }
            button()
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

/** Long seasons open on the rows around the next episode instead of all of them. */
internal fun List<Episode>.aroundNext(columns: Int, rows: Int, longerThan: Int): List<Episode> {
    if (size <= longerThan) return this
    val next = nextToWatch(this, watched = { it.watched }, aired = { true })
    val start = ((indexOf(next) / columns) - 1).coerceAtLeast(0) * columns
    return drop(start.coerceAtMost(size - 1)).take(columns * rows)
}
