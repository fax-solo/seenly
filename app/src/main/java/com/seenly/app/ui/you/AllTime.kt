package com.seenly.app.ui.you

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.seenly.app.R
import com.seenly.app.domain.model.GoalProgress
import com.seenly.app.domain.statistics.MonthlyViewing
import com.seenly.app.domain.statistics.NameCount
import com.seenly.app.domain.statistics.StatisticsSnapshot
import com.seenly.app.ui.appLocale
import com.seenly.app.ui.components.ProgressLine
import com.seenly.app.ui.components.categoryLabel
import com.seenly.app.ui.formatHoursShort
import com.seenly.app.ui.formatNumber
import com.seenly.app.ui.formatRating
import com.seenly.app.ui.goals.goalMetricLabel
import com.seenly.app.ui.goals.goalTypeLabel
import com.seenly.app.ui.theme.Coral
import java.time.Month
import java.time.format.TextStyle
import kotlinx.coroutines.flow.map

/** Everything since the first viewing, as plain figures. */
@Composable
fun AllTime(snapshot: StatisticsSnapshot) {
    Column(
        modifier = Modifier.padding(horizontal = 20.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        val figures = listOf(
            formatHoursShort(snapshot.estimatedMinutes) to R.string.stat_hours,
            formatNumber(snapshot.completedEpisodes) to R.string.stat_completed_episodes,
            formatNumber(snapshot.categoryDistribution.sumOf { it.count }) to R.string.stat_completed_titles,
            formatNumber(snapshot.currentStreak) to R.string.you_streak,
            formatNumber(snapshot.longestStreak) to R.string.you_longest_streak,
            (formatRating(snapshot.averageRating) ?: "–") to R.string.you_average_rating,
        )
        // Large letters need wider columns, or words are cut.
        figures.chunked(if (LocalDensity.current.fontScale > 1.25f) 2 else 3).forEach { row ->
            Row {
                row.forEach { (value, label) -> Figure(value, stringResource(label), Modifier.weight(1f)) }
            }
        }
        if (snapshot.categoryDistribution.isNotEmpty()) {
            val parts = snapshot.categoryDistribution.map { "${formatNumber(it.count)} ${categoryLabel(it.category)}" }
            Text(
                text = stringResource(R.string.you_completed_split, parts.joinToString(" · ")),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        if (snapshot.viewingsWithUnknownRuntime > 0) {
            Text(
                text = pluralStringResource(
                    R.plurals.stats_unknown_runtime,
                    snapshot.viewingsWithUnknownRuntime,
                    snapshot.viewingsWithUnknownRuntime,
                ),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun Figure(value: String, label: String, modifier: Modifier = Modifier) {
    Column(
        modifier
            .padding(end = 10.dp)
            .semantics(mergeDescendants = true) {},
    ) {
        Text(value, style = MaterialTheme.typography.headlineMedium)
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

/** Hours per month for a year. The busiest and the latest month carry their number. */
@Composable
fun YearBars(months: List<MonthlyViewing>) {
    val locale = appLocale()
    val most = months.maxOf { it.knownMinutes }.coerceAtLeast(1)
    val busiest = months.indexOfFirst { it.knownMinutes == most }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp)
            .height(170.dp),
        horizontalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        months.forEachIndexed { index, month ->
            val name = Month.of(month.month)
            val hours = formatHoursShort(month.knownMinutes)
            val spoken = "${name.getDisplayName(TextStyle.FULL_STANDALONE, locale)}, " +
                stringResource(R.string.you_hours_value, hours)
            val labelled = month.knownMinutes > 0 && (index == busiest || index == months.lastIndex)
            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .clearAndSetSemantics { contentDescription = spoken },
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Bottom,
            ) {
                Column(
                    Modifier.weight(1f),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Bottom,
                ) {
                    if (labelled) ChartLabel(hours, MaterialTheme.colorScheme.onSurface)
                    Box(
                        Modifier
                            .padding(top = 4.dp)
                            .width(16.dp)
                            // The number above the tallest bar needs room as well.
                            .height((112f * month.knownMinutes / most).coerceAtLeast(2f).dp)
                            .background(
                                if (month.knownMinutes > 0) Coral else MaterialTheme.colorScheme.surfaceContainerHigh,
                                RoundedCornerShape(topStart = 4.dp, topEnd = 4.dp),
                            ),
                    )
                }
                Spacer(Modifier.height(6.dp))
                ChartLabel(
                    // Short Arabic month names are long; every language has a one-letter form.
                    text = name.getDisplayName(TextStyle.NARROW_STANDALONE, locale),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun ChartLabel(text: String, color: Color) {
    Text(
        text = text,
        style = MaterialTheme.typography.labelMedium,
        fontSize = with(LocalDensity.current) { 12.dp.toSp() },
        color = color,
        maxLines = 1,
        softWrap = false,
        overflow = TextOverflow.Visible,
    )
}

@Composable
fun GenreBars(genres: List<NameCount>) {
    val most = genres.maxOf { it.count }.coerceAtLeast(1)
    Column(
        modifier = Modifier.padding(horizontal = 20.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        genres.forEach { genre ->
            Column(Modifier.semantics(mergeDescendants = true) {}) {
                Row(Modifier.padding(bottom = 4.dp)) {
                    Text(genre.name, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                    Text(
                        text = formatNumber(genre.count),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                ProgressLine(genre.count.toFloat() / most)
            }
        }
    }
}

@Composable
fun GoalLine(progress: GoalProgress) {
    Column(
        Modifier
            .padding(horizontal = 20.dp, vertical = 8.dp)
            .semantics(mergeDescendants = true) {},
    ) {
        Row(Modifier.padding(bottom = 6.dp)) {
            Text(
                text = "${goalTypeLabel(progress.goal.type)} · ${goalMetricLabel(progress.goal.metric)}",
                style = MaterialTheme.typography.bodyLarge,
                modifier = Modifier.weight(1f),
            )
            Text(
                text = stringResource(R.string.progress_of, progress.current, progress.goal.target),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        ProgressLine(progress.fraction)
    }
}
