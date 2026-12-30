package com.seenly.app.ui.details

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.DoneAll
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Replay
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.seenly.app.R
import com.seenly.app.domain.model.Episode
import com.seenly.app.domain.model.Season
import com.seenly.app.ui.formatMedium
import com.seenly.app.ui.formatNumber
import com.seenly.app.ui.theme.Coral
import com.seenly.app.ui.theme.OnCoral
import java.time.LocalDate

/** Seasons in a row; the open one is spelled out, the others are just their number. */
@Composable
internal fun SeasonTabs(seasons: List<Season>, selectedId: Long?, onSelect: (Long) -> Unit) {
    val list = rememberLazyListState()
    val selectedIndex = seasons.indexOfFirst { it.id == selectedId }
    LaunchedEffect(selectedIndex) {
        if (selectedIndex > 1) list.scrollToItem(selectedIndex - 1)
    }
    LazyRow(
        state = list,
        modifier = Modifier.selectableGroup(),
        contentPadding = PaddingValues(horizontal = 12.dp),
    ) {
        itemsIndexed(seasons, key = { _, season -> season.id }) { _, season ->
            val selected = season.id == selectedId
            val full = seasonLabel(season)
            Column(
                modifier = Modifier
                    .selectable(selected = selected, role = Role.Tab) { onSelect(season.id) }
                    .semantics { contentDescription = full }
                    .width(IntrinsicSize.Max)
                    .heightIn(min = 48.dp)
                    .padding(horizontal = 12.dp),
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(
                    text = if (selected || season.number == null) full else formatNumber(season.number),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                    color = if (selected) {
                        MaterialTheme.colorScheme.onBackground
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
                    modifier = Modifier
                        .padding(top = 8.dp, bottom = 5.dp)
                        .clearAndSetSemantics {},
                )
                Box(
                    Modifier
                        .fillMaxWidth()
                        .heightIn(min = 3.dp)
                        .background(if (selected) Coral else MaterialTheme.colorScheme.background, CircleShape),
                )
            }
        }
    }
}

/** One row of the grid. The rows are separate list items, so a season of 1,000 episodes still scrolls well. */
@Composable
internal fun EpisodeCells(
    episodes: List<Episode>,
    columns: Int,
    nextId: Long?,
    today: LocalDate,
    onTap: (Episode) -> Unit,
    onHold: (Episode) -> Unit,
) {
    Row(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp, vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        episodes.forEach { episode ->
            EpisodeCell(
                episode = episode,
                isNext = episode.id == nextId,
                aired = episode.hasAired(today),
                onTap = { onTap(episode) },
                onHold = { onHold(episode) },
                modifier = Modifier.weight(1f),
            )
        }
        repeat(columns - episodes.size) { Spacer(Modifier.weight(1f)) }
    }
}

@Composable
private fun EpisodeCell(
    episode: Episode,
    isNext: Boolean,
    aired: Boolean,
    onTap: () -> Unit,
    onHold: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val scheme = MaterialTheme.colorScheme
    val corner by animateDpAsState(if (episode.watched) 29.dp else 14.dp, label = "corner")
    val fill by animateColorAsState(
        when {
            episode.watched -> Coral
            isNext -> scheme.onBackground
            aired -> scheme.surfaceContainerHigh
            else -> scheme.surfaceContainerLow
        },
        label = "fill",
    )
    val ink = when {
        episode.watched -> OnCoral
        isNext -> scheme.background
        aired -> scheme.onBackground
        else -> scheme.onSurfaceVariant
    }
    val name = episodeName(episode)
    val state = stringResource(if (episode.watched) R.string.seen_done else R.string.episode_state_unseen)
    val shape = RoundedCornerShape(corner)
    Box(
        modifier = modifier
            .heightIn(min = 58.dp)
            .clip(shape)
            .background(fill)
            .combinedClickable(
                role = Role.Button,
                onClick = onTap,
                onLongClickLabel = stringResource(R.string.episode_options),
                onLongClick = onHold,
            )
            .semantics {
                contentDescription = name
                stateDescription = state
            },
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = episode.number?.let { formatNumber(it) } ?: "•",
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold,
            color = ink,
            maxLines = 1,
            softWrap = false,
            modifier = Modifier.clearAndSetSemantics {},
        )
    }
}

internal fun Episode.hasAired(today: LocalDate): Boolean = airDate == null || !airDate.isAfter(today)

/** Everything about one episode, and the actions a single tap does not cover. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun EpisodeSheet(
    episode: Episode,
    onDismiss: () -> Unit,
    onOnlyThis: () -> Unit,
    onUpToHere: () -> Unit,
    onSetNext: (() -> Unit)?,
    onUnsee: () -> Unit,
    onWatchAgain: () -> Unit,
) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surfaceContainer,
    ) {
        Column(
            Modifier
                .verticalScroll(rememberScrollState())
                .navigationBarsPadding()
                .padding(bottom = 12.dp),
        ) {
            Column(Modifier.padding(horizontal = 24.dp)) {
                Text(text = episodeName(episode), style = MaterialTheme.typography.headlineSmall)
                val details = buildList {
                    episode.airDate?.let { add(it.formatMedium()) }
                    episode.runtimeMinutes?.let { add(stringResource(R.string.minutes_short, it)) }
                }
                if (details.isNotEmpty()) {
                    Text(
                        text = details.joinToString(" · "),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                episode.synopsis?.takeIf { it.isNotBlank() }?.let { synopsis ->
                    Spacer(Modifier.height(8.dp))
                    Text(text = synopsis, style = MaterialTheme.typography.bodyMedium)
                }
            }
            Spacer(Modifier.height(12.dp))
            if (episode.watched) {
                SheetAction(Icons.Rounded.Replay, stringResource(R.string.details_watch_again), onClick = onWatchAgain)
                SheetAction(Icons.Rounded.VisibilityOff, stringResource(R.string.episode_mark_unseen), onClick = onUnsee)
            } else {
                SheetAction(Icons.Rounded.DoneAll, stringResource(R.string.episode_up_to_here), onClick = onUpToHere)
                SheetAction(Icons.Rounded.Check, stringResource(R.string.episode_only_this), onClick = onOnlyThis)
                if (onSetNext != null) {
                    SheetAction(
                        icon = Icons.Rounded.PlayArrow,
                        label = stringResource(R.string.episode_set_next),
                        note = stringResource(R.string.episode_set_next_note),
                        onClick = onSetNext,
                    )
                }
            }
        }
    }
}

@Composable
private fun SheetAction(icon: ImageVector, label: String, note: String? = null, onClick: () -> Unit) {
    Surface(
        onClick = onClick,
        color = MaterialTheme.colorScheme.surfaceContainer,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            Modifier
                .heightIn(min = 56.dp)
                .padding(horizontal = 24.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                icon,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(24.dp),
            )
            Spacer(Modifier.width(16.dp))
            Column {
                Text(label, style = MaterialTheme.typography.titleMedium)
                if (note != null) {
                    Text(
                        text = note,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

@Composable
internal fun seasonLabel(season: Season): String =
    if (season.number != null) {
        stringResource(R.string.season_number, season.number)
    } else {
        stringResource(R.string.specials)
    }

@Composable
internal fun episodeName(episode: Episode): String {
    val title = episode.title?.takeIf { it.isNotBlank() }
    val number = episode.number?.let { stringResource(R.string.episode_number, it) }
    return when {
        // Many catalogues name episodes just "Episode 3".
        number != null && (title == null || title.equals(number, ignoreCase = true)) -> number
        number != null -> "$number · $title"
        else -> title ?: stringResource(R.string.untitled_episode)
    }
}
