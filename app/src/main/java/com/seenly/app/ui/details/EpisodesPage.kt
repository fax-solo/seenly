package com.seenly.app.ui.details

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowDropDown
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.seenly.app.R
import com.seenly.app.domain.model.Episode
import com.seenly.app.domain.model.Season
import com.seenly.app.domain.model.nextToWatch
import com.seenly.app.ui.components.CheckMark
import com.seenly.app.ui.components.PosterImage
import com.seenly.app.ui.formatMedium
import com.seenly.app.ui.formatNumber
import com.seenly.app.ui.tapes.LocalTape
import com.seenly.app.ui.theme.Ink
import com.seenly.app.ui.theme.snug
import java.time.LocalDate

/** All episodes of one season, on the colour of the title's tape. */
@Composable
internal fun EpisodesPage(
    title: String,
    seasons: List<Season>,
    season: Season?,
    episodes: List<Episode>,
    nextId: Long?,
    today: LocalDate,
    squares: Boolean,
    onSquares: (Boolean) -> Unit,
    onSeason: (Long) -> Unit,
    onMarkSeason: (() -> Unit)?,
    onMark: (Episode) -> Unit,
    onOpen: (Episode) -> Unit,
    onBack: () -> Unit,
) {
    var showAll by rememberSaveable(season?.id) { mutableStateOf(false) }
    val columns = (LocalConfiguration.current.screenWidthDp / 74).coerceIn(4, 12)
    val pictures = remember(episodes) { episodes.any { !it.stillUrl.isNullOrBlank() } }
    val shown = when {
        showAll -> episodes
        squares -> episodes.aroundNext(columns, rows = 6, longerThan = 60)
        else -> episodes.aroundNext(columns = 1, rows = 10, longerThan = 15)
    }
    val list = rememberLazyListState()
    LaunchedEffect(season?.id) { if (!list.isScrollInProgress) list.scrollToItem(0) }
    Column(Modifier.fillMaxSize().background(LocalTape.current.strong)) {
        InfoBar(title, onBack)
        LazyColumn(state = list, modifier = Modifier.fillMaxSize(), contentPadding = PaddingValues(start = SIDE, end = SIDE, bottom = 24.dp)) {
            item(key = "season") {
                SeasonHead(seasons, season, episodes, onSeason)
                if (episodes.isEmpty()) {
                    Text(stringResource(R.string.details_season_not_aired), style = MaterialTheme.typography.bodyLarge, color = Ink)
                } else {
                    TextBesideButton(
                        modifier = Modifier.fillMaxWidth().padding(bottom = 6.dp),
                        text = {
                            TextLink(stringResource(if (squares) R.string.episodes_as_list else R.string.episodes_as_squares)) { onSquares(!squares) }
                        },
                        button = {
                            if (onMarkSeason != null && episodes.any { !it.watched && it.hasAired(today) }) {
                                TextLink(stringResource(R.string.details_mark_season), onMarkSeason)
                            }
                        },
                    )
                }
            }
            if (squares) {
                items(shown.chunked(columns), key = { "row_${it.first().id}" }) { row ->
                    EpisodeCells(row, columns, nextId, today, onTap = onMark, onHold = onOpen)
                }
            } else {
                items(shown, key = { "episode_${it.id}" }) { episode ->
                    EpisodeRow(episode, episode.id == nextId, today, pictures, onOpen = { onOpen(episode) }, onMark = { onMark(episode) })
                }
            }
            if (shown.size < episodes.size) {
                item(key = "show_all") { TextLink(stringResource(R.string.details_show_all_episodes, episodes.size)) { showAll = true } }
            }
            // Said until it was done once in this season.
            if (episodes.isNotEmpty() && episodes.none { it.watched }) {
                item(key = "hint") {
                    Text(
                        text = stringResource(if (squares) R.string.details_tap_hint else R.string.details_list_hint),
                        style = MaterialTheme.typography.bodyMedium,
                        color = Ink,
                        modifier = Modifier.padding(top = 10.dp),
                    )
                }
            }
        }
    }
}

/** The season's name, which opens the others, and how much of it was seen. */
@Composable
private fun SeasonHead(seasons: List<Season>, season: Season?, episodes: List<Episode>, onSeason: (Long) -> Unit) {
    var choosing by remember { mutableStateOf(false) }
    val style = MaterialTheme.typography.headlineMedium
    val several = seasons.size > 1
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .then(
                if (several) {
                    Modifier.clickable(role = Role.Button, onClickLabel = stringResource(R.string.title_other_season)) { choosing = true }
                } else {
                    Modifier
                },
            )
            .heightIn(min = 56.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = season?.let { seasonLabel(it) } ?: stringResource(R.string.details_tab_episodes),
                    style = style,
                    color = Ink,
                    modifier = Modifier.snug(style).semantics { heading() },
                )
                if (several) Icon(Icons.Rounded.ArrowDropDown, contentDescription = null, tint = Ink, modifier = Modifier.size(32.dp))
            }
            DropdownMenu(expanded = choosing, onDismissRequest = { choosing = false }) {
                seasons.forEach { one ->
                    DropdownMenuItem(
                        text = { Text(seasonLabel(one)) },
                        trailingIcon = { if (one.id == season?.id) CheckMark() },
                        onClick = {
                            choosing = false
                            onSeason(one.id)
                        },
                    )
                }
            }
        }
        if (episodes.isNotEmpty()) {
            Text(
                text = stringResource(R.string.episodes_watched_of, episodes.count { it.watched }, episodes.size),
                style = MaterialTheme.typography.labelMedium,
                color = Ink,
            )
        }
    }
}

@Composable
private fun TextLink(text: String, onClick: () -> Unit) = Box(
    Modifier.clickable(role = Role.Button, onClick = onClick).heightIn(min = 48.dp),
    contentAlignment = Alignment.CenterStart,
) { Text(text, style = MaterialTheme.typography.labelMedium, color = Ink, textDecoration = TextDecoration.Underline) }

/** One episode with its picture, name and date. The square marks it; the rest of the row opens it. */
@Composable
private fun EpisodeRow(
    episode: Episode,
    isNext: Boolean,
    today: LocalDate,
    /** Whether the season has pictures at all, so the names stay in one line. */
    pictures: Boolean,
    onOpen: () -> Unit,
    onMark: () -> Unit,
) {
    val aired = episode.hasAired(today)
    val tape = LocalTape.current
    val typography = MaterialTheme.typography
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(bottom = 3.dp)
            .clip(MaterialTheme.shapes.small)
            .background(if (isNext) Color.White else tape.pale)
            .combinedClickable(
                role = Role.Button,
                onClickLabel = stringResource(R.string.episode_options),
                onClick = onOpen,
                onLongClick = onOpen,
            )
            .heightIn(min = 64.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (pictures) {
            PosterImage(episode.stillUrl, contentDescription = null, modifier = Modifier.size(width = 100.dp, height = 64.dp))
        }
        Column(Modifier.weight(1f).padding(start = 12.dp, top = 6.dp, bottom = 6.dp)) {
            Text(
                text = shortEpisodeName(episode),
                style = typography.titleSmall,
                color = Ink,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.snug(typography.titleSmall),
            )
            val date = episode.airDate?.formatMedium()
            val facts = listOfNotNull(
                date?.let { if (aired) it else stringResource(R.string.home_airs, it) },
                episode.runtimeMinutes?.let { stringResource(R.string.minutes_short, it) },
            )
            if (facts.isNotEmpty()) Text(facts.joinToString(" · "), style = typography.bodySmall, color = Ink)
        }
        if (isNext) Text(stringResource(R.string.title_next), style = typography.labelMedium, color = Ink, modifier = Modifier.padding(start = 8.dp))
        if (aired || episode.watched) SeenSquare(episode, onClick = onMark)
    }
}

@Composable
private fun SeenSquare(episode: Episode, onClick: () -> Unit) {
    val name = episodeName(episode)
    val state = stringResource(if (episode.watched) R.string.seen_done else R.string.episode_state_unseen)
    val action = stringResource(if (episode.watched) R.string.episode_options else R.string.mark_seen)
    val shape = MaterialTheme.shapes.extraSmall
    Box(
        modifier = Modifier
            .clickable(role = Role.Button, onClickLabel = action, onClick = onClick)
            .semantics {
                contentDescription = name
                stateDescription = state
            }
            .widthIn(min = 56.dp)
            .heightIn(min = 56.dp),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier = Modifier.size(34.dp).background(if (episode.watched) Ink else Color.Transparent, shape).border(2.dp, Ink, shape),
            contentAlignment = Alignment.Center,
        ) { if (episode.watched) CheckMark(color = LocalTape.current.strong) }
    }
}

/** "3 · Fog", or "Episode 3" when it has no name of its own. */
@Composable
private fun shortEpisodeName(episode: Episode): String {
    val number = episode.number
    val title = episode.ownTitle
    return if (number != null && title != null) "${formatNumber(number)} · $title" else episodeName(episode)
}

/** Long seasons open on the rows around the next episode instead of all of them. */
internal fun List<Episode>.aroundNext(columns: Int, rows: Int, longerThan: Int): List<Episode> {
    if (size <= longerThan) return this
    val next = nextToWatch(this, watched = { it.watched }, aired = { true })
    val start = ((indexOf(next) / columns) - 1).coerceAtLeast(0) * columns
    return drop(start.coerceAtMost(size - 1)).take(columns * rows)
}
