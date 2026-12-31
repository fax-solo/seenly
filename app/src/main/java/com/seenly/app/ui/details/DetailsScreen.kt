package com.seenly.app.ui.details

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.PlaylistAdd
import androidx.compose.material.icons.rounded.ArrowDropDown
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Replay
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.seenly.app.AppContainer
import com.seenly.app.R
import com.seenly.app.domain.model.Episode
import com.seenly.app.domain.model.Media
import com.seenly.app.domain.model.MediaList
import com.seenly.app.domain.model.MediaType
import com.seenly.app.domain.model.ProviderId
import com.seenly.app.domain.model.WatchEvent
import com.seenly.app.domain.model.WatchStatus
import com.seenly.app.ui.appErrorText
import com.seenly.app.ui.components.ArtworkBehindStatusBar
import com.seenly.app.ui.components.ConfirmDialog
import com.seenly.app.ui.components.DatePickerModal
import com.seenly.app.ui.components.EmptyState
import com.seenly.app.ui.components.ErrorBanner
import com.seenly.app.ui.components.ExtrasHeading
import com.seenly.app.ui.components.LoadingTitlePage
import com.seenly.app.ui.components.ProviderPosterCard
import com.seenly.app.ui.components.ProviderTitleSheet
import com.seenly.app.ui.components.QuietButton
import com.seenly.app.ui.components.RatingStars
import com.seenly.app.ui.components.Shelf
import com.seenly.app.ui.components.SurfaceCard
import com.seenly.app.ui.components.TitleExtrasSection
import com.seenly.app.ui.components.displayName
import com.seenly.app.ui.components.mediaListName
import com.seenly.app.ui.components.mediaTypeLabel
import com.seenly.app.ui.formatMedium
import com.seenly.app.ui.formatRating
import com.seenly.app.ui.seenlyViewModel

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
    var showAllEpisodes by rememberSaveable(mediaId) { mutableStateOf(false) }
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
    val tabs = if (isMovie) TitleTab.entries - TitleTab.EPISODES else TitleTab.entries
    var openTab by rememberSaveable(mediaId) { mutableStateOf(tabs.first()) }
    // A title can be changed from a series into a film.
    val tab = openTab.takeIf { it in tabs } ?: tabs.first()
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

    val list = rememberLazyListState()
    // Until the title beside the poster reaches the buttons.
    val artworkHeight = with(LocalDensity.current) { 110.dp.toPx() }
    val artworkAtTop by remember(artworkHeight) {
        derivedStateOf { list.firstVisibleItemIndex == 0 && list.firstVisibleItemScrollOffset < artworkHeight }
    }
    ArtworkBehindStatusBar(visible = artworkAtTop)
    val columns = (LocalConfiguration.current.screenWidthDp / 74).coerceIn(4, 12)
    val gridEpisodes = if (state.seasons.isEmpty()) state.episodes else selectedSeasonEpisodes
    val nextId = summary?.nextEpisode?.id
    val pictures = remember(gridEpisodes) { gridEpisodes.any { !it.stillUrl.isNullOrBlank() } }
    val shownEpisodes = when {
        showAllEpisodes -> gridEpisodes
        state.episodeSquares -> gridEpisodes.aroundNext(columns, rows = 6, longerThan = 60)
        else -> gridEpisodes.aroundNext(columns = 1, rows = 10, longerThan = 15)
    }

    Box(Modifier.fillMaxSize()) {
        LazyColumn(state = list, modifier = Modifier.fillMaxSize()) {
            item(key = "header") {
                TitleHeader(media)
            }
            item(key = "actions") {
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
            if (errorText != null) {
                item(key = "error") {
                    ErrorBanner(message = errorText, onDismiss = viewModel::dismissError)
                }
            }
            item(key = "next") {
                Column(Modifier.padding(start = 20.dp, end = 20.dp, top = 16.dp)) {
                    if (isMovie) {
                        MovieAction(
                            watched = status == WatchStatus.COMPLETED,
                            onSeen = viewModel::markMovieWatched,
                            onWatchAgain = { viewModel.recordRewatch(null) },
                        )
                    } else {
                        NextEpisode(
                            summary = summary,
                            season = summary?.nextEpisode?.let { seasonById[it.seasonId] },
                            today = state.today,
                            backdrop = media.backdropUrl,
                            onSeen = { summary?.nextEpisode?.let(viewModel::markEpisode) },
                        )
                    }
                }
            }

            item(key = "tabs") {
                TitleTabs(tabs, selected = tab, onSelect = { openTab = it })
            }

            if (tab == TitleTab.EPISODES && state.episodes.isNotEmpty()) {
                if (state.seasons.size > 1) {
                    item(key = "seasons") {
                        SeasonTabs(
                            seasons = state.seasons,
                            selectedId = selectedSeason?.id,
                            onSelect = {
                                expandedSeasonId = it
                                showAllEpisodes = false
                            },
                        )
                    }
                }
                if (gridEpisodes.isEmpty()) {
                    item(key = "season_empty") {
                        Text(
                            text = stringResource(R.string.details_season_not_aired),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 20.dp, vertical = 12.dp),
                        )
                    }
                } else {
                    item(key = "season_progress") {
                        SeasonProgress(
                            episodes = gridEpisodes,
                            today = state.today,
                            onMarkSeason = selectedSeason?.let { { viewModel.markSeasonWatched(it.id) } },
                            squares = state.episodeSquares,
                            onSquares = viewModel::showEpisodeSquares,
                        )
                    }
                    // A seen episode is never unmarked by one stray tap.
                    val onMark = { episode: Episode ->
                        if (episode.watched || !episode.hasAired(state.today)) {
                            openEpisodeId = episode.id
                        } else {
                            viewModel.markUpTo(episode)
                        }
                    }
                    if (state.episodeSquares) {
                        items(shownEpisodes.chunked(columns), key = { "row_${it.first().id}" }) { row ->
                            EpisodeCells(
                                episodes = row,
                                columns = columns,
                                nextId = nextId,
                                today = state.today,
                                onTap = onMark,
                                onHold = { openEpisodeId = it.id },
                            )
                        }
                    } else {
                        items(shownEpisodes, key = { "episode_${it.id}" }) { episode ->
                            EpisodeRow(
                                episode = episode,
                                isNext = episode.id == nextId,
                                today = state.today,
                                pictures = pictures,
                                onOpen = { openEpisodeId = episode.id },
                                onMark = { onMark(episode) },
                            )
                        }
                    }
                    if (shownEpisodes.size < gridEpisodes.size) {
                        item(key = "show_all") {
                            TextButton(
                                onClick = { showAllEpisodes = true },
                                modifier = Modifier.padding(horizontal = 12.dp),
                            ) {
                                Text(stringResource(R.string.details_show_all_episodes, gridEpisodes.size))
                            }
                        }
                    }
                }
            } else if (tab == TitleTab.EPISODES) {
                item(key = "no_episodes") {
                    Column(Modifier.padding(horizontal = 20.dp, vertical = 8.dp)) {
                        Text(
                            text = stringResource(R.string.details_no_episodes_title),
                            style = MaterialTheme.typography.titleMedium,
                        )
                        Text(
                            text = stringResource(R.string.details_no_episodes_message),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Spacer(Modifier.height(10.dp))
                        QuietButton(onClick = viewModel::refreshMetadata) {
                            Icon(Icons.Rounded.Refresh, contentDescription = null)
                            Spacer(Modifier.width(8.dp))
                            Text(stringResource(R.string.details_refresh))
                        }
                    }
                }
            }

            if (tab == TitleTab.ABOUT) {
                media.synopsis?.takeIf { it.isNotBlank() }?.let { synopsis ->
                    item(key = "synopsis") {
                        SynopsisSection(synopsis = synopsis)
                    }
                }
                if (media.genres.size > 3) {
                    item(key = "genres") {
                        Text(
                            text = media.genres.joinToString(" · "),
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.tertiary,
                            modifier = Modifier.padding(horizontal = 20.dp, vertical = 6.dp),
                        )
                    }
                }
                if (!state.extras.isEmpty) {
                    item(key = "extras") {
                        TitleExtrasSection(state.extras, side = 20.dp, modifier = Modifier.padding(top = 12.dp))
                    }
                }
                if (state.extras.related.isNotEmpty()) {
                    item(key = "related") {
                        Column(Modifier.padding(top = 16.dp)) {
                            ExtrasHeading(stringResource(R.string.related_titles), Modifier.padding(horizontal = 20.dp, vertical = 4.dp))
                            Shelf {
                                items(state.extras.related, key = { "related_${it.provider}_${it.externalId}" }) { item ->
                                    ProviderPosterCard(
                                        item = item,
                                        onClick = { viewModel.openRelated(item) },
                                        onAdd = null,
                                        added = false,
                                        modifier = Modifier.width(112.dp),
                                    )
                                }
                            }
                        }
                    }
                }
                item(key = "source") {
                    val source = media.metadataSource?.takeIf { it != ProviderId.MANUAL }
                    val lines = if (source == null) {
                        listOf(stringResource(R.string.details_source_manual))
                    } else {
                        listOf(
                            stringResource(R.string.details_metadata_source, source.displayName()),
                            stringResource(R.string.details_metadata_note),
                            stringResource(R.string.details_provider_attribution),
                        ) + listOfNotNull(
                            stringResource(R.string.extras_source).takeIf { state.extras.fromTmdb },
                            stringResource(R.string.rating_source_note).takeIf { media.ratingsUpdatedAt != null },
                        )
                    }
                    Column(Modifier.padding(start = 20.dp, end = 20.dp, top = 16.dp, bottom = 32.dp)) {
                        lines.forEach { line ->
                            Text(
                                text = line,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }

            if (tab == TitleTab.ACTIVITY) {
                item(key = "review") {
                    ReviewSection(
                        media = media,
                        revealSpoiler = revealSpoiler,
                        onToggleSpoiler = { revealSpoiler = !revealSpoiler },
                        onEdit = { showReview = true },
                    )
                }
                item(key = "rewatches") {
                    RewatchCard(
                        count = summary?.rewatchCount ?: 0,
                        onEdit = { showRewatchDialog = true },
                    )
                }
                summary?.let { progress ->
                    if (progress.startDate != null || progress.completionDate != null) {
                        item(key = "dates") {
                            Column(Modifier.padding(horizontal = 20.dp, vertical = 10.dp)) {
                                progress.startDate?.let { DateLine(stringResource(R.string.details_started), it) }
                                progress.completionDate?.let { DateLine(stringResource(R.string.details_completed), it) }
                            }
                        }
                    }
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
                item(key = "end") { Spacer(Modifier.height(32.dp)) }
            }
        }

        TitleBar(
            title = media.title.takeIf { !artworkAtTop },
            onBack = onBack,
        ) { close ->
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
                text = {
                    Text(text = stringResource(R.string.delete), color = MaterialTheme.colorScheme.error)
                },
                leadingIcon = {
                    Icon(
                        Icons.Rounded.Delete,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.error,
                    )
                },
                onClick = { close(); showDelete = true },
            )
        }

        SnackbarHost(
            hostState = snackbarHostState,
            modifier = Modifier.align(Alignment.BottomCenter),
        )
    }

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

@Composable
internal fun SectionTitle(title: String, trailing: String? = null) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(text = title, style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
        if (trailing != null) {
            Text(
                text = trailing,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun RewatchCard(
    count: Int,
    onEdit: () -> Unit,
) {
    SurfaceCard(modifier = Modifier.padding(horizontal = 20.dp, vertical = 6.dp)) {
        TextBesideButton(
            text = {
                Column {
                    Text(
                        text = stringResource(R.string.details_rewatch_title),
                        style = MaterialTheme.typography.titleMedium,
                    )
                    Text(
                        text = stringResource(R.string.details_rewatch_count, count),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            },
            button = {
                OutlinedButton(onClick = onEdit) {
                    Icon(Icons.Rounded.Replay, contentDescription = null)
                    Spacer(Modifier.width(6.dp))
                    Text(stringResource(R.string.details_set_rewatch_count))
                }
            },
        )
    }
}

@Composable
private fun RewatchDialog(
    currentCount: Int,
    onDismiss: () -> Unit,
    onSave: (Int) -> Unit,
) {
    var input by rememberSaveable(currentCount) { mutableStateOf(currentCount.toString()) }
    val parsed = input.toIntOrNull()
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.details_rewatch_title)) },
        text = {
            Column {
                Text(
                    text = stringResource(R.string.details_rewatch_message),
                    style = MaterialTheme.typography.bodyMedium,
                )
                Spacer(Modifier.height(12.dp))
                OutlinedTextField(
                    value = input,
                    onValueChange = { value ->
                        if (value.length <= 3 && value.all(Char::isDigit)) input = value
                    },
                    label = { Text(stringResource(R.string.details_rewatch_hint)) },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true,
                )
            }
        },
        confirmButton = {
            TextButton(
                enabled = parsed != null && parsed in 0..100,
                onClick = { parsed?.let(onSave) },
            ) {
                Text(stringResource(R.string.save))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.cancel))
            }
        },
    )
}

@Composable
private fun SynopsisSection(synopsis: String) {
    var expanded by rememberSaveable { mutableStateOf(false) }
    var cut by remember(synopsis) { mutableStateOf(false) }
    Column(Modifier.padding(horizontal = 20.dp, vertical = 6.dp)) {
        Text(
            text = synopsis,
            // Often in English, also when the app is in Arabic.
            style = MaterialTheme.typography.bodyLarge.copy(textDirection = TextDirection.Content),
            onTextLayout = { if (!expanded) cut = it.hasVisualOverflow },
            maxLines = if (expanded) Int.MAX_VALUE else 6,
            overflow = TextOverflow.Ellipsis,
        )
        if (cut || expanded) {
            // The label, not its touch area, starts at the margin.
            TextButton(onClick = { expanded = !expanded }, modifier = Modifier.offset(x = (-12).dp)) {
                Text(
                    stringResource(
                        if (expanded) R.string.show_less else R.string.show_more,
                    ),
                )
            }
        }
    }
}

@Composable
private fun ReviewSection(
    media: Media,
    revealSpoiler: Boolean,
    onToggleSpoiler: () -> Unit,
    onEdit: () -> Unit,
) {
    val hasReview = !media.review.isNullOrBlank()
    val hasNotes = !media.personalNotes.isNullOrBlank()
    if (!hasReview && !hasNotes && media.personalRating == null) {
        SurfaceCard(modifier = Modifier.padding(horizontal = 20.dp, vertical = 6.dp)) {
            TextBesideButton(
                text = {
                    Column(Modifier.padding(end = 8.dp)) {
                        Text(
                            text = stringResource(R.string.details_review),
                            style = MaterialTheme.typography.titleMedium,
                        )
                        Text(
                            text = stringResource(R.string.details_review_empty),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                },
                button = {
                    OutlinedButton(onClick = onEdit) { Text(stringResource(R.string.details_write_review)) }
                },
            )
        }
        return
    }

    SurfaceCard(modifier = Modifier.padding(horizontal = 20.dp, vertical = 6.dp)) {
        Column {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = stringResource(R.string.details_review),
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.weight(1f),
                )
                TextButton(onClick = onEdit) {
                    Text(stringResource(R.string.edit))
                }
            }
            RatingStars(media.personalRating)
            if (hasReview) {
                Spacer(Modifier.height(6.dp))
                if (media.reviewIsSpoiler && !revealSpoiler) {
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceVariant,
                        shape = MaterialTheme.shapes.medium,
                    ) {
                        Column(Modifier.padding(12.dp)) {
                            Text(
                                text = stringResource(R.string.details_spoiler_warning),
                                style = MaterialTheme.typography.bodyMedium,
                            )
                            TextButton(onClick = onToggleSpoiler) {
                                Text(stringResource(R.string.details_show_spoiler))
                            }
                        }
                    }
                } else {
                    Text(
                        text = media.review.orEmpty(),
                        style = MaterialTheme.typography.bodyMedium.copy(textDirection = TextDirection.Content),
                    )
                    if (media.reviewIsSpoiler) {
                        TextButton(onClick = onToggleSpoiler) {
                            Text(stringResource(R.string.details_hide_spoiler))
                        }
                    }
                }
            }
            if (hasNotes) {
                Spacer(Modifier.height(6.dp))
                Text(
                    text = stringResource(R.string.details_notes),
                    style = MaterialTheme.typography.titleSmall,
                )
                Text(
                    text = media.personalNotes.orEmpty(),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            media.reviewUpdatedAt?.let { updated ->
                Spacer(Modifier.height(6.dp))
                Text(
                    text = stringResource(
                        R.string.details_review_updated,
                        java.time.Instant.ofEpochMilli(updated)
                            .atZone(java.time.ZoneId.systemDefault())
                            .toLocalDate()
                            .formatMedium(),
                    ),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun ReviewDialog(
    media: Media,
    onDismiss: () -> Unit,
    onSave: (Double?, String?, Boolean, String?) -> Unit,
) {
    var hasRating by remember { mutableStateOf(media.personalRating != null) }
    var rating by remember { mutableFloatStateOf((media.personalRating ?: 7.0).toFloat()) }
    var review by remember { mutableStateOf(media.review.orEmpty()) }
    var spoiler by remember { mutableStateOf(media.reviewIsSpoiler) }
    var notes by remember { mutableStateOf(media.personalNotes.orEmpty()) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.details_review)) },
        text = {
            Column(
                Modifier
                    .heightIn(max = 520.dp)
                    .verticalScroll(rememberScrollState()),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = stringResource(R.string.details_rating),
                        style = MaterialTheme.typography.titleSmall,
                        modifier = Modifier.weight(1f),
                    )
                    if (hasRating) {
                        Text(
                            text = "${formatRating(rating.toDouble())} / 10",
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.primary,
                        )
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Switch(
                        checked = hasRating,
                        onCheckedChange = { checked -> hasRating = checked },
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = if (hasRating) {
                            stringResource(R.string.details_rating)
                        } else {
                            stringResource(R.string.details_no_rating)
                        },
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
                if (hasRating) {
                    Slider(
                        value = rating,
                        onValueChange = { rating = it },
                        valueRange = 0f..10f,
                        steps = 19,
                    )
                }
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = review,
                    onValueChange = { review = it },
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 120.dp),
                    label = { Text(stringResource(R.string.details_review)) },
                    placeholder = { Text(stringResource(R.string.details_review_hint)) },
                    minLines = 4,
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = stringResource(R.string.details_spoiler),
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.weight(1f),
                    )
                    Switch(checked = spoiler, onCheckedChange = { spoiler = it })
                }
                OutlinedTextField(
                    value = notes,
                    onValueChange = { notes = it },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text(stringResource(R.string.details_notes)) },
                    placeholder = { Text(stringResource(R.string.details_notes_hint)) },
                    minLines = 2,
                )
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    onSave(
                        if (hasRating) rating.toDouble() else null,
                        review.trim().takeIf { it.isNotEmpty() },
                        spoiler,
                        notes.trim().takeIf { it.isNotEmpty() },
                    )
                },
            ) { Text(stringResource(R.string.save)) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) }
        },
    )
}

@Composable
private fun EditTitleDialog(
    media: Media,
    onDismiss: () -> Unit,
    onSave: (String, MediaType, Int?, Int?, Int?) -> Unit,
) {
    var title by remember { mutableStateOf(media.title) }
    var type by remember { mutableStateOf(media.type) }
    var seasons by remember { mutableStateOf(media.totalSeasons?.toString().orEmpty()) }
    var episodes by remember { mutableStateOf(media.totalEpisodes?.toString().orEmpty()) }
    var runtime by remember { mutableStateOf(media.runtimeMinutes?.toString().orEmpty()) }
    var typeMenu by remember { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.details_edit_title)) },
        text = {
            Column(
                Modifier
                    .heightIn(max = 520.dp)
                    .verticalScroll(rememberScrollState()),
            ) {
                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text(stringResource(R.string.details_title)) },
                    singleLine = true,
                )
                Spacer(Modifier.height(8.dp))
                Box {
                    OutlinedButton(
                        onClick = { typeMenu = true },
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(mediaTypeLabel(type), modifier = Modifier.weight(1f))
                        Icon(Icons.Rounded.ArrowDropDown, contentDescription = null)
                    }
                    DropdownMenu(expanded = typeMenu, onDismissRequest = { typeMenu = false }) {
                        MediaType.entries.forEach { option ->
                            DropdownMenuItem(
                                text = { Text(mediaTypeLabel(option)) },
                                onClick = {
                                    type = option
                                    typeMenu = false
                                },
                            )
                        }
                    }
                }
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = seasons,
                    onValueChange = { value -> seasons = value.filter { it.isDigit() } },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text(stringResource(R.string.details_total_seasons)) },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true,
                )
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = episodes,
                    onValueChange = { value -> episodes = value.filter { it.isDigit() } },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text(stringResource(R.string.details_total_episodes)) },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true,
                )
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = runtime,
                    onValueChange = { value -> runtime = value.filter { it.isDigit() } },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text(stringResource(R.string.details_runtime_minutes)) },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true,
                )
                Spacer(Modifier.height(6.dp))
                Text(
                    text = stringResource(R.string.details_local_edit_note),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    onSave(
                        title,
                        type,
                        seasons.toIntOrNull(),
                        episodes.toIntOrNull(),
                        runtime.toIntOrNull(),
                    )
                },
                enabled = title.isNotBlank(),
            ) { Text(stringResource(R.string.save)) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) }
        },
    )
}

@Composable
private fun ListPickerDialog(
    lists: List<MediaList>,
    memberships: Set<Long>,
    onToggle: (Long, Boolean) -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.details_add_to_list)) },
        text = {
            if (lists.isEmpty()) {
                Text(stringResource(R.string.lists_empty_title))
            } else {
                Column(
                    Modifier
                        .heightIn(max = 420.dp)
                        .verticalScroll(rememberScrollState()),
                ) {
                    lists.forEach { list ->
                        val member = list.id in memberships
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { onToggle(list.id, member) }
                                .padding(vertical = 2.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Checkbox(
                                checked = member,
                                onCheckedChange = { onToggle(list.id, member) },
                            )
                            Column(Modifier.weight(1f)) {
                                Text(mediaListName(list), style = MaterialTheme.typography.bodyMedium)
                                if (list.description != null) {
                                    Text(
                                        text = list.description,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.done)) }
        },
    )
}
