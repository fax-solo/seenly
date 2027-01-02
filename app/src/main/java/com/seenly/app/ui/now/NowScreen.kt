package com.seenly.app.ui.now

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Sort
import androidx.compose.material.icons.rounded.AccountCircle
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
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
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.seenly.app.AppContainer
import com.seenly.app.R
import com.seenly.app.domain.model.HomeSectionKey
import com.seenly.app.ui.appErrorText
import com.seenly.app.ui.components.ErrorBanner
import com.seenly.app.ui.components.LoadingRows
import com.seenly.app.ui.components.MainButton
import com.seenly.app.ui.components.QuietButton
import com.seenly.app.ui.components.RoundButton
import com.seenly.app.ui.components.SectionHeader
import com.seenly.app.ui.components.ShortMessage
import com.seenly.app.ui.components.TwoViews
import com.seenly.app.ui.components.mediaTypeLabel
import com.seenly.app.ui.formatComing
import com.seenly.app.ui.navigation.OnTabAgain
import com.seenly.app.ui.seenlyViewModel

private const val COMING_SHOWN = 5
private const val DROPPED_SHOWN = 5

@Composable
fun NowScreen(
    container: AppContainer,
    onOpenMedia: (Long) -> Unit,
    onOpenDiscover: () -> Unit,
    onOpenLibrary: () -> Unit,
    onOpenCalendar: () -> Unit,
    onOpenTracking: () -> Unit,
    onOpenProfile: () -> Unit,
    viewModel: NowViewModel = seenlyViewModel { NowViewModel(container) },
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val errorText = appErrorText(state.error)
    val snackbar = remember { SnackbarHostState() }
    val list = rememberLazyListState()
    var week by rememberSaveable { mutableStateOf(false) }
    var sort by rememberSaveable { mutableStateOf(NowSort.LAST_WATCHED) }
    // The show that is open with its picture; null is the first one.
    var openId by rememberSaveable { mutableStateOf<Long?>(null) }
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
        val answer = snackbar.showSnackbar(markText.orEmpty(), undoLabel, duration = SnackbarDuration.Short)
        if (answer == SnackbarResult.ActionPerformed) viewModel.undo(mark) else viewModel.markShown()
    }
    val droppedText = state.lastDropped?.let { (_, title) -> stringResource(R.string.title_dropped, title) }
    LaunchedEffect(state.lastDropped) {
        val dropped = state.lastDropped ?: return@LaunchedEffect
        val answer = snackbar.showSnackbar(droppedText.orEmpty(), undoLabel, duration = SnackbarDuration.Short)
        if (answer == SnackbarResult.ActionPerformed) viewModel.undoDrop(dropped.first) else viewModel.dropShown()
    }

    if (state.loading) {
        LoadingRows()
        return
    }

    val showReady = HomeSectionKey.CONTINUE_WATCHING in state.sections
    val sorted = remember(state.watching, state.today, sort) { readyToWatch(state.watching, state.today, sort) }
    val places = remember(sort) { Places() }
    val ready = remember(sorted, places) {
        val byId = sorted.associateBy { it.entry.media.id }
        places.keep(sorted.map { it.entry.media.id }).map(byId::getValue)
    }
    val coming = remember(state.upcoming, sorted) { comingSoon(state.upcoming, sorted) }
    val open = openId?.takeIf { id -> ready.any { it.entry.media.id == id } } ?: ready.firstOrNull()?.entry?.media?.id

    Box(Modifier.fillMaxSize()) {
        LazyColumn(
            state = list,
            modifier = Modifier.fillMaxSize(),
            // Room for the message about the last mark.
            contentPadding = PaddingValues(start = 12.dp, end = 12.dp, top = 12.dp, bottom = 84.dp),
        ) {
            item(key = "head") {
                Head(
                    title = when {
                        week -> stringResource(R.string.now_your_week)
                        state.librarySize == 0 -> stringResource(R.string.home_empty_title)
                        ready.isEmpty() || !showReady -> stringResource(R.string.nav_now)
                        else -> pluralStringResource(R.plurals.now_ready_count, ready.size, ready.size)
                    },
                    onOpenTracking = onOpenTracking,
                    onOpenProfile = onOpenProfile,
                )
            }
            if (errorText != null) {
                item(key = "error") { ErrorBanner(message = errorText, onDismiss = viewModel::dismissError) }
            }
            if (state.questions > 0) {
                item(key = "questions") { Questions(state.questions, onOpenTracking) }
            }
            if (state.librarySize == 0) {
                item(key = "welcome") {
                    Invitation(stringResource(R.string.home_empty_message), stringResource(R.string.home_browse_titles), onOpenDiscover)
                }
                return@LazyColumn
            }
            item(key = "views") {
                Row(Modifier.fillMaxWidth().padding(bottom = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                    TwoViews(stringResource(R.string.now_ready), stringResource(R.string.now_week), isSecond = week, onSecond = { week = it })
                    Spacer(Modifier.weight(1f))
                    if (!week && showReady && ready.size > 1) {
                        SortButton(sort) {
                            sort = NowSort.entries[(sort.ordinal + 1) % NowSort.entries.size]
                            openId = null
                        }
                    }
                }
            }
            if (week) {
                week(state, onOpenMedia, onOpenCalendar)
                return@LazyColumn
            }
            if (showReady) {
                if (ready.isEmpty()) {
                    item(key = "idle") {
                        Invitation(
                            message = stringResource(if (state.watching.isEmpty()) R.string.home_idle_message else R.string.now_all_seen),
                            action = stringResource(R.string.view_library),
                            onAction = onOpenLibrary,
                        )
                    }
                }
                items(ready, key = { "ready_${it.entry.media.id}" }) { item ->
                    val id = item.entry.media.id
                    ReadyTape(
                        item = item,
                        open = id == open,
                        onTap = { if (id == open) onOpenMedia(id) else openId = id },
                        onSeen = {
                            // The one that was marked stays open, also when it was open only for being first.
                            openId = open
                            viewModel.markNext(item)
                        },
                        onDrop = {
                            openId = null
                            viewModel.drop(item)
                        },
                        modifier = Modifier.animateItem().padding(bottom = 4.dp),
                    )
                }
            }
            if (HomeSectionKey.UPCOMING_EPISODES in state.sections && coming.isNotEmpty()) {
                item(key = "coming") {
                    SectionHeader(
                        title = stringResource(R.string.calendar_key_coming),
                        actionLabel = stringResource(R.string.calendar_title),
                        onAction = onOpenCalendar,
                        modifier = Modifier.padding(top = 16.dp),
                        margin = 6.dp,
                    )
                }
                items(coming.take(COMING_SHOWN), key = { "coming_${it.mediaId}" }) { episode ->
                    QuietTape(
                        title = episode.mediaTitle,
                        note = episode.airDate.formatComing(state.today),
                        onClick = { onOpenMedia(episode.mediaId) },
                        modifier = Modifier.animateItem().padding(bottom = 4.dp),
                    )
                }
            }
            if (HomeSectionKey.WATCHLIST in state.sections && state.planned.isNotEmpty()) {
                item(key = "planned") {
                    SectionHeader(
                        title = stringResource(R.string.home_watchlist),
                        actionLabel = stringResource(R.string.view_all),
                        onAction = onOpenLibrary,
                        modifier = Modifier.padding(top = 16.dp),
                        margin = 6.dp,
                    )
                }
                items(state.planned, key = { "planned_${it.media.id}" }) { entry ->
                    QuietTape(
                        title = entry.media.title,
                        note = mediaTypeLabel(entry.media.type),
                        onClick = { onOpenMedia(entry.media.id) },
                        modifier = Modifier.animateItem().padding(bottom = 4.dp),
                    )
                }
            }
            if (state.dropped.isNotEmpty()) {
                item(key = "dropped") {
                    SectionHeader(
                        title = stringResource(R.string.status_dropped),
                        actionLabel = stringResource(R.string.see_all),
                        onAction = onOpenLibrary,
                        modifier = Modifier.padding(top = 16.dp),
                        margin = 6.dp,
                    )
                }
                items(state.dropped.take(DROPPED_SHOWN), key = { "dropped_${it.media.id}" }) { entry ->
                    QuietTape(
                        title = entry.media.title,
                        note = mediaTypeLabel(entry.media.type),
                        onClick = { onOpenMedia(entry.media.id) },
                        modifier = Modifier.animateItem().padding(bottom = 4.dp),
                    )
                }
            }
        }
        SnackbarHost(snackbar, Modifier.align(Alignment.BottomCenter)) { data ->
            ShortMessage(data.visuals.message, data.visuals.actionLabel.orEmpty(), data::performAction)
        }
    }
}

/** The order on screen, for as long as the page is open. */
private class Places {
    private var order: List<Long> = emptyList()
    fun keep(now: List<Long>): List<Long> = keepPlaces(order, now).also { order = it }
}

private fun LazyListScope.week(state: NowUiState, onOpenMedia: (Long) -> Unit, onOpenCalendar: () -> Unit) {
    val days = weekAround(state.today, state.recent, state.watching, state.upcoming)
    items(days, key = { "day_${it.date}" }) { day ->
        DayRow(day, isToday = day.date == state.today, onOpenMedia = onOpenMedia, modifier = Modifier.padding(bottom = 12.dp))
    }
    item(key = "calendar") {
        QuietButton(onClick = onOpenCalendar, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.home_calendar)) }
    }
}

@Composable
private fun Head(title: String, onOpenTracking: () -> Unit, onOpenProfile: () -> Unit) {
    Row(Modifier.fillMaxWidth().padding(start = 6.dp, end = 2.dp, bottom = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        val style = MaterialTheme.typography.displaySmall
        // A little smaller rather than broken into two lines, unless large text is on.
        val large = LocalDensity.current.fontScale > 1.15f
        Text(
            text = title,
            style = style,
            autoSize = if (large) null else TextAutoSize.StepBased(minFontSize = 24.sp, maxFontSize = style.fontSize, stepSize = 1.sp),
            maxLines = if (large) Int.MAX_VALUE else 1,
            modifier = Modifier.weight(1f).semantics { heading() },
        )
        IconButton(onClick = onOpenTracking, modifier = Modifier.size(48.dp)) {
            Icon(Icons.Rounded.PlayArrow, contentDescription = stringResource(R.string.tracking_title), modifier = Modifier.size(30.dp))
        }
        RoundButton(Icons.Rounded.AccountCircle, stringResource(R.string.profile_title), onOpenProfile)
    }
}

@Composable
private fun SortButton(sort: NowSort, onNext: () -> Unit) {
    val label = when (sort) {
        NowSort.LAST_WATCHED -> R.string.now_sort_last
        NowSort.LEAST_LEFT -> R.string.now_sort_left
        NowSort.SHORTEST -> R.string.now_sort_short
    }
    Row(
        modifier = Modifier
            .clip(MaterialTheme.shapes.small)
            .clickable(role = Role.Button, onClickLabel = stringResource(R.string.now_sort_change), onClick = onNext)
            .heightIn(min = 48.dp)
            .padding(horizontal = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(Icons.AutoMirrored.Rounded.Sort, contentDescription = null, modifier = Modifier.size(22.dp))
        Spacer(Modifier.width(6.dp))
        Text(stringResource(label), style = MaterialTheme.typography.labelMedium)
    }
}

@Composable
private fun Questions(count: Int, onClick: () -> Unit) = Surface(
    onClick = onClick,
    color = MaterialTheme.colorScheme.surfaceContainer,
    shape = MaterialTheme.shapes.medium,
    modifier = Modifier.fillMaxWidth().padding(bottom = 10.dp),
) {
    Text(
        text = pluralStringResource(R.plurals.tracking_questions, count, count),
        style = MaterialTheme.typography.titleSmall,
        modifier = Modifier.padding(16.dp),
    )
}

@Composable
private fun Invitation(message: String, action: String, onAction: () -> Unit) {
    Column(Modifier.fillMaxWidth().padding(horizontal = 6.dp, vertical = 20.dp)) {
        Text(message, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.height(16.dp))
        MainButton(onClick = onAction, modifier = Modifier.heightIn(min = 52.dp)) { Text(action) }
    }
}
