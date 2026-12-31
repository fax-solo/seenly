package com.seenly.app.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.dp
import com.seenly.app.domain.model.withoutSpecials
import com.seenly.app.R
import com.seenly.app.core.common.AppError
import com.seenly.app.domain.model.ProviderId
import com.seenly.app.domain.providers.ProviderMedia
import com.seenly.app.domain.providers.ProviderMediaDetails
import com.seenly.app.ui.appErrorText
import com.seenly.app.ui.formatRelease
import com.seenly.app.ui.formatRating

/**
 * Preview of a title from an online catalogue. Opening it adds nothing. The button to
 * add it stays in view below the text, however long that is.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ProviderTitleSheet(
    item: ProviderMedia,
    details: ProviderMediaDetails?,
    loading: Boolean,
    busy: Boolean,
    error: AppError?,
    libraryId: Long?,
    onAdd: () -> Unit,
    onOpenInLibrary: (Long) -> Unit,
    onDismissError: () -> Unit,
    onDismiss: () -> Unit,
) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
    ) {
        Column(
            Modifier
                .fillMaxWidth()
                .navigationBarsPadding(),
        ) {
            Column(
                modifier = Modifier
                    .weight(1f, fill = false)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp)
                    .padding(bottom = 16.dp),
            ) {
                Heading(item, details)
                if (loading) {
                    LoadingText()
                }
                Facts(item, details)
                details?.extras?.let { TitleExtrasSection(it, side = 0.dp, modifier = Modifier.padding(top = 8.dp)) }
                Spacer(Modifier.height(16.dp))
                Text(
                    text = item.provider.displayName() + "\n" + stringResource(R.string.discover_data_attribution),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Column(Modifier.padding(start = 20.dp, end = 20.dp, top = 8.dp, bottom = 16.dp)) {
                appErrorText(error)?.let { message ->
                    ErrorBanner(message = message, onDismiss = onDismissError)
                    Spacer(Modifier.height(8.dp))
                }
                if (libraryId != null) {
                    Button(onClick = { onOpenInLibrary(libraryId) }, modifier = Modifier.fillMaxWidth()) {
                        Icon(Icons.Rounded.Check, contentDescription = null)
                        Spacer(Modifier.width(6.dp))
                        Text(stringResource(R.string.discover_open_in_library))
                    }
                } else {
                    Button(onClick = onAdd, enabled = !busy, modifier = Modifier.fillMaxWidth()) {
                        if (busy) {
                            CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                        } else {
                            Icon(Icons.Rounded.Add, contentDescription = null)
                        }
                        Spacer(Modifier.width(6.dp))
                        Text(stringResource(R.string.add_to_library))
                    }
                }
            }
        }
    }
}

@Composable
private fun Heading(item: ProviderMedia, details: ProviderMediaDetails?) {
    val quiet = MaterialTheme.colorScheme.onSurfaceVariant
    Row {
        PosterImage(
            url = item.posterUrl ?: details?.media?.posterUrl,
            contentDescription = item.title,
            modifier = Modifier
                .width(110.dp)
                .height(160.dp)
                .clip(MaterialTheme.shapes.medium),
        )
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(
                text = item.title,
                style = MaterialTheme.typography.titleLarge,
                maxLines = 3,
                overflow = TextOverflow.Ellipsis,
            )
            item.originalTitle?.takeIf { it != item.title }?.let { original ->
                Text(
                    text = original,
                    style = MaterialTheme.typography.bodySmall,
                    color = quiet,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Spacer(Modifier.height(6.dp))
            Text(text = mediaTypeLabel(item.type), style = MaterialTheme.typography.labelMedium, color = quiet)
            // A search result often knows only the year; the details have the day.
            val exact = details?.media?.releaseDate?.takeIf { item.releaseDate == null || it.year == item.releaseDate.year }
            (exact ?: item.releaseDate)?.let { date ->
                Text(text = date.formatRelease(), style = MaterialTheme.typography.labelMedium, color = quiet)
            }
            (item.score ?: details?.media?.score)?.let { score ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        Icons.Rounded.Star,
                        contentDescription = null,
                        modifier = Modifier.size(15.dp),
                        tint = MaterialTheme.colorScheme.tertiary,
                    )
                    Spacer(Modifier.width(4.dp))
                    Text(text = formatRating(score).orEmpty(), style = MaterialTheme.typography.titleSmall)
                }
            }
        }
    }
}

@Composable
private fun Facts(item: ProviderMedia, details: ProviderMediaDetails?) {
    val quiet = MaterialTheme.colorScheme.onSurfaceVariant
    val opened = details?.openedSeason
    if (details != null) {
        if (details.media.genres.isNotEmpty()) {
            Spacer(Modifier.height(12.dp))
            Text(
                text = details.media.genres.joinToString(" · "),
                style = MaterialTheme.typography.labelMedium,
                color = quiet,
            )
        }
        val ratings = buildList {
            details.media.imdbRating?.let {
                add(stringResource(R.string.rating_imdb) + " " + formatRating(it))
            }
            details.media.rottenTomatoesRating?.let {
                add(stringResource(R.string.rating_rotten_tomatoes) + " $it%")
            }
            details.media.malRating?.let {
                add(stringResource(R.string.rating_myanimelist) + " " + formatRating(it))
            }
        }
        if (ratings.isNotEmpty()) {
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ratings.forEach { rating ->
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceContainerHigh,
                        shape = MaterialTheme.shapes.small,
                    ) {
                        Text(
                            text = rating,
                            style = MaterialTheme.typography.labelMedium,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                        )
                    }
                }
            }
        }
        val episodes = opened?.episodes?.size ?: details.seasons.withoutSpecials { (it.season.number ?: 0) == 0 }.sumOf { it.episodes.size }
        if (episodes > 0) {
            Spacer(Modifier.height(6.dp))
            Text(
                text = pluralStringResource(R.plurals.episodes_count, episodes, episodes),
                style = MaterialTheme.typography.bodySmall,
                color = quiet,
            )
        }
    }

    // A grouped title carries the first season's text; the opened season has its own.
    val synopsis = if (opened != null) {
        item.synopsis ?: details.media.synopsis
    } else {
        details?.media?.synopsis ?: item.synopsis
    }
    if (!synopsis.isNullOrBlank()) Synopsis(synopsis)

    if (details != null && details.seasons.isNotEmpty()) {
        Spacer(Modifier.height(12.dp))
        Text(text = stringResource(R.string.seasons), style = MaterialTheme.typography.titleSmall)
        if (opened != null) {
            Text(
                text = stringResource(R.string.discover_all_seasons_note),
                style = MaterialTheme.typography.bodySmall,
                color = quiet,
            )
            Spacer(Modifier.height(4.dp))
        }
        details.seasons.take(20).forEach { bundle ->
            val name = bundle.season.number?.takeIf { it > 0 }?.let { stringResource(R.string.season_number, it) }
                ?: stringResource(R.string.specials)
            val size = if (bundle.episodes.isEmpty()) {
                stringResource(R.string.season_not_announced)
            } else {
                pluralStringResource(R.plurals.episodes_count, bundle.episodes.size, bundle.episodes.size)
            }
            Text(
                text = "$name · $size",
                style = MaterialTheme.typography.bodySmall,
                color = if (bundle === opened) MaterialTheme.colorScheme.onSurface else quiet,
            )
        }
    }
}

@Composable
private fun Synopsis(text: String) {
    var expanded by remember(text) { mutableStateOf(false) }
    var cut by remember(text) { mutableStateOf(false) }
    Spacer(Modifier.height(12.dp))
    Text(text = stringResource(R.string.synopsis), style = MaterialTheme.typography.titleSmall)
    Text(
        text = text,
        style = MaterialTheme.typography.bodyMedium.copy(textDirection = TextDirection.Content),
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        maxLines = if (expanded) Int.MAX_VALUE else 5,
        overflow = TextOverflow.Ellipsis,
        onTextLayout = { if (!expanded) cut = it.hasVisualOverflow },
    )
    if (cut) {
        TextButton(onClick = { expanded = !expanded }) {
            Text(stringResource(if (expanded) R.string.show_less else R.string.show_more))
        }
    }
}

/** A catalogue's own name, the same in every language. */
fun ProviderId.displayName(): String = when (this) {
    ProviderId.ANILIST -> "AniList"
    ProviderId.TMDB -> "TMDB"
    ProviderId.CINEMETA -> "Cinemeta (IMDb)"
    ProviderId.TVMAZE -> "TVmaze"
    ProviderId.JIKAN -> "Jikan"
    ProviderId.MANUAL -> ""
}
