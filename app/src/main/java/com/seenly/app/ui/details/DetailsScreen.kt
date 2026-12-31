package com.seenly.app.ui.details

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.PlaylistAdd
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.seenly.app.AppContainer
import com.seenly.app.R
import com.seenly.app.domain.model.Episode
import com.seenly.app.domain.model.Media
import com.seenly.app.domain.model.MediaCategory
import com.seenly.app.domain.model.ProviderId
import com.seenly.app.domain.model.Season
import com.seenly.app.domain.model.WatchEvent
import com.seenly.app.domain.model.WatchStatus
import com.seenly.app.domain.providers.ProviderMedia
import com.seenly.app.domain.providers.WatchOptions
import com.seenly.app.ui.appErrorText
import com.seenly.app.ui.components.ArtworkBehindStatusBar
import com.seenly.app.ui.components.BlockButton
import com.seenly.app.ui.components.BlockTitle
import com.seenly.app.ui.components.Boxes
import com.seenly.app.ui.components.Cast
import com.seenly.app.ui.components.ConfirmDialog
import com.seenly.app.ui.components.DatePickerModal
import com.seenly.app.ui.components.EmptyState
import com.seenly.app.ui.components.ErrorBanner
import com.seenly.app.ui.components.FactRows
import com.seenly.app.ui.components.LoadingTitlePage
import com.seenly.app.ui.components.ProviderPosterCard
import com.seenly.app.ui.components.ProviderTitleSheet
import com.seenly.app.ui.components.Scores
import com.seenly.app.ui.components.Story
import com.seenly.app.ui.components.TapeBehindStatusBar
import com.seenly.app.ui.components.WhereToWatch
import com.seenly.app.ui.components.displayName
import com.seenly.app.ui.components.scoresOf
import com.seenly.app.ui.formatMedium
import com.seenly.app.ui.formatRelease
import com.seenly.app.ui.seenlyViewModel
import com.seenly.app.ui.tapes.LocalTape
import com.seenly.app.ui.tapes.TapeRow
import com.seenly.app.ui.tapes.tapeColors

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DetailsScreen(
    container: AppContainer,
    mediaId: Long,
    onBack: () -> Unit,
    onOpenMedia: (Long) -> Unit,
    viewModel: DetailsViewModel = seenlyViewModel(key = "details_$mediaId") {
        DetailsViewModel(container, mediaId)
    },
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val errorText = appErrorText(state.error)
    val snackbarHostState = remember { SnackbarHostState() }
    val completionMessage = state.completionNotice?.let { notice ->
        stringResource(R.string.notification_completion_body, notice.title)
    }

    LaunchedEffect(completionMessage) {
        if (completionMessage != null) {
            snackbarHostState.showSnackbar(completionMessage)
            viewModel.dismissCompletion()
        }
    }

    val undoLabel = stringResource(R.string.undo)
    val markText = state.lastMark?.let { mark -> stringResource(R.string.episodes_marked, mark.episodeIds.size) }
    LaunchedEffect(state.lastMark) {
        val mark = state.lastMark ?: return@LaunchedEffect
        val answer = snackbarHostState.showSnackbar(
            message = markText.orEmpty(),
            actionLabel = undoLabel,
            duration = SnackbarDuration.Short,
        )
        if (answer == SnackbarResult.ActionPerformed) viewModel.undo(mark) else viewModel.markShown()
    }

    var showReview by rememberSaveable { mutableStateOf(false) }
    var showEdit by rememberSaveable { mutableStateOf(false) }
    var showDelete by rememberSaveable { mutableStateOf(false) }
    var showReset by rememberSaveable { mutableStateOf(false) }
    var showLists by rememberSaveable { mutableStateOf(false) }
    var showEpisodes by rememberSaveable(mediaId) { mutableStateOf(false) }
    var openEpisodeId by rememberSaveable { mutableStateOf<Long?>(null) }
    var showRewatchDialog by rememberSaveable { mutableStateOf(false) }
    var revealSpoiler by rememberSaveable { mutableStateOf(false) }
    var expandedSeasonId by rememberSaveable(mediaId) { mutableStateOf<Long?>(null) }
    var editingEvent by remember { mutableStateOf<WatchEvent?>(null) }
    var deletingEvent by remember { mutableStateOf<WatchEvent?>(null) }

    LaunchedEffect(state.deleted) {
        if (state.deleted) onBack()
    }
    var followedSeasonId by rememberSaveable(mediaId) { mutableStateOf<Long?>(null) }
    LaunchedEffect(state.summary?.nextEpisode?.seasonId, state.seasons) {
        val selectedIsMissing = state.seasons.none { it.id == expandedSeasonId }
        val nextSeasonId = state.summary?.nextEpisode?.seasonId
            ?.takeIf { id -> state.seasons.any { it.id == id } }
        // Finishing a season opens the next one, unless another season was picked by hand.
        if (selectedIsMissing || (nextSeasonId != null && expandedSeasonId == followedSeasonId)) {
            expandedSeasonId = nextSeasonId ?: state.seasons.firstOrNull()?.id
        }
        followedSeasonId = nextSeasonId
    }

    if (state.loading) {
        LoadingTitlePage()
        return
    }

    val media = state.media
    if (media == null) {
        Column(Modifier.fillMaxSize()) {
            TopAppBar(
                title = {},
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = stringResource(R.string.back))
                    }
                },
            )
            EmptyState(
                icon = Icons.AutoMirrored.Rounded.PlaylistAdd,
                title = stringResource(R.string.error_title_not_found),
                message = stringResource(R.string.details_not_found_message),
            )
        }
        return
    }

    val summary = state.summary
    val status = summary?.status ?: WatchStatus.PLAN_TO_WATCH
    val isMovie = !media.type.hasEpisodes
    val episodeById = state.episodes.associateBy { it.id }
    val seasonById = state.seasons.associateBy { it.id }
    val selectedSeason = state.seasons.firstOrNull { it.id == expandedSeasonId }
        ?: state.seasons.firstOrNull()
    val selectedSeasonEpisodes = selectedSeason
        ?.let { season -> state.episodes.filter { it.seasonId == season.id } }
        .orEmpty()

    val historyGroups = remember(state.history, state.episodes) { groupHistory(state.history, episodeById) }
    var openedHistory by rememberSaveable(mediaId) { mutableStateOf<List<Long>?>(null) }
    val openHistory = openGroups(openedHistory, historyGroups)

    val nextId = summary?.nextEpisode?.id
    // Only a title with episodes has the second page; it can be changed into a film.
    val episodesOpen = showEpisodes && !isMovie
    BackHandler(enabled = episodesOpen) { showEpisodes = false }

    val list = rememberLazyListState()
    // Until the picture has gone under the bar.
    val artworkHeight = with(LocalDensity.current) { 170.dp.toPx() }
    val artworkAtTop by remember(artworkHeight) {
        derivedStateOf { list.firstVisibleItemIndex == 0 && list.firstVisibleItemScrollOffset < artworkHeight }
    }
    ArtworkBehindStatusBar(visible = artworkAtTop && !episodesOpen)
    TapeBehindStatusBar(visible = !artworkAtTop || episodesOpen)
    val block = Modifier.padding(horizontal = SIDE)

    LaunchedEffect(media.title, media.posterUrl) { container.tapes.learn(listOf(media.title to (media.posterUrl ?: media.backdropUrl))) }
    CompositionLocalProvider(LocalTape provides tapeColors(media.title)) { Box(Modifier.fillMaxSize()) {
        if (episodesOpen) {
            EpisodesPage(
                title = media.title,
                seasons = state.seasons,
                season = selectedSeason,
                episodes = if (state.seasons.isEmpty()) state.episodes else selectedSeasonEpisodes,
                nextId = nextId,
                today = state.today,
                squares = state.episodeSquares,
                onSquares = viewModel::showEpisodeSquares,
                onSeason = { expandedSeasonId = it },
                onMarkSeason = selectedSeason?.let { { viewModel.markSeasonWatched(it.id) } },
                // A seen episode is never unmarked by one stray tap.
                onMark = { episode ->
                    if (episode.watched || !episode.hasAired(state.today)) openEpisodeId = episode.id else viewModel.markUpTo(episode)
                },
                onOpen = { openEpisodeId = it.id },
                onBack = { showEpisodes = false },
            )
        } else {
            LazyColumn(state = list, modifier = Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 32.dp)) {
                item(key = "header") {
                    InfoHeader(media, state.extras.trailerUrl) {
                        val next = summary?.nextEpisode
                        val number = next?.number
                        when {
                            isMovie && status == WatchStatus.COMPLETED ->
                                AllSeen(stringResource(R.string.seen_done), stringResource(R.string.details_watch_again)) { viewModel.recordRewatch(null) }
                            isMovie -> MainAction(stringResource(R.string.title_seen_film), viewModel::markMovieWatched)
                            next != null && next.hasAired(state.today) -> MainAction(
                                label = if (number != null) stringResource(R.string.title_seen_episode, number) else stringResource(R.string.mark_seen),
                                onSeen = { viewModel.markEpisode(next) },
                            )
                            next == null && summary != null && summary.episodesTotal > 0 -> AllSeen(stringResource(R.string.details_all_episodes_watched))
                        }
                        TitleActions(
                            status = status,
                            rating = media.personalRating,
                            favorite = state.favorite,
                            onStatus = viewModel::setStatus,
                            onRate = { showReview = true },
                            onFavorite = viewModel::toggleFavorite,
                            onLists = { showLists = true },
                        )
                    }
                }
                if (errorText != null) {
                    item(key = "error") {
                        ErrorBanner(message = errorText, onDismiss = viewModel::dismissError)
                    }
                }
                if (!isMovie) {
                    item(key = "episodes") {
                        Column(block) {
                            summary?.nextEpisode?.let { next ->
                                NextBlock(
                                    next = next,
                                    season = seasonById[next.seasonId],
                                    today = state.today,
                                    backdrop = media.backdropUrl ?: media.posterUrl,
                                    onOpen = { openEpisodeId = next.id },
                                    modifier = Modifier.padding(top = 16.dp),
                                )
                            }
                            Seasons(
                                inOrder = media.type.category == MediaCategory.ANIME,
                                seasons = state.seasons,
                                episodes = state.episodes,
                                onOpen = { id ->
                                    if (id != null) expandedSeasonId = id
                                    showEpisodes = true
                                },
                                onRefresh = viewModel::refreshMetadata,
                            )
                        }
                    }
                }
                // What a film's page is opened for stands first.
                if (isMovie) whereToWatch(state.extras.watch, block)
                item(key = "ratings") {
                    Scores(
                        scoresOf(
                            imdb = media.imdbRating,
                            critics = media.rottenTomatoesRating,
                            audience = media.rottenTomatoesAudience,
                            mal = media.malRating,
                            anilist = media.providerScore?.takeIf { media.metadataSource == ProviderId.ANILIST },
                        ),
                        block,
                    )
                }
                media.synopsis?.takeIf { it.isNotBlank() }?.let { story ->
                    item(key = "story") { Story(story, block) }
                }
                if (!isMovie) whereToWatch(state.extras.watch, block)
                item(key = "cast") {
                    val voices = media.type.category == MediaCategory.ANIME
                    Cast(state.extras.cast, stringResource(if (voices) R.string.title_voices else R.string.extras_cast), block)
                }
                item(key = "facts") {
                    val facts = factsOf(media)
                    if (facts.isNotEmpty()) {
                        Column(block) {
                            BlockTitle(stringResource(R.string.title_facts))
                            FactRows(facts)
                        }
                    }
                }
                item(key = "yours") {
                    BlockTitle(stringResource(R.string.title_yours), block)
                    val dates = listOfNotNull(
                        summary?.startDate?.let { stringResource(R.string.details_started) to it.formatMedium() },
                        summary?.completionDate?.let { stringResource(R.string.details_completed) to it.formatMedium() },
                    )
                    FactRows(dates, block.padding(bottom = 6.dp))
                    ReviewSection(
                        media = media,
                        revealSpoiler = revealSpoiler,
                        onToggleSpoiler = { revealSpoiler = !revealSpoiler },
                        onEdit = { showReview = true },
                    )
                    RewatchCard(
                        count = summary?.rewatchCount ?: 0,
                        onEdit = { showRewatchDialog = true },
                    )
                }
                history(
                    groups = historyGroups,
                    isMovie = isMovie,
                    open = openHistory,
                    onToggle = { id -> openedHistory = if (id in openHistory) openHistory - id else openHistory + id },
                    episodeById = episodeById,
                    seasonById = seasonById,
                    onEditDate = { editingEvent = it },
                    onDelete = { deletingEvent = it },
                )
                if (state.extras.related.isNotEmpty()) {
                    item(key = "related") { MoreLikeThis(state.extras.related, viewModel::openRelated, block) }
                }
                item(key = "source") { Sources(media, state.extras.fromTmdb, block.padding(top = 24.dp)) }
            }

            InfoBar(title = media.title.takeIf { !artworkAtTop }, onBack = onBack) { close ->
                if (media.metadataSource != null && media.metadataSource != ProviderId.MANUAL) {
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.details_refresh)) },
                        leadingIcon = { Icon(Icons.Rounded.Refresh, contentDescription = null) },
                        onClick = { close(); viewModel.refreshMetadata() },
                    )
                }
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.details_edit_title)) },
                    leadingIcon = { Icon(Icons.Rounded.Edit, contentDescription = null) },
                    onClick = { close(); showEdit = true },
                )
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.details_reset_progress)) },
                    leadingIcon = { Icon(Icons.Rounded.RestartAlt, contentDescription = null) },
                    onClick = { close(); showReset = true },
                )
                DropdownMenuItem(
                    text = { Text(text = stringResource(R.string.delete), color = MaterialTheme.colorScheme.error) },
                    leadingIcon = { Icon(Icons.Rounded.Delete, contentDescription = null, tint = MaterialTheme.colorScheme.error) },
                    onClick = { close(); showDelete = true },
                )
            }
        }

        SnackbarHost(
            hostState = snackbarHostState,
            modifier = Modifier.align(Alignment.BottomCenter),
        )
    } }

    state.episodes.firstOrNull { it.id == openEpisodeId }?.let { episode ->
        val close = { openEpisodeId = null }
        // The next episode always follows the furthest seen one, so an earlier one cannot be it.
        val inOrder = state.seasons.flatMap { season -> state.episodes.filter { it.seasonId == season.id } }
        val laterSeen = inOrder.dropWhile { it.id != episode.id }.any { it.watched }
        EpisodeSheet(
            episode = episode,
            onDismiss = close,
            onOnlyThis = { close(); viewModel.markEpisode(episode) },
            onUpToHere = { close(); viewModel.markUpTo(episode) },
            onSetNext = if (laterSeen) {
                null
            } else {
                { close(); viewModel.setCurrentEpisode(episode.id) }
            },
            onUnsee = { close(); viewModel.unmarkEpisode(episode) },
            onWatchAgain = { close(); viewModel.recordRewatch(episode.id) },
        )
    }

    state.related?.let { related ->
        ProviderTitleSheet(
            item = related.item,
            details = related.details,
            loading = related.loading,
            busy = related.adding,
            error = related.error,
            libraryId = related.libraryId,
            onAdd = viewModel::addRelated,
            onOpenInLibrary = { id ->
                viewModel.closeRelated()
                onOpenMedia(id)
            },
            onDismissError = viewModel::dismissRelatedError,
            onDismiss = viewModel::closeRelated,
        )
    }

    if (showReview) {
        ReviewDialog(
            media = media,
            onDismiss = { showReview = false },
            onSave = { rating, review, spoiler, notes ->
                viewModel.savePersonalInfo(rating, review, spoiler, notes)
                showReview = false
            },
        )
    }

    if (showEdit) {
        EditTitleDialog(
            media = media,
            onDismiss = { showEdit = false },
            onSave = { title, type, seasons, episodes, runtime ->
                viewModel.updateLocalInfo(title, type, seasons, episodes, runtime)
                showEdit = false
            },
        )
    }

    if (showLists) {
        ListPickerDialog(
            lists = state.lists.filter { it.smartFilter?.name != "PLAN_TO_WATCH" },
            memberships = state.memberships,
            onToggle = viewModel::toggleListMembership,
            onDismiss = { showLists = false },
        )
    }

    if (showDelete) {
        ConfirmDialog(
            title = stringResource(R.string.details_delete_title),
            text = stringResource(R.string.details_delete_message),
            confirmLabel = stringResource(R.string.delete),
            destructive = true,
            onConfirm = {
                showDelete = false
                viewModel.deleteTitle()
            },
            onDismiss = { showDelete = false },
        )
    }

    if (showReset) {
        ConfirmDialog(
            title = stringResource(R.string.details_reset_title),
            text = stringResource(R.string.details_reset_message),
            confirmLabel = stringResource(R.string.details_reset_progress),
            destructive = true,
            onConfirm = {
                showReset = false
                viewModel.resetProgress()
            },
            onDismiss = { showReset = false },
        )
    }

    if (showRewatchDialog) {
        RewatchDialog(
            currentCount = summary?.rewatchCount ?: 0,
            onDismiss = { showRewatchDialog = false },
            onSave = { count ->
                showRewatchDialog = false
                viewModel.setRewatchCount(count)
            },
        )
    }

    editingEvent?.let { event ->
        DatePickerModal(
            initialDate = event.localDate,
            onConfirm = { date ->
                viewModel.updateEventDate(event.id, date)
                editingEvent = null
            },
            onDismiss = { editingEvent = null },
        )
    }

    deletingEvent?.let { event ->
        ConfirmDialog(
            title = stringResource(R.string.details_delete_event_title),
            text = stringResource(R.string.details_delete_event_message),
            confirmLabel = stringResource(R.string.delete),
            destructive = true,
            onConfirm = {
                viewModel.deleteEvent(event.id)
                deletingEvent = null
            },
            onDismiss = { deletingEvent = null },
        )
    }
}

private fun LazyListScope.whereToWatch(watch: WatchOptions?, modifier: Modifier) {
    if (watch != null) item(key = "watch") { WhereToWatch(watch, modifier) }
}

/** Each season as a tape, filled as far as it was seen. [onOpen] gets the season, or null for all. */
@Composable
private fun Seasons(inOrder: Boolean, seasons: List<Season>, episodes: List<Episode>, onOpen: (Long?) -> Unit, onRefresh: () -> Unit) {
    if (episodes.isEmpty()) {
        BlockTitle(stringResource(R.string.details_no_episodes_title))
        Text(stringResource(R.string.details_no_episodes_message), style = MaterialTheme.typography.bodyMedium)
        BlockButton(stringResource(R.string.details_refresh), onRefresh, Modifier.padding(top = 8.dp))
        return
    }
    BlockTitle(
        text = stringResource(if (inOrder && seasons.size > 1) R.string.title_in_order else R.string.seasons),
        note = stringResource(R.string.episodes_watched_of, episodes.count { it.watched }, episodes.size),
    )
    val bySeason = remember(episodes) { episodes.groupBy { it.seasonId } }
    Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
        seasons.forEach { season ->
            val own = bySeason[season.id].orEmpty()
            val seen = own.count { it.watched }
            TapeRow(
                name = seasonLabel(season),
                detail = season.ownTitle,
                note = if (own.isEmpty()) stringResource(R.string.season_not_announced) else countOf(seen, own.size),
                part = if (own.isEmpty()) 0f else seen / own.size.toFloat(),
                onClick = { onOpen(season.id) },
            )
        }
        BlockButton(stringResource(R.string.title_all_episodes), onClick = { onOpen(null) })
    }
}

@Composable
private fun factsOf(media: Media): List<Pair<String, String>> {
    val film = !media.type.hasEpisodes
    val comma = stringResource(R.string.list_comma)
    return listOfNotNull(
        media.directorNames.takeIf { it.isNotEmpty() }?.let { stringResource(R.string.title_director) to it.joinToString(comma) },
        media.studio?.takeIf { it.isNotBlank() }?.let {
            stringResource(if (media.type.category == MediaCategory.ANIME) R.string.title_studio else R.string.title_made_by) to it
        },
        media.genres.takeIf { it.isNotEmpty() }?.let { stringResource(R.string.title_genres) to it.joinToString(comma) },
        media.releaseDate?.let { stringResource(if (film) R.string.title_released else R.string.title_first_shown) to it.formatRelease() },
    )
}

@Composable
private fun MoreLikeThis(related: List<ProviderMedia>, onOpen: (ProviderMedia) -> Unit, modifier: Modifier) {
    var all by rememberSaveable { mutableStateOf(false) }
    Column(modifier) {
        BlockTitle(stringResource(R.string.title_more_like_this))
        Boxes(if (all) related else related.take(6), columns = 3, gap = 8) { item, box ->
            ProviderPosterCard(item = item, onClick = { onOpen(item) }, onAdd = null, added = false, modifier = box)
        }
        if (related.size > 6 && !all) BlockButton(stringResource(R.string.show_more), onClick = { all = true }, modifier = Modifier.padding(top = 8.dp))
    }
}

@Composable
private fun Sources(media: Media, fromTmdb: Boolean, modifier: Modifier) {
    val source = media.metadataSource?.takeIf { it != ProviderId.MANUAL }
    val lines = if (source == null) {
        listOf(stringResource(R.string.details_source_manual))
    } else {
        listOf(
            stringResource(R.string.details_metadata_source, source.displayName()),
            stringResource(R.string.details_metadata_note),
            stringResource(R.string.details_provider_attribution),
        ) + listOfNotNull(
            stringResource(R.string.extras_source).takeIf { fromTmdb },
            stringResource(R.string.rating_source_note).takeIf { media.ratingsUpdatedAt != null },
        )
    }
    Column(modifier) {
        lines.forEach { Text(it, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
    }
}
