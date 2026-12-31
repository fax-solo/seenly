package com.seenly.app.domain.model

import java.time.LocalDate

/** A title currently being watched, with the next episode to resume. */
data class ContinueWatchingItem(
    val entry: LibraryEntry,
    val nextEpisode: Episode?,
    /** The season [nextEpisode] belongs to; null for specials. */
    val seasonNumber: Int? = null,
    val seasonWatched: Int = 0,
    val seasonTotal: Int = 0,
)

/**
 * What to watch next, from [ordered] episodes: the first one after the furthest
 * watched. Someone who began at season 2, or skipped an episode, is not sent
 * back; earlier gaps come up only when nothing is left ahead.
 */
fun <T> nextToWatch(ordered: List<T>, watched: (T) -> Boolean, aired: (T) -> Boolean): T? {
    val ahead = ordered.drop(ordered.indexOfLast(watched) + 1)
    val gaps = ordered.filterNot(watched)
    return ahead.firstOrNull(aired) ?: ahead.firstOrNull() ?: gaps.firstOrNull(aired) ?: gaps.firstOrNull()
}

/** The episodes progress is measured by: specials count only for a title that has nothing else. */
fun <T> List<T>.withoutSpecials(isSpecial: (T) -> Boolean): List<T> = filterNot(isSpecial).ifEmpty { this }

/** An episode releasing in the future for a title in the library. */
data class UpcomingEpisode(
    val mediaId: Long,
    val mediaTitle: String,
    val posterUrl: String?,
    val mediaType: MediaType,
    val episodeId: Long,
    val seasonId: Long,
    val seasonNumber: Int?,
    val episodeNumber: Int?,
    val episodeTitle: String?,
    val airDate: LocalDate,
)

/** Calendar data split into past activity and future releases. */
data class CalendarData(
    val activityByDate: Map<LocalDate, List<ActivityItem>> = emptyMap(),
    val upcomingEpisodesByDate: Map<LocalDate, List<UpcomingEpisode>> = emptyMap(),
    val upcomingReleasesByDate: Map<LocalDate, List<LibraryEntry>> = emptyMap(),
)
