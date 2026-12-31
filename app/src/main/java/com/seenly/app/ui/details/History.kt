package com.seenly.app.ui.details

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.seenly.app.R
import com.seenly.app.domain.model.Episode
import com.seenly.app.domain.model.Season
import com.seenly.app.domain.model.WatchEvent
import com.seenly.app.ui.components.eventTypeLabel
import com.seenly.app.ui.formatMedium

/** The viewings of one season; [seasonId] is [WHOLE_TITLE] for viewings of everything at once. */
internal data class HistoryGroup(val seasonId: Long, val events: List<WatchEvent>)

internal const val WHOLE_TITLE = -1L

/** A history this short needs no folding. */
private const val SHORT_HISTORY = 8

/** Newest viewing first, and the season watched last on top. */
internal fun groupHistory(events: List<WatchEvent>, episodeById: Map<Long, Episode>): List<HistoryGroup> = events
    .sortedWith(compareByDescending<WatchEvent> { it.localDate }.thenByDescending { it.completedAt ?: it.startedAt }.thenByDescending { it.id })
    .groupBy { event -> event.episodeId?.let { episodeById[it]?.seasonId } ?: WHOLE_TITLE }
    .map { (season, seen) -> HistoryGroup(season, seen) }

/** [opened] is null until a season was folded or unfolded by hand. */
internal fun openGroups(opened: List<Long>?, groups: List<HistoryGroup>): List<Long> = opened
    ?: groups.map { it.seasonId }.takeIf { groups.sumOf { it.events.size } <= SHORT_HISTORY }.orEmpty()

internal fun LazyListScope.history(
    groups: List<HistoryGroup>,
    isMovie: Boolean,
    open: List<Long>,
    onToggle: (Long) -> Unit,
    episodeById: Map<Long, Episode>,
    seasonById: Map<Long, Season>,
    onEditDate: (WatchEvent) -> Unit,
    onDelete: (WatchEvent) -> Unit,
) {
    if (groups.isEmpty()) return
    item(key = "history") {
        Spacer(Modifier.height(16.dp))
        val total = groups.sumOf { it.events.size }
        SectionTitle(
            title = stringResource(R.string.details_history),
            trailing = pluralStringResource(R.plurals.viewings_count, total, total),
        )
    }
    groups.forEach { group ->
        val isOpen = isMovie || group.seasonId in open
        if (!isMovie) {
            item(key = "history_${group.seasonId}") {
                GroupHeader(group, seasonById[group.seasonId], isOpen, onClick = { onToggle(group.seasonId) })
            }
        }
        if (isOpen) {
            items(group.events, key = { "event_${it.id}" }) { event ->
                val episode = event.episodeId?.let { episodeById[it] }
                HistoryRow(
                    event = event,
                    label = when {
                        episode != null -> episodeName(episode)
                        isMovie -> stringResource(R.string.details_movie)
                        else -> stringResource(R.string.details_full_rewatch)
                    },
                    onEditDate = { onEditDate(event) },
                    onDelete = { onDelete(event) },
                )
            }
        }
    }
}

@Composable
private fun GroupHeader(group: HistoryGroup, season: Season?, open: Boolean, onClick: () -> Unit) {
    val count = pluralStringResource(R.plurals.viewings_count, group.events.size, group.events.size)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(
                role = Role.Button,
                onClickLabel = stringResource(if (open) R.string.show_less else R.string.show_more),
                onClick = onClick,
            )
            .heightIn(min = 56.dp)
            .padding(horizontal = 20.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(
                text = season?.let { seasonLabel(it) } ?: stringResource(R.string.details_full_rewatch),
                style = MaterialTheme.typography.titleMedium,
            )
            Text(
                text = "$count · ${group.events.first().localDate.formatMedium()}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Icon(
            if (open) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun HistoryRow(event: WatchEvent, label: String, onEditDate: () -> Unit, onDelete: () -> Unit) {
    var menu by remember { mutableStateOf(false) }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 20.dp, end = 8.dp, top = 2.dp, bottom = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(
                text = label,
                style = MaterialTheme.typography.bodyMedium,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = "${event.localDate.formatMedium()} · ${eventTypeLabel(event.eventType)}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Box {
            IconButton(onClick = { menu = true }) {
                Icon(
                    Icons.Rounded.MoreVert,
                    contentDescription = stringResource(R.string.more),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.details_edit_date)) },
                    leadingIcon = { Icon(Icons.Rounded.Edit, contentDescription = null) },
                    onClick = { menu = false; onEditDate() },
                )
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.delete), color = MaterialTheme.colorScheme.error) },
                    leadingIcon = { Icon(Icons.Rounded.Delete, contentDescription = null, tint = MaterialTheme.colorScheme.error) },
                    onClick = { menu = false; onDelete() },
                )
            }
        }
    }
}
