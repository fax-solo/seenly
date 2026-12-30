package com.seenly.app.ui.you

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.PlaylistPlay
import androidx.compose.material.icons.rounded.Backup
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.Computer
import androidx.compose.material.icons.rounded.EmojiEvents
import androidx.compose.material.icons.rounded.RateReview
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.seenly.app.AppContainer
import com.seenly.app.BuildConfig
import com.seenly.app.R
import com.seenly.app.domain.model.ActivityItem
import com.seenly.app.domain.statistics.monthSummary
import com.seenly.app.domain.statistics.recentMonths
import com.seenly.app.ui.appErrorText
import com.seenly.app.ui.components.ErrorBanner
import com.seenly.app.ui.components.PageHeader
import com.seenly.app.ui.components.PosterImage
import com.seenly.app.ui.components.RoundButton
import com.seenly.app.ui.components.SectionHeader
import com.seenly.app.ui.components.Shelf
import com.seenly.app.ui.components.placeLabel
import com.seenly.app.ui.formatMedium
import com.seenly.app.ui.formatRating
import com.seenly.app.ui.seenlyViewModel
import java.time.YearMonth
import kotlinx.coroutines.flow.take

/** What you watched, month by month, and the way to every page that is not a tab. */
@Composable
fun YouScreen(
    container: AppContainer,
    onOpenMedia: (Long) -> Unit,
    onOpenLists: () -> Unit,
    onOpenCalendar: () -> Unit,
    onOpenGoals: () -> Unit,
    onOpenReviews: () -> Unit,
    onOpenPcSync: () -> Unit,
    onOpenBackup: () -> Unit,
    onOpenSettings: () -> Unit,
    viewModel: YouViewModel = seenlyViewModel { YouViewModel(container) },
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val snapshot = state.snapshot
    var monthsBack by rememberSaveable { mutableIntStateOf(0) }
    val errorText = appErrorText(state.error)
    val links = listOf(
        PageLink(Icons.AutoMirrored.Rounded.PlaylistPlay, stringResource(R.string.lists_title), onOpenLists),
        PageLink(Icons.Rounded.EmojiEvents, stringResource(R.string.goals_title), onOpenGoals),
        PageLink(Icons.Rounded.CalendarMonth, stringResource(R.string.calendar_title), onOpenCalendar),
        PageLink(Icons.Rounded.RateReview, stringResource(R.string.reviews_title), onOpenReviews),
        PageLink(Icons.Rounded.Computer, stringResource(R.string.sync_title), onOpenPcSync),
        PageLink(Icons.Rounded.Backup, stringResource(R.string.backup_title), onOpenBackup),
    )

    if (state.loading) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
        return
    }

    val thisMonth = YearMonth.from(state.today)
    val firstMonth = snapshot.firstActivityDate?.let { YearMonth.from(it) } ?: thisMonth
    val shown = thisMonth.minusMonths(monthsBack.toLong())
    val summary = remember(snapshot, shown) { snapshot.monthSummary(shown) }

    LazyColumn(modifier = Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 24.dp)) {
        item(key = "title") {
            PageHeader(title = stringResource(R.string.nav_you)) {
                RoundButton(Icons.Rounded.Settings, stringResource(R.string.settings_title), onOpenSettings)
            }
        }
        if (errorText != null) {
            item(key = "error") { ErrorBanner(message = errorText) }
        }
        item(key = "hours") {
            MonthHero(
                summary = summary,
                current = monthsBack == 0,
                onPrevious = if (shown > firstMonth) ({ monthsBack++ }) else null,
                onNext = if (monthsBack > 0) ({ monthsBack-- }) else null,
            )
        }
        item(key = "month") {
            Spacer(Modifier.height(16.dp))
            MonthCircles(summary, state.today)
        }
        if (summary.categories.isNotEmpty()) {
            item(key = "split") {
                Spacer(Modifier.height(24.dp))
                MonthSplit(summary)
            }
        }
        if (state.recent.isNotEmpty()) {
            section("recent", R.string.home_recently_watched) {
                Shelf {
                    items(state.recent, key = { it.eventId }) { activity ->
                        RecentCard(activity = activity, onClick = { onOpenMedia(activity.mediaId) })
                    }
                }
            }
        }
        item(key = "links") {
            Spacer(Modifier.height(20.dp))
            LinkGrid(links)
        }
        if (snapshot.totalViewings > 0) {
            section("year", R.string.stats_monthly) { YearBars(snapshot.recentMonths(thisMonth)) }
        }
        if (snapshot.hasData) {
            section("all", R.string.you_all_time) { AllTime(snapshot) }
        }
        if (snapshot.genreDistribution.isNotEmpty()) {
            section("genres", R.string.stats_genres) { GenreBars(snapshot.genreDistribution.take(6)) }
        }
        if (state.goals.isNotEmpty()) {
            item(key = "goals") {
                SectionHeader(
                    title = stringResource(R.string.stats_goals),
                    actionLabel = stringResource(R.string.stats_view_goals),
                    onAction = onOpenGoals,
                    modifier = Modifier.padding(top = 20.dp),
                )
                state.goals.forEach { GoalLine(it) }
            }
        }
        if (snapshot.highestRated.isNotEmpty()) {
            section("rated", R.string.stats_highest_rated) {
                Shelf {
                    items(snapshot.highestRated, key = { it.mediaId }) { rated ->
                        TitleCard(
                            title = rated.title,
                            posterUrl = rated.posterUrl,
                            notes = listOf("★ ${formatRating(rated.rating).orEmpty()}"),
                            onClick = { onOpenMedia(rated.mediaId) },
                        )
                    }
                }
            }
        }
        item(key = "about") { About() }
    }
}

private fun LazyListScope.section(key: String, title: Int, content: @Composable () -> Unit) {
    item(key = key) {
        SectionHeader(title = stringResource(title), modifier = Modifier.padding(top = 20.dp))
        content()
    }
}

@Composable
private fun RecentCard(activity: ActivityItem, onClick: () -> Unit) = TitleCard(
    title = activity.mediaTitle,
    posterUrl = activity.posterUrl,
    notes = listOf(
        placeLabel(activity.seasonNumber, activity.episodeNumber) ?: stringResource(R.string.movie_label),
        activity.localDate.formatMedium(),
    ),
    onClick = onClick,
)

@Composable
private fun TitleCard(title: String, posterUrl: String?, notes: List<String>, onClick: () -> Unit) {
    Column(
        Modifier
            .width(112.dp)
            .clickable(onClick = onClick),
    ) {
        PosterImage(
            url = posterUrl,
            contentDescription = null,
            modifier = Modifier
                .size(width = 112.dp, height = 160.dp)
                .clip(MaterialTheme.shapes.medium),
        )
        Text(
            text = title,
            style = MaterialTheme.typography.titleSmall,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(top = 8.dp),
        )
        notes.forEach { note ->
            Text(
                text = note,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

private class PageLink(val icon: ImageVector, val label: String, val open: () -> Unit)

@Composable
private fun LinkGrid(links: List<PageLink>) {
    Column(
        modifier = Modifier.padding(horizontal = 20.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        links.chunked(2).forEach { pair ->
            Row(
                modifier = Modifier.height(IntrinsicSize.Min),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                pair.forEach { link ->
                    Surface(
                        onClick = link.open,
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight(),
                        color = MaterialTheme.colorScheme.surfaceContainer,
                        shape = MaterialTheme.shapes.medium,
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 56.dp)
                                .padding(horizontal = 16.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(
                                link.icon,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(22.dp),
                            )
                            Spacer(Modifier.width(10.dp))
                            Text(link.label, style = MaterialTheme.typography.labelLarge)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun About() {
    Column(
        modifier = Modifier.padding(start = 20.dp, end = 20.dp, top = 32.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        listOf(
            stringResource(R.string.more_about_body),
            stringResource(R.string.more_attribution_body),
            stringResource(R.string.more_version, BuildConfig.VERSION_NAME),
        ).forEach { line ->
            Text(
                text = line,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}
