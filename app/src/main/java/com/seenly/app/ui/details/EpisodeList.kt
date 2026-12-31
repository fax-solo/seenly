package com.seenly.app.ui.details

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.seenly.app.R
import com.seenly.app.domain.model.Episode
import com.seenly.app.ui.components.PosterImage
import com.seenly.app.ui.formatMedium
import com.seenly.app.ui.formatNumber
import com.seenly.app.ui.theme.Coral
import com.seenly.app.ui.theme.OnCoral
import java.time.LocalDate

/** One episode with its picture, name and date. The circle marks it; the rest of the row opens it. */
@Composable
internal fun EpisodeRow(
    episode: Episode,
    isNext: Boolean,
    today: LocalDate,
    /** Whether the season has pictures at all, so the names stay in one line. */
    pictures: Boolean,
    onOpen: () -> Unit,
    onMark: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val aired = episode.hasAired(today)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 2.dp)
            .clip(MaterialTheme.shapes.medium)
            .background(if (isNext) scheme.surfaceContainerHigh else Color.Transparent)
            .combinedClickable(
                role = Role.Button,
                onClickLabel = stringResource(R.string.episode_options),
                onClick = onOpen,
                onLongClick = onOpen,
            )
            .heightIn(min = 64.dp)
            .padding(start = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (pictures) {
            PosterImage(
                url = episode.stillUrl,
                contentDescription = null,
                modifier = Modifier
                    .padding(end = 12.dp)
                    .size(width = 92.dp, height = 52.dp)
                    .clip(MaterialTheme.shapes.small),
            )
        }
        Column(Modifier.weight(1f).padding(vertical = 8.dp)) {
            Text(
                text = shortEpisodeName(episode),
                style = MaterialTheme.typography.titleSmall,
                color = if (aired) scheme.onBackground else scheme.onSurfaceVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            val date = episode.airDate?.formatMedium()
            val facts = listOfNotNull(
                date?.let { if (aired) it else stringResource(R.string.home_airs, it) },
                episode.runtimeMinutes?.let { stringResource(R.string.minutes_short, it) },
            )
            if (facts.isNotEmpty()) {
                Text(
                    text = facts.joinToString(" · "),
                    style = MaterialTheme.typography.bodySmall,
                    color = scheme.onSurfaceVariant,
                )
            }
        }
        if (aired || episode.watched) SeenCircle(episode, onClick = onMark)
    }
}

@Composable
private fun SeenCircle(episode: Episode, onClick: () -> Unit) {
    val name = episodeName(episode)
    val state = stringResource(if (episode.watched) R.string.seen_done else R.string.episode_state_unseen)
    val action = stringResource(if (episode.watched) R.string.episode_options else R.string.mark_seen)
    val fill by animateColorAsState(if (episode.watched) Coral else Color.Transparent, label = "fill")
    Box(
        modifier = Modifier
            .size(52.dp)
            .clip(CircleShape)
            .clickable(role = Role.Button, onClickLabel = action, onClick = onClick)
            .semantics {
                contentDescription = name
                stateDescription = state
            },
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier = Modifier
                .size(28.dp)
                .background(fill, CircleShape)
                .border(2.dp, if (episode.watched) Coral else MaterialTheme.colorScheme.outline, CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            if (episode.watched) Icon(Icons.Rounded.Check, contentDescription = null, tint = OnCoral, modifier = Modifier.size(18.dp))
        }
    }
}

/** "3 · Fog", or "Episode 3" when it has no name of its own. */
@Composable
private fun shortEpisodeName(episode: Episode): String {
    val number = episode.number
    val title = episode.ownTitle
    return if (number != null && title != null) "${formatNumber(number)} · $title" else episodeName(episode)
}
