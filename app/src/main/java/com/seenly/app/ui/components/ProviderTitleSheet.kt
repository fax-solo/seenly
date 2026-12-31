package com.seenly.app.ui.components

import androidx.compose.foundation.background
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
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.seenly.app.R
import com.seenly.app.core.common.AppError
import com.seenly.app.domain.model.MediaCategory
import com.seenly.app.domain.model.ProviderId
import com.seenly.app.domain.model.withoutSpecials
import com.seenly.app.domain.providers.ProviderMedia
import com.seenly.app.domain.providers.ProviderMediaDetails
import com.seenly.app.ui.appErrorText
import com.seenly.app.ui.formatRating
import com.seenly.app.ui.formatRelease
import com.seenly.app.ui.tapes.LocalTape
import com.seenly.app.ui.tapes.TapeRow
import com.seenly.app.ui.tapes.tapeColors
import com.seenly.app.ui.theme.Ink
import com.seenly.app.ui.theme.snug

/**
 * Preview of a title from an online catalogue, built like the page it gets in the library.
 * Opening it adds nothing. The button to add it stays in view below the text, however long that is.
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
    val tape = tapeColors(item.title)
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = MaterialTheme.colorScheme.background,
        contentColor = MaterialTheme.colorScheme.onBackground,
        dragHandle = null,
    ) {
        Column(
            Modifier
                .fillMaxWidth()
                .navigationBarsPadding(),
        ) {
            CompositionLocalProvider(LocalTape provides tape) {
                Column(
                    modifier = Modifier
                        .weight(1f, fill = false)
                        .verticalScroll(rememberScrollState()),
                ) {
                    Heading(item, details)
                    Column(Modifier.padding(start = 16.dp, end = 16.dp, bottom = 16.dp)) {
                        if (loading) LoadingText()
                        About(item, details)
                        Text(
                            text = item.provider.displayName() + "\n" + stringResource(R.string.discover_data_attribution),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(top = 20.dp),
                        )
                    }
                }
            }
            Column(Modifier.padding(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 16.dp)) {
                appErrorText(error)?.let { message ->
                    ErrorBanner(message = message, onDismiss = onDismissError)
                    Spacer(Modifier.height(8.dp))
                }
                if (libraryId != null) {
                    MainButton(onClick = { onOpenInLibrary(libraryId) }, modifier = Modifier.fillMaxWidth()) {
                        Icon(Icons.Rounded.Check, contentDescription = null)
                        Spacer(Modifier.width(6.dp))
                        Text(stringResource(R.string.discover_open_in_library))
                    }
                } else {
                    MainButton(onClick = onAdd, enabled = !busy, modifier = Modifier.fillMaxWidth()) {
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

/** The picture beside the name, on the colour of the title's tape. */
@Composable
private fun Heading(item: ProviderMedia, details: ProviderMediaDetails?) {
    val typography = MaterialTheme.typography
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(LocalTape.current.strong)
            .padding(16.dp),
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        PosterImage(
            url = item.posterUrl ?: details?.media?.posterUrl,
            contentDescription = null,
            modifier = Modifier
                .width(110.dp)
                .height(160.dp)
                .clip(MaterialTheme.shapes.small),
        )
        Column(Modifier.weight(1f)) {
            val style = if (item.title.length > 24) typography.titleLarge else typography.headlineMedium
            Text(
                text = item.title,
                style = style,
                color = Ink,
                maxLines = 4,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.snug(style).semantics { heading() },
            )
            item.originalTitle?.takeIf { it != item.title }?.let { original ->
                Text(original, style = typography.bodySmall, color = Ink, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
            // A search result often knows only the year; the details have the day.
            val exact = details?.media?.releaseDate?.takeIf { item.releaseDate == null || it.year == item.releaseDate.year }
            val date = (exact ?: item.releaseDate)?.formatRelease()
            Text(
                text = listOfNotNull(mediaTypeLabel(item.type), date).joinToString(" · "),
                style = typography.bodyMedium,
                fontWeight = FontWeight.Medium,
                color = Ink,
                modifier = Modifier.padding(top = 6.dp),
            )
            (item.score ?: details?.media?.score)?.let { score ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.Star, contentDescription = null, modifier = Modifier.size(16.dp), tint = Ink)
                    Spacer(Modifier.width(4.dp))
                    Text(text = formatRating(score).orEmpty(), style = typography.titleSmall, color = Ink)
                }
            }
        }
    }
}

@Composable
private fun About(item: ProviderMedia, details: ProviderMediaDetails?) {
    val opened = details?.openedSeason
    val media = details?.media
    if (media != null) {
        Scores(scoresOf(imdb = media.imdbRating, critics = media.rottenTomatoesRating, audience = media.rottenTomatoesAudience, mal = media.malRating))
    }
    // A grouped title carries the first season's text; the opened season has its own.
    val story = if (opened != null) item.synopsis ?: media?.synopsis else media?.synopsis ?: item.synopsis
    if (!story.isNullOrBlank()) Story(story)

    details?.extras?.let { extras ->
        val open = rememberOpenPage()
        extras.trailerUrl?.let { trailer ->
            BlockButton(stringResource(R.string.title_trailer), onClick = { open(trailer) }, modifier = Modifier.padding(top = 16.dp))
        }
        extras.watch?.let { WhereToWatch(it) }
        val voices = item.type.category == MediaCategory.ANIME
        Cast(extras.cast, stringResource(if (voices) R.string.title_voices else R.string.extras_cast))
    }
    if (details != null && details.seasons.isNotEmpty()) Seasons(details)
    if (media != null && media.genres.isNotEmpty()) {
        BlockTitle(stringResource(R.string.title_facts))
        FactRows(listOf(stringResource(R.string.title_genres) to media.genres.joinToString(stringResource(R.string.list_comma))))
    }
}

/** The seasons as empty tapes; the one that was opened is full. */
@Composable
private fun Seasons(details: ProviderMediaDetails) {
    val opened = details.openedSeason
    val episodes = opened?.episodes?.size ?: details.seasons.withoutSpecials { (it.season.number ?: 0) == 0 }.sumOf { it.episodes.size }
    BlockTitle(
        text = stringResource(R.string.seasons),
        note = if (episodes > 0) pluralStringResource(R.plurals.episodes_count, episodes, episodes) else null,
    )
    if (opened != null) {
        Text(
            text = stringResource(R.string.discover_all_seasons_note),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(bottom = 8.dp),
        )
    }
    Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
        details.seasons.take(20).forEach { bundle ->
            TapeRow(
                name = bundle.season.number?.takeIf { it > 0 }?.let { stringResource(R.string.season_number, it) } ?: stringResource(R.string.specials),
                note = if (bundle.episodes.isEmpty()) {
                    stringResource(R.string.season_not_announced)
                } else {
                    pluralStringResource(R.plurals.episodes_count, bundle.episodes.size, bundle.episodes.size)
                },
                part = if (bundle === opened) 1f else 0f,
                onClick = null,
                height = 48.dp,
            )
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
