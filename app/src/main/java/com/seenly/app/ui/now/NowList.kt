package com.seenly.app.ui.now

import com.seenly.app.domain.model.ActivityItem
import com.seenly.app.domain.model.ContinueWatchingItem
import com.seenly.app.domain.model.UpcomingEpisode
import java.time.LocalDate

enum class NowSort { LAST_WATCHED, LEAST_LEFT, SHORTEST }

internal val ContinueWatchingItem.left: Int get() = (seasonTotal - seasonWatched).coerceAtLeast(0)

internal fun ContinueWatchingItem.canWatch(today: LocalDate): Boolean {
    if (!entry.media.type.hasEpisodes) return true
    val next = nextEpisode ?: return false
    return next.airDate == null || !next.airDate.isAfter(today)
}

/** What can be watched today. [watching] comes with the last one watched first. */
internal fun readyToWatch(watching: List<ContinueWatchingItem>, today: LocalDate, sort: NowSort): List<ContinueWatchingItem> {
    val ready = watching.filter { it.canWatch(today) }
    return when (sort) {
        NowSort.LAST_WATCHED -> ready
        NowSort.LEAST_LEFT -> ready.sortedBy { if (it.seasonTotal > 0) it.left else 1 }
        // Unknown lengths come last.
        NowSort.SHORTEST -> ready.sortedBy { it.nextEpisode?.runtimeMinutes ?: it.entry.media.runtimeMinutes ?: Int.MAX_VALUE }
    }
}

/**
 * Marking an episode makes its show the last one watched. If the list followed, the next tap would
 * land on another show, so what is on screen keeps its place and only new titles are put in.
 */
internal fun keepPlaces(before: List<Long>, now: List<Long>): List<Long> {
    val result = before.filter { it in now }.toMutableList()
    now.forEachIndexed { index, id ->
        if (id !in result) result.add(if (index == 0) 0 else result.indexOf(now[index - 1]) + 1, id)
    }
    return result
}

/** The next episode of each show that has nothing to watch yet. */
internal fun comingSoon(upcoming: List<UpcomingEpisode>, ready: List<ContinueWatchingItem>): List<UpcomingEpisode> {
    val now = ready.map { it.entry.media.id }.toSet()
    return upcoming.distinctBy { it.mediaId }.filter { it.mediaId !in now }
}

internal enum class WeekState { SEEN, OUT, COMING }

internal data class WeekEntry(
    val mediaId: Long,
    val title: String,
    val picture: String?,
    val season: Int?,
    val episode: Int?,
    /** Episodes of the same show on the same day. */
    val count: Int,
    val state: WeekState,
)

internal data class WeekDay(val date: LocalDate, val entries: List<WeekEntry>)

/** Two days back and six ahead. Days without anything are left out, except today. */
internal fun weekAround(
    today: LocalDate,
    recent: List<ActivityItem>,
    watching: List<ContinueWatchingItem>,
    upcoming: List<UpcomingEpisode>,
): List<WeekDay> = (-2L..6L).map(today::plusDays).mapNotNull { date ->
    val seen = recent.filter { it.localDate == date }.groupBy { it.mediaId }.values.map { group ->
        // Newest first, so the last one of the day.
        val one = group.first()
        WeekEntry(one.mediaId, one.mediaTitle, one.posterUrl, one.seasonNumber, one.episodeNumber, group.size, WeekState.SEEN)
    }
    // What came out before today is not among the upcoming ones; only the next episode of each show counts.
    val missed = if (!date.isBefore(today)) {
        emptyList()
    } else {
        watching.filter { it.nextEpisode?.airDate == date }.map { item ->
            val media = item.entry.media
            WeekEntry(media.id, media.title, media.posterUrl, item.seasonNumber, item.nextEpisode?.number, 1, WeekState.OUT)
        }
    }
    val ahead = upcoming.filter { it.airDate == date }.groupBy { it.mediaId }.values.map { group ->
        val one = group.first()
        val state = if (date == today) WeekState.OUT else WeekState.COMING
        WeekEntry(one.mediaId, one.mediaTitle, one.posterUrl, one.seasonNumber, one.episodeNumber, group.size, state)
    }
    WeekDay(date, seen + missed + ahead).takeIf { it.entries.isNotEmpty() || date == today }
}
