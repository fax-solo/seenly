package com.seenly.app.ui.you

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AccountCircle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.seenly.app.AppContainer
import com.seenly.app.R
import com.seenly.app.domain.statistics.monthSummary
import com.seenly.app.domain.statistics.recentMonths
import com.seenly.app.ui.appErrorText
import com.seenly.app.ui.appLocale
import com.seenly.app.ui.components.BlockTitle
import com.seenly.app.ui.components.Boxes
import com.seenly.app.ui.components.ErrorBanner
import com.seenly.app.ui.components.LoadingRows
import com.seenly.app.ui.components.RoundButton
import com.seenly.app.ui.formatHoursShort
import com.seenly.app.ui.formatRating
import com.seenly.app.ui.goals.goalUnitLabel
import com.seenly.app.ui.navigation.OnTabAgain
import com.seenly.app.ui.seenlyViewModel
import com.seenly.app.ui.tapes.PictureTape
import com.seenly.app.ui.theme.snug
import java.time.YearMonth
import java.time.format.TextStyle
import kotlinx.coroutines.flow.take

/** What you watched: this month in hours, the last days as tapes, and the way to calendar, lists, goals and reviews. */
@Composable
fun YouScreen(
    container: AppContainer,
    onOpenMedia: (Long) -> Unit,
    onOpenProfile: () -> Unit,
    onOpenLists: () -> Unit,
    onOpenCalendar: () -> Unit,
    onOpenGoals: () -> Unit,
    onOpenReviews: () -> Unit,
    viewModel: YouViewModel = seenlyViewModel { YouViewModel(container) },
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val snapshot = state.snapshot
    var monthsBack by rememberSaveable { mutableIntStateOf(0) }
    var weeksBack by rememberSaveable { mutableIntStateOf(0) }
    val errorText = appErrorText(state.error)
    if (state.loading) {
        LoadingRows()
        return
    }

    val goal = state.goals.firstOrNull()
    val pages = listOf(
        DiaryPage(stringResource(R.string.calendar_title), pluralStringResource(R.plurals.diary_coming, state.coming, state.coming), onOpenCalendar),
        DiaryPage(stringResource(R.string.lists_title), pluralStringResource(R.plurals.diary_lists, state.lists, state.lists), onOpenLists),
        DiaryPage(
            stringResource(R.string.goals_title),
            goal?.let { "${stringResource(R.string.progress_of, it.current, it.goal.target)} ${goalUnitLabel(it.goal.metric)}" } ?: stringResource(R.string.diary_no_goal),
            onOpenGoals,
        ),
        DiaryPage(stringResource(R.string.reviews_title), pluralStringResource(R.plurals.diary_reviews, state.reviews, state.reviews), onOpenReviews),
    )

    val today = state.today
    val thisMonth = YearMonth.from(today)
    val first = snapshot.firstActivityDate ?: today
    val shown = thisMonth.minusMonths(monthsBack.toLong())
    val current = remember(snapshot, thisMonth) { snapshot.monthSummary(thisMonth) }
    val summary = remember(snapshot, shown) { snapshot.monthSummary(shown) }
    val week = remember(snapshot, today, weeksBack) { diaryWeek(snapshot.dailyTitles, today.minusWeeks(weeksBack.toLong())) }

    val list = rememberLazyListState()
    OnTabAgain { list.animateScrollToItem(0) }
    LazyColumn(state = list, modifier = Modifier.fillMaxSize(), contentPadding = PaddingValues(start = EDGE.dp, end = EDGE.dp, top = 12.dp, bottom = 24.dp)) {
        item(key = "hours") {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                val name = thisMonth.month.getDisplayName(TextStyle.FULL_STANDALONE, appLocale())
                Column(Modifier.weight(1f).semantics(mergeDescendants = true) { heading() }) {
                    val style = MaterialTheme.typography.displayLarge
                    Text(stringResource(R.string.you_hours_value, formatHoursShort(current.minutes.toLong())), style = style, modifier = Modifier.snug(style))
                    Text(stringResource(R.string.diary_watched_in, name), style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                RoundButton(Icons.Rounded.AccountCircle, stringResource(R.string.profile_title), onOpenProfile)
            }
        }
        if (errorText != null) {
            item(key = "error") { ErrorBanner(message = errorText) }
        }
        item(key = "week_title") {
            WeekTitle(
                days = week,
                current = weeksBack == 0,
                onEarlier = if (week.first().date > first) ({ weeksBack++ }) else null,
                onLater = if (weeksBack > 0) ({ weeksBack-- }) else null,
            )
        }
        items(week, key = { "day_${it.date.dayOfWeek}" }) { DayTapes(it, onOpenMedia) }
        item(key = "pages") { Boxes(pages, columns = 2, modifier = Modifier.padding(top = 20.dp)) { page, box -> PageBox(page, box) } }

        item(key = "month") {
            MonthTitle(
                summary = summary,
                onPrevious = if (shown > YearMonth.from(first)) ({ monthsBack++ }) else null,
                onNext = if (monthsBack > 0) ({ monthsBack-- }) else null,
            )
            MonthSquares(summary, today)
        }
        if (summary.categories.isNotEmpty()) {
            item(key = "split") {
                Spacer(Modifier.height(20.dp))
                MonthSplit(summary)
            }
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
        if (snapshot.highestRated.isNotEmpty()) {
            section("rated", R.string.stats_highest_rated) {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    snapshot.highestRated.take(5).forEach { rated ->
                        PictureTape(rated.title, "★ ${formatRating(rated.rating).orEmpty()}", rated.posterUrl, strong = true, onClick = { onOpenMedia(rated.mediaId) })
                    }
                }
            }
        }
    }
}

private const val EDGE = 16

private fun LazyListScope.section(key: String, title: Int, content: @Composable () -> Unit) {
    item(key = key) {
        BlockTitle(stringResource(title))
        content()
    }
}
