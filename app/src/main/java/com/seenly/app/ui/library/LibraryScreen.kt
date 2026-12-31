package com.seenly.app.ui.library

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Explore
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.seenly.app.AppContainer
import com.seenly.app.R
import com.seenly.app.domain.model.LibraryEntry
import com.seenly.app.domain.model.LibraryFilter
import com.seenly.app.domain.model.LibrarySort
import com.seenly.app.domain.model.MediaCategory
import com.seenly.app.domain.model.MediaType
import com.seenly.app.domain.model.WatchStatus
import com.seenly.app.ui.appErrorText
import com.seenly.app.ui.components.ChoicePill
import com.seenly.app.ui.components.EmptyState
import com.seenly.app.ui.components.ErrorBanner
import com.seenly.app.ui.components.LoadingPosters
import com.seenly.app.ui.components.PosterMinWidth
import com.seenly.app.ui.components.MediaCard
import com.seenly.app.ui.components.PageHeader
import com.seenly.app.ui.components.PillRow
import com.seenly.app.ui.components.RoundButton
import com.seenly.app.ui.components.SearchField
import com.seenly.app.ui.components.Shelf
import com.seenly.app.ui.components.categoryLabel
import com.seenly.app.ui.components.categoryOrder
import com.seenly.app.ui.components.mediaTypeLabel
import com.seenly.app.ui.components.watchStatusLabel
import com.seenly.app.ui.formatNumber
import com.seenly.app.ui.formatRating
import com.seenly.app.ui.navigation.OnTabAgain
import com.seenly.app.ui.seenlyViewModel
import kotlin.math.roundToInt

private const val ON_SHELF = 15

private val shelfOrder = listOf(
    WatchStatus.WATCHING,
    WatchStatus.PLAN_TO_WATCH,
    WatchStatus.COMPLETED,
    WatchStatus.ON_HOLD,
    WatchStatus.DROPPED,
)

@Composable
fun LibraryScreen(
    container: AppContainer,
    onOpenMedia: (Long) -> Unit,
    onAddManual: () -> Unit,
    onDiscover: () -> Unit,
    viewModel: LibraryViewModel = seenlyViewModel { LibraryViewModel(container) },
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    var showFilters by rememberSaveable { mutableStateOf(false) }
    var searching by rememberSaveable { mutableStateOf(false) }
    val openStatus = state.filter.statuses.singleOrNull()
    val filters = activeFilterCount(state.filter)
    val errorText = appErrorText(state.error)

    val grid = rememberLazyGridState()
    OnTabAgain { if (openStatus != null) viewModel.showStatus(null) else grid.animateScrollToItem(0) }

    BackHandler(enabled = searching || openStatus != null) {
        if (searching) {
            searching = false
            viewModel.setQuery("")
        } else {
            viewModel.showStatus(null)
        }
    }

    Column(Modifier.fillMaxSize()) {
        PageHeader(
            title = openStatus?.let { watchStatusLabel(it) } ?: stringResource(R.string.library_title),
            onBack = if (openStatus != null) ({ viewModel.showStatus(null) }) else null,
        ) {
            RoundButton(
                icon = Icons.Rounded.Search,
                description = stringResource(R.string.search_library),
                highlighted = searching,
                onClick = {
                    if (searching) viewModel.setQuery("")
                    searching = !searching
                },
            )
            RoundButton(
                icon = Icons.Rounded.Tune,
                description = if (filters > 0) {
                    stringResource(R.string.filters_count, filters)
                } else {
                    stringResource(R.string.library_filter_sort)
                },
                highlighted = filters > 0,
                onClick = { showFilters = true },
            )
            RoundButton(
                icon = Icons.Rounded.Add,
                description = stringResource(R.string.add_manual_title),
                onClick = onAddManual,
            )
        }

        if (errorText != null) {
            ErrorBanner(message = errorText)
        }
        if (searching) {
            val focus = remember { FocusRequester() }
            LaunchedEffect(Unit) { focus.requestFocus() }
            SearchField(
                value = state.filter.query,
                onValueChange = viewModel::setQuery,
                placeholder = stringResource(R.string.search_library),
                modifier = Modifier
                    .padding(horizontal = 20.dp, vertical = 4.dp)
                    .focusRequester(focus),
            )
        }
        if (state.allEntries.isNotEmpty()) {
            PillRow {
                item {
                    ChoicePill(
                        label = stringResource(R.string.all),
                        selected = state.filter.types.isEmpty(),
                        onClick = { viewModel.setTypes(emptySet()) },
                    )
                }
                items(categoryOrder) { category ->
                    ChoicePill(
                        label = categoryLabel(category),
                        selected = state.category == category,
                        onClick = { viewModel.setTypes(category.types) },
                    )
                }
            }
        }

        when {
            state.loading -> LoadingPosters(rows = 4, modifier = Modifier.padding(horizontal = 20.dp, vertical = 12.dp))
            state.allEntries.isEmpty() -> EmptyState(
                icon = Icons.Rounded.Explore,
                title = stringResource(R.string.empty_library_title),
                message = stringResource(R.string.empty_library_message),
                actionLabel = stringResource(R.string.discover_title),
                onAction = onDiscover,
            )
            state.entries.isEmpty() -> EmptyState(
                icon = Icons.Rounded.Search,
                title = stringResource(R.string.empty_filter_title),
                message = stringResource(R.string.empty_filter_message),
                actionLabel = stringResource(R.string.clear_filters),
                onAction = viewModel::clearAll,
            )
            state.shelves -> StatusShelves(
                entries = state.entries,
                onOpenMedia = onOpenMedia,
                onOpenStatus = viewModel::showStatus,
            )
            else -> LazyVerticalGrid(
                state = grid,
                columns = GridCells.Adaptive(minSize = PosterMinWidth),
                contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 12.dp, bottom = 24.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalArrangement = Arrangement.spacedBy(18.dp),
            ) {
                items(state.entries, key = { it.media.id }) { entry ->
                    MediaCard(
                        entry = entry,
                        onClick = { onOpenMedia(entry.media.id) },
                        subtitle = if (openStatus == null) watchStatusLabel(entry.status) else shelfNote(entry),
                    )
                }
            }
        }
    }

    if (showFilters) {
        FilterSheet(
            state = state,
            onDismiss = { showFilters = false },
            onSort = viewModel::setSort,
            onTypes = viewModel::setTypes,
            onGenres = viewModel::setGenres,
            onRating = viewModel::setMinimumRating,
            onClear = viewModel::clearFilters,
        )
    }
}

@Composable
private fun StatusShelves(
    entries: List<LibraryEntry>,
    onOpenMedia: (Long) -> Unit,
    onOpenStatus: (WatchStatus) -> Unit,
) {
    val byStatus = remember(entries) { entries.groupBy { it.status } }
    val list = rememberLazyListState()
    OnTabAgain { list.animateScrollToItem(0) }
    LazyColumn(state = list, contentPadding = PaddingValues(top = 8.dp, bottom = 24.dp)) {
        shelfOrder.forEach { status ->
            val titles = byStatus[status].orEmpty()
            if (titles.isEmpty()) return@forEach
            item(key = status.name) {
                val wide = status == WatchStatus.WATCHING
                Column(Modifier.padding(bottom = 20.dp)) {
                    ShelfHeader(status = status, count = titles.size, onClick = { onOpenStatus(status) })
                    Shelf {
                        items(titles.take(ON_SHELF), key = { it.media.id }) { entry ->
                            MediaCard(
                                entry = entry,
                                onClick = { onOpenMedia(entry.media.id) },
                                subtitle = shelfNote(entry),
                                modifier = Modifier.width(if (wide) 148.dp else 112.dp),
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ShelfHeader(status: WatchStatus, count: Int, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(role = Role.Button, onClick = onClick)
            .heightIn(min = 48.dp)
            .padding(horizontal = 20.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = watchStatusLabel(status),
            style = MaterialTheme.typography.titleLarge,
            modifier = Modifier.semantics { heading() },
        )
        Spacer(Modifier.width(10.dp))
        Text(
            text = formatNumber(count),
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.weight(1f),
        )
        Text(
            text = stringResource(R.string.view_all),
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.primary,
        )
    }
}

/** The one fact worth knowing about a title, given its shelf. */
@Composable
private fun shelfNote(entry: LibraryEntry): String {
    val rating = formatRating(entry.media.personalRating)
    val underway = entry.status == WatchStatus.WATCHING || entry.status == WatchStatus.ON_HOLD
    return when {
        underway && entry.episodesTotal > 0 ->
            stringResource(R.string.progress_of, entry.episodesWatched, entry.episodesTotal)
        entry.status == WatchStatus.COMPLETED && rating != null -> "★ $rating"
        else -> mediaTypeLabel(entry.media.type)
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
private fun FilterSheet(
    state: LibraryUiState,
    onDismiss: () -> Unit,
    onSort: (LibrarySort) -> Unit,
    onTypes: (Set<MediaType>) -> Unit,
    onGenres: (Set<String>) -> Unit,
    onRating: (Double?) -> Unit,
    onClear: () -> Unit,
) {
    val filter = state.filter
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = MaterialTheme.colorScheme.background,
    ) {
        Column(
            Modifier
                .weight(1f, fill = false)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp),
        ) {
            FilterGroup(stringResource(R.string.sort)) {
                LibrarySort.entries.forEach { sort ->
                    ChoicePill(sortLabel(sort), selected = sort == state.sort, onClick = { onSort(sort) })
                }
            }
            FilterGroup(stringResource(R.string.filter_types)) {
                MediaType.entries.forEach { type ->
                    ChoicePill(
                        label = mediaTypeLabel(type),
                        selected = type in filter.types,
                        onClick = { onTypes(filter.types.toggle(type)) },
                        role = Role.Checkbox,
                    )
                }
            }
            if (state.genres.isNotEmpty()) {
                FilterGroup(stringResource(R.string.filter_genres)) {
                    state.genres.forEach { genre ->
                        ChoicePill(
                            label = genre,
                            selected = genre in filter.genres,
                            onClick = { onGenres(filter.genres.toggle(genre)) },
                            role = Role.Checkbox,
                        )
                    }
                }
            }
            Text(
                text = filter.minimumRating?.let {
                    stringResource(R.string.filter_min_rating, formatRating(it).orEmpty())
                } ?: stringResource(R.string.filter_any_rating),
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.padding(top = 16.dp),
            )
            Slider(
                value = (filter.minimumRating ?: 0.0).toFloat(),
                onValueChange = { value ->
                    // Half points, the same steps ratings use.
                    onRating(((value * 2).roundToInt() / 2.0).takeIf { it > 0 })
                },
                valueRange = 0f..10f,
                steps = 19,
            )
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 20.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (activeFilterCount(filter) > 0) {
                TextButton(onClick = onClear) { Text(stringResource(R.string.clear_filters)) }
                Spacer(Modifier.width(8.dp))
            }
            Button(
                onClick = onDismiss,
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = 52.dp),
            ) { Text(pluralStringResource(R.plurals.filter_show, state.entries.size, state.entries.size)) }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun FilterGroup(title: String, choices: @Composable () -> Unit) {
    Text(
        text = title,
        style = MaterialTheme.typography.titleMedium,
        modifier = Modifier.padding(bottom = 8.dp),
    )
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) { choices() }
    Spacer(Modifier.height(20.dp))
}

private fun <T> Set<T>.toggle(item: T): Set<T> = if (item in this) this - item else this + item

@Composable
private fun sortLabel(sort: LibrarySort): String = stringResource(
    when (sort) {
        LibrarySort.RECENTLY_ADDED -> R.string.sort_recently_added
        LibrarySort.RECENTLY_WATCHED -> R.string.sort_recently_watched
        LibrarySort.TITLE_ASC -> R.string.sort_title_asc
        LibrarySort.TITLE_DESC -> R.string.sort_title_desc
        LibrarySort.RATING_DESC -> R.string.sort_rating_desc
        LibrarySort.RELEASE_DATE_DESC -> R.string.sort_release_desc
    },
)

private fun activeFilterCount(filter: LibraryFilter): Int =
    listOf(filter.types.isNotEmpty(), filter.genres.isNotEmpty(), filter.minimumRating != null).count { it }
