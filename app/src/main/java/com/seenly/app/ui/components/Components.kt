package com.seenly.app.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.StarHalf
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.StarBorder
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.seenly.app.R
import com.seenly.app.domain.model.EventType
import com.seenly.app.domain.model.LibraryEntry
import com.seenly.app.domain.model.MediaCategory
import com.seenly.app.domain.model.MediaType
import com.seenly.app.domain.model.WatchStatus
import com.seenly.app.domain.providers.ProviderMedia
import com.seenly.app.ui.formatRating
import com.seenly.app.ui.formatYear
import com.seenly.app.ui.tapes.tapeColors
import com.seenly.app.ui.theme.ArtworkShade
import com.seenly.app.ui.theme.LocalDarkTheme
import com.seenly.app.ui.theme.OnArtwork
import com.seenly.app.ui.theme.snug
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset

@Composable
fun watchStatusLabel(status: WatchStatus): String = stringResource(
    when (status) {
        WatchStatus.PLAN_TO_WATCH -> R.string.status_plan_to_watch
        WatchStatus.WATCHING -> R.string.status_watching
        WatchStatus.COMPLETED -> R.string.status_completed
        WatchStatus.ON_HOLD -> R.string.status_on_hold
        WatchStatus.DROPPED -> R.string.status_dropped
    },
)

@Composable
fun mediaTypeLabel(type: MediaType): String = stringResource(
    when (type) {
        MediaType.ANIME_SERIES -> R.string.type_anime_series
        MediaType.ANIME_MOVIE -> R.string.type_anime_movie
        MediaType.CARTOON_SERIES -> R.string.type_cartoon_series
        MediaType.CARTOON_MOVIE -> R.string.type_cartoon_movie
        MediaType.TV_SERIES -> R.string.type_tv_series
        MediaType.MOVIE -> R.string.type_movie
        MediaType.DOCUMENTARY_SERIES -> R.string.type_documentary_series
        MediaType.DOCUMENTARY_MOVIE -> R.string.type_documentary_movie
    },
)

@Composable
fun eventTypeLabel(type: EventType): String = stringResource(
    when (type) {
        EventType.FIRST_WATCH -> R.string.event_first_watch
        EventType.REWATCH -> R.string.event_rewatch
    },
)

@Composable
fun watchStatusColor(status: WatchStatus): Color = when (status) {
    WatchStatus.WATCHING -> MaterialTheme.colorScheme.primary
    WatchStatus.COMPLETED -> MaterialTheme.colorScheme.tertiary
    WatchStatus.PLAN_TO_WATCH -> MaterialTheme.colorScheme.secondary
    WatchStatus.ON_HOLD -> MaterialTheme.colorScheme.onSurfaceVariant
    WatchStatus.DROPPED -> MaterialTheme.colorScheme.error
}

@Composable
fun StatusPill(status: WatchStatus, modifier: Modifier = Modifier) {
    val color = watchStatusColor(status)
    Surface(
        modifier = modifier,
        shape = MaterialTheme.shapes.small,
        color = color.copy(alpha = 0.14f),
        contentColor = color,
    ) {
        Text(
            text = watchStatusLabel(status),
            style = MaterialTheme.typography.labelMedium,
            modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp),
        )
    }
}

@Composable
fun PosterImage(
    url: String?,
    contentDescription: String?,
    modifier: Modifier = Modifier,
    contentScale: ContentScale = ContentScale.Crop,
    alignment: Alignment = Alignment.Center,
    /** For pictures as wide as the screen. */
    large: Boolean = false,
    /** Shown in turn when [url] is missing or does not load. */
    otherwise: List<String?> = emptyList(),
) {
    val addresses = remember(url, large, otherwise) {
        (listOf(url) + otherwise).filterNot { it.isNullOrBlank() }.flatMap { posterAddresses(it!!, large) }.distinct()
    }
    var attempt by remember(addresses) { mutableIntStateOf(0) }
    val address = addresses.getOrNull(attempt)
    Box(
        modifier = modifier.background(MaterialTheme.colorScheme.surfaceVariant),
        contentAlignment = Alignment.Center,
    ) {
        if (address != null) {
            AsyncImage(
                model = address,
                onError = { attempt = addresses.indexOf(address) + 1 },
                contentDescription = contentDescription,
                contentScale = contentScale,
                alignment = alignment,
                modifier = Modifier.fillMaxSize(),
            )
        } else {
            val quiet = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.4f)
            SeenlyMark(modifier = Modifier.size(40.dp), colors = listOf(quiet, quiet, quiet))
        }
    }
}

@Composable
fun MediaCard(
    entry: LibraryEntry,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .clickable(onClick = onClick),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(2f / 3f)
                .clip(MaterialTheme.shapes.medium),
        ) {
            PosterImage(
                url = entry.media.posterUrl,
                contentDescription = entry.media.title,
                modifier = Modifier.fillMaxSize(),
            )
        }
        entry.progressFraction?.takeIf { it > 0f && it < 1f }?.let { progress ->
            ProgressLine(progress, Modifier.padding(top = 8.dp), tapeColors(entry.media.title).strong)
        }
        Spacer(Modifier.height(8.dp))
        Text(
            text = entry.media.title,
            style = MaterialTheme.typography.titleSmall,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        if (subtitle != null) {
            Text(
                text = subtitle,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
fun ProviderPosterCard(
    item: ProviderMedia,
    onClick: () -> Unit,
    /** Null leaves out the button on the picture. */
    onAdd: (() -> Unit)?,
    added: Boolean,
    adding: Boolean = false,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .clickable(onClick = onClick),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(2f / 3f)
                .clip(MaterialTheme.shapes.medium),
        ) {
            PosterImage(
                url = item.posterUrl,
                contentDescription = item.title,
                modifier = Modifier.fillMaxSize(),
            )
            val label = stringResource(if (added) R.string.added_to_library else R.string.add_to_library)
            if (onAdd != null) IconButton(onClick = onAdd, modifier = Modifier.align(Alignment.TopEnd).size(48.dp)) {
                // Easy to hit, without hiding the picture.
                Box(
                    modifier = Modifier.size(32.dp).background(ArtworkShade.copy(alpha = 0.75f), MaterialTheme.shapes.small),
                    contentAlignment = Alignment.Center,
                ) {
                    if (adding) {
                        CircularProgressIndicator(Modifier.size(18.dp), color = OnArtwork, strokeWidth = 2.dp)
                    } else {
                        Icon(
                            imageVector = if (added) Icons.Rounded.Check else Icons.Rounded.Add,
                            contentDescription = label,
                            tint = OnArtwork,
                            modifier = Modifier.size(20.dp),
                        )
                    }
                }
            }
        }
        Spacer(Modifier.height(6.dp))
        Text(
            text = item.title,
            style = MaterialTheme.typography.titleSmall,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = item.releaseDate?.let { formatYear(it.year) } ?: mediaTypeLabel(item.type),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            item.score?.let { score ->
                Spacer(Modifier.width(8.dp))
                Icon(
                    Icons.Rounded.Star,
                    contentDescription = null,
                    modifier = Modifier.size(12.dp),
                    tint = MaterialTheme.colorScheme.tertiary,
                )
                Text(
                    text = formatRating(score) ?: "",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
fun SectionHeader(
    title: String,
    modifier: Modifier = Modifier,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null,
    margin: Dp = 16.dp,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = margin, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.headlineSmall,
            modifier = Modifier.weight(1f).snug(MaterialTheme.typography.headlineSmall).semantics { heading() },
        )
        if (actionLabel != null && onAction != null) {
            // The label, not its touch area, ends at the margin.
            TextButton(onClick = onAction, modifier = Modifier.offset(x = 12.dp)) { Text(actionLabel) }
        }
    }
}

@Composable
fun EmptyState(
    icon: ImageVector,
    title: String,
    message: String,
    modifier: Modifier = Modifier,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null,
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 36.dp),
    ) {
        Box(
            modifier = Modifier
                .size(72.dp)
                .background(MaterialTheme.colorScheme.surfaceContainer, MaterialTheme.shapes.small),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                modifier = Modifier.size(32.dp),
                tint = MaterialTheme.colorScheme.primary,
            )
        }
        Spacer(Modifier.height(18.dp))
        Text(text = title, style = MaterialTheme.typography.headlineSmall)
        Spacer(Modifier.height(6.dp))
        Text(
            text = message,
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        if (actionLabel != null && onAction != null) {
            Spacer(Modifier.height(18.dp))
            MainButton(onClick = onAction, modifier = Modifier.heightIn(min = 52.dp)) { Text(actionLabel) }
        }
    }
}

@Composable
fun ErrorBanner(
    message: String,
    modifier: Modifier = Modifier,
    onDismiss: (() -> Unit)? = null,
) {
    Surface(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 8.dp),
        color = MaterialTheme.colorScheme.errorContainer,
        contentColor = MaterialTheme.colorScheme.onErrorContainer,
        shape = MaterialTheme.shapes.medium,
    ) {
        Row(
            modifier = Modifier.padding(start = 14.dp, top = 10.dp, bottom = 10.dp, end = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = message,
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.weight(1f),
            )
            if (onDismiss != null) {
                IconButton(onClick = onDismiss) {
                    Icon(Icons.Rounded.Close, contentDescription = stringResource(R.string.dismiss))
                }
            }
        }
    }
}

@Composable
fun RatingStars(rating: Double?, modifier: Modifier = Modifier) {
    Row(modifier = modifier, verticalAlignment = Alignment.CenterVertically) {
        repeat(5) { index ->
            val starValue = (index + 1) * 2.0
            val icon = when {
                rating == null -> Icons.Rounded.StarBorder
                rating >= starValue -> Icons.Rounded.Star
                rating > index * 2.0 -> Icons.AutoMirrored.Rounded.StarHalf
                else -> Icons.Rounded.StarBorder
            }
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = LocalContentColor.current,
                modifier = Modifier.size(16.dp),
            )
        }
        rating?.let {
            Spacer(Modifier.width(6.dp))
            Text(
                text = formatRating(it) ?: "",
                style = MaterialTheme.typography.labelMedium,
                color = LocalContentColor.current,
            )
        }
    }
}

@Composable
fun ConfirmDialog(
    title: String,
    text: String,
    confirmLabel: String,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
    destructive: Boolean = false,
) {
    androidx.compose.material3.AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = { Text(text) },
        confirmButton = {
            TextButton(onClick = onConfirm) {
                Text(
                    text = confirmLabel,
                    color = if (destructive) {
                        MaterialTheme.colorScheme.error
                    } else {
                        MaterialTheme.colorScheme.primary
                    },
                )
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) }
        },
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DatePickerModal(
    initialDate: LocalDate?,
    onConfirm: (LocalDate) -> Unit,
    onDismiss: () -> Unit,
) {
    val initialMillis = initialDate
        ?.atStartOfDay(ZoneOffset.UTC)
        ?.toInstant()
        ?.toEpochMilli()
    val state = rememberDatePickerState(initialSelectedDateMillis = initialMillis)
    DatePickerDialog(
        onDismissRequest = onDismiss,
        confirmButton = {
            TextButton(
                onClick = {
                    val millis = state.selectedDateMillis
                    if (millis != null) {
                        val date = Instant.ofEpochMilli(millis).atZone(ZoneOffset.UTC).toLocalDate()
                        onConfirm(date)
                    } else {
                        onDismiss()
                    }
                },
            ) { Text(stringResource(R.string.ok)) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) }
        },
    ) {
        DatePicker(state = state)
    }
}

@Composable
fun LabeledValue(label: String, value: String, modifier: Modifier = Modifier) {
    Column(modifier = modifier) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(text = value, style = MaterialTheme.typography.titleMedium)
    }
}

@Composable
fun SurfaceCard(
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        color = MaterialTheme.colorScheme.surfaceContainer,
        shape = MaterialTheme.shapes.large,
    ) {
        Column(Modifier.padding(16.dp)) { content() }
    }
}

@Composable
fun RatingBadge(rating: Double?, modifier: Modifier = Modifier) {
    if (rating == null) return
    Surface(
        modifier = modifier,
        shape = MaterialTheme.shapes.small,
        color = MaterialTheme.colorScheme.tertiaryContainer,
        contentColor = MaterialTheme.colorScheme.onTertiaryContainer,
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(3.dp),
        ) {
            Icon(Icons.Rounded.Star, contentDescription = null, modifier = Modifier.size(13.dp))
            Text(
                text = formatRating(rating) ?: "",
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.SemiBold,
            )
        }
    }
}

/** Fixed colour per kind of title, in charts and their legends. Checked for colour blindness. */
@Composable
fun categoryColor(category: MediaCategory): Color {
    val dark = LocalDarkTheme.current
    return when (category) {
        MediaCategory.ANIME -> if (dark) Color(0xFFF0603F) else Color(0xFFE0502A)
        MediaCategory.SERIES -> if (dark) Color(0xFF8F7BEA) else Color(0xFF5B3FD1)
        MediaCategory.MOVIES -> if (dark) Color(0xFF129A84) else Color(0xFF12957D)
        MediaCategory.CARTOONS -> if (dark) Color(0xFFB98412) else Color(0xFFC08400)
    }
}

/** The order categories appear in, wherever they are listed. */
val categoryOrder = listOf(MediaCategory.ANIME, MediaCategory.SERIES, MediaCategory.MOVIES, MediaCategory.CARTOONS)

@Composable
fun categoryLabel(category: MediaCategory): String = stringResource(
    when (category) {
        MediaCategory.ANIME -> R.string.category_anime
        MediaCategory.MOVIES -> R.string.category_movies
        MediaCategory.SERIES -> R.string.category_series
        MediaCategory.CARTOONS -> R.string.category_cartoons
    },
)

/** "Season 2, episode 5", or null when the episode is not known. */
@Composable
fun placeLabel(season: Int?, episode: Int?): String? = when {
    episode == null -> null
    season != null && season > 0 -> stringResource(R.string.season_and_episode, season, episode)
    else -> stringResource(R.string.episode_number, episode)
}
