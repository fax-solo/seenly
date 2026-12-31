package com.seenly.app.ui.home

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsTopHeight
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.seenly.app.AppContainer
import com.seenly.app.R
import com.seenly.app.domain.model.ContinueWatchingItem
import com.seenly.app.domain.model.HomeSectionKey
import com.seenly.app.domain.model.UpcomingEpisode
import com.seenly.app.ui.appErrorText
import com.seenly.app.ui.components.ArtworkBackdrop
import com.seenly.app.ui.components.ArtworkBehindStatusBar
import com.seenly.app.ui.components.ArtworkIconButton
import com.seenly.app.ui.components.ErrorBanner
import com.seenly.app.ui.components.LoadingTitlePage
import com.seenly.app.ui.components.MediaCard
import com.seenly.app.ui.components.PosterImage
import com.seenly.app.ui.components.ProgressLine
import com.seenly.app.ui.components.SectionHeader
import com.seenly.app.ui.components.SeenButton
import com.seenly.app.ui.components.SeenIconButton
import com.seenly.app.ui.components.SeenlyMark
import com.seenly.app.ui.components.Shelf
import com.seenly.app.ui.components.mediaTypeLabel
import com.seenly.app.ui.components.placeLabel
import com.seenly.app.ui.formatMedium
import com.seenly.app.ui.formatNumber
import com.seenly.app.ui.navigation.OnTabAgain
import com.seenly.app.ui.seenlyViewModel
import com.seenly.app.ui.theme.Coral
import com.seenly.app.ui.theme.DarkSurfaceContainerHighest
import com.seenly.app.ui.theme.OnArtwork
import com.seenly.app.ui.theme.OnArtworkQuiet
import com.seenly.app.ui.theme.OnCoral
import com.seenly.app.ui.weekdayNameShort
import java.time.LocalDate
import kotlinx.coroutines.flow.take

private const val ALSO_WATCHING_SHOWN = 4
private const val MAX_SEASON_SEGMENTS = 26

@Composable
fun HomeScreen(
    container: AppContainer,
    onOpenMedia: (Long) -> Unit,
    onOpenDiscover: () -> Unit,
    onOpenLibrary: () -> Unit,
    onOpenCalendar: () -> Unit,
    onOpenTracking: () -> Unit,
    viewModel: HomeViewModel = seenlyViewModel { HomeViewModel(container) },
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val errorText = appErrorText(state.error)
    val snackbar = remember { SnackbarHostState() }
    val list = rememberLazyListState()
    OnTabAgain { list.animateScrollToItem(0) }

    val undoLabel = stringResource(R.string.undo)
    val markText = state.lastMark?.let { mark ->
        if (mark.episodeNumber != null) {
            stringResource(R.string.episode_marked, mark.title, mark.episodeNumber)
        } else {
            stringResource(R.string.title_marked, mark.title)
        }
    }
    LaunchedEffect(state.lastMark) {
        val mark = state.lastMark ?: return@LaunchedEffect
        val answer = snackbar.showSnackbar(
            message = markText.orEmpty(),
            actionLabel = undoLabel,
            duration = SnackbarDuration.Short,
        )
        if (answer == SnackbarResult.ActionPerformed) viewModel.undo(mark) else viewModel.markShown()
    }

    if (state.loading) {
        LoadingTitlePage()
        return
    }

    val watching = if (HomeSectionKey.CONTINUE_WATCHING in state.sections) state.continueWatching else emptyList()
    // Lead with something that can be watched today; a show that waits for its next episode comes later.
    val lead = watching.firstOrNull { it.canWatch(state.today) } ?: watching.firstOrNull()
    val others = watching.filter { it != lead }
    val artworkAtTop by remember(lead != null) {
        derivedStateOf { lead != null && list.firstVisibleItemIndex == 0 && list.firstVisibleItemScrollOffset < 600 }
    }
    ArtworkBehindStatusBar(visible = artworkAtTop)

    Box(Modifier.fillMaxSize()) {
        LazyColumn(
            state = list,
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(bottom = 24.dp),
        ) {
            if (lead != null) {
                item(key = "lead") {
                    NextUp(
                        item = lead,
                        today = state.today,
                        onOpen = { onOpenMedia(lead.entry.media.id) },
                        onSeen = { viewModel.markNext(lead) },
                        onSearch = onOpenDiscover,
                    )
                }
            } else {
                item(key = "brand") {
                    BrandRow(
                        modifier = Modifier
                            .statusBarsPadding()
                            .padding(start = 20.dp, end = 12.dp, top = 12.dp),
                    ) {
                        IconButton(onClick = onOpenDiscover, modifier = Modifier.size(48.dp)) {
                            Icon(Icons.Rounded.Search, contentDescription = stringResource(R.string.nav_discover))
                        }
                    }
                }
            }
            if (errorText != null) {
                item(key = "error") {
                    ErrorBanner(message = errorText, onDismiss = viewModel::dismissError)
                }
            }
            if (state.questions > 0) {
                item(key = "questions") {
                    Surface(
                        onClick = onOpenTracking,
                        color = MaterialTheme.colorScheme.surfaceContainer,
                        shape = MaterialTheme.shapes.medium,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 20.dp, end = 20.dp, top = 16.dp),
                    ) {
                        Text(
                            text = pluralStringResource(R.plurals.tracking_questions, state.questions, state.questions),
                            style = MaterialTheme.typography.titleSmall,
                            modifier = Modifier.padding(16.dp),
                        )
                    }
                }
            }
            if (state.librarySize == 0) {
                item(key = "welcome") {
                    Invitation(
                        title = stringResource(R.string.home_empty_title),
                        message = stringResource(R.string.home_empty_message),
                        action = stringResource(R.string.home_browse_titles),
                        onAction = onOpenDiscover,
                    )
                }
            } else if (lead == null && HomeSectionKey.CONTINUE_WATCHING in state.sections) {
                item(key = "idle") {
                    Invitation(
                        title = stringResource(R.string.home_idle_title),
                        message = stringResource(R.string.home_idle_message),
                        action = stringResource(R.string.view_library),
                        onAction = onOpenLibrary,
                    )
                }
            }
            if (others.isNotEmpty()) {
                item(key = "also") {
                    SectionHeader(
                        title = stringResource(R.string.home_also_watching),
                        actionLabel = stringResource(R.string.view_all),
                        onAction = onOpenLibrary,
                    )
                }
                items(others.take(ALSO_WATCHING_SHOWN), key = { "also_${it.entry.media.id}" }) { item ->
                    AlsoWatchingRow(
                        item = item,
                        today = state.today,
                        onOpen = { onOpenMedia(item.entry.media.id) },
                        onSeen = { viewModel.markNext(item) },
                        modifier = Modifier.animateItem(),
                    )
                }
            }
            if (HomeSectionKey.UPCOMING_EPISODES in state.sections && state.upcoming.isNotEmpty()) {
                item(key = "days") {
                    SectionHeader(
                        title = stringResource(R.string.home_next_days),
                        actionLabel = stringResource(R.string.calendar_title),
                        onAction = onOpenCalendar,
                        modifier = Modifier.padding(top = 12.dp),
                    )
                    NextDays(today = state.today, upcoming = state.upcoming, onClick = onOpenCalendar)
                }
                items(state.upcoming.take(3), key = { "upcoming_${it.episodeId}" }) { episode ->
                    UpcomingRow(episode = episode, onClick = { onOpenMedia(episode.mediaId) })
                }
            }
            if (HomeSectionKey.WATCHLIST in state.sections && state.planned.isNotEmpty()) {
                item(key = "planned") {
                    SectionHeader(
                        title = stringResource(R.string.home_watchlist),
                        actionLabel = stringResource(R.string.view_all),
                        onAction = onOpenLibrary,
                        modifier = Modifier.padding(top = 12.dp),
                    )
                    Shelf {
                        items(state.planned, key = { it.media.id }) { entry ->
                            MediaCard(
                                entry = entry,
                                onClick = { onOpenMedia(entry.media.id) },
                                subtitle = mediaTypeLabel(entry.media.type),
                                modifier = Modifier.width(112.dp),
                            )
                        }
                    }
                }
            }
        }
        if (!artworkAtTop) {
            // Keeps the clock readable once the list scrolls under it.
            Spacer(
                Modifier
                    .fillMaxWidth()
                    .windowInsetsTopHeight(WindowInsets.statusBars)
                    .background(MaterialTheme.colorScheme.background),
            )
        }
        SnackbarHost(
            hostState = snackbar,
            modifier = Modifier.align(Alignment.BottomCenter),
        )
    }
}

private fun ContinueWatchingItem.canWatch(today: LocalDate): Boolean {
    if (!entry.media.type.hasEpisodes) return true
    val next = nextEpisode ?: return false
    return next.airDate == null || !next.airDate.isAfter(today)
}

@Composable
private fun BrandRow(modifier: Modifier = Modifier, action: @Composable () -> Unit) {
    Row(modifier = modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        SeenlyMark(Modifier.size(34.dp))
        Spacer(Modifier.width(10.dp))
        Text(
            text = stringResource(R.string.wordmark),
            style = MaterialTheme.typography.headlineSmall,
            modifier = Modifier.weight(1f),
        )
        action()
    }
}

/** The reason to open the app: what to watch next, and one button to say it is done. */
@Composable
private fun NextUp(
    item: ContinueWatchingItem,
    today: LocalDate,
    onOpen: () -> Unit,
    onSeen: () -> Unit,
    onSearch: () -> Unit,
) {
    val media = item.entry.media
    CompositionLocalProvider(LocalContentColor provides OnArtwork) {
        Box(Modifier.fillMaxWidth()) {
            ArtworkBackdrop(media.posterUrl ?: media.backdropUrl)
            Column(
                Modifier
                    .fillMaxWidth()
                    .statusBarsPadding(),
            ) {
                BrandRow(Modifier.padding(start = 20.dp, end = 12.dp, top = 12.dp)) {
                    ArtworkIconButton(
                        icon = Icons.Rounded.Search,
                        description = stringResource(R.string.nav_discover),
                        onClick = onSearch,
                    )
                }
                Spacer(Modifier.height(150.dp))
                Column(Modifier.padding(horizontal = 20.dp)) {
                    Text(
                        text = media.title,
                        style = MaterialTheme.typography.displaySmall,
                        maxLines = 3,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier
                            .clickable(onClickLabel = stringResource(R.string.open_details), onClick = onOpen)
                            .semantics { heading() },
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = nextLabel(item, today),
                        style = MaterialTheme.typography.bodyLarge,
                        color = OnArtworkQuiet,
                    )
                    if (item.seasonTotal > 0) {
                        Spacer(Modifier.height(12.dp))
                        SeasonSegments(watched = item.seasonWatched, total = item.seasonTotal)
                    }
                    Spacer(Modifier.height(18.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        if (item.canWatch(today)) {
                            SeenButton(
                                label = stringResource(
                                    if (item.nextEpisode != null) R.string.mark_seen else R.string.mark_movie_seen,
                                ),
                                doneLabel = stringResource(R.string.seen_done),
                                onSeen = onSeen,
                                modifier = Modifier.weight(1f),
                            )
                            Spacer(Modifier.width(10.dp))
                            ArtworkIconButton(
                                icon = Icons.Rounded.Info,
                                description = stringResource(R.string.open_details),
                                onClick = onOpen,
                                container = DarkSurfaceContainerHighest,
                                modifier = Modifier.size(54.dp),
                            )
                        } else {
                            Button(onClick = onOpen, modifier = Modifier.heightIn(min = 54.dp)) {
                                Text(stringResource(R.string.open_details))
                            }
                        }
                    }
                    Spacer(Modifier.height(12.dp))
                }
            }
        }
    }
}

/** One segment per episode; a plain line when a season is too long for that. */
@Composable
private fun SeasonSegments(watched: Int, total: Int) {
    val description = stringResource(R.string.episodes_watched_of, watched, total)
    val spoken = Modifier.clearAndSetSemantics { contentDescription = description }
    if (total > MAX_SEASON_SEGMENTS) {
        ProgressLine(watched.toFloat() / total, spoken)
        return
    }
    Row(spoken.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        repeat(total) { index ->
            val color = when {
                index < watched -> Coral
                index == watched -> OnArtwork
                else -> Color(0xFF6A5D6E)
            }
            Box(
                Modifier
                    .weight(1f)
                    .height(8.dp)
                    .background(color, CircleShape),
            )
        }
    }
}

@Composable
private fun nextLabel(item: ContinueWatchingItem, today: LocalDate): String {
    val next = item.nextEpisode
    if (next == null) {
        return stringResource(
            if (item.entry.media.type.hasEpisodes) R.string.home_no_next_episode else R.string.movie_label,
        )
    }
    val place = placeLabel(item.seasonNumber, next.number) ?: stringResource(R.string.next_episode)
    if (item.canWatch(today) || next.airDate == null) return place
    return "$place · ${stringResource(R.string.home_airs, next.airDate.formatMedium())}"
}

@Composable
private fun AlsoWatchingRow(
    item: ContinueWatchingItem,
    today: LocalDate,
    onOpen: () -> Unit,
    onSeen: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val media = item.entry.media
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clickable(onClick = onOpen)
            .padding(start = 20.dp, end = 12.dp, top = 7.dp, bottom = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        PosterImage(
            url = item.nextEpisode?.stillUrl,
            otherwise = listOf(media.backdropUrl, media.posterUrl),
            contentDescription = null,
            modifier = Modifier
                .size(width = 84.dp, height = 58.dp)
                .clip(MaterialTheme.shapes.small),
        )
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(
                text = media.title,
                style = MaterialTheme.typography.titleMedium,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = nextLabel(item, today),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        if (item.canWatch(today)) {
            SeenIconButton(
                description = "${stringResource(R.string.mark_seen)}: ${media.title}",
                onSeen = onSeen,
            )
        }
    }
}

/** Seven days from today; a day with a new episode shows its poster. The whole strip opens the calendar. */
@Composable
private fun NextDays(today: LocalDate, upcoming: List<UpcomingEpisode>, onClick: () -> Unit) {
    val byDay = upcoming.groupBy { it.airDate }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClickLabel = stringResource(R.string.home_calendar), onClick = onClick)
            .padding(horizontal = 20.dp, vertical = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        repeat(7) { offset ->
            val day = today.plusDays(offset.toLong())
            val episode = byDay[day]?.firstOrNull()
            val isToday = offset == 0
            Box(
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = 72.dp)
                    .clip(MaterialTheme.shapes.small)
                    .background(if (isToday) Coral else MaterialTheme.colorScheme.surfaceContainer),
                contentAlignment = Alignment.Center,
            ) {
                if (episode != null && !isToday) {
                    PosterImage(
                        url = episode.posterUrl,
                        contentDescription = null,
                        modifier = Modifier.matchParentSize(),
                    )
                    Box(
                        Modifier
                            .matchParentSize()
                            .background(Color.Black.copy(alpha = 0.55f)),
                    )
                }
                val ink = when {
                    isToday -> OnCoral
                    episode != null -> Color.White
                    else -> MaterialTheme.colorScheme.onSurfaceVariant
                }
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        // Arabic has no short day names; dropping the article keeps them inside the cell.
                        text = day.weekdayNameShort().removePrefix("ال"),
                        style = MaterialTheme.typography.labelSmall,
                        color = ink,
                        maxLines = 1,
                        softWrap = false,
                    )
                    Text(
                        text = formatNumber(day.dayOfMonth),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = ink,
                    )
                }
            }
        }
    }
}

@Composable
private fun UpcomingRow(episode: UpcomingEpisode, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .heightIn(min = 48.dp)
            .padding(horizontal = 20.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(
                text = episode.mediaTitle,
                style = MaterialTheme.typography.titleSmall,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            placeLabel(episode.seasonNumber, episode.episodeNumber)?.let { place ->
                Text(
                    text = place,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        Spacer(Modifier.width(12.dp))
        Text(
            text = episode.airDate.formatMedium(),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}


@Composable
private fun Invitation(title: String, message: String, action: String, onAction: () -> Unit) {
    Column(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp, vertical = 48.dp),
    ) {
        SeenlyMark(Modifier.size(96.dp))
        Spacer(Modifier.height(20.dp))
        Text(title, style = MaterialTheme.typography.displaySmall)
        Spacer(Modifier.height(8.dp))
        Text(
            text = message,
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(20.dp))
        Button(onClick = onAction, modifier = Modifier.heightIn(min = 52.dp)) { Text(action) }
    }
}
