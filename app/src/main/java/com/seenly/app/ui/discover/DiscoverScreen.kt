package com.seenly.app.ui.discover

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items as gridItems
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.items as lazyItems
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Explore
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.layout
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.offset
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.seenly.app.AppContainer
import com.seenly.app.R
import com.seenly.app.ui.appErrorText
import com.seenly.app.ui.components.ChoicePill
import com.seenly.app.ui.components.EmptyState
import com.seenly.app.ui.components.ErrorBanner
import com.seenly.app.ui.components.LoadingPosters
import com.seenly.app.ui.components.PosterMinWidth
import com.seenly.app.ui.components.NothingLoaded
import com.seenly.app.ui.components.PillRow
import com.seenly.app.ui.components.ProviderPosterCard
import com.seenly.app.ui.components.ProviderTitleSheet
import com.seenly.app.ui.components.QuietButton
import com.seenly.app.ui.components.SearchField
import com.seenly.app.ui.components.SectionHeader
import com.seenly.app.ui.components.Shelf
import com.seenly.app.ui.components.categoryLabel
import com.seenly.app.ui.components.categoryOrder
import com.seenly.app.ui.recommendations.RecommendationDeck
import com.seenly.app.ui.recommendations.RecommendationDeckViewModel
import com.seenly.app.ui.recommendations.RecommendationDetailsSheet
import com.seenly.app.ui.navigation.OnTabAgain
import com.seenly.app.ui.seenlyViewModel

@Composable
fun DiscoverScreen(
    container: AppContainer,
    onOpenTitle: (Long) -> Unit,
    onOpenRecommendations: () -> Unit,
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

    val browsing = !state.isSearch
    val showSeasonal = browsing && state.category == null && state.seasonal.isNotEmpty()
    // Offline, one message is enough, and it must not wait below an empty card.
    val nothingLoaded = error != null && state.results.isEmpty()
    val showDeck = browsing && !(deck.cards.isEmpty() && (deck.error != null || nothingLoaded))

    // The grid would otherwise stay where the last list was left, past the best results.
    val grid = rememberLazyGridState()
    OnTabAgain { grid.animateScrollToItem(0) }
    LaunchedEffect(state.loading, state.isSearch) {
        if (state.loading && state.results.isEmpty()) grid.scrollToItem(0)
    }

    Box(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize()) {
            SearchField(
                value = state.query,
                onValueChange = viewModel::onQueryChange,
                placeholder = stringResource(R.string.discover_search_placeholder),
                onClear = {
                    viewModel.onQueryChange("")
                    viewModel.search()
                },
                onSearch = viewModel::search,
                modifier = Modifier.padding(horizontal = 20.dp, vertical = 12.dp),
            )
            LazyVerticalGrid(
                state = grid,
                columns = GridCells.Adaptive(minSize = PosterMinWidth),
                contentPadding = PaddingValues(start = 20.dp, end = 20.dp, bottom = 24.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalArrangement = Arrangement.spacedBy(18.dp),
                modifier = Modifier.fillMaxSize(),
            ) {
                if (errorText != null && state.results.isNotEmpty()) {
                    item(key = "error", span = { GridItemSpan(maxLineSpan) }) {
                        ErrorBanner(
                            message = errorText,
                            onDismiss = viewModel::dismissError,
                            modifier = Modifier.edgeToEdge(),
                        )
                    }
                }
                if (showDeck) {
                    item(key = "deck", span = { GridItemSpan(maxLineSpan) }) {
                        SectionHeader(
                            title = stringResource(R.string.home_recommendations),
                            actionLabel = stringResource(R.string.view_all).takeIf { deck.cards.isNotEmpty() },
                            onAction = onOpenRecommendations,
                            margin = 0.dp,
                        )
                    }
                    item(key = "deck_cards", span = { GridItemSpan(maxLineSpan) }) {
                        RecommendationDeck(
                            state = deck,
                            onLike = deckViewModel::like,
                            onDislike = deckViewModel::dislike,
                            onSeenBefore = deckViewModel::seenBefore,
                            onOpenDetails = deckViewModel::openDetails,
                            onRetry = deckViewModel::load,
                            onDismissError = deckViewModel::dismissError,
                        )
                    }
                }
                item(key = "categories", span = { GridItemSpan(maxLineSpan) }) {
                    PillRow(Modifier.edgeToEdge()) {
                        item {
                            ChoicePill(
                                label = stringResource(R.string.all),
                                selected = state.category == null,
                                onClick = { viewModel.selectCategory(null) },
                            )
                        }
                        lazyItems(categoryOrder) { category ->
                            ChoicePill(
                                label = categoryLabel(category),
                                selected = state.category == category,
                                onClick = { viewModel.selectCategory(category) },
                            )
                        }
                    }
                }
                if (showSeasonal) {
                    item(key = "season", span = { GridItemSpan(maxLineSpan) }) {
                        Column(Modifier.edgeToEdge()) {
                            SectionHeader(title = stringResource(R.string.discover_this_season))
                            Shelf {
                                lazyItems(state.seasonal, key = { "season_${it.externalId}" }) { item ->
                                    ProviderPosterCard(
                                        item = item,
                                        onClick = { viewModel.openDetails(item) },
                                        onAdd = { state.libraryId(item)?.let(onOpenTitle) ?: viewModel.quickAdd(item) },
                                        added = state.libraryId(item) != null,
                                        adding = item.link in state.adding,
                                        modifier = Modifier.width(124.dp),
                                    )
                                }
                            }
                        }
                    }
                }
                item(key = "results", span = { GridItemSpan(maxLineSpan) }) {
                    SectionHeader(
                        title = stringResource(
                            if (state.isSearch) R.string.discover_results else R.string.discover_trending,
                        ),
                        actionLabel = stringResource(R.string.discover_refresh).takeIf { browsing && !state.loading && error == null },
                        onAction = viewModel::refresh,
                        margin = 0.dp,
                    )
                }
                when {
                    state.results.isNotEmpty() -> {
                        gridItems(state.results, key = { "${it.provider.name}_${it.externalId}" }) { item ->
                            ProviderPosterCard(
                                item = item,
                                onClick = { viewModel.openDetails(item) },
                                onAdd = { state.libraryId(item)?.let(onOpenTitle) ?: viewModel.quickAdd(item) },
                                added = state.libraryId(item) != null,
                                adding = item.link in state.adding,
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                    }
                    state.loading -> item(key = "loading", span = { GridItemSpan(maxLineSpan) }) { LoadingPosters(rows = 3) }
                    error != null -> item(key = "failed", span = { GridItemSpan(maxLineSpan) }) {
                        NothingLoaded(
                            error = error,
                            onRetry = {
                                viewModel.refresh()
                                if (deck.cards.isEmpty()) deckViewModel.load()
                            },
                            modifier = Modifier.edgeToEdge(),
                        )
                    }
                    else -> item(key = "none", span = { GridItemSpan(maxLineSpan) }) {
                        EmptyState(
                            icon = Icons.Rounded.Explore,
                            title = stringResource(R.string.discover_empty_title),
                            message = stringResource(R.string.discover_empty_message),
                            modifier = Modifier.edgeToEdge(),
                        )
                    }
                }
                if (state.loadingMore) {
                    item(key = "more_loading", span = { GridItemSpan(maxLineSpan) }) { LoadingPosters(rows = 1) }
                } else if (state.hasMore && state.results.isNotEmpty()) {
                    item(key = "more", span = { GridItemSpan(maxLineSpan) }) {
                        QuietButton(onClick = viewModel::loadMore, modifier = Modifier.fillMaxWidth()) {
                            Text(stringResource(R.string.discover_load_more))
                        }
                    }
                }
            }
        }
        SnackbarHost(hostState = snackbar, modifier = Modifier.align(Alignment.BottomCenter))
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

/** Takes back the grid's side padding, for rows that scroll to the edge of the screen. */
private fun Modifier.edgeToEdge(): Modifier = layout { measurable, constraints ->
    val extra = 40.dp.roundToPx()
    val placeable = measurable.measure(constraints.offset(horizontal = extra))
    layout(constraints.maxWidth, placeable.height) { placeable.place(-extra / 2, 0) }
}
