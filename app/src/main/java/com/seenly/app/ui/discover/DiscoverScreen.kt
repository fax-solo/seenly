package com.seenly.app.ui.discover

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridScope
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items as gridItems
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Explore
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.layout
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.seenly.app.AppContainer
import com.seenly.app.R
import com.seenly.app.domain.model.ContinueWatchingItem
import com.seenly.app.domain.model.LibraryEntry
import com.seenly.app.ui.appErrorText
import com.seenly.app.ui.components.BlockTitle
import com.seenly.app.ui.components.ChoicePill
import com.seenly.app.ui.components.EdgeButton
import com.seenly.app.ui.components.EmptyState
import com.seenly.app.ui.components.ErrorBanner
import com.seenly.app.ui.components.LoadingCard
import com.seenly.app.ui.components.LoadingPosters
import com.seenly.app.ui.components.LoadingRows
import com.seenly.app.ui.components.NothingLoaded
import com.seenly.app.ui.components.PosterMinWidth
import com.seenly.app.ui.components.ProviderPosterCard
import com.seenly.app.ui.components.ProviderTitleSheet
import com.seenly.app.ui.components.QuietButton
import com.seenly.app.ui.components.SearchField
import com.seenly.app.ui.components.SectionHeader
import com.seenly.app.ui.components.ShortMessage
import com.seenly.app.ui.components.categoryLabel
import com.seenly.app.ui.components.categoryOrder
import com.seenly.app.ui.components.mediaTypeLabel
import com.seenly.app.ui.components.watchStatusLabel
import com.seenly.app.ui.navigation.OnTabAgain
import com.seenly.app.ui.now.ReadyTape
import com.seenly.app.ui.recommendations.RecommendationDeckViewModel
import com.seenly.app.ui.recommendations.RecommendationDetailsSheet
import com.seenly.app.ui.recommendations.deckKey
import com.seenly.app.ui.seenlyViewModel
import java.time.LocalDate

@Composable
fun DiscoverScreen(
    container: AppContainer,
    onOpenTitle: (Long) -> Unit,
    onOpenRecommendations: () -> Unit,
    onAddManual: () -> Unit,
    viewModel: DiscoverViewModel = seenlyViewModel { DiscoverViewModel(container) },
    deckViewModel: RecommendationDeckViewModel = seenlyViewModel { RecommendationDeckViewModel(container) },
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val error = state.error
    val errorText = appErrorText(error)

    LaunchedEffect(state.importedMediaId) {
        val id = state.importedMediaId
        if (id != null) {
            viewModel.consumeImported()
            viewModel.closeDetails()
            onOpenTitle(id)
        }
    }

    val deck by deckViewModel.state.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    val openLabel = stringResource(R.string.open_details)
    val addedText = deck.addedTitle?.let { title ->
        stringResource(if (deck.addedAsSeen) R.string.deck_added_as_seen else R.string.deck_added_to_library, title)
    }
    LaunchedEffect(deck.addedMediaId) {
        val id = deck.addedMediaId ?: return@LaunchedEffect
        // Also when the user leaves the page, so the message does not come back later.
        val answer = try {
            snackbar.showSnackbar(
                message = addedText.orEmpty(),
                actionLabel = openLabel,
                duration = SnackbarDuration.Short,
            )
        } finally {
            deckViewModel.dismissAdded(id)
        }
        if (answer == SnackbarResult.ActionPerformed) onOpenTitle(id)
    }

    val quickAddedText = state.addedTitle?.let { title ->
        stringResource(if (state.addedByLinking) R.string.discover_linked else R.string.deck_added_to_library, title)
    }
    LaunchedEffect(state.addedMediaId) {
        val id = state.addedMediaId ?: return@LaunchedEffect
        // Also when the user leaves the page, so the message does not come back later.
        val answer = try {
            snackbar.showSnackbar(
                message = quickAddedText.orEmpty(),
                actionLabel = openLabel,
                duration = SnackbarDuration.Short,
            )
        } finally {
            viewModel.dismissAdded(id)
        }
        if (answer == SnackbarResult.ActionPerformed) onOpenTitle(id)
    }
    val addErrorText = appErrorText(state.addError)
    LaunchedEffect(addErrorText) {
        if (addErrorText == null) return@LaunchedEffect
        snackbar.showSnackbar(addErrorText)
        viewModel.dismissAddError()
    }

    val marked = state.lastMark
    val undoLabel = stringResource(R.string.undo)
    val markText = marked?.let {
        if (it.episodeNumber != null) stringResource(R.string.episode_marked, it.title, it.episodeNumber) else stringResource(R.string.title_marked, it.title)
    }
    LaunchedEffect(marked) {
        val mark = marked ?: return@LaunchedEffect
        val answer = snackbar.showSnackbar(markText.orEmpty(), undoLabel, duration = SnackbarDuration.Short)
        if (answer == SnackbarResult.ActionPerformed) viewModel.undo(mark) else viewModel.markShown()
    }

    val searching = state.query.isNotBlank()
    var time by rememberSaveable { mutableStateOf(FreeTime.SHORT) }
    var full by rememberSaveable { mutableStateOf(false) }
    var onlySeason by rememberSaveable { mutableStateOf(false) }

    // Popular titles fill up where the suggestions have nothing of that length.
    val picks = remember(time, deck.cards, deck.skipped, deck.dismissed, state.results, state.inLibrary, searching) {
        val more = if (searching) emptyList() else state.results.filter { it.deckKey !in deck.dismissed }
        picksFor(time, (deck.cards + more).filter { state.libraryId(it) == null }, deck.skipped)
    }
    val pick = picks.firstOrNull()
    val pickActions = pick?.let { item ->
        PickActions(
            plan = { deckViewModel.like(item) },
            another = if (picks.size > 1) ({ deckViewModel.skip(item) }) else null,
            open = { deckViewModel.openDetails(item) },
            seenBefore = { deckViewModel.seenBefore(item) },
            notForMe = { deckViewModel.dislike(item) },
        )
    }

    val own = remember(state.query, state.library, state.results, state.inLibrary) {
        val byName = ownTitles(state.query, state.library)
        // The catalogue knows names the shelf does not, such as the original one.
        val byLink = if (searching) state.results.mapNotNull(state::libraryId) else emptyList()
        (byName + state.library.filter { it.media.id in byLink }).distinctBy { it.media.id }
    }

    // The grid would otherwise stay where the last list was left, past the best results.
    val grid = rememberLazyGridState()
    OnTabAgain { grid.animateScrollToItem(0) }
    LaunchedEffect(searching, state.loading) {
        if (state.loading && state.results.isEmpty()) grid.scrollToItem(0)
    }

    val categories = @Composable {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.padding(bottom = 12.dp)) {
            ChoicePill(stringResource(R.string.all), selected = state.category == null && (searching || !onlySeason), onClick = { onlySeason = false; viewModel.selectCategory(null) })
            categoryOrder.forEach { category ->
                ChoicePill(categoryLabel(category), selected = state.category == category, onClick = { onlySeason = false; viewModel.selectCategory(category) })
            }
            if (!searching && state.seasonal.isNotEmpty()) {
                ChoicePill(stringResource(R.string.discover_this_season), selected = onlySeason && state.category == null, onClick = {
                    onlySeason = true
                    if (state.category != null) viewModel.selectCategory(null)
                })
            }
        }
    }

    Box(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize()) {
            SearchField(
                value = state.query,
                onValueChange = viewModel::onQueryChange,
                placeholder = stringResource(R.string.discover_search_placeholder),
                onSearch = {
                    viewModel.keepSearch()
                    viewModel.search()
                },
                modifier = Modifier.padding(horizontal = EDGE.dp, vertical = 12.dp),
            )
            LazyVerticalGrid(
                state = grid,
                columns = GridCells.Adaptive(minSize = PosterMinWidth),
                // Room for a message at the end.
                contentPadding = PaddingValues(start = EDGE.dp, end = EDGE.dp, bottom = 84.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxSize(),
            ) {
                if (searching) {
                    val found = state.results.filter { state.libraryId(it) == null }
                    whole("categories") { categories() }
                    if (own.isNotEmpty()) whole("own_title") { BlockTitle(stringResource(R.string.find_yours), Modifier.lessSpace()) }
                    own.forEach { entry ->
                        whole("own_${entry.media.id}") {
                            OwnTitle(entry, state, onOpen = { viewModel.keepSearch(); onOpenTitle(entry.media.id) }, onSeen = viewModel::markNext)
                        }
                    }
                    if (found.isNotEmpty()) whole("found_title") { BlockTitle(stringResource(R.string.discover_results), if (own.isEmpty()) Modifier.lessSpace() else Modifier) }
                    found.forEach { item ->
                        whole("found_${item.deckKey}") {
                            FoundRow(
                                title = item.title,
                                picture = item.posterUrl,
                                facts = item.shortFacts(),
                                button = stringResource(R.string.find_plan_short),
                                busy = item.link in state.adding,
                                onOpen = { viewModel.keepSearch(); viewModel.openDetails(item) },
                                onButton = { viewModel.keepSearch(); viewModel.quickAdd(item) },
                                modifier = Modifier.padding(bottom = 4.dp),
                            )
                        }
                    }
                    when {
                        state.loading || state.loadingMore -> whole("loading") { LoadingRows() }
                        errorText != null && error != null -> whole("error") {
                            if (own.isEmpty() && found.isEmpty()) NothingLoaded(error, onRetry = viewModel::search) else ErrorBanner(errorText, onDismiss = viewModel::dismissError)
                        }
                        found.isEmpty() && own.isEmpty() -> whole("none") {
                            EmptyState(Icons.Rounded.Explore, stringResource(R.string.discover_empty_title), stringResource(R.string.discover_empty_message))
                        }
                        state.hasMore && found.isNotEmpty() -> whole("more") {
                            QuietButton(onClick = viewModel::loadMore, modifier = Modifier.fillMaxWidth().padding(top = 8.dp)) { Text(stringResource(R.string.discover_load_more)) }
                        }
                    }
                    if (!state.loading) whole("by_hand") { ByHand(onAddManual) }
                    return@LazyVerticalGrid
                }

                if (state.recent.isNotEmpty()) whole("recent") {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        state.recent.forEach { query -> ChoicePill(query, selected = false, role = Role.Button, onClick = { viewModel.onQueryChange(query); viewModel.search() }) }
                        QuietAction(stringResource(R.string.find_forget), viewModel::forgetSearches)
                    }
                }
                val nothing = error != null && state.results.isEmpty() && deck.cards.isEmpty()
                if (!nothing) {
                    whole("time_title") {
                        SectionHeader(
                            title = stringResource(R.string.find_how_long),
                            actionLabel = stringResource(R.string.view_all).takeIf { deck.cards.isNotEmpty() },
                            onAction = onOpenRecommendations,
                            modifier = Modifier.padding(top = 8.dp),
                            margin = 0.dp,
                        )
                    }
                    whole("times") { Times(time) { time = it } }
                    whole("pick") {
                        Column(Modifier.padding(top = 8.dp)) {
                            appErrorText(deck.error)?.takeIf { pick != null }?.let { ErrorBanner(it, onDismiss = deckViewModel::dismissError) }
                            when {
                                pick != null && pickActions != null -> PickCard(pick, deck.links[pick.deckKey]?.title, deck.busy, pickActions, onGrow = { full = true })
                                deck.loading || state.loading -> LoadingCard(Modifier.height(400.dp), MaterialTheme.shapes.medium)
                                else -> Text(
                                    stringResource(R.string.find_nothing_that_long),
                                    style = MaterialTheme.typography.bodyLarge,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.fillMaxWidth().clip(MaterialTheme.shapes.medium).background(MaterialTheme.colorScheme.surfaceContainer).padding(18.dp),
                                )
                            }
                        }
                    }
                }
                whole("trending") {
                    SectionHeader(
                        title = stringResource(R.string.discover_trending),
                        actionLabel = stringResource(R.string.discover_refresh).takeIf { !state.loading && error == null },
                        onAction = viewModel::refresh,
                        modifier = Modifier.padding(top = 16.dp),
                        margin = 0.dp,
                    )
                }
                whole("categories") { categories() }
                val season = onlySeason && state.category == null
                val shown = if (season) state.seasonal else state.results
                if (errorText != null && shown.isNotEmpty()) whole("error") { ErrorBanner(errorText, onDismiss = viewModel::dismissError) }
                gridItems(shown, key = { "${it.provider.name}_${it.externalId}" }) { item ->
                    ProviderPosterCard(
                        item = item,
                        onClick = { viewModel.openDetails(item) },
                        onAdd = { state.libraryId(item)?.let(onOpenTitle) ?: viewModel.quickAdd(item) },
                        added = state.libraryId(item) != null,
                        adding = item.link in state.adding,
                        modifier = Modifier.fillMaxWidth().padding(bottom = 18.dp),
                    )
                }
                when {
                    shown.isEmpty() && state.loading -> whole("loading") { LoadingPosters(rows = 3) }
                    shown.isEmpty() && error != null -> whole("failed") {
                        NothingLoaded(error = error, onRetry = {
                            viewModel.refresh()
                            if (deck.cards.isEmpty()) deckViewModel.load()
                        })
                    }
                    shown.isEmpty() -> whole("none") {
                        EmptyState(Icons.Rounded.Explore, stringResource(R.string.discover_empty_title), stringResource(R.string.discover_empty_message))
                    }
                    state.loadingMore -> whole("more_loading") { LoadingPosters(rows = 1) }
                    state.hasMore && !season -> whole("more") {
                        QuietButton(onClick = viewModel::loadMore, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.discover_load_more)) }
                    }
                }
                if (!state.loading) whole("by_hand") { ByHand(onAddManual) }
            }
        }
        SnackbarHost(snackbar, Modifier.align(Alignment.BottomCenter)) { data ->
            ShortMessage(data.visuals.message, data.visuals.actionLabel.orEmpty(), data::performAction)
        }
    }

    if (full && !searching) {
        // Nothing left to show closes it.
        if (pick != null && pickActions != null) PickFullScreen(pick, deck.links[pick.deckKey]?.title, deck.busy, pickActions, onClose = { full = false })
        else LaunchedEffect(Unit) { full = false }
    }

    RecommendationDetailsSheet(
        state = deck,
        onDismiss = deckViewModel::closeDetails,
        onAdd = { deck.selectedCard?.let(deckViewModel::like) },
        onDismissError = deckViewModel::dismissSelectedError,
    )

    state.selected?.let { selected ->
        ProviderTitleSheet(
            item = selected,
            details = state.selectedDetails,
            loading = state.selectedLoading,
            busy = state.importInProgress,
            error = state.importError,
            libraryId = state.selectedLocalId,
            onAdd = viewModel::requestImport,
            onOpenInLibrary = onOpenTitle,
            onDismissError = viewModel::dismissImportError,
            onDismiss = viewModel::closeDetails,
        )
    }

    if (state.linkCandidate != null) {
        AlertDialog(
            onDismissRequest = viewModel::dismissLinkDialog,
            title = { Text(stringResource(R.string.discover_link_title)) },
            text = { Text(stringResource(R.string.discover_link_message)) },
            confirmButton = {
                TextButton(onClick = { viewModel.confirmLink(true) }) {
                    Text(stringResource(R.string.discover_link_action))
                }
            },
            dismissButton = {
                Row {
                    TextButton(onClick = { viewModel.confirmLink(false) }) {
                        Text(stringResource(R.string.discover_add_as_new))
                    }
                    TextButton(onClick = viewModel::dismissLinkDialog) {
                        Text(stringResource(R.string.cancel))
                    }
                }
            },
        )
    }
}

private const val EDGE = 16

/** An item as wide as the page. */
private fun LazyGridScope.whole(key: String, content: @Composable () -> Unit) = item(key = key, span = { GridItemSpan(maxLineSpan) }) { content() }

/** Right under the choices, a heading needs less room. */
private fun Modifier.lessSpace() = layout { measurable, constraints ->
    val text = measurable.measure(constraints)
    val less = 18.dp.roundToPx().coerceAtMost(text.height)
    layout(text.width, text.height - less) { text.place(0, -less) }
}

/** A title of the user among the search results: the next episode can be marked right there. */
@Composable
private fun OwnTitle(entry: LibraryEntry, state: DiscoverUiState, onOpen: () -> Unit, onSeen: (ContinueWatchingItem) -> Unit) {
    val next = state.ready[entry.media.id]?.takeIf { item ->
        val airs = item.nextEpisode?.airDate
        (item.nextEpisode != null || !entry.media.type.hasEpisodes) && (airs == null || airs <= LocalDate.now())
    }
    if (next != null) {
        ReadyTape(item = next, open = false, poster = true, onTap = onOpen, onSeen = { onSeen(next) }, modifier = Modifier.padding(bottom = 4.dp))
    } else {
        FoundRow(
            title = entry.media.title,
            picture = entry.media.posterUrl,
            facts = "${mediaTypeLabel(entry.media.type)} · ${watchStatusLabel(entry.status)}",
            button = null,
            busy = false,
            onOpen = onOpen,
            onButton = {},
            own = true,
            modifier = Modifier.padding(bottom = 4.dp),
        )
    }
}

@Composable
private fun Times(chosen: FreeTime, onChoose: (FreeTime) -> Unit) {
    val scheme = MaterialTheme.colorScheme
    Row(Modifier.fillMaxWidth().selectableGroup(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        FreeTime.entries.forEach { time ->
            val on = time == chosen
            Box(
                modifier = Modifier
                    .weight(1f)
                    .clip(MaterialTheme.shapes.medium)
                    .background(if (on) scheme.onBackground else scheme.surfaceContainer)
                    .selectable(selected = on, role = Role.RadioButton) { onChoose(time) }
                    .heightIn(min = 52.dp)
                    .padding(horizontal = 6.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = stringResource(
                        when (time) {
                            FreeTime.SHORT -> R.string.find_time_short
                            FreeTime.HOUR -> R.string.find_time_hour
                            FreeTime.FILM -> R.string.find_time_film
                        },
                    ),
                    style = MaterialTheme.typography.titleMedium,
                    color = if (on) scheme.background else scheme.onBackground,
                    textAlign = TextAlign.Center,
                )
            }
        }
    }
}

@Composable
private fun QuietAction(label: String, onClick: () -> Unit) = Box(
    modifier = Modifier.clip(MaterialTheme.shapes.medium).clickable(role = Role.Button, onClick = onClick).heightIn(min = 48.dp).padding(horizontal = 12.dp),
    contentAlignment = Alignment.Center,
) { Text(label, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant) }

@Composable
private fun ByHand(onClick: () -> Unit) = EdgeButton(onClick = onClick, modifier = Modifier.fillMaxWidth().padding(top = 16.dp).heightIn(min = 56.dp)) {
    Text(stringResource(R.string.find_by_hand), textAlign = TextAlign.Center)
}
